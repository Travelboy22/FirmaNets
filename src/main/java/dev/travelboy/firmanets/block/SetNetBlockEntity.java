package dev.travelboy.firmanets.block;

import java.util.ArrayList;
import java.util.List;

import net.dries007.tfc.common.component.food.FoodCapability;
import net.dries007.tfc.util.calendar.Calendars;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import dev.travelboy.firmanets.FNConfig;
import dev.travelboy.firmanets.api.NetCatchEvent;
import dev.travelboy.firmanets.catching.CatchRoller;
import dev.travelboy.firmanets.catching.WaterType;
import dev.travelboy.firmanets.registry.FNBlockEntities;
import dev.travelboy.firmanets.registry.FNBlocks;
import dev.travelboy.firmanets.registry.FNItems;

/**
 * One block of a placed Set Net. A net is a wall of these blocks, one to three high, along a straight line between
 * the two ends the player picked, running east-west or north-south. The block at the west or north end is the <b>head</b>: it holds
 * the whole net's catch, wear and catch progress and draws the whole net. The other blocks only point back to it.
 *
 * <p>How catching works: every {@code checkInterval} ticks the head looks at how much TFC calendar time has passed
 * since its last check (so time spent unloaded counts, up to {@code catchUpCap}) and adds, for every block of the
 * net, {@code elapsed / ticksPerCatch * depth factor * crowding factor * (0.5 to 1.5 random)} to its progress. Each
 * whole point of progress is one roll of the catch table at a random block of the net ({@link CatchRoller}); each
 * fish caught costs one durability. A full or torn net catches nothing and builds no progress.
 *
 * <p>Nets placed with 1.0.x (one block, no length saved) load as a one-block net.
 */
public class SetNetBlockEntity extends BlockEntity {
    public static final int SLOTS_PER_ROW = 9;

    /** Offset from this block to the head; zero on the head itself. */
    private BlockPos headOffset = BlockPos.ZERO;
    /** Head only: number of blocks along the net, rows of blocks up it (1 to 3), and the direction along it (east or south). */
    private int length = 1;
    private int height = 1;
    private Direction along = Direction.EAST;
    private SimpleContainer container = newContainer(1);
    private int damage;
    private double progress;
    private long lastTick = -1;
    /** Set while the net is being taken down, so removing its other blocks doesn't start it again. */
    boolean dismantling;
    /** Set when a creative player breaks the net: the net item is not dropped (the catch still is). */
    boolean noItemDrop;

    /** Head: the catch changed, so the drawn fish need sending to players again. */
    private boolean shownDirty;
    /** Client only, for the renderer: how the water pushes across the net, how lively it moves, and when that was read. */
    public float clientPush, clientLively;
    public long clientCurrentAt = Long.MIN_VALUE;
    /** Client only: the catch to draw in the netting (see {@link #shownList}), and stand-in creatures to draw it with. */
    public List<String> clientShown = List.of();
    public final java.util.Map<String, net.minecraft.world.entity.Entity> clientModels = new java.util.HashMap<>();

    public SetNetBlockEntity(BlockPos pos, BlockState state) {
        super(FNBlockEntities.SET_NET.get(), pos, state);
        along = state.hasProperty(SetNetBlock.FACING) && state.getValue(SetNetBlock.FACING).getAxis() == Direction.Axis.X
            ? Direction.SOUTH : Direction.EAST;
    }

    /** Catch rows for a net of this many blocks: one row per two blocks, from one to six. */
    public static int rowsFor(int length) {
        return Mth.clamp((length + 1) / 2, 1, 6);
    }

    public static MenuType<?> menuFor(int rows) {
        return switch (rows) {
            case 1 -> MenuType.GENERIC_9x1;
            case 2 -> MenuType.GENERIC_9x2;
            case 3 -> MenuType.GENERIC_9x3;
            case 4 -> MenuType.GENERIC_9x4;
            case 5 -> MenuType.GENERIC_9x5;
            default -> MenuType.GENERIC_9x6;
        };
    }

    private SimpleContainer newContainer(int length) {
        return new SimpleContainer(rowsFor(length) * SLOTS_PER_ROW) {
            @Override
            public void setChanged() {
                super.setChanged();
                SetNetBlockEntity.this.setChanged();
                shownDirty = true;
            }

            @Override
            public boolean stillValid(Player player) {
                return !isRemoved() && distanceSqr(player.position()) <= 64;
            }
        };
    }

    // ---- Structure ----

    public boolean isHead() {
        return headOffset.equals(BlockPos.ZERO);
    }

    public BlockPos headPos() {
        return worldPosition.offset(headOffset);
    }

    /** The head of this block's net, or null if it is gone. */
    @Nullable
    public SetNetBlockEntity head() {
        if (isHead()) return this;
        return level != null && level.getBlockEntity(headPos()) instanceof SetNetBlockEntity head && head.isHead() ? head : null;
    }

    public int length() { return length; }
    public int height() { return height; }
    public int blocks() { return length * height; }
    public Direction along() { return along; }

    /** Every block of the net, head first. Head only. */
    public List<BlockPos> parts() {
        List<BlockPos> parts = new ArrayList<>(length * height);
        for (int y = 0; y < height; y++) {
            for (int i = 0; i < length; i++) parts.add(worldPosition.relative(along, i).above(y));
        }
        return parts;
    }

    /** Whether pos is one of this net's blocks. Head only. */
    public boolean contains(BlockPos pos) {
        int dy = pos.getY() - worldPosition.getY();
        if (dy < 0 || dy >= height) return false;
        boolean x = along.getAxis() == Direction.Axis.X;
        int i = x ? pos.getX() - worldPosition.getX() : pos.getZ() - worldPosition.getZ();
        boolean inLine = x ? pos.getZ() == worldPosition.getZ() : pos.getX() == worldPosition.getX();
        return inLine && i >= 0 && i < length;
    }

    /** Squared distance from a point to the nearest point of the net (head only). */
    public double distanceSqr(Vec3 p) {
        Vec3 a = Vec3.atCenterOf(worldPosition).add(0, (height - 1) / 2.0, 0);
        Vec3 b = Vec3.atCenterOf(worldPosition.relative(along, length - 1)).add(0, (height - 1) / 2.0, 0);
        Vec3 ab = b.subtract(a);
        double len2 = ab.lengthSqr();
        double t = len2 < 1e-6 ? 0 : Mth.clamp(p.subtract(a).dot(ab) / len2, 0, 1);
        return a.add(ab.scale(t)).distanceToSqr(p);
    }

    /** Head: makes this block the head of a net of the given size, carrying the wear of the Set Nets it was made from. */
    public void setupHead(int length, int height, Direction along, int damage) {
        this.headOffset = BlockPos.ZERO;
        this.length = Math.max(1, length);
        this.height = Math.max(1, height);
        this.along = along;
        this.damage = damage;
        this.container = newContainer(this.length * this.height);
        this.progress = 0;
        this.lastTick = -1;
        sync();
    }

    /**
     * Joins the nets that line up end to end with this one (head only): the same direction, the same bottom height and
     * the same height, touching at an end, and no longer than {@code maxLength} together. They become one net headed by
     * the west or north one, with one catch, their wear and progress added up. Returns the head of the joined net.
     */
    public SetNetBlockEntity joinNeighbours() {
        SetNetBlockEntity head = this;
        // a net ending just before this one
        SetNetBlockEntity before = headAt(worldPosition.relative(along.getOpposite()));
        if (before != null && before.canJoin(this)) {
            before.absorb(this);
            head = before;
        }
        // a net starting just after the (possibly joined) net
        SetNetBlockEntity after = head.headAt(head.worldPosition.relative(head.along, head.length));
        if (after != null && head.canJoin(after)) head.absorb(after);
        return head;
    }

    @Nullable
    private SetNetBlockEntity headAt(BlockPos pos) {
        return level != null && level.getBlockEntity(pos) instanceof SetNetBlockEntity part ? part.head() : null;
    }

    /** Whether next starts right where this net ends and matches it. */
    private boolean canJoin(SetNetBlockEntity next) {
        return next != this && next.isHead() && isHead()
            && next.along == along && next.height == height
            && next.worldPosition.equals(worldPosition.relative(along, length))
            && length + next.length <= FNConfig.MAX_LENGTH.get();
    }

    /** Takes in the net that starts right where this one ends. */
    private void absorb(SetNetBlockEntity next) {
        List<ItemStack> items = new ArrayList<>();
        for (SimpleContainer c : List.of(container, next.container)) {
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack s = c.removeItemNoUpdate(i);
                if (!s.isEmpty()) items.add(s);
            }
        }
        List<BlockPos> theirs = next.parts();
        damage += next.damage;
        progress = Math.max(progress, next.progress);
        if (next.lastTick >= 0 && (lastTick < 0 || next.lastTick < lastTick)) lastTick = next.lastTick;
        length += next.length;
        container = newContainer(blocks());
        for (ItemStack s : items) {
            ItemStack left = container.addItem(s);
            if (!left.isEmpty() && level != null) net.minecraft.world.level.block.Block.popResource(level, worldPosition, left);
        }
        for (BlockPos p : theirs) {
            if (level.getBlockEntity(p) instanceof SetNetBlockEntity part) part.setupPart(worldPosition);
        }
        shownDirty = true;
        sync();
    }

    /** Another block of a net: points it at its head. */
    public void setupPart(BlockPos head) {
        this.headOffset = head.subtract(worldPosition);
        sync();
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    // ---- Catch and wear (head) ----

    public SimpleContainer container() { return container; }
    public int getDamage() { return damage; }
    public int rows() { return rowsFor(blocks()); }

    /** Catches one block of net takes before it wears out. */
    public static int maxDamage() {
        return FNItems.SET_NET_DURABILITY;
    }

    /** Wear a net can take before it tears: one Set Net's worth for each of its blocks. */
    public int maxWear() {
        return maxDamage() * blocks();
    }

    public boolean isTorn() {
        return damage >= maxWear();
    }

    public void mend() {
        damage = Math.max(0, damage - FNConfig.MEND_PER_FIBER.get());
        setChanged();
    }

    /**
     * The Set Nets this net turns back into: one per block, less one for every block's worth of wear it has taken
     * ({@link #maxDamage()} catches), so taking a net down and stringing it again does not undo its wear.
     */
    public List<ItemStack> toItems() {
        int n = Math.max(0, blocks() - damage / maxDamage());
        List<ItemStack> out = new ArrayList<>();
        while (n > 0) {
            int c = Math.min(n, FNItems.SET_NET.get().getDefaultInstance().getMaxStackSize());
            out.add(new ItemStack(FNItems.SET_NET.get(), c));
            n -= c;
        }
        return out;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, SetNetBlockEntity net) {
        if (!net.isHead()) return;
        // live fish swimming into the net are caught in it
        if ((level.getGameTime() + pos.asLong()) % 10 == 0) net.catchSwimmers((ServerLevel) level);
        if (net.shownDirty) {
            net.shownDirty = false;
            net.sync();
        }
        int interval = FNConfig.CHECK_INTERVAL.get();
        // Spread nets over the interval so they don't all work out their catch on the same tick
        if ((level.getGameTime() + pos.asLong()) % interval != 0) return;
        net.check((ServerLevel) level);
    }

    /** Works out the catch for the time since the last check. */
    void check(ServerLevel level) {
        long now = Calendars.SERVER.getTicks();
        if (lastTick < 0 || now < lastTick) lastTick = now;
        long elapsed = Math.min(now - lastTick, Math.max(FNConfig.CHECK_INTERVAL.get(), FNConfig.CATCH_UP_CAP.get()));
        lastTick = now;
        setChanged();
        if (FNConfig.KEEP_FRESH.get()) refreshFreshness();
        if (elapsed <= 0 || isTorn() || isFull()) return;

        WaterType water = WaterType.at(level, worldPosition);
        if (water == null) return;

        // the blocks deep enough to fish, and how much each one adds
        List<BlockPos> fishing = new ArrayList<>();
        List<Integer> depths = new ArrayList<>();
        double rate = 0;
        for (BlockPos p : parts()) {
            int depth = WaterType.depthAbove(level, p, 64);
            if (depth < FNConfig.MIN_WATER_ABOVE.get()) continue;
            fishing.add(p);
            depths.add(depth);
            rate += depthFactor(depth) * crowdingFactor(level, p);
        }
        if (fishing.isEmpty()) return;
        if (water == WaterType.SALT) rate *= FNConfig.SALT_WATER_MULTIPLIER.get();
        progress += elapsed * rate / FNConfig.TICKS_PER_CATCH.get() * (0.5 + level.random.nextDouble());

        int max = maxWear();
        while (progress >= 1 && damage < max && !isFull()) {
            progress -= 1;
            int k = level.random.nextInt(fishing.size());
            BlockPos at = fishing.get(k);
            List<ItemStack> caught = new ArrayList<>(CatchRoller.roll(level, at, CatchRoller.SET_NET, water, depths.get(k), level.random, null));
            if (caught.isEmpty()) continue;
            if (NeoForge.EVENT_BUS.post(new NetCatchEvent(level, at, CatchRoller.SET_NET, null, caught)).isCanceled()) continue;
            for (ItemStack stack : caught) container.addItem(stack); // whatever does not fit is let go
            damage++;
        }
        if (isFull() || damage >= max) progress = 0;
    }

    /**
     * Live fish ({@code #firmanets:set_net_catchable}) whose body touches the netting are caught: their drops go
     * into the catch and they are gone, as a gill net takes them. Each one costs one durability, like any catch.
     */
    void catchSwimmers(ServerLevel level) {
        if (isTorn() || isFull()) return;
        Vec3 lo = Vec3.atLowerCornerOf(worldPosition);
        Vec3 hi = Vec3.atLowerCornerOf(worldPosition.relative(along, length - 1)).add(1, height, 1);
        // the netting hangs in the middle of the blocks, a hand's width thick
        boolean x = along.getAxis() == Direction.Axis.X;
        net.minecraft.world.phys.AABB box = x
            ? new net.minecraft.world.phys.AABB(lo.x, lo.y, lo.z + 0.3, hi.x, hi.y, hi.z - 0.3)
            : new net.minecraft.world.phys.AABB(lo.x + 0.3, lo.y, lo.z, hi.x - 0.3, hi.y, hi.z);
        List<net.minecraft.world.entity.LivingEntity> fish = level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, box,
            e -> e.isAlive() && e.getType().is(dev.travelboy.firmanets.FNTags.SET_NET_CATCHABLE));
        if (fish.isEmpty()) return;
        net.minecraft.world.entity.player.Player killer = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level, CatchRoller.NET_PROFILE);
        for (net.minecraft.world.entity.LivingEntity f : fish) {
            if (isTorn() || isFull()) break;
            List<ItemStack> caught = new ArrayList<>(CatchRoller.lootOf(level, f, killer));
            BlockPos at = f.blockPosition();
            if (NeoForge.EVENT_BUS.post(new NetCatchEvent(level, at, CatchRoller.SET_NET, null, caught)).isCanceled()) continue;
            for (ItemStack stack : caught) container.addItem(stack);
            f.discard();
            damage++;
            level.playSound(null, at, net.minecraft.sounds.SoundEvents.FISH_SWIM, net.minecraft.sounds.SoundSource.BLOCKS, 0.6f, 1.2f);
        }
        setChanged();
    }

    /**
     * The catch to draw in the netting: one entry per kind of catch first, then more of each up to its count, at
     * most two per block of net and twelve in all. Entries are "e:&lt;creature&gt;" or "i:&lt;item&gt;" as for the cast net.
     */
    public List<String> shownList() {
        List<String> kinds = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack s = container.getItem(i);
            if (s.isEmpty()) continue;
            kinds.add(CatchRoller.shownFor(s));
            counts.add(s.getCount());
        }
        int max = Math.min(12, 2 * blocks());
        List<String> out = new ArrayList<>();
        for (int round = 0; out.size() < max; round++) {
            boolean any = false;
            for (int k = 0; k < kinds.size() && out.size() < max; k++) {
                if (counts.get(k) > round) {
                    out.add(kinds.get(k));
                    any = true;
                }
            }
            if (!any) break;
        }
        return out;
    }

    private static double depthFactor(int depth) {
        int min = FNConfig.MIN_WATER_ABOVE.get();
        int full = FNConfig.FULL_DEPTH.get();
        if (depth >= full) return 1;
        double shallow = FNConfig.SHALLOW_MULTIPLIER.get();
        double t = full > min ? (double) (depth - min) / (full - min) : 1;
        return shallow + (1 - shallow) * Math.max(0, Math.min(1, t));
    }

    /**
     * 1 / (1 + blocks of other nets within shareRadius + sameNetCrowding * other blocks of this net within it):
     * other nets nearby take the same fish, and a longer net catches more, though not in full proportion.
     */
    private double crowdingFactor(Level level, BlockPos at) {
        int r = FNConfig.SHARE_RADIUS.get();
        if (r <= 0) return 1;
        int others = 0, own = 0;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-r, -r, -r), at.offset(r, r, r))) {
            if (p.equals(at) || !level.getBlockState(p).is(FNBlocks.SET_NET.get())) continue;
            if (contains(p)) own++;
            else others++;
        }
        return 1.0 / (1 + others + FNConfig.SAME_NET_CROWDING.get() * own);
    }

    private boolean isFull() {
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack s = container.getItem(i);
            if (s.isEmpty() || s.getCount() < s.getMaxStackSize()) return false;
        }
        return true;
    }

    /** Fish in the net are alive: their TFC creation date is kept at now (when keepFresh is on). */
    public void refreshFreshness() {
        if (!FNConfig.KEEP_FRESH.get()) return;
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack s = container.getItem(i);
            if (!s.isEmpty() && FoodCapability.has(s)) FoodCapability.setCreatedNow(s);
        }
    }

    /** Moves the whole catch into the player's inventory (the rest drops at their feet). Returns the item count. */
    public int haulInto(Player player) {
        refreshFreshness();
        int count = 0;
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack s = container.removeItemNoUpdate(i);
            if (s.isEmpty()) continue;
            count += s.getCount();
            if (!player.getInventory().add(s)) player.drop(s, false);
        }
        container.setChanged();
        return count;
    }

    // ---- Saving and syncing ----

    private void saveStructure(CompoundTag tag) {
        if (isHead()) {
            tag.putInt("Length", length);
            tag.putInt("Height", height);
            tag.putString("Along", along.getSerializedName());
        } else {
            tag.putIntArray("Head", new int[] {headOffset.getX(), headOffset.getY(), headOffset.getZ()});
        }
    }

    private void loadStructure(CompoundTag tag) {
        if (tag.contains("Head")) {
            int[] h = tag.getIntArray("Head");
            headOffset = h.length == 3 ? new BlockPos(h[0], h[1], h[2]) : BlockPos.ZERO;
        } else {
            headOffset = BlockPos.ZERO;
        }
        if (tag.contains("Length")) {
            int newLength = Math.max(1, tag.getInt("Length"));
            int newHeight = tag.contains("Height") ? Math.max(1, tag.getInt("Height")) : 1;
            if (container.getContainerSize() != rowsFor(newLength * newHeight) * SLOTS_PER_ROW) container = newContainer(newLength * newHeight);
            length = newLength;
            height = newHeight;
            Direction d = Direction.byName(tag.getString("Along"));
            if (d != null && d.getAxis().isHorizontal()) along = d;
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        saveStructure(tag);
        if (!isHead()) return;
        NonNullList<ItemStack> items = NonNullList.withSize(container.getContainerSize(), ItemStack.EMPTY);
        for (int i = 0; i < items.size(); i++) items.set(i, container.getItem(i));
        ContainerHelper.saveAllItems(tag, items, registries);
        tag.putInt("Damage", damage);
        tag.putDouble("Progress", progress);
        tag.putLong("LastTick", lastTick);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        loadStructure(tag);
        if (!isHead()) return;
        if (tag.contains("Items")) {
            NonNullList<ItemStack> items = NonNullList.withSize(container.getContainerSize(), ItemStack.EMPTY);
            ContainerHelper.loadAllItems(tag, items, registries);
            for (int i = 0; i < items.size(); i++) container.setItem(i, items.get(i));
        }
        if (tag.contains("Damage")) damage = tag.getInt("Damage");
        if (tag.contains("Progress")) progress = tag.getDouble("Progress");
        if (tag.contains("LastTick")) lastTick = tag.getLong("LastTick");
    }

    /** The client gets the shape of the net (head, length, height, direction) and what to draw caught in it. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveStructure(tag);
        if (isHead()) {
            net.minecraft.nbt.ListTag shown = new net.minecraft.nbt.ListTag();
            for (String e : shownList()) shown.add(net.minecraft.nbt.StringTag.valueOf(e));
            tag.put("Shown", shown);
        }
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        super.handleUpdateTag(tag, registries);
        readShown(tag);
    }

    @Override
    public void onDataPacket(net.minecraft.network.Connection connection, ClientboundBlockEntityDataPacket packet, HolderLookup.Provider registries) {
        super.onDataPacket(connection, packet, registries);
        readShown(packet.getTag());
    }

    private void readShown(CompoundTag tag) {
        if (!tag.contains("Shown")) return;
        net.minecraft.nbt.ListTag list = tag.getList("Shown", net.minecraft.nbt.Tag.TAG_STRING);
        List<String> shown = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) shown.add(list.getString(i));
        clientShown = shown;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    // Wear travels with the item: placing reads the item's damage, breaking gives it back (toItem)
    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        damage = input.getOrDefault(DataComponents.DAMAGE, 0);
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);
        if (damage > 0) builder.set(DataComponents.DAMAGE, damage);
    }

    @Override
    public void removeComponentsFromTag(CompoundTag tag) {
        tag.remove("Damage");
    }
}

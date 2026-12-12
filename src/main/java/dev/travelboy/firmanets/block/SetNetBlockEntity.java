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
    /** Head only: every block of the net, as offsets from the head (the head's own, zero, first). */
    private List<BlockPos> members = new ArrayList<>(List.of(BlockPos.ZERO));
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

    /** Head: the number of blocks in the net. */
    public int blocks() { return members.size(); }

    /** Head: blocks along the net's widest horizontal run, and blocks from its lowest to its highest. */
    public int length() {
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos m : members) {
            minX = Math.min(minX, m.getX()); maxX = Math.max(maxX, m.getX());
            minZ = Math.min(minZ, m.getZ()); maxZ = Math.max(maxZ, m.getZ());
        }
        return Math.max(maxX - minX, maxZ - minZ) + 1;
    }

    public int height() {
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
        for (BlockPos m : members) {
            min = Math.min(min, m.getY());
            max = Math.max(max, m.getY());
        }
        return max - min + 1;
    }

    /** Head: the net's blocks as offsets from the head (client and server). */
    public List<BlockPos> memberOffsets() { return members; }

    /** Every block of the net, head first. Head only. */
    public List<BlockPos> parts() {
        List<BlockPos> parts = new ArrayList<>(members.size());
        for (BlockPos m : members) parts.add(worldPosition.offset(m));
        return parts;
    }

    /** Whether pos is one of this net's blocks. Head only. */
    public boolean contains(BlockPos pos) {
        return members.contains(pos.subtract(worldPosition));
    }

    /** Squared distance from a point to the nearest block of the net (head only). */
    public double distanceSqr(Vec3 p) {
        double best = Double.MAX_VALUE;
        for (BlockPos m : members) best = Math.min(best, Vec3.atCenterOf(worldPosition.offset(m)).distanceToSqr(p));
        return best;
    }

    /** Head: makes this block the head of a new net of the given blocks, carrying the wear of the Set Nets it was made from. */
    public void setupHead(List<BlockPos> blocks, int damage) {
        this.headOffset = BlockPos.ZERO;
        this.members = new ArrayList<>();
        members.add(BlockPos.ZERO);
        for (BlockPos b : blocks) {
            BlockPos m = b.subtract(worldPosition);
            if (!members.contains(m)) members.add(m);
        }
        this.damage = damage;
        this.container = newContainer(members.size());
        this.progress = 0;
        this.lastTick = -1;
        sync();
    }

    /**
     * Joins every other net that touches this one (head only), face to face in any direction, as long as the joined
     * net stays within {@code maxNetBlocks}. A net can so be built up from pieces of any shape: longer in one place,
     * taller in another. The joined net has one catch, its wear and progress added up, and its head at the lowest,
     * then westmost, then northmost head. Returns the head of the joined net.
     */
    public SetNetBlockEntity joinNeighbours() {
        SetNetBlockEntity head = this;
        boolean joined = true;
        while (joined) {
            joined = false;
            for (BlockPos p : head.parts()) {
                for (Direction d : Direction.values()) {
                    SetNetBlockEntity other = head.headAt(p.relative(d));
                    if (other == null || other == head || !other.isHead()) continue;
                    if (head.blocks() + other.blocks() > FNConfig.MAX_NET_BLOCKS.get()) continue;
                    head = join(head, other);
                    joined = true;
                    break;
                }
                if (joined) break;
            }
        }
        return head;
    }

    @Nullable
    private SetNetBlockEntity headAt(BlockPos pos) {
        return level != null && level.getBlockEntity(pos) instanceof SetNetBlockEntity part ? part.head() : null;
    }

    /** Joins two nets; the head that comes first (lowest, then west, then north) keeps the joined net. */
    private static SetNetBlockEntity join(SetNetBlockEntity a, SetNetBlockEntity b) {
        BlockPos pa = a.worldPosition, pb = b.worldPosition;
        boolean aFirst = pa.getY() != pb.getY() ? pa.getY() < pb.getY() : pa.getX() != pb.getX() ? pa.getX() < pb.getX() : pa.getZ() <= pb.getZ();
        SetNetBlockEntity keep = aFirst ? a : b, gone = aFirst ? b : a;
        keep.absorb(gone);
        return keep;
    }

    /** Takes in another net: its blocks, catch, wear and progress. */
    private void absorb(SetNetBlockEntity other) {
        List<ItemStack> items = new ArrayList<>();
        for (SimpleContainer c : List.of(container, other.container)) {
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack s = c.removeItemNoUpdate(i);
                if (!s.isEmpty()) items.add(s);
            }
        }
        List<BlockPos> theirs = other.parts();
        damage += other.damage;
        progress = Math.max(progress, other.progress);
        if (other.lastTick >= 0 && (lastTick < 0 || other.lastTick < lastTick)) lastTick = other.lastTick;
        for (BlockPos p : theirs) {
            BlockPos m = p.subtract(worldPosition);
            if (!members.contains(m)) members.add(m);
        }
        container = newContainer(blocks());
        for (ItemStack s : items) {
            ItemStack left = container.addItem(s);
            if (!left.isEmpty() && level != null) net.minecraft.world.level.block.Block.popResource(level, worldPosition, left);
        }
        other.members = new ArrayList<>(List.of(BlockPos.ZERO));
        for (BlockPos p : theirs) {
            if (level.getBlockEntity(p) instanceof SetNetBlockEntity part) part.setupPart(worldPosition);
        }
        shownDirty = true;
        sync();
        // every block re-draws: which of its neighbours share its net has changed
        for (BlockPos p : parts()) {
            if (!p.equals(worldPosition) && level.getBlockEntity(p) instanceof SetNetBlockEntity part) part.sync();
        }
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
            rate += depthFactor(depth) * crowdingFactor(level, p) * currentFactor(level, p, level.getBlockState(p));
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
        // the netting hangs in the middle of each block, a hand's width thick, across the way the block faces
        List<net.minecraft.world.phys.AABB> mesh = new ArrayList<>();
        net.minecraft.world.phys.AABB all = null;
        for (BlockPos p : parts()) {
            BlockState state = level.getBlockState(p);
            boolean acrossZ = !state.hasProperty(SetNetBlock.FACING) || state.getValue(SetNetBlock.FACING).getAxis() == Direction.Axis.Z;
            net.minecraft.world.phys.AABB box = acrossZ
                ? new net.minecraft.world.phys.AABB(p.getX(), p.getY(), p.getZ() + 0.3, p.getX() + 1, p.getY() + 1, p.getZ() + 0.7)
                : new net.minecraft.world.phys.AABB(p.getX() + 0.3, p.getY(), p.getZ(), p.getX() + 0.7, p.getY() + 1, p.getZ() + 1);
            mesh.add(box);
            all = all == null ? box : all.minmax(box);
        }
        if (all == null) return;
        List<net.minecraft.world.entity.LivingEntity> fish = level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, all,
            e -> e.isAlive() && e.getType().is(dev.travelboy.firmanets.FNTags.SET_NET_CATCHABLE)
                && mesh.stream().anyMatch(box -> box.intersects(e.getBoundingBox())));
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

    /**
     * How well a block of net faces the current: 1 for a net across the flow, or at a slant up to 45 degrees off it
     * (TFC rivers often run diagonally), easing down to {@code alongCurrentMultiplier} for a net that lies along the
     * flow, which fish swim past. Still water (lakes, the sea) has no current, and any net catches in full. The flow is
     * read from the water around the block, since a net block keeps its water as plain water.
     */
    public static double currentFactor(Level level, BlockPos pos, BlockState state) {
        Vec3 flow = Vec3.ZERO;
        for (BlockPos p : new BlockPos[] {pos.north(), pos.south(), pos.east(), pos.west(), pos.above()}) {
            if (level.getBlockState(p).getBlock() instanceof SetNetBlock) continue;
            flow = flow.add(level.getFluidState(p).getFlow(level, p));
        }
        double len = flow.horizontalDistance();
        if (len < 1e-3) return 1;
        boolean acrossZ = !state.hasProperty(SetNetBlock.FACING) || state.getValue(SetNetBlock.FACING).getAxis() == Direction.Axis.Z;
        // the net's face points along Z for a net running east-west, along X for one running north-south
        double facing = Math.abs(acrossZ ? flow.z : flow.x) / len;
        double min = FNConfig.ALONG_CURRENT_MULTIPLIER.get();
        return min + (1 - min) * Math.min(1, facing * Math.sqrt(2));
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
            int[] flat = new int[members.size() * 3];
            for (int i = 0; i < members.size(); i++) {
                BlockPos m = members.get(i);
                flat[3 * i] = m.getX();
                flat[3 * i + 1] = m.getY();
                flat[3 * i + 2] = m.getZ();
            }
            tag.putIntArray("Members", flat);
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
        List<BlockPos> loaded = null;
        if (tag.contains("Members")) {
            int[] flat = tag.getIntArray("Members");
            loaded = new ArrayList<>();
            for (int i = 0; i + 2 < flat.length; i += 3) loaded.add(new BlockPos(flat[i], flat[i + 1], flat[i + 2]));
        } else if (tag.contains("Length")) {
            // 1.1 to 1.6: a rectangle along east or south
            int length = Math.max(1, tag.getInt("Length"));
            int height = tag.contains("Height") ? Math.max(1, tag.getInt("Height")) : 1;
            Direction d = Direction.byName(tag.getString("Along"));
            if (d == null || !d.getAxis().isHorizontal()) d = Direction.EAST;
            loaded = new ArrayList<>();
            for (int y = 0; y < height; y++) {
                for (int i = 0; i < length; i++) loaded.add(BlockPos.ZERO.relative(d, i).above(y));
            }
        }
        if (loaded != null && !loaded.isEmpty()) {
            if (!loaded.contains(BlockPos.ZERO)) loaded.addFirst(BlockPos.ZERO);
            if (container.getContainerSize() != rowsFor(loaded.size()) * SLOTS_PER_ROW) container = newContainer(loaded.size());
            members = loaded;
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

    /** The client gets the shape of the net (its head, or its blocks) and what to draw caught in it. */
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

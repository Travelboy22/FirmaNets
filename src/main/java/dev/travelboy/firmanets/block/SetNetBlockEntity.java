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
 * One block of a placed Set Net. A net is a straight line of these blocks between the two ends the player picked,
 * running east-west or north-south at one height. The block at the west or north end is the <b>head</b>: it holds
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
    /** Head only: number of blocks, and the direction from the head along the net (east or south). */
    private int length = 1;
    private Direction along = Direction.EAST;
    private SimpleContainer container = newContainer(1);
    private int damage;
    private double progress;
    private long lastTick = -1;
    /** Set while the net is being taken down, so removing its other blocks doesn't start it again. */
    boolean dismantling;
    /** Set when a creative player breaks the net: the net item is not dropped (the catch still is). */
    boolean noItemDrop;

    /** Client only, for the renderer: how the water pushes across the net, how lively it moves, and when that was read. */
    public float clientPush, clientLively;
    public long clientCurrentAt = Long.MIN_VALUE;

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
    public Direction along() { return along; }

    /** Every block of the net, head first. Head only. */
    public List<BlockPos> parts() {
        List<BlockPos> parts = new ArrayList<>(length);
        for (int i = 0; i < length; i++) parts.add(worldPosition.relative(along, i));
        return parts;
    }

    /** Whether pos is one of this net's blocks. Head only. */
    public boolean contains(BlockPos pos) {
        if (pos.getY() != worldPosition.getY()) return false;
        boolean x = along.getAxis() == Direction.Axis.X;
        int i = x ? pos.getX() - worldPosition.getX() : pos.getZ() - worldPosition.getZ();
        boolean inLine = x ? pos.getZ() == worldPosition.getZ() : pos.getX() == worldPosition.getX();
        return inLine && i >= 0 && i < length;
    }

    /** Squared distance from a point to the nearest point of the net (head only). */
    public double distanceSqr(Vec3 p) {
        Vec3 a = Vec3.atCenterOf(worldPosition);
        Vec3 b = Vec3.atCenterOf(worldPosition.relative(along, length - 1));
        Vec3 ab = b.subtract(a);
        double len2 = ab.lengthSqr();
        double t = len2 < 1e-6 ? 0 : Mth.clamp(p.subtract(a).dot(ab) / len2, 0, 1);
        return a.add(ab.scale(t)).distanceToSqr(p);
    }

    /** Head: makes this block the head of a net of the given length, carrying the item's wear. */
    public void setupHead(int length, Direction along, int damage) {
        this.headOffset = BlockPos.ZERO;
        this.length = Math.max(1, length);
        this.along = along;
        this.damage = damage;
        this.container = newContainer(this.length);
        this.progress = 0;
        this.lastTick = -1;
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
    public int rows() { return rowsFor(length); }

    public static int maxDamage() {
        return FNItems.SET_NET.get().getDefaultInstance().getMaxDamage();
    }

    public boolean isTorn() {
        return damage >= maxDamage();
    }

    public void mend() {
        damage = Math.max(0, damage - FNConfig.MEND_PER_FIBER.get());
        setChanged();
    }

    /** The Set Net item this net turns back into, with its wear. */
    public ItemStack toItem() {
        ItemStack stack = new ItemStack(FNItems.SET_NET.get());
        if (damage > 0) stack.setDamageValue(Math.min(damage, stack.getMaxDamage()));
        return stack;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, SetNetBlockEntity net) {
        if (!net.isHead()) return;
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
        progress += elapsed * rate / FNConfig.TICKS_PER_CATCH.get() * (0.5 + level.random.nextDouble());

        int max = maxDamage();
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
            if (container.getContainerSize() != rowsFor(newLength) * SLOTS_PER_ROW) container = newContainer(newLength);
            length = newLength;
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

    /** The client gets only the shape of the net (head, length, direction), never the catch. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveStructure(tag);
        return tag;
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

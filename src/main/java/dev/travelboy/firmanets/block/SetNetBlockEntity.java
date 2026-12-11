package dev.travelboy.firmanets.block;

import java.util.ArrayList;
import java.util.List;

import net.dries007.tfc.common.component.food.FoodCapability;
import net.dries007.tfc.util.calendar.Calendars;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;

import dev.travelboy.firmanets.FNConfig;
import dev.travelboy.firmanets.api.NetCatchEvent;
import dev.travelboy.firmanets.catching.CatchRoller;
import dev.travelboy.firmanets.catching.WaterType;
import dev.travelboy.firmanets.registry.FNBlockEntities;
import dev.travelboy.firmanets.registry.FNBlocks;
import dev.travelboy.firmanets.registry.FNItems;

/**
 * State of a placed Set Net: its 9-slot catch, wear, and catch progress.
 *
 * <p>How catching works: every {@code checkInterval} ticks the net looks at how much TFC calendar time has passed
 * since its last check (so time spent unloaded counts, up to {@code catchUpCap}) and adds
 * {@code elapsed / ticksPerCatch * depth factor * share factor * (0.5 to 1.5 random)} to its progress. Each whole
 * point of progress is one roll of the catch table for this spot ({@link CatchRoller}); each fish caught costs one
 * durability. A full or torn net catches nothing and builds no progress.
 */
public class SetNetBlockEntity extends BlockEntity {
    public static final int SLOTS = 9;

    private final SimpleContainer container = new SimpleContainer(SLOTS) {
        @Override
        public void setChanged() {
            super.setChanged();
            SetNetBlockEntity.this.setChanged();
        }

        @Override
        public boolean stillValid(Player player) {
            return !isRemoved() && player.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5) <= 64;
        }
    };
    private int damage;
    private double progress;
    /** Client only, for the renderer: how the water pushes across the net, how lively it moves, and when that was read. */
    public float clientPush, clientLively;
    public long clientCurrentAt = Long.MIN_VALUE;
    private long lastTick = -1;

    public SetNetBlockEntity(BlockPos pos, BlockState state) {
        super(FNBlockEntities.SET_NET.get(), pos, state);
    }

    public SimpleContainer container() { return container; }
    public int getDamage() { return damage; }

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

    public static void serverTick(Level level, BlockPos pos, BlockState state, SetNetBlockEntity net) {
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
        int depth = WaterType.depthAbove(level, worldPosition, 64);
        if (depth < FNConfig.MIN_WATER_ABOVE.get()) return;

        double rate = depthFactor(depth) * shareFactor(level) / FNConfig.TICKS_PER_CATCH.get();
        progress += elapsed * rate * (0.5 + level.random.nextDouble());

        int max = maxDamage();
        while (progress >= 1 && damage < max && !isFull()) {
            progress -= 1;
            List<ItemStack> caught = new ArrayList<>(CatchRoller.roll(level, worldPosition, CatchRoller.SET_NET, water, depth, level.random, null));
            if (caught.isEmpty()) continue;
            if (NeoForge.EVENT_BUS.post(new NetCatchEvent(level, worldPosition, CatchRoller.SET_NET, null, caught)).isCanceled()) continue;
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

    /** 1 / (number of nets within shareRadius, this one included). */
    private double shareFactor(Level level) {
        int r = FNConfig.SHARE_RADIUS.get();
        if (r <= 0) return 1;
        int nets = 1;
        for (BlockPos p : BlockPos.betweenClosed(worldPosition.offset(-r, -r, -r), worldPosition.offset(r, r, r))) {
            if (!p.equals(worldPosition) && level.getBlockState(p).is(FNBlocks.SET_NET.get())) nets++;
        }
        return 1.0 / nets;
    }

    private boolean isFull() {
        for (int i = 0; i < SLOTS; i++) {
            ItemStack s = container.getItem(i);
            if (s.isEmpty() || s.getCount() < s.getMaxStackSize()) return false;
        }
        return true;
    }

    /** Fish in the net are alive: their TFC creation date is kept at now (when keepFresh is on). */
    public void refreshFreshness() {
        if (!FNConfig.KEEP_FRESH.get()) return;
        for (int i = 0; i < SLOTS; i++) {
            ItemStack s = container.getItem(i);
            if (!s.isEmpty() && FoodCapability.has(s)) FoodCapability.setCreatedNow(s);
        }
    }

    /** Moves the whole catch into the player's inventory (the rest drops at their feet). Returns the item count. */
    public int haulInto(Player player) {
        refreshFreshness();
        int count = 0;
        for (int i = 0; i < SLOTS; i++) {
            ItemStack s = container.removeItemNoUpdate(i);
            if (s.isEmpty()) continue;
            count += s.getCount();
            if (!player.getInventory().add(s)) player.drop(s, false);
        }
        container.setChanged();
        return count;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        NonNullList<ItemStack> items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
        for (int i = 0; i < SLOTS; i++) items.set(i, container.getItem(i));
        ContainerHelper.saveAllItems(tag, items, registries);
        tag.putInt("Damage", damage);
        tag.putDouble("Progress", progress);
        tag.putLong("LastTick", lastTick);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        NonNullList<ItemStack> items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, registries);
        for (int i = 0; i < SLOTS; i++) container.setItem(i, items.get(i));
        damage = tag.getInt("Damage");
        progress = tag.getDouble("Progress");
        lastTick = tag.contains("LastTick") ? tag.getLong("LastTick") : -1;
    }

    // Wear travels with the item: placing reads the item's damage, breaking copies it back (loot table copy_components)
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

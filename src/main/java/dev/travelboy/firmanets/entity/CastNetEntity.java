package dev.travelboy.firmanets.entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;

import dev.travelboy.firmanets.FNConfig;
import dev.travelboy.firmanets.FNTags;
import dev.travelboy.firmanets.api.NetCatchEvent;
import dev.travelboy.firmanets.catching.CatchRoller;
import dev.travelboy.firmanets.catching.WaterType;
import dev.travelboy.firmanets.item.CastNetItem;
import dev.travelboy.firmanets.registry.FNEntities;
import dev.travelboy.firmanets.registry.FNItems;

/**
 * A thrown Cast Net. It flies in an arc, and where it meets water it opens and sinks for {@code sinkTicks}, then
 * closes on every live fish ({@code #firmanets:cast_net_catchable}) within {@code radius}, up to {@code maxFish},
 * plus a {@code tableChance} roll of the catch table for the spot. It then waits on the bottom until its thrower
 * hauls it in (use the Cast Net again): the net is reeled up and back along the line with the caught fish in it,
 * and hands over the catch when it reaches the thrower, costing one durability if anything was caught.
 *
 * <p>Not saved with the world: a net left out when its thrower logs off, dies, goes 48 blocks away or waits
 * {@code autoHaulTicks} is hauled in (or dropped) at once.
 */
public class CastNetEntity extends Projectile {
    public static final int FLYING = 0, SINKING = 1, CLOSED = 2, ON_LAND = 3, REELING = 4;
    /** Most caught fish drawn in the net. */
    public static final int MAX_SHOWN = 8;
    /** How far the weighted rim of a spread net hangs below its middle (the renderer draws it so). */
    public static final double RIM_DROP = 0.6;
    private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(CastNetEntity.class, EntityDataSerializers.INT);
    /**
     * What the closed net holds, for drawing it: a list "Shown" of strings, "e:<entity type>" for a fish model and
     * "i:<item>" for a catch with no creature of its own (shellfish, say).
     */
    private static final EntityDataAccessor<CompoundTag> SHOWN = SynchedEntityData.defineId(CastNetEntity.class, EntityDataSerializers.COMPOUND_TAG);

    private final List<ItemStack> caught = new ArrayList<>();
    private int stateTicks;
    /** Client only: ticks since the synced state last changed, for the opening animation. */
    public int clientStateTicks;
    private int lastClientState = -1;
    /** Client only: how far the net has turned. A thrown net spins open in flight and the spin dies away as it sinks. */
    public float clientSpin, clientSpinO;
    /** Client only: stand-in creatures, never added to the world, used to draw the caught fish in the net. */
    public final java.util.Map<String, Entity> clientModels = new java.util.HashMap<>();

    public CastNetEntity(EntityType<? extends CastNetEntity> type, Level level) {
        super(type, level);
    }

    public CastNetEntity(Level level, Player thrower) {
        this(FNEntities.CAST_NET.get(), level);
        setOwner(thrower);
        Vec3 eye = thrower.getEyePosition();
        moveTo(eye.x, eye.y - 0.2, eye.z, thrower.getYRot(), 0);
    }

    /** Sets the throw so it lands roughly {@code range} blocks away (30 degree launch, drag ignored). */
    public void throwToward(float yaw, double range) {
        setDeltaMovement(launchVelocity(yaw, range));
    }

    /** The launch velocity for a throw toward yaw that lands roughly range blocks away; the aim arc uses it too. */
    public static Vec3 launchVelocity(float yaw, double range) {
        double angle = Math.toRadians(30);
        double speed = Math.sqrt(range * 0.05 / Math.sin(2 * angle));
        double horizontal = speed * Math.cos(angle);
        float yawRad = yaw * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.sin(yawRad) * horizontal, speed * Math.sin(angle), Mth.cos(yawRad) * horizontal);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(STATE, FLYING);
        builder.define(SHOWN, new CompoundTag());
    }

    public int getState() {
        return entityData.get(STATE);
    }

    /** The catch to draw in the net (see {@link #SHOWN}). */
    public List<String> getShown() {
        net.minecraft.nbt.ListTag list = entityData.get(SHOWN).getList("Shown", net.minecraft.nbt.Tag.TAG_STRING);
        List<String> out = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) out.add(list.getString(i));
        return out;
    }

    private void setShown(List<String> shown) {
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        for (String e : shown) {
            if (list.size() >= MAX_SHOWN) break;
            list.add(net.minecraft.nbt.StringTag.valueOf(e));
        }
        CompoundTag tag = new CompoundTag();
        tag.put("Shown", list);
        entityData.set(SHOWN, tag);
    }

    private void setState(int state) {
        entityData.set(STATE, state);
        stateTicks = 0;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            int s = getState();
            if (s != lastClientState) {
                lastClientState = s;
                clientStateTicks = 0;
            } else {
                clientStateTicks++;
            }
            clientSpinO = clientSpin;
            clientSpin += spinRate(s, clientStateTicks);
        } else if (!checkOwner()) {
            return;
        }
        stateTicks++;
        switch (getState()) {
            case FLYING -> tickFlying();
            case SINKING -> tickSinking();
            case REELING -> tickReeling();
            default -> setDeltaMovement(Vec3.ZERO);
        }
    }

    /** Radians per tick the net turns: steady while it flies, slowing to a stop over the first ticks in the water. */
    public static float spinRate(int state, float ticksInState) {
        return switch (state) {
            case FLYING -> 0.11f;
            case SINKING -> 0.11f * Math.max(0, 1 - ticksInState / 14f);
            default -> 0;
        };
    }

    /** Server: hauls in or drops the net when its thrower is gone, far away or has left it too long. */
    private boolean checkOwner() {
        Entity owner = getOwner();
        if (!(owner instanceof Player player) || !player.isAlive() || player.isRemoved()) {
            dropCatch();
            discard();
            return false;
        }
        if (getState() != REELING && (distanceToSqr(player) > 48 * 48 || tickCount > FNConfig.CAST_AUTO_HAUL_TICKS.get())) {
            haul();
            return false;
        }
        return true;
    }

    private void tickFlying() {
        Vec3 from = position();
        Vec3 motion = getDeltaMovement();
        Vec3 to = from.add(motion);
        BlockHitResult hit = level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, this));
        if (hit.getType() == HitResult.Type.BLOCK) {
            Vec3 at = hit.getLocation();
            setPos(at.x, at.y, at.z);
            setDeltaMovement(Vec3.ZERO);
            if (FNTags.isNetWater(level().getFluidState(hit.getBlockPos()))) {
                setState(SINKING);
                level().playSound(null, getX(), getY(), getZ(), SoundEvents.PLAYER_SPLASH, SoundSource.PLAYERS, 0.5f, 1.2f);
            } else {
                setState(ON_LAND);
            }
            return;
        }
        setPos(to.x, to.y, to.z);
        setDeltaMovement(motion.scale(0.99).add(0, -0.05, 0));
    }

    private void tickSinking() {
        if (level().isClientSide) return;
        // Sink until the weighted rim, which hangs below the middle, would touch the bottom, or the net would leave the water
        Vec3 down = position().add(0, -0.06, 0);
        BlockPos below = BlockPos.containing(down);
        BlockPos rimBelow = BlockPos.containing(down.add(0, -RIM_DROP, 0));
        boolean solid = !level().getBlockState(below).getCollisionShape(level(), below).isEmpty()
            || !level().getBlockState(rimBelow).getCollisionShape(level(), rimBelow).isEmpty();
        if (!solid && FNTags.isNetWater(level().getFluidState(below))) {
            setPos(down.x, down.y, down.z);
        }
        if (stateTicks >= FNConfig.CAST_SINK_TICKS.get()) close();
    }

    /** Draws the net shut: takes the fish inside it and maybe one from the catch table. */
    private void close() {
        if (!(level() instanceof ServerLevel level) || !(getOwner() instanceof Player player)) return;
        setState(CLOSED);
        double r = FNConfig.CAST_RADIUS.get();
        AABB box = new AABB(position(), position()).inflate(r, Math.max(1.5, r), r);
        List<LivingEntity> fish = level.getEntitiesOfClass(LivingEntity.class, box,
            e -> e.isAlive() && e.getType().is(FNTags.CAST_NET_CATCHABLE) && inNetWater(level, e));
        fish.sort(Comparator.comparingDouble(this::distanceToSqr));
        int max = FNConfig.CAST_MAX_FISH.get();
        List<String> shown = new ArrayList<>();
        for (int i = 0; i < Math.min(max, fish.size()); i++) {
            LivingEntity f = fish.get(i);
            caught.addAll(CatchRoller.lootOf(level, f, player));
            shown.add("e:" + net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(f.getType()));
            f.discard();
        }
        BlockPos at = blockPosition();
        WaterType water = WaterType.at(level, at);
        if (water != null && random.nextDouble() < FNConfig.CAST_TABLE_CHANCE.get()) {
            List<ItemStack> extra = CatchRoller.roll(level, at, CatchRoller.CAST_NET, water, WaterType.depthAbove(level, at, 64), random, player);
            caught.addAll(extra);
            for (ItemStack stack : extra) shown.add(shownFor(stack));
        }
        setShown(shown);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.FISH_SWIM, SoundSource.PLAYERS, 0.6f, 1f);
    }

    /**
     * Whether a fish is in water a net works in (#firmanets:net_water: fresh, salt, river and spring water).
     * TFC's FluidHelpers.isInWaterLikeFluid only counts salt and spring water, so it misses lakes and rivers.
     */
    private static boolean inNetWater(ServerLevel level, LivingEntity e) {
        return FNTags.isNetWater(level.getFluidState(e.blockPosition()))
            || FNTags.isNetWater(level.getFluidState(BlockPos.containing(e.getBoundingBox().getCenter())));
    }

    /**
     * How a catch from the table is drawn: the creature it comes from when there is one (TFC's raw fish items
     * {@code tfc:food/<fish>} come from the {@code tfc:<fish>} creature), otherwise the item itself.
     */
    private static String shownFor(ItemStack stack) {
        var key = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
        String path = key.getPath().startsWith("food/") ? key.getPath().substring(5) : key.getPath();
        var creature = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(key.getNamespace(), path);
        if (net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.containsKey(creature)) return "e:" + creature;
        if (key.getNamespace().equals("minecraft") && path.equals("pufferfish")) return "e:minecraft:pufferfish";
        return "i:" + key;
    }

    /** Server: starts pulling the net back to its thrower; the catch is handed over when it arrives. */
    public void haul() {
        if (level().isClientSide || isRemoved() || getState() == REELING) return;
        if (getState() == SINKING) close();
        if (getOwner() instanceof Player) {
            setState(REELING);
            setNoGravity(true);
            level().playSound(null, getX(), getY(), getZ(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.PLAYERS, 1f, 0.8f);
        } else {
            dropCatch();
            discard();
        }
    }

    /** Where a reeled-in net is pulled to: just in front of the thrower, at chest height. */
    private static Vec3 reelTarget(Player player) {
        return player.getEyePosition().add(player.getLookAngle().multiply(1, 0, 1).normalize().scale(0.6)).add(0, -0.6, 0);
    }

    /**
     * Server: the net comes up out of the water and along the line to the thrower, faster as it comes, and hands
     * over its catch when it reaches them (or after a few seconds, whatever is in the way).
     */
    private void tickReeling() {
        if (level().isClientSide || !(getOwner() instanceof Player player)) return;
        Vec3 target = reelTarget(player);
        Vec3 to = target.subtract(position());
        double dist = to.length();
        if (dist < 0.9 || stateTicks > 100) {
            deliver(player);
            return;
        }
        double speed = Math.min(0.9, 0.18 + 0.03 * stateTicks);
        Vec3 step = to.scale(Math.min(1, speed / dist));
        // still under water: come up before coming in, as a hauled net does
        if (FNTags.isNetWater(level().getFluidState(blockPosition())) || FNTags.isNetWater(level().getFluidState(blockPosition().above()))) {
            step = new Vec3(step.x * 0.35, Math.max(step.y, 0.22), step.z * 0.35);
        }
        setDeltaMovement(step);
        setPos(getX() + step.x, getY() + step.y, getZ() + step.z);
    }

    /** Server: the net has reached its thrower: hands over the catch. */
    private void deliver(Player player) {
        if (level() instanceof ServerLevel level) {
            if (!caught.isEmpty()) {
                NetCatchEvent event = NeoForge.EVENT_BUS.post(new NetCatchEvent(level, blockPosition(), CatchRoller.CAST_NET, player, caught));
                if (event.isCanceled()) caught.clear();
            }
            int count = 0;
            for (ItemStack s : caught) {
                if (s.isEmpty()) continue;
                count += s.getCount();
                if (!player.getInventory().add(s)) player.drop(s, false);
            }
            caught.clear();
            if (count > 0) wear(player);
            player.displayClientMessage(count > 0
                ? Component.translatable("firmanets.message.cast_caught", count)
                : Component.translatable("firmanets.message.cast_empty"), true);
            player.getCooldowns().addCooldown(FNItems.CAST_NET.get(), FNConfig.CAST_COOLDOWN.get());
            if (count > 0) level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FISH_SWIM, SoundSource.PLAYERS, 0.7f, 1.2f);
        }
        discard();
    }

    /** One durability off the cast net in the thrower's hand; it stops one short of breaking (torn). */
    private static void wear(Player player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.is(FNItems.CAST_NET.get())) {
                if (!player.getAbilities().instabuild) stack.setDamageValue(Math.min(stack.getDamageValue() + 1, stack.getMaxDamage() - 1));
                if (CastNetItem.isTorn(stack)) player.displayClientMessage(Component.translatable("firmanets.message.cast_torn"), true);
                return;
            }
        }
    }

    private void dropCatch() {
        for (ItemStack s : caught) spawnAtLocation(s);
        caught.clear();
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {}
}

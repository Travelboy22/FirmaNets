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
 * hauls it in (use the Cast Net again), which hands over the catch and costs one durability if anything was caught.
 *
 * <p>Not saved with the world: a net left out when its thrower logs off, dies, goes 48 blocks away or waits
 * {@code autoHaulTicks} is hauled in (or dropped) at once.
 */
public class CastNetEntity extends Projectile {
    public static final int FLYING = 0, SINKING = 1, CLOSED = 2, ON_LAND = 3;
    /** How far the weighted rim of a spread net hangs below its middle (the renderer draws it so). */
    public static final double RIM_DROP = 0.6;
    private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(CastNetEntity.class, EntityDataSerializers.INT);

    private final List<ItemStack> caught = new ArrayList<>();
    private int stateTicks;
    /** Client only: ticks since the synced state last changed, for the opening animation. */
    public int clientStateTicks;
    private int lastClientState = -1;
    /** Client only: how far the net has turned. A thrown net spins open in flight and the spin dies away as it sinks. */
    public float clientSpin, clientSpinO;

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
    }

    public int getState() {
        return entityData.get(STATE);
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
        if (distanceToSqr(player) > 48 * 48 || tickCount > FNConfig.CAST_AUTO_HAUL_TICKS.get()) {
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
        for (int i = 0; i < Math.min(max, fish.size()); i++) {
            LivingEntity f = fish.get(i);
            caught.addAll(CatchRoller.lootOf(level, f, player));
            f.discard();
        }
        BlockPos at = blockPosition();
        WaterType water = WaterType.at(level, at);
        if (water != null && random.nextDouble() < FNConfig.CAST_TABLE_CHANCE.get()) {
            caught.addAll(CatchRoller.roll(level, at, CatchRoller.CAST_NET, water, WaterType.depthAbove(level, at, 64), random, player));
        }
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

    /** Server: pulls the net back to its thrower with whatever it holds. */
    public void haul() {
        if (level().isClientSide || isRemoved()) return;
        if (getState() == SINKING) close();
        if (getOwner() instanceof Player player && level() instanceof ServerLevel level) {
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
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.PLAYERS, 1f, 0.8f);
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

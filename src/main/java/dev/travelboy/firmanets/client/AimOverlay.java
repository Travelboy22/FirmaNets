package dev.travelboy.firmanets.client;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import dev.travelboy.firmanets.FNConfig;
import dev.travelboy.firmanets.FirmaNets;
import dev.travelboy.firmanets.entity.CastNetEntity;
import dev.travelboy.firmanets.item.CastNetItem;
import dev.travelboy.firmanets.item.SetNetItem;

/**
 * Aiming aids, seen only by the player using the net:
 * <ul>
 * <li>While winding up a Cast Net, a faint dashed white arc runs from the hand along the path the net would fly if
 * let go now, its dashes flowing toward the landing spot. A ring shows where it opens on the water, and a dashed line
 * runs down through the water to where it will settle, with a fainter ring on the bed. It grows with the wind-up.</li>
 * <li>While holding a Set Net with its first end picked, that end is marked, and the blocks the net would fill up to
 * the spot under the crosshair are shown as thin panels of net, facing the way the net will hang: white where it
 * can go, red where it can't.</li>
 * </ul>
 */
@EventBusSubscriber(modid = FirmaNets.MOD_ID, value = Dist.CLIENT)
public final class AimOverlay {
    private static final int ARC_ALPHA = 120;

    private AimOverlay() {}

    @SubscribeEvent
    static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Camera camera = event.getCamera();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

        pose.pushPose();
        Vec3 cam = camera.getPosition();
        pose.translate(-cam.x, -cam.y, -cam.z);
        boolean drew = false;
        if (player.isUsingItem() && player.getUseItem().getItem() instanceof CastNetItem && CastNetItem.netOf(player) == null) {
            // under the water on its own, with no depth test: the water surface writes depth and would hide it
            com.mojang.blaze3d.vertex.BufferBuilder under = com.mojang.blaze3d.vertex.Tesselator.getInstance()
                .begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR);
            drawThrowArc(pose, under, mc, player, partial, cam, true);
            com.mojang.blaze3d.vertex.MeshData mesh = under.build();
            if (mesh != null) {
                com.mojang.blaze3d.systems.RenderSystem.enableBlend();
                com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
                com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
                com.mojang.blaze3d.systems.RenderSystem.disableCull();
                com.mojang.blaze3d.systems.RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);
                com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(mesh);
                com.mojang.blaze3d.systems.RenderSystem.enableCull();
                com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
                com.mojang.blaze3d.systems.RenderSystem.disableBlend();
            }
            drawThrowArc(pose, buffers.getBuffer(RenderType.debugQuads()), mc, player, partial, cam, false);
            drew = true;
        } else {
            ItemStack held = player.getMainHandItem().getItem() instanceof SetNetItem ? player.getMainHandItem()
                : player.getOffhandItem().getItem() instanceof SetNetItem ? player.getOffhandItem() : ItemStack.EMPTY;
            BlockPos start = held.isEmpty() ? null : SetNetItem.startOf(held, mc.level);
            if (start != null) {
                drawNetPreview(pose, buffers.getBuffer(RenderType.debugQuads()), mc, start);
                drew = true;
            }
        }
        pose.popPose();
        if (drew) buffers.endBatch(RenderType.debugQuads());
    }

    // ---- Cast net ----

    /** The path the net would fly if thrown now: the same launch and steps as {@link CastNetEntity}. */
    static List<Vec3> throwPath(Level level, LocalPlayer player, float partial) {
        int held = player.getTicksUsingItem();
        float power = Math.min(1f, held / (float) FNConfig.FULL_WIND_UP_TICKS.get());
        double min = FNConfig.THROW_MIN_RANGE.get();
        double max = Math.max(min, FNConfig.THROW_MAX_RANGE.get());
        Vec3 motion = CastNetEntity.launchVelocity(player.getViewYRot(partial), min + (max - min) * power);
        Vec3 pos = player.getEyePosition(partial).add(0, -0.2, 0);
        List<Vec3> path = new ArrayList<>();
        path.add(pos);
        for (int step = 0; step < 200; step++) {
            Vec3 to = pos.add(motion);
            BlockHitResult hit = level.clip(new ClipContext(pos, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, player));
            if (hit.getType() == HitResult.Type.BLOCK) {
                path.add(hit.getLocation());
                break;
            }
            path.add(to);
            pos = to;
            motion = motion.scale(0.99).add(0, -0.05, 0);
        }
        return path;
    }

    /** Dashes: one every DASH blocks, DASH_ON of it drawn, flowing along at DASH_SPEED blocks a tick. */
    private static final float DASH = 0.55f, DASH_ON = 0.3f, DASH_SPEED = 0.06f;

    private static void drawThrowArc(PoseStack pose, VertexConsumer vc, Minecraft mc, LocalPlayer player, float partial, Vec3 cam, boolean underWater) {
        List<Vec3> path = throwPath(mc.level, player, partial);
        if (path.size() < 2) return;
        // start at the hand rather than the eye, easing into the true path over the first blocks
        Vec3 look = player.getViewVector(partial);
        Vec3 up = new Vec3(0, 1, 0);
        Vec3 right = look.cross(up);
        right = right.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : right.normalize();
        boolean rightHand = (player.getUsedItemHand() == InteractionHand.MAIN_HAND) == (player.getMainArm() == HumanoidArm.RIGHT);
        Vec3 hand = player.getEyePosition(partial).add(look.scale(0.5)).add(right.scale(rightHand ? 0.32 : -0.32)).add(0, -0.32, 0);
        Vec3 offset = hand.subtract(path.getFirst());
        List<Vec3> pts = new ArrayList<>(path.size());
        double run = 0;
        for (int i = 0; i < path.size(); i++) {
            if (i > 0) run += path.get(i).distanceTo(path.get(i - 1));
            float w = NetDraw.smooth(0, 2.0f, (float) run);
            pts.add(path.get(i).add(offset.scale(1 - w)));
        }
        float time = mc.level.getGameTime() + partial;
        PoseStack.Pose p = pose.last();
        Vec3 land = path.getLast();
        BlockPos landPos = BlockPos.containing(land.add(0, -0.01, 0));
        boolean water = dev.travelboy.firmanets.FNTags.isNetWater(mc.level.getFluidState(landPos));
        float radius = FNConfig.CAST_RADIUS.get().floatValue();
        if (underWater) {
            // a line down through the water to where it will settle, and the weighted rim on the bed
            if (water) {
                Vec3 bed = sinkPoint(mc.level, land).add(0, -CastNetEntity.RIM_DROP, 0);
                dashedLine(vc, p, List.of(land.add(0, -0.05, 0), bed), cam, time, 0.03f, 0);
                ring(vc, p, bed.add(0, 0.03, 0), radius * 0.87f, 255, 255, 255, 60);
            }
            return;
        }
        // the flight, dashes running from the hand to where it lands
        dashedLine(vc, p, pts, cam, time, 0.035f, 2.0f);

        // where it lands: a ring the size of the opened net, reddish on land
        ring(vc, p, land.add(0, 0.02, 0), radius, 255, water ? 255 : 170, water ? 255 : 170, 90);
    }

    /** Where a net that lands at {@code land} stops sinking: the same steps as {@link CastNetEntity}. */
    static Vec3 sinkPoint(Level level, Vec3 land) {
        Vec3 pos = land;
        for (int i = 0; i < FNConfig.CAST_SINK_TICKS.get(); i++) {
            Vec3 down = pos.add(0, -0.06, 0);
            BlockPos below = BlockPos.containing(down);
            BlockPos rimBelow = BlockPos.containing(down.add(0, -CastNetEntity.RIM_DROP, 0));
            boolean solid = !level.getBlockState(below).getCollisionShape(level, below).isEmpty()
                || !level.getBlockState(rimBelow).getCollisionShape(level, rimBelow).isEmpty();
            if (solid || !dev.travelboy.firmanets.FNTags.isNetWater(level.getFluidState(below))) break;
            pos = down;
        }
        return pos;
    }

    /**
     * A dashed ribbon through the points, facing the camera, its dashes moving from the first point to the last.
     * The first fadeIn blocks fade in from nothing.
     */
    private static void dashedLine(VertexConsumer vc, PoseStack.Pose p, List<Vec3> pts, Vec3 cam, float time, float half, float fadeIn) {
        float along = 0;
        float shift = time * DASH_SPEED;
        for (int i = 0; i < pts.size() - 1; i++) {
            Vec3 a = pts.get(i), b = pts.get(i + 1);
            float len = (float) a.distanceTo(b);
            if (len < 1e-4f) continue;
            // walk the segment dash by dash
            float s = 0;
            while (s < len) {
                float pos = along + s;
                float phase = Mth.positiveModulo(pos - shift, DASH);
                float end;
                boolean on = phase < DASH_ON;
                end = Math.min(len, s + (on ? DASH_ON - phase : DASH - phase));
                if (end - s < 1e-4f) end = Math.min(len, s + 0.01f);
                if (on) {
                    Vec3 from = a.lerp(b, s / len), to = a.lerp(b, end / len);
                    Vec3 side = to.subtract(from).cross(cam.subtract(from));
                    if (side.lengthSqr() > 1e-9) {
                        side = side.normalize().scale(half);
                        int alphaA = fadeIn <= 0 ? ARC_ALPHA : (int) (ARC_ALPHA * NetDraw.smooth(0, fadeIn, pos));
                        int alphaB = fadeIn <= 0 ? ARC_ALPHA : (int) (ARC_ALPHA * NetDraw.smooth(0, fadeIn, along + end));
                        quad(vc, p, from.subtract(side), from.add(side), to.add(side), to.subtract(side), 255, 255, 255, alphaA, alphaB);
                    }
                }
                s = end;
            }
            along += len;
        }
    }

    private static void ring(VertexConsumer vc, PoseStack.Pose p, Vec3 c, float r, int red, int green, int blue, int alpha) {
        int n = 40;
        float w = 0.07f;
        for (int i = 0; i < n; i++) {
            float a0 = i / (float) n * Mth.TWO_PI, a1 = (i + 1) / (float) n * Mth.TWO_PI;
            Vec3 o0 = c.add(Mth.cos(a0) * r, 0, Mth.sin(a0) * r), o1 = c.add(Mth.cos(a1) * r, 0, Mth.sin(a1) * r);
            Vec3 i0 = c.add(Mth.cos(a0) * (r - w), 0, Mth.sin(a0) * (r - w)), i1 = c.add(Mth.cos(a1) * (r - w), 0, Mth.sin(a1) * (r - w));
            quad(vc, p, i0, o0, o1, i1, red, green, blue, alpha, alpha);
        }
    }

    // ---- Set net ----

    private static void drawNetPreview(PoseStack pose, VertexConsumer vc, Minecraft mc, BlockPos start) {
        PoseStack.Pose p = pose.last();
        BlockPos target = null;
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos at = hit.getBlockPos();
            target = mc.level.getBlockState(at).canBeReplaced() ? at : at.relative(hit.getDirection());
        }
        net.minecraft.core.Direction facing = SetNetItem.acrossView(mc.player);
        if (target != null) {
            SetNetItem.Span span = SetNetItem.spanFor(mc.level, start, target, SetNetItem.netsAvailable(mc.player));
            boolean ok = span.problem() == null;
            net.minecraft.core.Direction along = span.along() == null ? facing : span.along();
            for (BlockPos b : span.blocks()) slice(vc, p, b, along, 255, ok ? 255 : 110, ok ? 255 : 110, ok ? 80 : 90);
            if (span.blocks().isEmpty()) slice(vc, p, target, facing, 255, 110, 110, 90);
            if (!span.blocks().isEmpty()) return;
        }
        // just the first end: the way a net from here would face you
        slice(vc, p, start, facing, 255, 255, 255, 110);
    }

    /**
     * A thin upright panel through the middle of block b, running along {@code along}: the shape a block of set net
     * takes, with a brighter rim so the edges of the net read.
     */
    private static void slice(VertexConsumer vc, PoseStack.Pose p, BlockPos b, net.minecraft.core.Direction along, int r, int g, int bl, int a) {
        boolean x = along.getAxis() == net.minecraft.core.Direction.Axis.X;
        float half = 0.03f;
        float x0 = b.getX() + (x ? 0.01f : 0.5f - half), x1 = b.getX() + (x ? 0.99f : 0.5f + half);
        float z0 = b.getZ() + (x ? 0.5f - half : 0.01f), z1 = b.getZ() + (x ? 0.5f + half : 0.99f);
        float y0 = b.getY() + 0.04f, y1 = b.getY() + 0.92f;
        Vec3[] c = {
            new Vec3(x0, y0, z0), new Vec3(x1, y0, z0), new Vec3(x1, y0, z1), new Vec3(x0, y0, z1),
            new Vec3(x0, y1, z0), new Vec3(x1, y1, z0), new Vec3(x1, y1, z1), new Vec3(x0, y1, z1)};
        quad(vc, p, c[0], c[1], c[2], c[3], r, g, bl, a, a);
        quad(vc, p, c[4], c[7], c[6], c[5], r, g, bl, a, a);
        quad(vc, p, c[0], c[4], c[5], c[1], r, g, bl, a, a);
        quad(vc, p, c[3], c[2], c[6], c[7], r, g, bl, a, a);
        quad(vc, p, c[0], c[3], c[7], c[4], r, g, bl, a, a);
        quad(vc, p, c[1], c[5], c[6], c[2], r, g, bl, a, a);
        // the head rope along the top, a little stronger
        float t = 0.025f;
        Vec3 h0 = new Vec3(x0, y1 - t, z0), h1 = new Vec3(x1, y1 - t, z0), h2 = new Vec3(x1, y1 + t, z1), h3 = new Vec3(x0, y1 + t, z1);
        quad(vc, p, h0, h1, h2, h3, r, g, bl, Math.min(255, a + 70), Math.min(255, a + 70));
    }

    /** A quad a-b-c-d; a and b take alphaA, c and d alphaB. */
    private static void quad(VertexConsumer vc, PoseStack.Pose p, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int r, int g, int bl, int alphaA, int alphaB) {
        vc.addVertex(p, (float) a.x, (float) a.y, (float) a.z).setColor(r, g, bl, alphaA);
        vc.addVertex(p, (float) b.x, (float) b.y, (float) b.z).setColor(r, g, bl, alphaA);
        vc.addVertex(p, (float) c.x, (float) c.y, (float) c.z).setColor(r, g, bl, alphaB);
        vc.addVertex(p, (float) d.x, (float) d.y, (float) d.z).setColor(r, g, bl, alphaB);
    }
}

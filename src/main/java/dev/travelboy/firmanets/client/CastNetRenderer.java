package dev.travelboy.firmanets.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import dev.travelboy.firmanets.FNConfig;
import dev.travelboy.firmanets.FirmaNets;
import dev.travelboy.firmanets.entity.CastNetEntity;

/**
 * Draws a cast net as a round sheet of netting (rings by spokes of small quads) with stone weights on the rim, a
 * wooden horn ring in the middle and a rope back to the thrower's hand. The sheet's shape follows the net's state:
 * <ul>
 * <li>flying: it leaves the hand bunched like a sack and spins open, the weighted rim fluttering and trailing;</li>
 * <li>sinking: the spin dies away and the heavier rim sinks ahead of the middle, so the net settles like an umbrella,
 * slowly breathing in the water;</li>
 * <li>closed: the rim is drawn together under the horn ring into a hanging pouch that sways;</li>
 * <li>on land: a crumpled heap with loose folds.</li>
 * </ul>
 */
public class CastNetRenderer extends EntityRenderer<CastNetEntity> {
    private static final ResourceLocation TEXTURE = FirmaNets.id("textures/entity/cast_net.png");
    private static final ResourceLocation ROPE = FirmaNets.id("textures/block/set_net_rope.png");
    private static final ResourceLocation WEIGHT = FirmaNets.id("textures/block/set_net_sinker.png");
    private static final ResourceLocation RING = FirmaNets.id("textures/block/set_net_float.png");
    private static final int RINGS = 9, SPOKES = 32, WEIGHT_EVERY = 2;
    /** The disc fills 124 of the texture's 128 pixel radius. */
    private static final float UV_R = 124f / 128f * 0.5f;

    public CastNetRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(CastNetEntity net, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        float radius = (float) radiusConfig();
        int realState = net.getState();
        boolean reeling = realState == CastNetEntity.REELING;
        // a net being reeled in keeps its drawn-up pouch
        int state = reeling ? CastNetEntity.CLOSED : realState;
        float t = reeling ? 100 : net.clientStateTicks + partialTick;
        float spin = Mth.lerp(partialTick, net.clientSpinO, net.clientSpin);
        float age = net.tickCount + partialTick;

        Vec3 at = net.getPosition(partialTick);
        net.minecraft.world.level.Level level = net.level();
        net.minecraft.core.BlockPos.MutableBlockPos cursor = new net.minecraft.core.BlockPos.MutableBlockPos();
        int stride = RINGS + 1;
        float[][][] p = new float[SPOKES + 1][RINGS + 1][];
        float[] xyz = new float[(SPOKES + 1) * stride * 3], uv = new float[(SPOKES + 1) * stride * 2];
        int[] shade = new int[(SPOKES + 1) * stride];
        for (int i = 0; i <= SPOKES; i++) {
            float a0 = i / (float) SPOKES * Mth.TWO_PI;
            float a = a0 + spin;
            for (int j = 0; j <= RINGS; j++) {
                float s = j / (float) RINGS;
                float[] rp = shape(state, t, age, s, a0, radius);
                float x = Mth.cos(a) * rp[0], z = Mth.sin(a) * rp[0];
                float y = drape(level, cursor, at, x, rp[1], z);
                p[i][j] = new float[] {x, y, z};
                int k = i * stride + j;
                xyz[3 * k] = x;
                xyz[3 * k + 1] = y;
                xyz[3 * k + 2] = z;
                uv[2 * k] = 0.5f + Mth.cos(a0) * s * UV_R;
                uv[2 * k + 1] = 0.5f + Mth.sin(a0) * s * UV_R;
                // the folds of a gathered net and the far side of a bulge read darker
                shade[k] = (int) Mth.clamp(255 - rp[2] * 90, 150, 255);
            }
        }

        pose.pushPose();
        if (state == CastNetEntity.CLOSED) {
            // a drawn-up net hangs from its line and sways
            pose.mulPose(com.mojang.math.Axis.XP.rotation(0.12f * Mth.sin(age * 0.07f)));
            pose.mulPose(com.mojang.math.Axis.ZP.rotation(0.09f * Mth.sin(age * 0.053f + 1)));
        }
        PoseStack.Pose last = pose.last();
        NetDraw.grid(buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), last, SPOKES, RINGS, xyz, uv, shade, light);

        // rim lead line, weights and the horn ring
        float[][] rim = new float[SPOKES + 1][];
        for (int i = 0; i <= SPOKES; i++) rim[i] = p[i][RINGS];
        NetDraw.rope(buffers.getBuffer(RenderType.entityCutoutNoCull(ROPE)), last, rim, 0.05f, 1, light);
        VertexConsumer stone = buffers.getBuffer(RenderType.entityCutoutNoCull(WEIGHT));
        for (int i = 0; i < SPOKES; i += WEIGHT_EVERY) {
            float[] w = p[i][RINGS];
            pose.pushPose();
            pose.translate(w[0], w[1] - 0.02f, w[2]);
            pose.mulPose(com.mojang.math.Axis.YP.rotation(-(i / (float) SPOKES * Mth.TWO_PI + spin)));
            NetDraw.box(stone, pose.last(), 0.05f, 0.04f, 0.035f, 0.2f, 0.2f, 0.5f, 0.45f, light);
            pose.popPose();
        }
        pose.pushPose();
        float[] c = p[0][0];
        pose.translate(c[0], c[1] + 0.02f, c[2]);
        NetDraw.box(buffers.getBuffer(RenderType.entityCutoutNoCull(RING)), pose.last(), 0.04f, 0.02f, 0.04f, 1 / 16f, 2 / 16f, 4 / 16f, 4 / 16f, light);
        pose.popPose();
        if (state == CastNetEntity.CLOSED) renderCatch(net, t, age, partialTick, pose, buffers, light);
        pose.popPose();

        if (net.getOwner() instanceof Player player) renderRope(net, player, partialTick, pose, buffers, light);
        super.render(net, yaw, partialTick, pose, buffers, light);
    }

    /**
     * The caught fish inside the drawn-up pouch: each one's own model (or, for a catch with no creature, its item),
     * packed together low in the pouch and twitching against the mesh. They show once the rim has drawn in.
     */
    private void renderCatch(CastNetEntity castNet, float t, float age, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        java.util.List<String> shown = castNet.getShown();
        if (shown.isEmpty() || NetDraw.smooth(0, 14, t) < 0.45f) return;
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        int n = shown.size();
        for (int k = 0; k < n; k++) {
            String id = shown.get(k);
            // up to four to a layer, evenly round the pouch and lying along it, the next layer a little higher
            int layer = k / 4, inLayer = Math.min(4, n - layer * 4);
            float a = (k % 4) * Mth.TWO_PI / inLayer + layer * 0.8f;
            float rr = inLayer == 1 ? 0 : 0.22f;
            float y = -1.0f + 0.22f * layer + 0.03f * Mth.sin(age * 0.5f + k * 1.7f);
            pose.pushPose();
            pose.translate(Mth.cos(a) * rr, y, Mth.sin(a) * rr);
            // they thrash a little in the mesh
            pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-a * 57.3f + 20 * Mth.sin(age * 0.35f + k)));
            pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(12 * Mth.sin(age * 0.55f + k * 1.3f)));
            pose.scale(0.7f, 0.7f, 0.7f);
            if (id.startsWith("e:")) {
                net.minecraft.world.entity.Entity model = castNet.clientModels.computeIfAbsent(id, key ->
                    net.minecraft.world.entity.EntityType.byString(key.substring(2)).map(type -> type.create(castNet.level())).orElse(null));
                if (model != null) {
                    model.tickCount = castNet.tickCount + k * 7;
                    if (model instanceof net.minecraft.world.entity.LivingEntity living) {
                        living.yBodyRot = living.yBodyRotO = 0;
                        living.yHeadRot = living.yHeadRotO = 0;
                    }
                    @SuppressWarnings("unchecked")
                    var renderer = (net.minecraft.client.renderer.entity.EntityRenderer<net.minecraft.world.entity.Entity>) entityRenderDispatcher.getRenderer(model);
                    renderer.render(model, 0, partialTick, pose, buffers, light);
                }
            } else if (id.startsWith("i:")) {
                var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(id.substring(2)));
                mc.getItemRenderer().renderStatic(new net.minecraft.world.item.ItemStack(item), net.minecraft.world.item.ItemDisplayContext.GROUND,
                    light, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, pose, buffers, castNet.level(), k);
            }
            pose.popPose();
        }
    }

    /**
     * Keeps a point of the sheet out of solid blocks: where it would sink into the bed, a ledge or the ground, it
     * lies on top instead, so the net drapes over whatever is under it.
     */
    private static float drape(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos.MutableBlockPos cursor,
                               Vec3 at, float x, float y, float z) {
        double wy = at.y + y;
        cursor.set(at.x + x, wy, at.z + z);
        net.minecraft.world.phys.shapes.VoxelShape shape = level.getBlockState(cursor).getCollisionShape(level, cursor);
        if (shape.isEmpty()) return y;
        double top = cursor.getY() + shape.max(net.minecraft.core.Direction.Axis.Y) + 0.02;
        return wy < top ? (float) (top - at.y) : y;
    }

    /**
     * The shape of the net at ring fraction s (0 middle, 1 rim) and spoke angle a: {distance out from the middle,
     * height relative to the horn ring, fold depth for shading}.
     */
    private static float[] shape(int state, float t, float age, float s, float a, float radius) {
        float r, y, fold;
        switch (state) {
            case CastNetEntity.FLYING -> {
                float open = NetDraw.smooth(0, 13, t);
                r = radius * s * (0.16f + 0.84f * open);
                float droop = 0.75f * (1 - open) + 0.2f;
                float flutter = 0.13f * open * Mth.sin(6 * a + age * 0.75f) + 0.05f * Mth.sin(11 * a - age * 1.1f);
                y = -droop * s * s + flutter * s * s;
                // a rim that trails a little: it tilts the sheet as it spins
                y -= 0.08f * open * s * Mth.sin(a + age * 0.2f);
                fold = (1 - open) * s;
            }
            case CastNetEntity.SINKING -> {
                float settle = NetDraw.smooth(0, 30, t);
                r = radius * s * (1 - 0.13f * settle * s);
                y = -(0.2f + 0.4f * settle) * s * s;
                y += (0.07f * Mth.sin(5 * a - age * 0.12f) + 0.04f * Mth.sin(3 * a + age * 0.07f)) * s;
                r += 0.05f * s * Mth.sin(age * 0.09f + s * 4);
                fold = 0.3f * settle * s;
            }
            case CastNetEntity.CLOSED -> {
                float shut = NetDraw.smooth(0, 14, t);
                float pull = shut * (float) Math.pow(s, 1.4);
                r = radius * s * Mth.lerp(pull, 0.87f, 0.16f);
                y = -(0.75f + 0.55f * shut) * s * s;
                r += 0.035f * s * Mth.sin(4 * a + age * 0.21f);
                y += 0.03f * s * Mth.sin(3 * a - age * 0.17f);
                fold = 0.4f + 0.6f * shut * s;
            }
            default -> {
                r = radius * 0.55f * s;
                y = 0.02f + 0.07f * s * Math.max(0, Mth.sin(3 * a + 1.7f)) + 0.035f * s * Mth.sin(7 * a + s * 9);
                y = Math.max(0.01f, y);
                fold = 0.5f * s * Math.max(0, Mth.sin(3 * a + 1.7f));
            }
        }
        return new float[] {r, y, fold};
    }

    /** A rope from the thrower's hand to the horn ring, sagging between them once the net is down. */
    private void renderRope(CastNetEntity net, Player player, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        Vec3 hand = handPos(player, partialTick);
        Vec3 netPos = net.getPosition(partialTick);
        float dx = (float) (hand.x - netPos.x), dy = (float) (hand.y - netPos.y), dz = (float) (hand.z - netPos.z);
        float length = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        float age = net.tickCount + partialTick;
        float slack = net.getState() == CastNetEntity.FLYING || net.getState() == CastNetEntity.REELING ? 0.08f : Math.min(1.2f, 0.06f * length + 0.15f);

        int segments = 24;
        float[][] pts = new float[segments + 1][];
        for (int i = 0; i <= segments; i++) {
            float f = i / (float) segments;
            float hang = 4 * f * (1 - f);
            float wave = 0.05f * hang * Mth.sin(age * 0.15f + f * 9);
            pts[i] = new float[] {dx * f + wave, 0.03f + dy * f - slack * hang, dz * f - wave};
        }
        NetDraw.rope(buffers.getBuffer(RenderType.entityCutoutNoCull(ROPE)), pose.last(), pts, 0.035f, 0.5f, light);
    }

    /**
     * Where the rope leaves the thrower: in first person, the lower corner of the screen on the main hand's side (as
     * vanilla's fishing line does); otherwise beside the body at hand height.
     */
    private Vec3 handPos(Player player, float partialTick) {
        int side = player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.options.getCameraType().isFirstPerson() && player == mc.player) {
            double fovScale = 960.0 / mc.options.fov().get();
            Vec3 offset = entityRenderDispatcher.camera.getNearPlane().getPointOnPlane(side * 0.525f, -0.1f).scale(fovScale);
            return player.getEyePosition(partialTick).add(offset);
        }
        float bodyYaw = Mth.lerp(partialTick, player.yBodyRotO, player.yBodyRot) * Mth.DEG_TO_RAD;
        double sin = Mth.sin(bodyYaw), cos = Mth.cos(bodyYaw);
        double out = side * 0.35 * player.getScale(), forward = 0.8 * player.getScale();
        float crouch = player.isCrouching() ? -0.1875f : 0;
        return player.getEyePosition(partialTick).add(-cos * out - sin * forward, crouch - 0.45 * player.getScale(), -sin * out + cos * forward);
    }

    private static double radiusConfig() {
        try {
            return FNConfig.CAST_RADIUS.get();
        } catch (IllegalStateException notLoaded) {
            return 2.5;
        }
    }

    @Override
    public boolean shouldRender(CastNetEntity net, net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z) {
        // the sheet is far wider than the entity's hitbox
        return frustum.isVisible(net.getBoundingBox().inflate(radiusConfig() + 0.5, 1.5, radiusConfig() + 0.5)) || super.shouldRender(net, frustum, x, y, z);
    }

    @Override
    public ResourceLocation getTextureLocation(CastNetEntity net) {
        return TEXTURE;
    }
}

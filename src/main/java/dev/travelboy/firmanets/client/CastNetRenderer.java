package dev.travelboy.firmanets.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import dev.travelboy.firmanets.FNConfig;
import dev.travelboy.firmanets.FirmaNets;
import dev.travelboy.firmanets.entity.CastNetEntity;

/**
 * Draws a cast net as a flat round net (one textured square, both faces) that is a small bundle in flight, spreads
 * to its full radius as it sinks, and draws together again when it closes; plus a sagging rope back to the
 * thrower's hand.
 */
public class CastNetRenderer extends EntityRenderer<CastNetEntity> {
    private static final ResourceLocation TEXTURE = FirmaNets.id("textures/entity/cast_net.png");

    public CastNetRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(CastNetEntity net, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        float radius = (float) radiusConfig();
        float t = net.clientStateTicks + partialTick;
        float half = switch (net.getState()) {
            case CastNetEntity.FLYING -> 0.3f;
            case CastNetEntity.SINKING -> Mth.lerp(Math.min(1f, t / 8f), 0.3f, radius);
            case CastNetEntity.CLOSED -> Mth.lerp(Math.min(1f, t / 6f), radius, 0.6f);
            default -> 0.7f;
        };

        pose.pushPose();
        pose.translate(0, 0.05, 0);
        Matrix4f m = pose.last().pose();
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        quad(vc, pose, m, half, light);
        pose.popPose();

        if (net.getOwner() instanceof Player player) renderRope(net, player, partialTick, pose, buffers);
        super.render(net, yaw, partialTick, pose, buffers, light);
    }

    private static void quad(VertexConsumer vc, PoseStack pose, Matrix4f m, float h, int light) {
        PoseStack.Pose p = pose.last();
        vc.addVertex(m, -h, 0, -h).setColor(255, 255, 255, 255).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, 0, 1, 0);
        vc.addVertex(m, -h, 0, h).setColor(255, 255, 255, 255).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, 0, 1, 0);
        vc.addVertex(m, h, 0, h).setColor(255, 255, 255, 255).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, 0, 1, 0);
        vc.addVertex(m, h, 0, -h).setColor(255, 255, 255, 255).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, 0, 1, 0);
    }

    /** A rope from the thrower's hand to the net, sagging a little, drawn as a line strip. */
    private void renderRope(CastNetEntity net, Player player, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        float bodyYaw = Mth.lerp(partialTick, player.yBodyRotO, player.yBodyRot) * Mth.DEG_TO_RAD;
        int side = player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        Vec3 shoulder = player.getPosition(partialTick).add(0, player.getBbHeight() * 0.72, 0);
        Vec3 hand = shoulder.add(-Mth.cos(bodyYaw) * 0.35 * side - Mth.sin(bodyYaw) * 0.45, -0.2, -Mth.sin(bodyYaw) * 0.35 * side + Mth.cos(bodyYaw) * 0.45);
        Vec3 netPos = net.getPosition(partialTick);
        float dx = (float) (hand.x - netPos.x), dy = (float) (hand.y - netPos.y), dz = (float) (hand.z - netPos.z);

        VertexConsumer vc = buffers.getBuffer(RenderType.lineStrip());
        PoseStack.Pose p = pose.last();
        int segments = 16;
        for (int i = 0; i <= segments; i++) {
            float f = i / (float) segments;
            float sag = net.getState() == CastNetEntity.FLYING ? 0 : -0.4f * (4 * f * (1 - f));
            float x = dx * f, y = dy * f + sag, z = dz * f;
            float f2 = (i + 1) / (float) segments;
            float nx = dx * f2 - x, ny = dy * f2 - y, nz = dz * f2 - z;
            float len = Mth.sqrt(nx * nx + ny * ny + nz * nz);
            if (len > 0) { nx /= len; ny /= len; nz /= len; }
            vc.addVertex(p, x, y, z).setColor(140, 112, 70, 255).setNormal(p, nx, ny, nz);
        }
    }

    private static double radiusConfig() {
        try {
            return FNConfig.CAST_RADIUS.get();
        } catch (IllegalStateException notLoaded) {
            return 2.5;
        }
    }

    @Override
    public ResourceLocation getTextureLocation(CastNetEntity net) {
        return TEXTURE;
    }
}

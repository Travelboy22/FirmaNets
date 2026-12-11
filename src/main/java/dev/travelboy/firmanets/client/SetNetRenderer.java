package dev.travelboy.firmanets.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import dev.travelboy.firmanets.FirmaNets;
import dev.travelboy.firmanets.block.SetNetBlock;
import dev.travelboy.firmanets.block.SetNetBlockEntity;
import dev.travelboy.firmanets.catching.WaterType;

/**
 * Draws a set net as a hanging curtain of netting that moves with the water. The head rope with its wooden floats
 * runs along the top, the lead line with stone sinkers along the bottom, and the netting between them is a sheet of
 * small quads moved every frame:
 * <ul>
 * <li>its belly bulges with the current: steadily downstream in a TFC river (from the river water's own flow), a slow
 * back and forth surge in lakes and the sea;</li>
 * <li>ripples run through it, phased by world position so a row of nets moves as one long net;</li>
 * <li>the floats bob, and the head rope leans and dips when the current pushes hard.</li>
 * </ul>
 * Nothing here touches collision: the block stays shapeless for boats and swimmers.
 */
public class SetNetRenderer implements BlockEntityRenderer<SetNetBlockEntity> {
    private static final ResourceLocation MESH = FirmaNets.id("textures/entity/set_net_mesh.png");
    private static final ResourceLocation ROPE = FirmaNets.id("textures/block/set_net_rope.png");
    private static final ResourceLocation FLOAT = FirmaNets.id("textures/block/set_net_float.png");
    private static final ResourceLocation SINKER = FirmaNets.id("textures/block/set_net_sinker.png");

    private static final float BOTTOM = 0.07f, TOP = 0.88f;
    /** Where floats and sinkers sit along a net (a third apart, so a row of nets spaces them evenly). */
    private static final float[] TIES = {1 / 6f, 0.5f, 5 / 6f};

    /** Corner scratch arrays, reused for every net (block entities render one at a time on the render thread). */
    private float[] xyz = new float[0], uv = new float[0];
    private int[] shade = new int[0];

    public SetNetRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(SetNetBlockEntity net, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level level = net.getLevel();
        if (level == null) return;
        BlockPos pos = net.getBlockPos();
        Direction facing = net.getBlockState().getValue(SetNetBlock.FACING);
        boolean alongX = facing.getAxis() == Direction.Axis.Z;
        // a: along the net; n: across it (the way the current pushes the belly)
        float ax = alongX ? 1 : 0, az = alongX ? 0 : 1, nx = alongX ? 0 : 1, nz = alongX ? 1 : 0;
        float worldAlong = alongX ? pos.getX() : pos.getZ();

        updateCurrent(net, level, pos, nx, nz, ax, az);
        float time = (float) (level.getGameTime() % 240000L) + partialTick;

        double dist = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(Vec3.atCenterOf(pos));
        int cols = dist > 40 * 40 ? 4 : dist > 12 * 12 ? 8 : 16;
        int rows = dist > 40 * 40 ? 3 : dist > 12 * 12 ? 6 : 12;

        // how hard the water pushes across the net (signed) and how lively it is
        float push = net.clientPush;
        float lively = net.clientLively;
        float surge = (1 - Math.min(1, Math.abs(push) * 1.5f)) * 0.11f * Mth.sin(time * 0.031f + worldAlong * 0.13f);
        float belly = push * 0.30f + surge;

        int stride = rows + 1, corners = (cols + 1) * stride;
        if (xyz.length < corners * 3) {
            xyz = new float[corners * 3];
            uv = new float[corners * 2];
            shade = new int[corners];
        }
        float[][] head = new float[cols + 1][], foot = new float[cols + 1][];
        for (int i = 0; i <= cols; i++) {
            float u = i / (float) cols;
            float U = worldAlong + u;
            float bob = 0.022f * Mth.sin(time * 0.085f + U * 1.7f) + 0.012f * Mth.sin(time * 0.13f - U * 2.9f);
            float topDip = -Math.abs(belly) * 0.18f;
            float lean = belly * 0.55f;
            for (int j = 0; j <= rows; j++) {
                float v = j / (float) rows;
                float env = Mth.sin(v * Mth.PI);
                float bulge = belly * (float) Math.pow(env, 0.8) + lean * v;
                float ripple = (0.034f * Mth.sin(time * 0.17f + U * 2.2f - v * 3.1f)
                    + 0.018f * Mth.sin(time * 0.11f - U * 3.6f + v * 5.3f)
                    + 0.010f * Mth.sin(time * 0.29f + U * 7.0f + v * 9.0f)) * lively * (0.35f + 0.65f * env);
                float sway = 0.03f * Mth.sin(time * 0.06f + v * 2.3f + U * 0.7f) * env * lively;
                float across = bulge + ripple;
                float y = BOTTOM + v * (TOP - BOTTOM + topDip + bob) - 0.35f * across * across * env;
                float x = 0.5f + (u - 0.5f) * ax + across * nx + sway * ax;
                float z = 0.5f + (u - 0.5f) * az + across * nz + sway * az;
                int k = i * stride + j;
                xyz[3 * k] = x;
                xyz[3 * k + 1] = y;
                xyz[3 * k + 2] = z;
                uv[2 * k] = u;
                uv[2 * k + 1] = 1 - (BOTTOM + v * (TOP - BOTTOM));
                // deeper in a fold (bulged far from the plane) reads a touch darker, the head rope a touch lighter
                shade[k] = (int) Mth.clamp(236 - Math.abs(across) * 110 + v * 19, 150, 255);
                if (j == rows) head[i] = new float[] {x, y, z};
                if (j == 0) foot[i] = new float[] {x, y, z};
            }
        }

        PoseStack.Pose last = pose.last();
        NetDraw.grid(buffers.getBuffer(RenderType.entityCutoutNoCull(MESH)), last, cols, rows, xyz, uv, shade, light);

        VertexConsumer rope = buffers.getBuffer(RenderType.entityCutoutNoCull(ROPE));
        NetDraw.rope(rope, last, head, 0.045f, 1, light);
        NetDraw.rope(rope, last, foot, 0.05f, 1, light);

        // one texture at a time: fetching another render type's buffer ends the one before it
        float[][] floatAt = new float[TIES.length][], sinkerAt = new float[TIES.length][];
        for (int k = 0; k < TIES.length; k++) {
            floatAt[k] = at(head, TIES[k]);
            sinkerAt[k] = at(foot, TIES[k]);
        }
        VertexConsumer wood = buffers.getBuffer(RenderType.entityCutoutNoCull(FLOAT));
        for (int k = 0; k < TIES.length; k++) {
            float t = TIES[k];
            float[] top = floatAt[k];
            float U = worldAlong + t;
            pose.pushPose();
            pose.translate(top[0], top[1] + 0.025f, top[2]);
            // floats rock on the ripples, around the line of the net
            float rock = 0.25f * Mth.sin(time * 0.09f + U * 2.5f) * lively + belly * 0.8f;
            pose.mulPose(alongX ? com.mojang.math.Axis.XP.rotation(rock) : com.mojang.math.Axis.ZP.rotation(-rock));
            NetDraw.box(wood, pose.last(), alongX ? 0.09f : 0.05f, 0.045f, alongX ? 0.05f : 0.09f, 1 / 16f, 2 / 16f, 4 / 16f, 4 / 16f, light);
            pose.popPose();
        }
        VertexConsumer stone = buffers.getBuffer(RenderType.entityCutoutNoCull(SINKER));
        for (float[] bottom : sinkerAt) {
            pose.pushPose();
            pose.translate(bottom[0], bottom[1] - 0.005f, bottom[2]);
            NetDraw.box(stone, pose.last(), 0.045f, 0.04f, 0.045f, 0.2f, 0.2f, 0.5f, 0.45f, light);
            pose.popPose();
        }
    }

    /** The point a fraction t along a polyline of evenly spaced points. */
    private static float[] at(float[][] line, float t) {
        float f = t * (line.length - 1);
        int k = Math.min(line.length - 2, (int) f);
        float w = f - k;
        float[] a = line[k], b = line[k + 1];
        return new float[] {Mth.lerp(w, a[0], b[0]), Mth.lerp(w, a[1], b[1]), Mth.lerp(w, a[2], b[2])};
    }

    /**
     * Works out, about once a second, how the water pushes this net: the flow of TFC's river water around it (or
     * of any flowing water), projected across the net. Rivers without a readable flow still push a little one way.
     */
    private static void updateCurrent(SetNetBlockEntity net, Level level, BlockPos pos, float nx, float nz, float ax, float az) {
        long now = level.getGameTime();
        if (now - net.clientCurrentAt < 20 && net.clientCurrentAt != Long.MIN_VALUE) return;
        net.clientCurrentAt = now;
        Vec3 flow = Vec3.ZERO;
        for (BlockPos p : new BlockPos[] {pos, pos.north(), pos.south(), pos.east(), pos.west(), pos.above(),
            pos.north(2), pos.south(2), pos.east(2), pos.west(2)}) {
            flow = flow.add(level.getFluidState(p).getFlow(level, p));
        }
        WaterType water = WaterType.at(level, pos);
        float across = (float) (flow.x * nx + flow.z * nz);
        float strength = (float) Math.min(1, flow.horizontalDistance() / 2.5);
        if (water == WaterType.RIVER && strength < 0.05f) {
            across = 0.6f;
            strength = 0.6f;
        }
        float target = Mth.clamp(across / 2.5f, -1, 1) * (water == WaterType.RIVER ? 1.15f : 0.8f);
        float liveTarget = water == WaterType.RIVER ? 1.3f + strength * 0.5f : water == WaterType.SALT ? 1.15f : 0.9f;
        // ease towards the new values so a net doesn't snap when water changes around it
        net.clientPush = net.clientCurrentAt == now && net.clientLively == 0 ? target : Mth.lerp(0.5f, net.clientPush, target);
        net.clientLively = net.clientLively == 0 ? liveTarget : Mth.lerp(0.5f, net.clientLively, liveTarget);
    }

    @Override
    public AABB getRenderBoundingBox(SetNetBlockEntity net) {
        return new AABB(net.getBlockPos()).inflate(0.6, 0.15, 0.6);
    }

    @Override
    public int getViewDistance() {
        return 96;
    }
}

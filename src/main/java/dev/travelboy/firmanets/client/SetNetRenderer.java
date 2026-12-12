package dev.travelboy.firmanets.client;

import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import dev.travelboy.firmanets.FirmaNets;
import dev.travelboy.firmanets.block.SetNetBlock;
import dev.travelboy.firmanets.block.SetNetBlockEntity;
import dev.travelboy.firmanets.catching.WaterType;

/**
 * Draws a set net one block at a time, as netting that moves with the water. A net can be any shape (pieces strung
 * one after another join into one net), so each block draws its own piece of the curtain and works out from its
 * neighbours where in the net it sits:
 * <ul>
 * <li>the row it is in (the run of net blocks beside it) and the column (the net blocks above and below it) set the
 * belly, which is largest in the middle of a run and held still at its ends, and where the netting starts and ends;</li>
 * <li>a head rope with wooden floats runs along any top edge, a lead line with stone sinkers along any bottom edge,
 * and a wooden stake stands at each open end of a row;</li>
 * <li>the ripples and sway come from world position and time, so neighbouring blocks meet without seams;</li>
 * <li>the catch hangs in the mesh, each fish on one of the net's blocks at a steady random spot.</li>
 * </ul>
 * The water's push (a river's flow, or a slow surge in lakes and the sea) is read at the head, so a whole net moves as
 * one. Nothing here touches collision: the block stays shapeless for boats and swimmers.
 */
public class SetNetRenderer implements BlockEntityRenderer<SetNetBlockEntity> {
    private static final ResourceLocation MESH = FirmaNets.id("textures/entity/set_net_mesh.png");
    private static final ResourceLocation ROPE = FirmaNets.id("textures/block/set_net_rope.png");
    private static final ResourceLocation FLOAT = FirmaNets.id("textures/block/set_net_float.png");
    private static final ResourceLocation SINKER = FirmaNets.id("textures/block/set_net_sinker.png");

    /** Where the lead line and head rope sit within the bottom and top blocks of a column. */
    private static final float BOTTOM = 0.07f, TOP = 0.88f;
    /** Floats and sinkers a third of a block apart. */
    private static final float[] TIES = {1 / 6f, 0.5f, 5 / 6f};
    /** Longest run looked along to find where a row ends (a net is at most this long anyway). */
    private static final int SCAN = 64;

    private final EntityRenderDispatcher entities;
    /** Corner scratch arrays, reused for every block (block entities render one at a time on the render thread). */
    private float[] xyz = new float[0], uv = new float[0];
    private int[] shade = new int[0];

    public SetNetRenderer(BlockEntityRendererProvider.Context context) {
        this.entities = context.getEntityRenderer();
    }

    @Override
    public void render(SetNetBlockEntity net, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level level = net.getLevel();
        if (level == null) return;
        BlockPos pos = net.getBlockPos();
        BlockState state = net.getBlockState();
        boolean alongX = !state.hasProperty(SetNetBlock.FACING) || state.getValue(SetNetBlock.FACING).getAxis() == Direction.Axis.Z;
        Direction along = alongX ? Direction.EAST : Direction.SOUTH;
        float ax = alongX ? 1 : 0, az = alongX ? 0 : 1, nx = alongX ? 0 : 1, nz = alongX ? 1 : 0;
        BlockPos headPos = net.headPos();
        SetNetBlockEntity head = net.head();
        SetNetBlockEntity mover = head != null ? head : net;

        // where this block sits in its row and column of the net
        int left = 0, right = 0, below = 0, above = 0;
        while (left < SCAN && same(level, pos.relative(along, -(left + 1)), headPos, alongX)) left++;
        while (right < SCAN && same(level, pos.relative(along, right + 1), headPos, alongX)) right++;
        while (below < 3 * SCAN && same(level, pos.below(below + 1), headPos, alongX)) below++;
        while (above < 3 * SCAN && same(level, pos.above(above + 1), headPos, alongX)) above++;
        int run = left + right + 1, column = below + above + 1;
        boolean top = above == 0, bottom = below == 0, openLeft = left == 0, openRight = right == 0;

        updateCurrent(mover, level, headPos, nx, nz);
        float time = (float) (level.getGameTime() % 240000L) + partialTick;
        float worldAlong = alongX ? pos.getX() : pos.getZ();

        double dist = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(Vec3.atCenterOf(pos));
        int cols = dist > 40 * 40 ? 4 : dist > 12 * 12 ? 8 : 16;
        int rows = dist > 40 * 40 ? 3 : dist > 12 * 12 ? 6 : 12;

        float push = mover.clientPush, lively = mover.clientLively;
        float runStart = alongX ? pos.getX() - left : pos.getZ() - left;
        float surge = (1 - Math.min(1, Math.abs(push) * 1.5f)) * 0.11f * Mth.sin(time * 0.031f + runStart * 0.13f);
        float reach = 1 + 0.35f * Mth.sqrt(Math.max(0, run - 1));
        float belly = (push * 0.30f + surge) * reach;
        // the column's netting runs from the lead line in its bottom block to the head rope in its top block
        float spanTop = column - 1 + TOP;

        int stride = rows + 1, corners = (cols + 1) * stride;
        if (xyz.length < corners * 3) {
            xyz = new float[corners * 3];
            uv = new float[corners * 2];
            shade = new int[corners];
        }
        float[][] headLine = new float[cols + 1][], footLine = new float[cols + 1][];
        for (int i = 0; i <= cols; i++) {
            float s = i / (float) cols;
            float U = left + s;                     // blocks along the run
            float uw = worldAlong + s;              // along, in world blocks
            float pin = (float) Math.pow(Math.max(0, Mth.sin(U / run * Mth.PI)), 0.6);
            float bob = (0.022f * Mth.sin(time * 0.085f + uw * 1.7f) + 0.012f * Mth.sin(time * 0.13f - uw * 2.9f)) * (0.3f + 0.7f * pin);
            float topDip = -Math.abs(belly) * 0.18f * pin;
            for (int j = 0; j <= rows; j++) {
                float t = j / (float) rows;
                // height of this corner within the column, then within this block
                float yColumn;
                if (column == 1) yColumn = BOTTOM + t * (TOP - BOTTOM);
                else if (bottom) yColumn = BOTTOM + t * (1 - BOTTOM);
                else if (top) yColumn = below + t * TOP;
                else yColumn = below + t;
                float v = Mth.clamp((yColumn - BOTTOM) / (spanTop - BOTTOM), 0, 1); // 0 at the lead line, 1 at the head rope
                float env = Mth.sin(v * Mth.PI);
                float bulge = belly * pin * (float) Math.pow(env, 0.8) + belly * 0.55f * pin * v;
                float vw = pos.getY() + yColumn - below;  // world height, for seamless ripples between rows
                float ripple = (0.034f * Mth.sin(time * 0.17f + uw * 2.2f - vw * 3.1f)
                    + 0.018f * Mth.sin(time * 0.11f - uw * 3.6f + vw * 5.3f)
                    + 0.010f * Mth.sin(time * 0.29f + uw * 7.0f + vw * 9.0f)) * lively * (0.35f + 0.65f * env) * (0.25f + 0.75f * pin);
                float sway = 0.03f * Mth.sin(time * 0.06f + vw * 2.3f + uw * 0.7f) * env * lively * pin;
                float across = bulge + ripple;
                float lift = top && j == rows ? topDip + bob : 0;
                float y = yColumn - below + lift - 0.35f * across * across * env;
                float x = 0.5f * (1 - ax) + s * ax + across * nx + sway * ax;
                float z = 0.5f * (1 - az) + s * az + across * nz + sway * az;
                int k = i * stride + j;
                xyz[3 * k] = x;
                xyz[3 * k + 1] = y;
                xyz[3 * k + 2] = z;
                uv[2 * k] = uw;
                uv[2 * k + 1] = -vw;
                shade[k] = (int) Mth.clamp(236 - Math.abs(across) * 110 + v * 19, 150, 255);
                if (j == rows) headLine[i] = new float[] {x, y, z};
                if (j == 0) footLine[i] = new float[] {x, y, z};
            }
        }

        PoseStack.Pose last = pose.last();
        NetDraw.grid(buffers.getBuffer(RenderType.entityCutoutNoCull(MESH)), last, cols, rows, xyz, uv, shade, light);

        if (top || bottom) {
            VertexConsumer rope = buffers.getBuffer(RenderType.entityCutoutNoCull(ROPE));
            if (top) NetDraw.rope(rope, last, headLine, 0.045f, 1, light);
            if (bottom) NetDraw.rope(rope, last, footLine, 0.05f, 1, light);
        }
        // one texture at a time: fetching another render type's buffer ends the one before it
        VertexConsumer wood = buffers.getBuffer(RenderType.entityCutoutNoCull(FLOAT));
        if (top) {
            for (int k = 0; k < TIES.length; k++) {
                float[] at = at(headLine, TIES[k]);
                float U = worldAlong + TIES[k];
                pose.pushPose();
                pose.translate(at[0], at[1] + 0.025f, at[2]);
                float rock = 0.25f * Mth.sin(time * 0.09f + U * 2.5f) * lively + belly * 0.8f * Mth.sin((left + TIES[k]) / run * Mth.PI);
                pose.mulPose(alongX ? com.mojang.math.Axis.XP.rotation(rock) : com.mojang.math.Axis.ZP.rotation(-rock));
                NetDraw.box(wood, pose.last(), alongX ? 0.09f : 0.05f, 0.045f, alongX ? 0.05f : 0.09f, 1 / 16f, 2 / 16f, 4 / 16f, 4 / 16f, light);
                pose.popPose();
            }
        }
        // a wooden stake at each open end of a row, from the bed (or the block below) up past the head rope
        if (openLeft || openRight) {
            float y0 = bottom ? -0.12f : 0, y1 = top ? TOP + 0.14f : 1, half = (y1 - y0) / 2;
            for (float s : new float[] {0.03f, 0.97f}) {
                if (s < 0.5f ? !openLeft : !openRight) continue;
                pose.pushPose();
                pose.translate(0.5f * (1 - ax) + s * ax, y0 + half, 0.5f * (1 - az) + s * az);
                NetDraw.box(wood, pose.last(), 0.04f, half, 0.04f, 1 / 16f, 0, 3 / 16f, 1, light);
                pose.popPose();
            }
        }
        if (bottom) {
            VertexConsumer stone = buffers.getBuffer(RenderType.entityCutoutNoCull(SINKER));
            for (float t : TIES) {
                float[] at = at(footLine, t);
                pose.pushPose();
                pose.translate(at[0], at[1] - 0.005f, at[2]);
                NetDraw.box(stone, pose.last(), 0.045f, 0.04f, 0.045f, 0.2f, 0.2f, 0.5f, 0.45f, light);
                pose.popPose();
            }
        }
        if (head != null) renderCatch(head, net, pos.subtract(headPos), cols, rows, stride, alongX, time, partialTick, pose, buffers, light);
    }

    /** Whether the block at p is part of the same net, hanging the same way. */
    private static boolean same(Level level, BlockPos p, BlockPos headPos, boolean alongX) {
        if (!(level.getBlockEntity(p) instanceof SetNetBlockEntity other) || !other.headPos().equals(headPos)) return false;
        BlockState s = other.getBlockState();
        return !s.hasProperty(SetNetBlock.FACING) || (s.getValue(SetNetBlock.FACING).getAxis() == Direction.Axis.Z) == alongX;
    }

    /**
     * The fish caught in the net that hang on this block: each fish of the head's catch list belongs to one block of
     * the net, picked at random but steadily, and sits at its own random spot and slant on that block's mesh.
     */
    private void renderCatch(SetNetBlockEntity head, SetNetBlockEntity block, BlockPos offset, int cols, int rows, int stride, boolean alongX,
                             float time, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        List<String> shown = head.clientShown;
        List<BlockPos> members = head.memberOffsets();
        int index = members.indexOf(offset);
        if (shown.isEmpty() || index < 0) return;
        Level level = block.getLevel();
        for (int k = 0; k < shown.size(); k++) {
            RandomSource rand = RandomSource.create(head.getBlockPos().asLong() * 31 + k * 7919L);
            if (rand.nextInt(members.size()) != index) continue;
            String id = shown.get(k);
            float u = 0.08f + 0.84f * rand.nextFloat();
            float v = 0.15f + 0.7f * rand.nextFloat();
            float tilt = -35 + 70 * rand.nextFloat();
            boolean flip = rand.nextBoolean();
            int c = Math.round(u * cols) * stride + Math.round(v * rows);
            float twitch = 0.5f + 0.5f * Mth.sin(time * 0.09f + k * 2.1f);
            twitch = twitch * twitch * twitch * twitch; // mostly still, a flick now and then
            pose.pushPose();
            pose.translate(xyz[3 * c], xyz[3 * c + 1] - 0.12f, xyz[3 * c + 2]);
            float yaw = (alongX ? 90 : 0) + (flip ? 180 : 0) + 25 * twitch * Mth.sin(time * 0.8f + k);
            pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(yaw));
            pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(tilt + 6 * Mth.sin(time * 0.05f + k)));
            pose.scale(0.6f, 0.6f, 0.6f);
            if (id.startsWith("e:")) {
                net.minecraft.world.entity.Entity model = head.clientModels.computeIfAbsent(id, key ->
                    net.minecraft.world.entity.EntityType.byString(key.substring(2)).map(type -> type.create(level)).orElse(null));
                if (model != null) {
                    model.tickCount = (int) time + k * 11;
                    if (model instanceof net.minecraft.world.entity.LivingEntity living) {
                        living.yBodyRot = living.yBodyRotO = 0;
                        living.yHeadRot = living.yHeadRotO = 0;
                    }
                    @SuppressWarnings("unchecked")
                    var renderer = (net.minecraft.client.renderer.entity.EntityRenderer<net.minecraft.world.entity.Entity>) entities.getRenderer(model);
                    renderer.render(model, 0, partialTick, pose, buffers, light);
                }
            } else if (id.startsWith("i:")) {
                var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.parse(id.substring(2)));
                Minecraft.getInstance().getItemRenderer().renderStatic(new net.minecraft.world.item.ItemStack(item),
                    net.minecraft.world.item.ItemDisplayContext.GROUND, light, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,
                    pose, buffers, level, k);
            }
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
     * Works out, about once a second, how the water pushes a net: the flow of TFC's river water around it (or of any
     * flowing water), projected across the net. Rivers without a readable flow still push a little one way.
     */
    private static void updateCurrent(SetNetBlockEntity net, Level level, BlockPos pos, float nx, float nz) {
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
        return new AABB(net.getBlockPos()).inflate(0.6, 0.3, 0.6);
    }

    @Override
    public int getViewDistance() {
        return 96;
    }
}

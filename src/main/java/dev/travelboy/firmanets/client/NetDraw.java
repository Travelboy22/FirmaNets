package dev.travelboy.firmanets.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * Drawing helpers shared by the net renderers: a cloth grid (a sheet of small quads whose corners the caller moves
 * every frame, lit by normals worked out from its own folds), rope ribbons that follow a line of points, and small
 * textured boxes for floats, sinkers and rings.
 */
final class NetDraw {
    private NetDraw() {}

    static void vertex(VertexConsumer vc, PoseStack.Pose p, float x, float y, float z, float u, float v,
                       float nx, float ny, float nz, int light, int shade) {
        vc.addVertex(p, x, y, z).setColor(shade, shade, shade, 255).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
            .setLight(light).setNormal(p, nx, ny, nz);
    }

    /**
     * Draws a grid of (cols x rows) cells. Corner (i, j), column i and row j, is at index k = i * (rows + 1) + j:
     * its position in {@code xyz[3k..3k+2]}, its texture u, v in {@code uv[2k..2k+1]} and a brightness (0..255,
     * darker deep in a fold) in {@code shade[k]}. Normals come from the neighbouring corners, so folds and bulges
     * catch the light like cloth. The arrays are only read, so callers can reuse them frame to frame.
     */
    static void grid(VertexConsumer vc, PoseStack.Pose p, int cols, int rows, float[] xyz, float[] uv, int[] shade, int light) {
        int stride = rows + 1, n = (cols + 1) * stride;
        float[] nrm = normals(n);
        for (int i = 0; i <= cols; i++) {
            for (int j = 0; j <= rows; j++) {
                int k = i * stride + j;
                int l = Math.max(0, i - 1) * stride + j, r = Math.min(cols, i + 1) * stride + j;
                int d = i * stride + Math.max(0, j - 1), u = i * stride + Math.min(rows, j + 1);
                float ax = xyz[3 * r] - xyz[3 * l], ay = xyz[3 * r + 1] - xyz[3 * l + 1], az = xyz[3 * r + 2] - xyz[3 * l + 2];
                float bx = xyz[3 * u] - xyz[3 * d], by = xyz[3 * u + 1] - xyz[3 * d + 1], bz = xyz[3 * u + 2] - xyz[3 * d + 2];
                float cx = ay * bz - az * by, cy = az * bx - ax * bz, cz = ax * by - ay * bx;
                float len = Mth.sqrt(cx * cx + cy * cy + cz * cz);
                if (len < 1e-5f) {
                    cx = 0; cy = 1; cz = 0; len = 1;
                }
                nrm[3 * k] = cx / len;
                nrm[3 * k + 1] = cy / len;
                nrm[3 * k + 2] = cz / len;
            }
        }
        for (int i = 0; i < cols; i++) {
            for (int j = 0; j < rows; j++) {
                int k = i * stride + j;
                corner(vc, p, xyz, uv, nrm, shade, k, light);
                corner(vc, p, xyz, uv, nrm, shade, k + stride, light);
                corner(vc, p, xyz, uv, nrm, shade, k + stride + 1, light);
                corner(vc, p, xyz, uv, nrm, shade, k + 1, light);
            }
        }
    }

    private static float[] normalScratch = new float[0];

    /** Reused normal storage; nets are only drawn on the render thread. */
    private static float[] normals(int corners) {
        if (normalScratch.length < corners * 3) normalScratch = new float[corners * 3];
        return normalScratch;
    }

    private static void corner(VertexConsumer vc, PoseStack.Pose p, float[] xyz, float[] uv, float[] nrm, int[] shade, int k, int light) {
        vertex(vc, p, xyz[3 * k], xyz[3 * k + 1], xyz[3 * k + 2], uv[2 * k], uv[2 * k + 1],
            nrm[3 * k], nrm[3 * k + 1], nrm[3 * k + 2], light, shade == null ? 255 : shade[k]);
    }

    /**
     * A rope through the given points, drawn as two crossed ribbons {@code width} wide so it looks round from any
     * side. The texture runs along the rope, one repeat per {@code repeat} blocks.
     */
    static void rope(VertexConsumer vc, PoseStack.Pose p, float[][] pts, float width, float repeat, int light) {
        float h = width / 2;
        float along = 0;
        for (int k = 0; k < pts.length - 1; k++) {
            float[] s = pts[k], e = pts[k + 1];
            float dx = e[0] - s[0], dy = e[1] - s[1], dz = e[2] - s[2];
            float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
            if (len < 1e-5f) continue;
            // two sideways directions at right angles to the segment
            Vector3f dir = new Vector3f(dx / len, dy / len, dz / len);
            Vector3f side1 = Math.abs(dir.y) > 0.9f ? new Vector3f(1, 0, 0).cross(dir) : new Vector3f(0, 1, 0).cross(dir);
            side1.normalize().mul(h);
            Vector3f side2 = new Vector3f(dir).cross(side1).normalize().mul(h);
            float v0 = along / repeat, v1 = (along + len) / repeat;
            along += len;
            for (Vector3f side : new Vector3f[] {side1, side2}) {
                Vector3f nrm = new Vector3f(dir).cross(side).normalize();
                vertex(vc, p, s[0] - side.x, s[1] - side.y, s[2] - side.z, 0, v0, nrm.x, nrm.y, nrm.z, light, 255);
                vertex(vc, p, s[0] + side.x, s[1] + side.y, s[2] + side.z, 0.25f, v0, nrm.x, nrm.y, nrm.z, light, 255);
                vertex(vc, p, e[0] + side.x, e[1] + side.y, e[2] + side.z, 0.25f, v1, nrm.x, nrm.y, nrm.z, light, 255);
                vertex(vc, p, e[0] - side.x, e[1] - side.y, e[2] - side.z, 0, v1, nrm.x, nrm.y, nrm.z, light, 255);
            }
        }
    }

    /** An axis-aligned box centred on the pose origin, hx/hy/hz half sizes, the texture region u0..u1, v0..v1 on every face. */
    static void box(VertexConsumer vc, PoseStack.Pose p, float hx, float hy, float hz, float u0, float v0, float u1, float v1, int light) {
        // -y, +y
        face(vc, p, light, u0, v0, u1, v1, 0, -1, 0, -hx, -hy, -hz, hx, -hy, -hz, hx, -hy, hz, -hx, -hy, hz);
        face(vc, p, light, u0, v0, u1, v1, 0, 1, 0, -hx, hy, hz, hx, hy, hz, hx, hy, -hz, -hx, hy, -hz);
        // -z, +z
        face(vc, p, light, u0, v0, u1, v1, 0, 0, -1, hx, hy, -hz, hx, -hy, -hz, -hx, -hy, -hz, -hx, hy, -hz);
        face(vc, p, light, u0, v0, u1, v1, 0, 0, 1, -hx, hy, hz, -hx, -hy, hz, hx, -hy, hz, hx, hy, hz);
        // -x, +x
        face(vc, p, light, u0, v0, u1, v1, -1, 0, 0, -hx, hy, -hz, -hx, -hy, -hz, -hx, -hy, hz, -hx, hy, hz);
        face(vc, p, light, u0, v0, u1, v1, 1, 0, 0, hx, hy, hz, hx, -hy, hz, hx, -hy, -hz, hx, hy, -hz);
    }

    private static void face(VertexConsumer vc, PoseStack.Pose p, int light, float u0, float v0, float u1, float v1,
                             float nx, float ny, float nz, float... c) {
        vertex(vc, p, c[0], c[1], c[2], u0, v0, nx, ny, nz, light, 255);
        vertex(vc, p, c[3], c[4], c[5], u0, v1, nx, ny, nz, light, 255);
        vertex(vc, p, c[6], c[7], c[8], u1, v1, nx, ny, nz, light, 255);
        vertex(vc, p, c[9], c[10], c[11], u1, v0, nx, ny, nz, light, 255);
    }

    /** 0 at a, 1 at b, eased at both ends. */
    static float smooth(float a, float b, float x) {
        float t = Mth.clamp((x - a) / (b - a), 0, 1);
        return t * t * (3 - 2 * t);
    }
}

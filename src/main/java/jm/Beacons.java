package jm;

import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Рисование прямо в мире: лучи маяков меток и стрелки пути на блоках (с глубиной: за блоками не видно). */
public final class Beacons {
    private Beacons() {}

    static final Vector4f COLOR_MODULATOR = new Vector4f(1f, 1f, 1f, 1f);
    static final Vector3f MODEL_OFFSET = new Vector3f();
    static final Matrix4f TEXTURE_MATRIX = new Matrix4f();
    static final StagedVertexBuffer STAGED = new StagedVertexBuffer(() -> "Atlas Nova beacons", RenderType.SMALL_BUFFER_SIZE);
    static volatile List<float[]> quads = List.of();
    /** Тот же конвейер, но без проверки глубины — для картинок, видимых сквозь стены. */
    static final RenderPipeline PIPE2 = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
            .withLocation(net.minecraft.resources.Identifier.fromNamespaceAndPath("jmlite", "pipeline/beacons_through"))
            .withDepthStencilState(Optional.empty())
            .build());
    public static volatile int renders, lastCount;
    /** Свой конвейер как в документации Fabric 26.2 (QUADS + прозрачность), но с проверкой глубины: за блоками не видно. */
    static final RenderPipeline PIPE = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
            .withLocation(net.minecraft.resources.Identifier.fromNamespaceAndPath("jmlite", "pipeline/beacons_depth"))
            .build());

    public static void init() {
        LevelRenderEvents.AFTER_TRANSLUCENT_TERRAIN.register(Beacons::render);
    }

    // ---------- сбор данных (фаза извлечения) ----------
    static void quad(List<float[]> o, float[] p, float r, float g, float b, float a) {
        float[] q = new float[16];
        System.arraycopy(p, 0, q, 0, 12);
        q[12] = r;
        q[13] = g;
        q[14] = b;
        q[15] = a;
        o.add(q);
    }

    static void box(List<float[]> o, float x0, float y0, float z0, float x1, float y1, float z1, float r, float g, float b, float a) {
        quad(o, new float[] {x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1}, r, g, b, a);
        quad(o, new float[] {x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0}, r, g, b, a);
        quad(o, new float[] {x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0}, r, g, b, a);
        quad(o, new float[] {x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1}, r, g, b, a);
        quad(o, new float[] {x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0}, r, g, b, a);
        quad(o, new float[] {x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1}, r, g, b, a);
    }

    /** Плоский четырёхугольник, видимый с обеих сторон. */
    static void flat(List<float[]> o, float[] p, float r, float g, float b, float a) {
        quad(o, p, r, g, b, a);
        quad(o, new float[] {p[9], p[10], p[11], p[6], p[7], p[8], p[3], p[4], p[5], p[0], p[1], p[2]}, r, g, b, a);
    }

    static final double FAR = 96;

    /** Все фигуры для текущего кадра. Дальние метки не исчезают: их луч и картинка переносятся ближе к камере и уменьшаются. */
    static List<float[]> build(Vec3 cam, List<float[]> top) {
        Minecraft mc = Minecraft.getInstance();
        ArrayList<float[]> out = new ArrayList<>();
        if (mc.level == null || mc.player == null) return out;
        try {
            if (Cfg.beacons) {
                for (Data.Marker m : new ArrayList<>(Data.markers)) {
                    if (!m.dim.equals(Data.dim)) continue;
                    float r = ((m.color >> 16) & 255) / 255f, g = ((m.color >> 8) & 255) / 255f, b = (m.color & 255) / 255f;
                    double dx = m.x + 0.5 - cam.x, dy = m.y - cam.y, dz = m.z + 0.5 - cam.z;
                    double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    double s = dist > FAR ? FAR / dist : 1.0;
                    float f = (float) Math.max(0.35, FAR / Math.max(FAR, dist));
                    float k = (float) Math.max(1.0, Math.min(6.0, dist * s / 16.0));
                    float bx = (float) (cam.x + dx * s), by = (float) (cam.y + dy * s), bz = (float) (cam.z + dz * s);
                    float wo = 0.3f * Math.max(1f, k * 0.6f) * f, wi = 0.12f * Math.max(1f, k * 0.6f) * f;
                    box(out, bx - wo, by, bz - wo, bx + wo, by + 320f, bz + wo, r, g, b, 0.28f);
                    box(out, bx - wi, by, bz - wi, bx + wi, by + 320f, bz + wi, Math.min(1f, r * 0.5f + 0.5f), Math.min(1f, g * 0.5f + 0.5f), Math.min(1f, b * 0.5f + 0.5f), 0.85f);
                    icon(Cfg.iconThrough ? top : out, m, cam, r, g, b, bx, by, bz, 0.22f * k * f * (Cfg.iconSize / 100f));
                }
            }
            Data.Path3 p = Data.path;
            if (p != null && p.x.length > 1 && p.dim.equals(Data.dim)) {
                int best = Math.max(0, Math.min(p.x.length - 1, Data.pathBest));
                int end = Math.min(p.x.length - 1, best + 44);
                for (int i = best + 1; i < end; i++) {
                    if ((i - best) % 2 != 0) continue;
                    float dx = Integer.signum(p.x[i + 1] - p.x[i]), dz = Integer.signum(p.z[i + 1] - p.z[i]);
                    if (dx == 0 && dz == 0) continue;
                    float len = (float) Math.sqrt(dx * dx + dz * dz);
                    dx /= len;
                    dz /= len;
                    float px = -dz, pz = dx;
                    float cx = p.x[i] + 0.5f, cz = p.z[i] + 0.5f, y = p.y[i] + 0.03f;
                    float ax = cx - dx * 0.38f, az = cz - dz * 0.38f, bx = cx + dx * 0.05f, bz = cz + dz * 0.05f;
                    flat(out, new float[] {ax + px * 0.09f, y, az + pz * 0.09f, ax - px * 0.09f, y, az - pz * 0.09f, bx - px * 0.09f, y, bz - pz * 0.09f, bx + px * 0.09f, y, bz + pz * 0.09f}, 1f, 0.82f, 0.1f, 0.95f);
                    float tx = cx + dx * 0.42f, tz = cz + dz * 0.42f;
                    flat(out, new float[] {bx + px * 0.24f, y, bz + pz * 0.24f, bx - px * 0.24f, y, bz - pz * 0.24f, tx, y, tz, tx, y, tz}, 1f, 0.82f, 0.1f, 0.95f);
                }
            }
        } catch (Throwable e) {
            return new ArrayList<>();
        }
        return out;
    }

    /** Картинка метки (пиксель-арт) у луча, всегда лицом к камере. u — размер одного пикселя картинки в блоках. */
    static void icon(List<float[]> o, Data.Marker m, Vec3 cam, float r, float g, float b, float bx, float by, float bz, float u) {
        double dx = cam.x - bx, dz = cam.z - bz;
        double dl = Math.sqrt(dx * dx + dz * dz);
        if (dl < 0.001) {
            dx = 0;
            dz = 1;
            dl = 1;
        }
        dx /= dl;
        dz /= dl;
        float rx = (float) dz, rz = (float) -dx;
        if (m.pic != null) {
            float up = u * 0.5f;
            float ycp = by + 2.2f * Math.max(1f, u / 0.22f) + up * 8f;
            for (int row = 0; row < 16; row++) {
                int i = 0;
                while (i < 16) {
                    int c = m.pic[row * 16 + i];
                    if ((c >>> 24) < 40) {
                        i++;
                        continue;
                    }
                    int k = i;
                    while (k < 16 && m.pic[row * 16 + k] == c) k++;
                    float xa = (i - 8f) * up, xb = (k - 8f) * up, yt = ycp + (8f - row) * up, yb = yt - up;
                    flat(o, new float[] {bx + rx * xa, yt, bz + rz * xa, bx + rx * xb, yt, bz + rz * xb, bx + rx * xb, yb, bz + rz * xb, bx + rx * xa, yb, bz + rz * xa}, ((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f, ((c >>> 24) & 255) / 255f);
                    i = k;
                }
            }
            return;
        }
        Fx.Pat pat = Fx.ICONS[m.icon % Fx.ICONS.length];
        float yc = by + 2.2f * Math.max(1f, u / 0.22f) + u * pat.h / 2f;
        for (int[] run : pat.runs) {
            float xa = (run[1] - pat.w / 2f) * u, xb = (run[1] + run[2] - pat.w / 2f) * u;
            float yt = yc + (pat.h / 2f - run[0]) * u, yb = yt - u;
            float cr = r, cg = g, cb = b;
            if (run[3] == 1) {
                cr = 0.06f;
                cg = 0.06f;
                cb = 0.06f;
            } else if (run[3] == 2) {
                cr = 1f;
                cg = 1f;
                cb = 1f;
            }
            flat(o, new float[] {bx + rx * xa, yt, bz + rz * xa, bx + rx * xb, yt, bz + rz * xb, bx + rx * xb, yb, bz + rz * xb, bx + rx * xa, yb, bz + rz * xa}, cr, cg, cb, 1f);
        }
    }

    // ---------- рисование ----------
    static StagedVertexBuffer.Draw fill(VertexFormat fb, PrimitiveTopology prim, List<float[]> q, PoseStack ms, Vec3 cam) {
        StagedVertexBuffer.Draw draw = STAGED.appendDraw(fb, prim, prim == PrimitiveTopology.QUADS ? RenderSystem.getProjectionType().vertexSorting() : null);
        ms.pushPose();
        ms.translate(-cam.x, -cam.y, -cam.z);
        VertexConsumer vb = STAGED.getVertexBuilder(draw);
        Matrix4fc pm = ms.last().pose();
        for (float[] f : q) {
            for (int k = 0; k < 4; k++) vb.addVertex(pm, f[k * 3], f[k * 3 + 1], f[k * 3 + 2]).setColor(f[12], f[13], f[14], f[15]);
        }
        ms.popPose();
        return draw;
    }

    static void render(LevelRenderContext context) {
        renders++;
        Vec3 cam = context.levelState().cameraRenderState.pos;
        List<float[]> top = new ArrayList<>();
        List<float[]> q = build(cam, top);
        lastCount = q.size() + top.size();
        if (q.isEmpty() && top.isEmpty()) return;
        VertexFormat fb = PIPE.getVertexFormatBinding(0);
        if (fb == null) return;
        PrimitiveTopology prim = PIPE.getPrimitiveTopology();
        PoseStack ms = context.poseStack();
        StagedVertexBuffer.Draw d1 = q.isEmpty() ? null : fill(fb, prim, q, ms, cam);
        StagedVertexBuffer.Draw d2 = top.isEmpty() ? null : fill(fb, prim, top, ms, cam);
        STAGED.upload();
        Minecraft mc = Minecraft.getInstance();
        if (d1 != null) {
            StagedVertexBuffer.ExecuteInfo i1 = STAGED.getExecuteInfo(d1);
            if (i1 != null) drawCall(mc, i1, PIPE);
        }
        if (d2 != null) {
            StagedVertexBuffer.ExecuteInfo i2 = STAGED.getExecuteInfo(d2);
            if (i2 != null) drawCall(mc, i2, PIPE2);
        }
        STAGED.endFrame();
    }

    static void drawCall(Minecraft client, StagedVertexBuffer.ExecuteInfo info, RenderPipeline pipeline) {
        GpuBufferSlice dynamicTransforms = RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy(), COLOR_MODULATOR, MODEL_OFFSET, TEXTURE_MATRIX);
        RenderTarget mainTarget = client.gameRenderer.mainRenderTarget();
        GpuTextureView colorTexture = mainTarget.getColorTextureView();
        if (colorTexture == null) return;
        try (RenderPass renderPass = RenderSystem.getDevice().createCommandEncoder()
                .createRenderPass(() -> "atlasnova world", colorTexture, Optional.empty(), mainTarget.getDepthTextureView(), OptionalDouble.empty())) {
            renderPass.setPipeline(pipeline);
            RenderSystem.bindDefaultUniforms(renderPass);
            renderPass.setUniform("DynamicTransforms", dynamicTransforms);
            renderPass.setVertexBuffer(0, info.vertexBuffer().slice());
            renderPass.setIndexBuffer(info.indexBuffer(), info.indexType());
            renderPass.drawIndexed(info.indexCount(), 1, info.firstIndex(), info.baseVertex(), 0);
        }
    }
}

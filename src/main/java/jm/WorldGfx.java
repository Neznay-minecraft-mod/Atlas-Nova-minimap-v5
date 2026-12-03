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
public final class WorldGfx {
    private WorldGfx() {}

    static final Vector4f COLOR_MODULATOR = new Vector4f(1f, 1f, 1f, 1f);
    static final Vector3f MODEL_OFFSET = new Vector3f();
    static final Matrix4f TEXTURE_MATRIX = new Matrix4f();
    static final StagedVertexBuffer STAGED = new StagedVertexBuffer(() -> "Atlas Nova world", RenderType.SMALL_BUFFER_SIZE);
    static volatile List<float[]> quads = List.of();
    public static volatile int renders, lastCount;
    /** Свой конвейер как в документации Fabric 26.2 (QUADS + прозрачность), но с проверкой глубины: за блоками не видно. */
    static final RenderPipeline PIPE = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
            .withLocation(net.minecraft.resources.Identifier.fromNamespaceAndPath("jmlite", "pipeline/world_depth"))
            .build());

    public static void init() {
        LevelExtractionEvents.END_EXTRACTION.register(WorldGfx::extract);
        LevelRenderEvents.AFTER_TRANSLUCENT_TERRAIN.register(WorldGfx::render);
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

    static void extract(LevelExtractionContext ctx) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            quads = List.of();
            return;
        }
        ArrayList<float[]> out = new ArrayList<>();
        if (Cfg.beacons) {
            for (Data.Marker m : Data.markers) {
                if (!m.dim.equals(Data.dim)) continue;
                float r = ((m.color >> 16) & 255) / 255f, g = ((m.color >> 8) & 255) / 255f, b = (m.color & 255) / 255f;
                float cx = m.x + 0.5f, cz = m.z + 0.5f, y0 = m.y, y1 = m.y + 320f;
                box(out, cx - 0.32f, y0, cz - 0.32f, cx + 0.32f, y1, cz + 0.32f, r, g, b, 0.28f);
                box(out, cx - 0.12f, y0, cz - 0.12f, cx + 0.12f, y1, cz + 0.12f, Math.min(1f, r * 0.5f + 0.5f), Math.min(1f, g * 0.5f + 0.5f), Math.min(1f, b * 0.5f + 0.5f), 0.85f);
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
                // древко
                float ax = cx - dx * 0.38f, az = cz - dz * 0.38f, bx = cx + dx * 0.05f, bz = cz + dz * 0.05f;
                flat(out, new float[] {ax + px * 0.09f, y, az + pz * 0.09f, ax - px * 0.09f, y, az - pz * 0.09f, bx - px * 0.09f, y, bz - pz * 0.09f, bx + px * 0.09f, y, bz + pz * 0.09f}, 1f, 0.82f, 0.1f, 0.95f);
                // наконечник
                float tx = cx + dx * 0.42f, tz = cz + dz * 0.42f;
                flat(out, new float[] {bx + px * 0.24f, y, bz + pz * 0.24f, bx - px * 0.24f, y, bz - pz * 0.24f, tx, y, tz, tx, y, tz}, 1f, 0.82f, 0.1f, 0.95f);
            }
        }
        quads = out;
    }

    // ---------- рисование ----------
    static void render(LevelRenderContext context) {
        renders++;
        List<float[]> q = quads;
        lastCount = q.size();
        if (q.isEmpty()) return;
        RenderPipeline pipeline = PIPE;
        VertexFormat fb = pipeline.getVertexFormatBinding(0);
        if (fb == null) return;
        PrimitiveTopology prim = pipeline.getPrimitiveTopology();
        StagedVertexBuffer.Draw draw = STAGED.appendDraw(fb, prim, prim == PrimitiveTopology.QUADS ? RenderSystem.getProjectionType().vertexSorting() : null);
        PoseStack ms = context.poseStack();
        Vec3 cam = context.levelState().cameraRenderState.pos;
        ms.pushPose();
        ms.translate(-cam.x, -cam.y, -cam.z);
        VertexConsumer vb = STAGED.getVertexBuilder(draw);
        Matrix4fc pm = ms.last().pose();
        for (float[] f : q) {
            for (int k = 0; k < 4; k++) vb.addVertex(pm, f[k * 3], f[k * 3 + 1], f[k * 3 + 2]).setColor(f[12], f[13], f[14], f[15]);
        }
        ms.popPose();
        STAGED.upload();
        StagedVertexBuffer.ExecuteInfo info = STAGED.getExecuteInfo(draw);
        if (info != null) drawCall(Minecraft.getInstance(), info, pipeline);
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

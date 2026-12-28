package io.github.rakjsu.binnacle.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

/**
* Texts that rarely change. The game rebuilds every letter each frame; here their corners are stored and only moved around. All
* the texts of a frame go out together.
 */
final class StillText {
    private static final Matrix4f HERE = new Matrix4f();

    /** Letter corners of a text that share one font sheet: x, y, u, v. */
    private static final class Sheet implements VertexConsumer {
        float[] at = new float[64];
        int n;

        @Override public VertexConsumer addVertex(float x, float y, float z) {
            if (n + 4 > at.length) at = Arrays.copyOf(at, at.length * 2);
            at[n] = x;
            at[n + 1] = y;
            n += 4;
            return this;
        }

        @Override public VertexConsumer setUv(float u, float v) {
            at[n - 2] = u;
            at[n - 1] = v;
            return this;
        }

        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    }

    private Map<RenderType, Sheet> sheets = Map.of();
    int wide;

    void set(Font font, String text) {
        Map<RenderType, Sheet> now = new LinkedHashMap<>();
        font.drawInBatch(text, 0, 0, -1, false, HERE, type -> now.computeIfAbsent(type, t -> new Sheet()), Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        sheets = now;
        wide = font.width(text);
    }

    /** Gathers a frame's texts and sends them to the GPU, one call per font sheet: usually just one. */
    static final class Batch {
        private final Matrix4f at;
        private RenderType type;
        private BufferBuilder b;

        Batch(Matrix4f at) { this.at = at; }

        void add(StillText text, float x, float y, int color) {
            float mx = at.m30(), my = at.m31(), mz = at.m32(), sx = at.m00(), sy = at.m11();      // as in Art.Pieces
            for (var e : text.sheets.entrySet()) {
                if (e.getKey() != type) {
                    draw();
                    type = e.getKey();
                    b = Tesselator.getInstance().begin(type.mode(), type.format());
                }
                Sheet s = e.getValue();
                for (int i = 0; i < s.n; i += 4) b.addVertex((x + s.at[i]) * sx + mx, (y + s.at[i + 1]) * sy + my, mz).setColor(color).setUv(s.at[i + 2], s.at[i + 3]).setLight(LightTexture.FULL_BRIGHT);
            }
        }

        void draw() {
            if (b == null) return;
            MeshData mesh = b.build();
            if (mesh != null) type.draw(mesh);
            b = null;
            type = null;
        }
    }
}

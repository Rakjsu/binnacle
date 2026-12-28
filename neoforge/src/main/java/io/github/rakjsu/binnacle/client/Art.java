package io.github.rakjsu.binnacle.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.rakjsu.binnacle.Binnacle;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

/** The brass pieces the minimap and the world map share. */
final class Art {
    static final int CREAM = 0xfff0e2be, GOLD = 0xfffad680, DIM = 0xff969cac, NORTH = 0xfff46858;
    static final ResourceLocation INSTRUMENT = ResourceLocation.fromNamespaceAndPath(Binnacle.ID, "textures/gui/instrument.png");

    private Art() {}

    /** Stretchable boxes, in the order they sit on the texture sheet. */
    enum Box { ROW, ROW_LIT, BUTTON, BUTTON_LIT, BUTTON_OFF }

    static void box(Pieces p, Box box, float x, float y, float w, float h) { p.stretched(x, y, w, h, 400 + 18 * box.ordinal(), 100, 16, 3); }

    /** The riveted brass plate. */
    static void plate(Pieces p, float x, float y, float w, float h) { p.stretched(x, y, w, h, 400, 120, 32, 14); }

    static void rose(Pieces p, float x, float y) { p.piece(x, y, 59, 59, 400, 160, 59, 59); }

    /** The player arrow, to be drawn with other pieces. @param angle where they look, on the map: zero is south, as in the game */
    static void arrow(Pieces p, float x, float y, float angle, float half) {
        double a = Math.toRadians(angle + 180);
        float c = (float) Math.cos(a) * half, s = (float) Math.sin(a) * half;
        p.corner(x - c + s, y - s - c, 400, 0);
        p.corner(x - c - s, y - s + c, 400, 32);
        p.corner(x + c - s, y + s + c, 432, 32);
        p.corner(x + c + s, y + s - c, 432, 0);
    }

    /** A waypoint, centred on (x, y). */
    static void marker(Pieces p, float x, float y, int rgb) {
        p.piece(x - 5.5f, y - 5.5f, 11, 11, 400, 40, 11, 11);
        p.color = 0xff000000 | rgb;
        p.piece(x - 5.5f, y - 5.5f, 11, 11, 411, 40, 11, 11);
        p.color = -1;
    }

    /** The gold ring around a place someone sent. */
    static void ring(Pieces p, float x, float y) { p.piece(x - 9.5f, y - 9.5f, 19, 19, 440, 80, 19, 19); }

    /** A creature: outline, body and spot, in its egg colours. A hostile one has points and a red outline. */
    static void creature(Pieces p, float x, float y, boolean hostile, int base, int spot) {
        float v = hostile ? 70 : 60;
        p.piece(x - 4.5f, y - 4.5f, 9, 9, 424, v, 9, 9);
        p.color = 0xff000000 | base;
        p.piece(x - 4.5f, y - 4.5f, 9, 9, 433, v, 9, 9);
        p.color = 0xff000000 | spot;
        p.piece(x - 4.5f, y - 4.5f, 9, 9, 442, v, 9, 9);
        p.color = -1;
    }

    /** The chunk that is kept loaded. */
    static void star(Pieces p, float x, float y) { p.piece(x - 5.5f, y - 5.5f, 11, 11, 424, 80, 11, 11); }

    /** The small brass plaque, stretched in the middle. */
    static void plaque(Pieces p, float x, float y, float w, float h) { p.stretched(x, y, w, h, 400, 60, 16, 3); }

    /** A night-blue rectangle. */
    static void night(Pieces p, float x, float y, float w, float h) { p.piece(x, y, w, h, 402, 82, 4, 4); }

    /** Many pieces of the same sheet in a single call to the GPU. */
    static final class Pieces {
        private static final float UNIT = 1 / 512f;
        private final float moveX, moveY, moveZ, scaleX, scaleY;
        private final BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        private boolean any;
        int color = -1;

        /** The game GUI only moves and scales; the full math, corner by corner, made a new object each time. */
        Pieces(GuiGraphics g) {
            Matrix4f m = g.pose().last().pose();
            moveX = m.m30();
            moveY = m.m31();
            moveZ = m.m32();
            scaleX = m.m00();
            scaleY = m.m11();
        }

        void corner(float x, float y, float u, float v) {
            any = true;
            b.addVertex(x * scaleX + moveX, y * scaleY + moveY, moveZ).setUv(u * UNIT, v * UNIT).setColor(color);
        }

        void piece(float x, float y, float w, float h, float u, float v, float uw, float vh) {
            corner(x, y, u, v);
            corner(x, y + h, u, v + vh);
            corner(x + w, y + h, u + uw, v + vh);
            corner(x + w, y, u + uw, v);
        }

        void stretched(float x, float y, float w, float h, float u, float v, float size, float edge) {
            float[] xs = {x, x + edge, x + w - edge, x + w}, ys = {y, y + edge, y + h - edge, y + h}, cut = {0, edge, size - edge, size};
            for (int j = 0; j < 3; j++) for (int i = 0; i < 3; i++) piece(xs[i], ys[j], xs[i + 1] - xs[i], ys[j + 1] - ys[j], u + cut[i], v + cut[j], cut[i + 1] - cut[i], cut[j + 1] - cut[j]);
        }

        void draw() {
            if (!any) return;
            RenderSystem.setShaderTexture(0, INSTRUMENT);
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.enableBlend();
            BufferUploader.drawWithShader(b.buildOrThrow());
        }
    }
}

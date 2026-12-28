package io.github.rakjsu.binnacle.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.TextureUtil;
import java.nio.IntBuffer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.server.packs.resources.ResourceManager;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.system.MemoryUtil;

/** 512 x 512 dots on the GPU, replaced piece by piece. */
final class MapTexture extends AbstractTexture {
    static final int SIZE = 512;
    static final int BYTES = SIZE * SIZE * 4;
    /** A single bridge buffer for all: the GPU reads from here. */
    private static final IntBuffer BRIDGE = MemoryUtil.memAllocInt(SIZE * SIZE);

    private final int empty;
    private boolean smooth;

    /** @param empty the colour when there is nothing @param wraps past the edge it wraps around; if not, one side's edge would blend into the other's */
    MapTexture(boolean smooth, int empty, boolean wraps) {
        this.smooth = smooth;
        this.empty = empty;
        TextureUtil.prepareImage(getId(), SIZE, SIZE);
        setFilter(smooth, false);
        int edge = wraps ? GL11.GL_REPEAT : GL12.GL_CLAMP_TO_EDGE;
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, edge);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, edge);
        clear();
    }

    @Override public void load(ResourceManager manager) {}

    void upload(int x, int y, int w, int h, int[] pixels) {
        BRIDGE.clear();
        BRIDGE.put(pixels, 0, w * h);
        send(x, y, w, h);
    }

    /** Up close, each block is a sharp square; far away, they blend instead of flickering. */
    void smooth(boolean on) {
        if (on != smooth) setFilter(smooth = on, false);
    }

    void clear() {
        for (int i = 0; i < SIZE * SIZE; i++) BRIDGE.put(i, empty);
        send(0, 0, SIZE, SIZE);
    }

    private void send(int x, int y, int w, int h) {
        bind();
        GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4);
        GlStateManager._texSubImage2D(GL11.GL_TEXTURE_2D, 0, x, y, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, MemoryUtil.memAddress0(BRIDGE));
    }

    @Override public void close() { releaseId(); }
}

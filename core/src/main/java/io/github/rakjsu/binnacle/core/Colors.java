package io.github.rakjsu.binnacle.core;

import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** The color of each block and the tone of each biome. The game thread writes; the map thread reads, after being told through a queue. */
public final class Colors {
    public static final byte PLAIN = 0, GRASS = 1, FOLIAGE = 2, WATER = 3;
    private static final int UNKNOWN = 0x7f7f7f, WHITE = 0xffffff;

    /** What someone tried to paint without its color: block positive, biome negative. It comes from disk, and only the game thread knows the color. */
    public final Set<Integer> missing = ConcurrentHashMap.newKeySet();
    private volatile int[] blocks = new int[256], biomes = new int[64 * 3];

    /** @param tint what tints the block: nothing, or the biome's grass, foliage or water */
    public void block(int id, int rgb, byte tint) {
        int[] all = blocks;
        if (id >= all.length) all = Arrays.copyOf(all, Math.max(id + 1, all.length * 2));
        all[id] = 1 << 30 | tint << 24 | rgb & WHITE;
        blocks = all;
    }

    public void biome(int id, int grass, int foliage, int water) {
        int[] all = biomes;
        if (id * 3 + 2 >= all.length) all = Arrays.copyOf(all, Math.max(id * 3 + 3, all.length * 2));
        all[id * 3] = 1 << 30 | grass & WHITE;
        all[id * 3 + 1] = foliage & WHITE;
        all[id * 3 + 2] = water & WHITE;
        biomes = all;
    }

    public boolean knowsBlock(int id) { return id < blocks.length && blocks[id] != 0; }
    public boolean knowsBiome(int id) { return id * 3 < biomes.length && biomes[id * 3] != 0; }

    /** The resource pack changed: the colors are taken again. */
    public void forget() {
        blocks = new int[256];
        biomes = new int[64 * 3];
    }

    int of(int block, int biome) {
        int[] all = blocks;
        int c = block < all.length ? all[block] : 0;
        if (c == 0) {
            if (block != 0) missing.add(block);
            if (biome != 0 && !knowsBiome(biome)) missing.add(-biome);      // together, so all is solved in one batch
            return UNKNOWN;
        }
        int tint = c >> 24 & 3;
        if (tint == PLAIN) return c & WHITE;
        int[] tones = biomes;
        int t = WHITE;
        if (biome * 3 < tones.length && tones[biome * 3] != 0) t = tones[biome * 3 + tint - 1];
        else if (biome != 0) missing.add(-biome);
        return mul(c >> 16 & 255, t >> 16 & 255) << 16 | mul(c >> 8 & 255, t >> 8 & 255) << 8 | mul(c & 255, t & 255);
    }

    private static int mul(int a, int b) { return (a * b + 127) / 255; }
}

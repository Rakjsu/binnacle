package io.github.rakjsu.binnacle.core;

/** From columns to picture. Light comes from the northwest: a one block step already shows, a ten one does not blow out. */
public final class Shade {
    private static final int WIDE = 60;
    private static final int[] LIGHT = new int[WIDE * 2 + 1], TONE = new int[4096], DEEP = new int[Column.MAX_WATER + 1];

    static {
        for (int i = 0; i < LIGHT.length; i++) LIGHT[i] = (int) Math.round(256 * (1 + .24 * Math.tanh((i - WIDE) / 5.0 / 2.2)));
        for (int i = 0; i < TONE.length; i++) TONE[i] = (int) Math.round(256 * (.93 + .17 * Math.clamp((i - 2048 - 62) / 90.0, -.15, 1)));
        for (int i = 0; i < DEEP.length; i++) DEEP[i] = (int) Math.round(256 * Math.min(.92, .45 + .045 * i));
    }

    private Shade() {}

    /** The color of a column, with the water over it, before the light. */
    static int tint(long c, Colors colors) {
        int biome = Column.biome(c), water = Column.water(c), rgb = colors.of(Column.block(c), biome);
        if (water == 0) return rgb;
        int f = colors.of(Column.floor(c), biome), k = DEEP[water];
        return (rgb >> 16) * k + (f >> 16) * (256 - k) >> 8 << 16 | (rgb >> 8 & 255) * k + (f >> 8 & 255) * (256 - k) >> 8 << 8 | (rgb & 255) * k + (f & 255) * (256 - k) >> 8;
    }

    /** The light on a floor, from its neighbors to the north and west. In 256ths. */
    static int slope(int y, long north, long west) { return LIGHT[Math.clamp(step(y, north) * 3L + step(y, west) * 2L, -WIDE, WIDE) + WIDE]; }

    private static int step(int y, long other) { return Column.seen(other) ? y - Column.y(other) : 0; }

    /** Paints the piece starting at (x0, z0) of the region. Without the neighbor, edge relief copies the inside. @param out ABGR, row by row; what was never read stays transparent */
    public static void paint(Region r, Region north, Region west, int x0, int z0, int w, int h, Colors colors, int[] out) {
        paint(r.columns, north == null ? null : north.columns, west == null ? null : west.columns, Region.SIZE, 1, x0, z0, w, h, colors, out);
    }

    /** The whole small version. There a step is 4 blocks, and height steps are bigger: shading weighs less. */
    static void paint(Mini m, Colors colors, int[] out) { paint(m.columns, null, null, Mini.SIZE, 2, 0, 0, Mini.SIZE, Mini.SIZE, colors, out); }

    private static void paint(long[] r, long[] north, long[] west, int size, int soft, int x0, int z0, int w, int h, Colors colors, int[] out) {
        int last = size - 1;
        for (int z = z0, i = 0; z < z0 + h; z++) for (int x = x0; x < x0 + w; x++, i++) {
            int at = z * size + x;
            long c = r[at];
            if (!Column.seen(c)) { out[i] = 0; continue; }
            int biome = Column.biome(c), y = Column.y(c), water = Column.water(c), rgb = colors.of(Column.block(c), biome), light = TONE[y + 2048];
            int red = rgb >> 16, green = rgb >> 8 & 255, blue = rgb & 255;
            if (water > 0) {
                int f = colors.of(Column.floor(c), biome), k = DEEP[water];
                red = red * k + (f >> 16) * (256 - k) >> 8;
                green = green * k + (f >> 8 & 255) * (256 - k) >> 8;
                blue = blue * k + (f & 255) * (256 - k) >> 8;
            } else {
                int slope = (z > 0 ? step(y, r[at - size]) : north != null ? step(y, north[last * size + x]) : -step(y, r[at + size])) * 3
                    + (x > 0 ? step(y, r[at - 1]) : west != null ? step(y, west[at + last]) : -step(y, r[at + 1])) * 2;
                light = light * LIGHT[Math.clamp(slope / soft, -WIDE, WIDE) + WIDE] >> 8;
            }
            out[i] = 0xff000000 | Math.min(255, blue * light >> 8) << 16 | Math.min(255, green * light >> 8) << 8 | Math.min(255, red * light >> 8);
        }
    }
}

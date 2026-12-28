package io.github.rakjsu.binnacle.core;

/** A marked place. @param death the one at the last death, of which there is only one */
public record Waypoint(String name, int color, int x, int y, int z, String dimension, boolean visible, boolean death) {
    public static final int LONGEST = 40;
    /** The colors that can be picked. */
    public static final int[] COLORS = {0xe24a3a, 0xee8a32, 0xeeba3a, 0x7ec860, 0x3aa88a, 0x42a4dc, 0x5a6ee0, 0xa862d8, 0xe07ab4, 0xf0f0f4, 0x9a7a58, 0x5c6478};

    public Waypoint {
        name = name.strip();
        if (name.length() > LONGEST) name = name.substring(0, LONGEST);
        if (!name.isEmpty() && Character.isHighSurrogate(name.charAt(name.length() - 1))) name = name.substring(0, name.length() - 1);      // half an emoji
        color &= 0xffffff;
    }

    public Waypoint show(boolean on) { return new Waypoint(name, color, x, y, z, dimension, on, death); }

    public double distance(double px, double py, double pz) { return Math.sqrt((x + .5 - px) * (x + .5 - px) + (y - py) * (y - py) + (z + .5 - pz) * (z + .5 - pz)); }
}

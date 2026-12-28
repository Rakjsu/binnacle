package io.github.rakjsu.binnacle.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.rakjsu.binnacle.core.Waypoint;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.neoforge.common.Tags;
import org.joml.Matrix4f;

/** The instrument in the screen corner. */
public final class Minimap {
    private static final int BAND = 11, SEGMENTS = 32, MARGIN = 4;
    private static final float[] COS = new float[SEGMENTS + 1], SIN = new float[SEGMENTS + 1];
    /** Where the ring of each size starts on the texture sheet. */
    private static final int[] RING_AT = {0, 98, 228};

    static {
        for (int i = 0; i <= SEGMENTS; i++) {
            COS[i] = Mth.cos(Mth.TWO_PI * i / SEGMENTS);
            SIN[i] = Mth.sin(Mth.TWO_PI * i / SEGMENTS);
        }
    }

    // stored texts: rebuilding them every frame would be the biggest cost here
    private static final StillText[] letters = {new StillText(), new StillText(), new StillText(), new StillText()};
    private static final StillText place = new StillText(), biome = new StillText();
    private static boolean fresh = true;
    private static int px = Integer.MIN_VALUE, py, pz;
    private static Holder<Biome> lastBiome;
    private static boolean lastCave;
    private static int biomeTick;
    private static final int[] letterX = new int[4], letterY = new int[4];

    private static final boolean STATS = Boolean.getBoolean("binnacle.stats");
    /** Where each drawing stage ended, frame by frame: math, terrain, pieces, letters. */
    private static final long[][] PARTS = new long[4][4096];
    private record Face(Creatures.Spot who, float x, float y) {}
    private static final int CELL = 6, CELLS = 28;
    /** The frame in which each minimap cell got its last creature of each kind. */
    private static final int[] taken = new int[CELLS * CELLS * 3];
    private static final List<Face> faces = new ArrayList<>();

    private static final long[] TIMES = new long[4096];
    private static int frames;
    private static long began;

    private static void mark(int part) { if (STATS) PARTS[part][frames & TIMES.length - 1] = System.nanoTime() - began; }

    private Minimap() {}

    /** Where the free space of the minimap corner starts. */
    static int edge(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        Settings.Corner corner = Settings.CORNER.get();
        if (!Settings.MINIMAP.get()) return corner.bottom() ? g.guiHeight() - 24 : 1 + (corner == Settings.Corner.TOP_RIGHT ? effects(mc.player) : 0);
        int top = top(g, corner, mc.player);
        return corner.bottom() ? top : top + 2 * Settings.SIZE.get().radius + 2 + below();
    }

    /** The height of the plaques below the ring. */
    private static int below() { return (Settings.COORDINATES.get() ? 15 : 0) + (Settings.BIOME.get() ? 15 : 0); }

    private static int top(GuiGraphics g, Settings.Corner corner, LocalPlayer p) {
        int high = 2 * Settings.SIZE.get().radius + 2 + below();
        int top = corner.bottom() ? g.guiHeight() - high - MARGIN : MARGIN;
        return corner == Settings.Corner.TOP_RIGHT ? Math.max(0, Math.min(top + effects(p), g.guiHeight() - high)) : top;
    }

    public static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        MapSession session = MapSession.current();
        if (p == null || session == null || mc.options.hideGui || mc.screen instanceof MapScreen || !Settings.MINIMAP.get() || mc.getDebugOverlay().showDebugScreen()) return;
        long start = began = System.nanoTime();
        draw(g, mc, p, session, delta.getGameTimeDeltaPartialTick(true));
        TIMES[frames++ & TIMES.length - 1] = System.nanoTime() - start;
    }

    private static void draw(GuiGraphics g, Minecraft mc, LocalPlayer p, MapSession session, float part) {
        Settings.Size size = Settings.SIZE.get();
        Settings.Corner corner = Settings.CORNER.get();
        boolean showPlace = Settings.COORDINATES.get(), named = Settings.BIOME.get();
        int r = size.radius, side = 2 * r + 2;
        int left = corner.right() ? g.guiWidth() - side - MARGIN : MARGIN, top = top(g, corner, p);
        float cx = left + r + .5f, cy = top + r + .5f, inner = r - BAND + 1;
        double x = Mth.lerp(part, p.xo, p.getX()), z = Mth.lerp(part, p.zo, p.getZ());
        float yaw = p.getViewYRot(part), turn = Settings.ROTATE.get() ? 180 - yaw : 0;

        int blocks = Settings.ZOOMS[Settings.ZOOM.get()];
        int ring = RING_AT[size.ordinal()];
        RenderSystem.enableBlend();
        mark(0);
        terrain(g.pose().last().pose(), session.mini().id(inner * mc.getWindow().getGuiScale() < blocks), cx, cy, inner, x, z, blocks, turn);

        mark(1);
        Font font = mc.font;
        texts(p, font);
        int middle = left + side / 2, y0 = top + side + 1, y1 = showPlace ? y0 + 15 : y0;
        Art.Pieces over = new Art.Pieces(g);
        over.piece(left, top, side, side, ring, 0, side, side);
        for (int i = 0; i < 4; i++) {
            float a = (i * 90 - 90 + turn) * Mth.DEG_TO_RAD, at = r - 6.5f;
            letterX[i] = Math.round(cx + Mth.cos(a) * at - letters[i].wide / 2f);
            letterY[i] = Math.round(cy + Mth.sin(a) * at - 3.5f);
            Art.night(over, letterX[i] - 2, letterY[i] - 1, letters[i].wide + 3, 9);
            Art.night(over, letterX[i] - 1, letterY[i] - 2, letters[i].wide + 1, 11);
        }
        float c = Mth.cos(turn * Mth.DEG_TO_RAD), s = Mth.sin(turn * Mth.DEG_TO_RAD), per = inner / blocks;
        faces.clear();
        boolean cave = session.inCave();
        for (Creatures.Spot who : Creatures.all()) {
            if (cave && !Creatures.near(who, py)) continue;
            float dx = (float) (who.x(part) - x) * per, dz = (float) (who.z(part) - z) * per;
            if (dx * dx + dz * dz > (inner - 5) * (inner - 5)) continue;
            float ax = cx + dx * c - dz * s, ay = cy + dx * s + dz * c;
            if (crowded(who.kind(), ax - left, ay - top)) continue;
            Creatures.draw(over, who, ax, ay);
            if (who.kind() == Creatures.Kind.PLAYER && faces.size() < 16) faces.add(new Face(who, ax, ay));
        }
        if (!Marks.all().isEmpty()) {
            String here = Marks.here();
            float edge = r - 6.5f;
            for (Waypoint w : Marks.all()) {
                if (!w.visible() || !w.dimension().equals(here)) continue;
                float dx = (float) (w.x() + .5 - x) * per, dz = (float) (w.z() + .5 - z) * per, far = Mth.sqrt(dx * dx + dz * dz), k = far > inner - 5 ? edge / far : 1;
                Art.marker(over, cx + (dx * c - dz * s) * k, cy + (dx * s + dz * c) * k, w.color());       // too far: stays at the edge, pointing
            }
        }
        Art.arrow(over, cx, cy, yaw + turn, 6);
        int placeX = middle(g, middle, place.wide), biomeX = middle(g, middle, biome.wide);
        if (showPlace) Art.plaque(over, placeX, y0, place.wide + 11, 14);
        if (named) Art.plaque(over, biomeX, y1, biome.wide + 11, 14);
        over.draw();
        for (Face f : faces) Creatures.face(g, f.who, f.x, f.y);
        mark(2);

        // all the letters in a single call
        StillText.Batch words = new StillText.Batch(g.pose().last().pose());
        for (int i = 0; i < 4; i++) words.add(letters[i], letterX[i], letterY[i], i == 0 ? Art.NORTH : 0xffe8ce8e);
        if (showPlace) words.add(place, placeX + 6, y0 + 3, Art.CREAM);
        if (named) words.add(biome, biomeX + 6, y1 + 3, Art.CREAM);
        words.draw();
        mark(3);
    }

    /** On a crowded farm, one of each kind per cell is enough; all together would be a blur. */
    private static boolean crowded(Creatures.Kind kind, float x, float y) {
        int i = ((int) y / CELL * CELLS + (int) x / CELL) * 3 + kind.ordinal();
        if (kind == Creatures.Kind.PLAYER || i < 0 || i >= taken.length) return false;
        if (taken[i] == frames) return true;
        taken[i] = frames;
        return false;
    }

    private static int middle(GuiGraphics g, int middle, int wide) { return Mth.clamp(middle - (wide + 11) / 2, 2, g.guiWidth() - wide - 13); }

    /** Rebuilds only the text that changed. */
    private static void texts(LocalPlayer p, Font font) {
        if (fresh) {
            fresh = false;
            String[] sides = {"north", "east", "south", "west"};
            for (int i = 0; i < 4; i++) letters[i].set(font, I18n.get("binnacle.compass." + sides[i]));
        }
        int bx = p.getBlockX(), by = p.getBlockY(), bz = p.getBlockZ();
        if (bx != px || by != py || bz != pz) {
            px = bx; py = by; pz = bz;
            place.set(font, bx + "  " + by + "  " + bz);
        }
        if (p.tickCount == biomeTick) return;
        biomeTick = p.tickCount;
        Holder<Biome> here = p.level().getBiome(BlockPos.containing(p.getX(), p.getY(), p.getZ()));
        boolean cave = MapSession.current() != null && MapSession.current().inCave();
        if (here == lastBiome && cave == lastCave) return;
        lastBiome = here;
        lastCave = cave;
        // underground, only cave biomes say something about where one is
        if (cave && !here.is(Tags.Biomes.IS_UNDERGROUND) && !here.is(BiomeTags.IS_NETHER)) biome.set(font, I18n.get("binnacle.cave"));
        else biome.set(font, here.unwrapKey().map(k -> I18n.get(Util.makeDescriptionId("biome", k.location()))).orElse("?"));
    }

    /** Effect icons live in the same corner: the minimap moves down so it is not under them. */
    private static int effects(LocalPlayer p) {
        int down = 0;
        for (MobEffectInstance e : p.getActiveEffects()) if (e.showIcon()) down = Math.max(down, e.getEffect().value().isBeneficial() ? 26 : 52);
        return down;
    }

    /** A disc of triangles over the wrapping texture. */
    private static void terrain(Matrix4f m, int texture, float cx, float cy, float r, double x, double z, int blocks, float turn) {
        RenderSystem.setShaderTexture(0, texture);
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        float u = (float) (Mth.positiveModulo(x, 512) / 512), v = (float) (Mth.positiveModulo(z, 512) / 512), k = blocks / 512f;
        float c = Mth.cos(-turn * Mth.DEG_TO_RAD) * k, s = Mth.sin(-turn * Mth.DEG_TO_RAD) * k;
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_TEX);
        b.addVertex(m, cx, cy, 0).setUv(u, v);
        for (int i = SEGMENTS; i >= 0; i--) b.addVertex(m, cx + COS[i] * r, cy + SIN[i] * r, 0).setUv(u + COS[i] * c - SIN[i] * s, v + COS[i] * s + SIN[i] * c);
        BufferUploader.drawWithShader(b.buildOrThrow());
    }

    /** Language or textures changed. */
    static void forgetTexts() {
        Sharing.words();
        fresh = true;
        px = Integer.MIN_VALUE;
        lastBiome = null;
    }

    public static String stats() {
        int n = Math.min(frames, TIMES.length);
        if (n == 0) return "minimap: no frames";
        long[] t = Arrays.copyOf(TIMES, n);
        Arrays.sort(t);
        StringBuilder parts = new StringBuilder();
        for (long[] all : PARTS) {
            long[] p = Arrays.copyOf(all, n);
            Arrays.sort(p);
            parts.append(String.format(Locale.ROOT, " %.3f", p[n / 2] / 1e6));
        }
        return String.format(Locale.ROOT, "minimap: %.3f ms per frame at median, %.3f at 99%%, %d frames; math, terrain, pieces and letters by%s", t[n / 2] / 1e6, t[(int) (n * .99)] / 1e6, frames, parts);
    }

    /** For tests: count again from here on. */
    public static void measureAgain() {
        frames = 0;
        Arrays.fill(taken, -1);
    }

    public static double median() {
        int n = Math.min(frames, TIMES.length);
        long[] t = Arrays.copyOf(TIMES, n);
        Arrays.sort(t);
        return n == 0 ? 0 : t[n / 2] / 1e6;
    }
}

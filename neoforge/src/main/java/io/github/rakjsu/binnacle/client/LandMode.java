package io.github.rakjsu.binnacle.client;

import io.github.rakjsu.binnacle.core.land.Land;
import io.github.rakjsu.binnacle.land.LandNet;
import io.github.rakjsu.binnacle.land.LandView;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** The world map's Land mode: the chunk grid, the painting and the text over it. */
final class LandMode {
    private static final int MINE = 0xfad680, OPEN = 0x7ec860, OTHERS = 0x5c96e2, MOST = 240;

    private final MapScreen map;
    /** What is being painted now, and the chunks the pointer has passed over. */
    private LandNet.Paint paint;
    private final Set<Long> stroke = new LinkedHashSet<>();
    private double lastX, lastY;

    LandMode(MapScreen map) {
        this.map = map;
        LandView.leave();
        LandNet.send(new LandNet.Watch(true));
    }

    void close() {
        if (Minecraft.getInstance().getConnection() != null) LandNet.send(new LandNet.Watch(false));
        LandView.leave();
    }

    // --- painting

    boolean press(double x, double y, int button) {
        if (button > 1) return false;
        boolean load = Screen.hasShiftDown();
        paint = button == 0 ? load ? LandNet.Paint.LOAD : LandNet.Paint.CLAIM : load ? LandNet.Paint.UNLOAD : LandNet.Paint.RELEASE;
        stroke.clear();
        add(lastX = x, lastY = y);
        return true;
    }

    /** A fast drag makes the pointer skip several chunks: fill the path. */
    boolean drag(double x, double y) {
        if (paint == null) return false;
        double chunk = Math.max(1, map.screenX(16) - map.screenX(0));
        int steps = Mth.ceil(Math.max(Math.abs(x - lastX), Math.abs(y - lastY)) / chunk * 2);
        for (int i = 1; i <= steps; i++) add(lastX + (x - lastX) * i / steps, lastY + (y - lastY) * i / steps);
        lastX = x;
        lastY = y;
        if (stroke.size() >= MOST) send();
        return true;
    }

    void release() {
        send();
        paint = null;
    }

    private void add(double x, double y) { if (map.onMap(x, y)) stroke.add(Land.key(Mth.floor(map.blockX(x)) >> 4, Mth.floor(map.blockZ(y)) >> 4)); }

    private void send() {
        if (paint != null) {
            long[] all = stroke.stream().mapToLong(Long::longValue).toArray();
            // one gesture, zoomed out, crosses hundreds of chunks; the message has a limit
            for (int i = 0; i < all.length; i += MOST) LandNet.send(new LandNet.Stroke(paint.ordinal(), Arrays.copyOfRange(all, i, Math.min(all.length, i + MOST))));
        }
        stroke.clear();
    }

    // --- showing

    private static boolean mine(LandView.Plot p) {
        LandView.Person who = LandView.PEOPLE.get(p.who());
        return who != null && who.id().equals(Minecraft.getInstance().getUser().getProfileId()) || who != null && Minecraft.getInstance().player != null && who.id().equals(Minecraft.getInstance().player.getUUID());
    }

    void draw(GuiGraphics g) {
        int cx0 = Mth.floor(map.blockX(map.x0)) >> 4, cx1 = Mth.floor(map.blockX(map.x1)) >> 4, cz0 = Mth.floor(map.blockZ(map.y0)) >> 4, cz1 = Mth.floor(map.blockZ(map.y1)) >> 4;
        double chunk = map.screenX(16) - map.screenX(0);
        g.drawManaged(() -> {
            if (chunk >= 6) {
                for (int cx = cx0; cx <= cx1 + 1; cx++) line(g, px(cx), map.y0, px(cx) + 1, map.y1, 0x24ffffff);
                for (int cz = cz0; cz <= cz1 + 1; cz++) line(g, map.x0, py(cz), map.x1, py(cz) + 1, 0x24ffffff);
            }
            // few lands in view or many: loop over whichever is smaller
            if ((long) (cx1 - cx0 + 1) * (cz1 - cz0 + 1) < LandView.PLOTS.size()) {
                for (int cz = cz0; cz <= cz1; cz++) for (int cx = cx0; cx <= cx1; cx++) plot(g, cx, cz, LandView.at(cx, cz));
            } else for (var e : LandView.PLOTS.entrySet()) {
                int cx = Land.x(e.getKey()), cz = Land.z(e.getKey());
                if (cx >= cx0 && cx <= cx1 && cz >= cz0 && cz <= cz1) plot(g, cx, cz, e.getValue());
            }
            int wash = paint == null ? 0 : paint == LandNet.Paint.CLAIM ? 0x70fad680 : paint == LandNet.Paint.LOAD ? 0x80fff6d6 : 0x70f46858;
            for (long key : stroke) line(g, px(Land.x(key)), py(Land.z(key)), px(Land.x(key) + 1), py(Land.z(key) + 1), wash);
        });
        Art.Pieces stars = new Art.Pieces(g);
        if (chunk >= 8) for (var e : LandView.PLOTS.entrySet()) if (e.getValue().loaded()) {
            float x = (float) map.screenX(Land.x(e.getKey()) * 16 + 8.0), y = (float) map.screenY(Land.z(e.getKey()) * 16 + 8.0);
            if (map.onMap(x, y)) Art.star(stars, x, y);
        }
        stars.draw();
    }

    private int px(int cx) { return (int) Math.round(map.screenX(cx * 16.0)); }
    private int py(int cz) { return (int) Math.round(map.screenY(cz * 16.0)); }

    private void line(GuiGraphics g, int x0, int y0, int x1, int y1, int color) { g.fill(Math.max(x0, map.x0), Math.max(y0, map.y0), Math.min(x1, map.x1), Math.min(y1, map.y1), color); }

    /** An owned chunk: a colour veil, and a border only where the owner changes. */
    private void plot(GuiGraphics g, int cx, int cz, LandView.Plot p) {
        if (p == null) return;
        int rgb = mine(p) ? MINE : LandView.mine.friends().contains(name(p)) ? OPEN : OTHERS, x0 = px(cx), y0 = py(cz), x1 = px(cx + 1), y1 = py(cz + 1), edge = 0xff000000 | rgb;
        g.fill(x0, y0, x1, y1, 0x40000000 | rgb);
        if (differs(cx, cz - 1, p)) line(g, x0, y0, x1, y0 + 1, edge);
        if (differs(cx, cz + 1, p)) line(g, x0, y1 - 1, x1, y1, edge);
        if (differs(cx - 1, cz, p)) line(g, x0, y0, x0 + 1, y1, edge);
        if (differs(cx + 1, cz, p)) line(g, x1 - 1, y0, x1, y1, edge);
    }

    private static boolean differs(int cx, int cz, LandView.Plot p) {
        LandView.Plot o = LandView.at(cx, cz);
        return o == null || o.who() != p.who();
    }

    private static String name(LandView.Plot p) {
        LandView.Person who = LandView.PEOPLE.get(p.who());
        return who == null ? "?" : who.name();
    }

    /** The counter on top, the server note and the owner's name by the pointer. */
    void words(GuiGraphics g, Font font, int mouseX, int mouseY) {
        LandNet.Mine m = LandView.mine;
        plaque(g, font, LandView.ready ? Component.translatable("binnacle.land.count", m.claims(), m.mostClaims(), m.loads(), m.mostLoads()) : Component.translatable("binnacle.land.asking"), map.x0 + 4, map.y0 + 21, Art.CREAM);
        if (m.note() != LandNet.Note.NONE && System.currentTimeMillis() < LandView.noteUntil) plaque(g, font, Component.translatable("binnacle.land.note." + m.note().name().toLowerCase(java.util.Locale.ROOT), m.reach()), map.x0 + 4, map.y0 + 38, Art.NORTH);
        if (!map.onMap(mouseX, mouseY)) return;
        LandView.Plot p = LandView.at(Mth.floor(map.blockX(mouseX)) >> 4, Mth.floor(map.blockZ(mouseY)) >> 4);
        if (p == null) return;
        Component text = Component.translatable("binnacle.land.of", name(p));
        plaque(g, font, text, Mth.clamp(mouseX + 8, map.x0 + 2, map.x1 - font.width(text) - 13), Mth.clamp(mouseY - 16, map.y0 + 2, map.y1 - 16), Art.GOLD);
    }

    private static void plaque(GuiGraphics g, Font font, Component text, int x, int y, int color) {
        Art.Pieces p = new Art.Pieces(g);
        Art.plaque(p, x, y, font.width(text) + 11, 14);
        p.draw();
        g.drawString(font, text, x + 6, y + 3, color, false);
    }
}

package io.github.rakjsu.binnacle.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.rakjsu.binnacle.Binnacle;
import io.github.rakjsu.binnacle.core.Atlas;
import io.github.rakjsu.binnacle.core.Labels;
import io.github.rakjsu.binnacle.core.Offers;
import io.github.rakjsu.binnacle.core.Tiles;
import io.github.rakjsu.binnacle.core.Waypoint;
import io.github.rakjsu.binnacle.land.LandNet;
import io.github.rakjsu.binnacle.land.LandView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/** The world map: the larger brass plate is the map; the smaller one, the waypoint list. */
public final class MapScreen extends Screen {
    /** Blocks per screen dot: from very near to very far. */
    private static final double NEAREST = 1 / 12.0, FARTHEST = 16, CROWD = 1.5;
    private static final int GAP = 5, FRAME = 16, SIDE = 122;
    private static double lastScale = .5;

    final MapSession session;
    private TileCache tiles;
    /** Set while the player is editing land. */
    private LandMode land;
    private EditBox friend;
    private static final String[] HOW = {"paint", "erase", "keep", "pan"};
    private int howLines;
    /** The dimension on the map, and its pictures when it is not the player's. */
    private String shown = Marks.here();
    private Atlas away;
    private DimensionBar bar;
    /** The block at the map centre, and how many blocks fit in one real screen dot. */
    double centerX, centerZ, scale = lastScale;
    private boolean follow = true, dragging;
    int x0, y0, x1, y1;
    /** The caves instead of the surface, and at what height. */
    private boolean cave, sounding, pickedHeight;
    private int chosen;
    private int[] depths = {};
    private long askedDepths;
    private final long[] times = new long[1024];
    private int frames;

    public MapScreen(MapSession session) {
        super(Component.translatable("binnacle.map"));
        this.session = session;
        cave = session.inCave();
    }

    /** Also on return from another screen: while that one is open, the tiles take no GPU memory. */
    @Override public void added() {
        openTiles();
    }

    private void openTiles() {
        if (tiles != null) tiles.close();
        tiles = new TileCache(session, cave, () -> {
            int h = chosen;
            Atlas other = away;
            return other != null ? a -> other.tiles : cave ? a -> session.caves().at(h) : a -> a.tiles;
        });
        session.open(away == null ? tiles : null, cave);        // what changes around the player is of no use to another dimension
    }

    /** Looks at a dimension, at this spot or, without one, at the place that matches the current one. */
    private void show(String dimension, double[] at) {
        if (!dimension.equals(shown)) {
            double from = Dimensions.worth(shown), to = Dimensions.worth(dimension), x = centerX, z = centerZ;
            shown = dimension;
            away = dimension.equals(Marks.here()) ? null : session.elsewhere(dimension);
            cave = away == null && session.inCave();
            pickedHeight = false;
            openTiles();
            rebuildWidgets();
            if (at == null) {
                follow = away == null;
                if (away != null && from > 0 && to > 0) goTo(x * from / to, z * from / to);
                else if (away != null && !marks().isEmpty()) goTo(marks().getFirst().x() + .5, marks().getFirst().z() + .5);
                else if (away != null) {
                    goTo(0, 0);
                    session.known(dimension, away).thenAcceptAsync(p -> { if (p != null && dimension.equals(shown) && centerX == 0 && centerZ == 0) goTo(p[0], p[1]); }, minecraft);
                }
            }
        }
        if (at != null) goTo(at[0], at[1]);
    }

    /** Opens the map right where a waypoint is, in its dimension. */
    static void openAt(Waypoint w) {
        if (MapSession.current() == null || w == null) return;
        MapScreen map = new MapScreen(MapSession.current());
        Minecraft.getInstance().setScreen(map);
        if (map.cave) map.cave(false);      // the place may be far from the cave the player is in
        map.show(w.dimension(), new double[] {w.x() + .5, w.z() + .5});
    }

    private void cave(boolean on) {
        cave = on;
        pickedHeight = false;
        openTiles();
        rebuildWidgets();
    }

    private static boolean cavesAllowed() { return Settings.CAVES.get() && LandView.caves; }

    // --- the sounding line: a ruler of heights at the right of the map
    private int low() { return minecraft.level.getMinBuildHeight(); }
    /** Goes up with whoever explores a mountain. */
    private int high() {
        int top = minecraft.level.getMaxBuildHeight();
        return minecraft.level.dimensionType().hasCeiling() ? Math.min(top, low() + 256) : Math.max(low() + 16, Math.min(top, Math.max(144, highest + 24)));
    }

    private int highest;
    private int lineTop() { return y0 + 12; }
    private int lineBottom() { return y1 - 34; }
    private double lineY(double h) { return lineTop() + (high() - h) * (lineBottom() - lineTop()) / (double) (high() - low()); }
    private boolean onLine(double x, double y) { return cave && x >= x1 - 24 && x < x1 - 4 && y >= lineTop() - 6 && y <= lineBottom() + 6; }

    private void height(int h) {
        h = Mth.clamp(h, low(), high());
        pickedHeight = true;
        if (h == chosen) return;
        chosen = h;
        tiles.again();
    }

    private void line(GuiGraphics g) {
        if (System.currentTimeMillis() - askedDepths > 1000) {
            askedDepths = System.currentTimeMillis();
            int ax = Mth.floor(blockX(x0)), az = Mth.floor(blockZ(y0)), bx = Mth.floor(blockX(x1)), bz = Mth.floor(blockZ(y1)), from = low(), steps = (high() - from) / 4;
            session.askCaves(c -> c.depths(ax, az, bx, bz, from, steps)).thenAcceptAsync(d -> depths = d, minecraft);
        }
        int x = x1 - 16, a = lineTop(), b = lineBottom(), most = 1, y = (int) Math.round(lineY(chosen));
        for (int d : depths) most = Math.max(most, d);
        Component words = Component.translatable("binnacle.map.height", chosen);
        int wide = font.width(words) + 11;
        Art.Pieces back = new Art.Pieces(g);
        Art.plaque(back, x - 7, a - 6, 18, b - a + 12);
        back.draw();
        int top = most;
        g.drawManaged(() -> {
            g.fill(x, a, x + 1, b, 0xffbe9248);
            g.fill(x + 1, a, x + 2, b, 0xff64401a);
            for (int h = -Math.floorDiv(-low(), 16) * 16; h <= high(); h += 16) {
                int at = (int) Math.round(lineY(h));
                g.fill(x - 4, at, x - 1, at + 1, h % 64 == 0 ? Art.CREAM : 0xff5c647a);
            }
            for (int i = 0; i < depths.length; i++) if (depths[i] > 0) {
                int at = (int) Math.round(lineY(low() + i * 4 + 2));
                g.fill(x + 3, at, x + 4 + Math.min(5, 1 + 6 * depths[i] / top), at + 1, 0xff78aad2);
            }
        });
        Art.Pieces knob = new Art.Pieces(g);
        Art.box(knob, sounding ? Art.Box.BUTTON_LIT : Art.Box.BUTTON, x - 5, y - 4, 13, 8);
        Art.plaque(knob, x - 10 - wide, y - 7, wide, 14);
        knob.draw();
        g.drawString(font, words, x - 4 - wide, y - 4, Art.GOLD, false);
    }

    @Override public boolean isPauseScreen() { return false; }

    /** Otherwise the game would focus the first button, and Enter would press it instead of answering what was picked. */
    @Override protected void setInitialFocus() {}

    @Override protected void init() {
        x0 = GAP + FRAME;
        y0 = GAP + FRAME;
        x1 = width - SIDE - 2 * GAP - FRAME;
        y1 = height - GAP - FRAME;
        addRenderableWidget(new BrassButton(x1 - 38, y1 - 18, 15, 14, Component.literal("-"), b -> zoom(1, (x0 + x1) / 2.0, (y0 + y1) / 2.0)));
        addRenderableWidget(new BrassButton(x1 - 19, y1 - 18, 15, 14, Component.literal("+"), b -> zoom(-1, (x0 + x1) / 2.0, (y0 + y1) / 2.0)));
        int right = width - GAP - 10, left = width - SIDE - GAP + 10;
        int y = height - GAP - (tall() ? 82 : 12) - 18;
        bar = null;
        if (land != null) {
            landButtons(left, right, y);
            return;
        }
        List<String> all = Dimensions.onMap(session, shown);
        var names = Dimensions.names(all);
        if (all.size() > 1) bar = new DimensionBar(this::addRenderableWidget, x0 + 4, y0 + 4, Math.min(140, x1 - x0 - 40), y1 - 24, all.stream().map(d -> new DimensionBar.Item(d, names.get(d), -1)).toList(), shown, place(), d -> {
            picked = null;
            scroll = 0;
            int button = children().indexOf(getFocused());
            show(d, null);
            if (button >= 0) setFocused(children().get(button));        // going on with the keyboard
        });
        addRenderableWidget(new BrassButton(left, y, right - left, 16, Component.translatable("binnacle.map.settings"), b -> ModList.get().getModContainerById(Binnacle.ID).ifPresent(m -> minecraft.setScreen(new ConfigurationScreen(m, this)))));
        addRenderableWidget(new BrassButton(left, y - 19, right - left, 16, Component.translatable("binnacle.map.center"), b -> home()));
        addRenderableWidget(new BrassButton(left, y - 38, right - left, 16, Component.translatable("binnacle.map.new"), b -> {
            LocalPlayer p = minecraft.player;
            if (away != null) create((x0 + x1) / 2.0, (y0 + y1) / 2.0);       // the player is not there: the middle of the map
            else minecraft.setScreen(new WaypointScreen(this, null, Marks.fresh(p.getBlockX(), p.getBlockY(), p.getBlockZ())));
        }));
        int next = y - 57;
        if (cavesAllowed() && away == null) {
            addRenderableWidget(new BrassButton(left, next, right - left, 16, Component.translatable(cave ? "binnacle.map.surface" : "binnacle.map.caves"), b -> cave(!cave)));
            next -= 19;
        }
        if (LandView.on && away == null) {
            addRenderableWidget(new BrassButton(left, next, right - left, 16, Component.translatable("binnacle.land"), b -> land(true)));
            next -= 19;
        }
        listTop = GAP + 28;
        listBottom = next + 15;
    }

    private void home() {
        if (away != null) show(Marks.here(), null);
        follow = true;
        pickedHeight = false;
    }

    private String fit(String text, int wide) { return DimensionBar.fit(font, text, wide); }

    private void land(boolean on) {
        if (land != null) land.close();
        if (on && cave) {
            cave = false;
            openTiles();
        }
        land = on ? new LandMode(this) : null;
        rebuildWidgets();
    }

    private void landButtons(int left, int right, int y) {
        int lines = 0;
        for (String k : HOW) lines += font.split(Component.translatable("binnacle.land.how." + k), SIDE - 22).size();
        howLines = tall() ? lines : 0;      // in a short window, the friend list needs the room
        listTop = GAP + 27 + 9 * howLines + 14;
        listBottom = y - 63;
        String typed = friend == null ? "" : friend.getValue();
        friend = addRenderableWidget(new EditBox(font, left + 5, y - 52, right - left - 10, 10, Component.translatable("binnacle.land.friend_name")));
        friend.setBordered(false);
        friend.setMaxLength(16);
        friend.setTextColor(Art.CREAM);
        friend.setHint(Component.translatable("binnacle.land.friend_name").withColor(0x969cac));
        friend.setValue(typed);
        addRenderableWidget(new BrassButton(left, y - 38, right - left, 16, Component.translatable("binnacle.land.add_friend"), b -> addFriend()));
        addRenderableWidget(new BrassButton(left, y - 19, right - left, 16, doors(), b -> LandNet.send(new LandNet.Doors(!LandView.mine.open()))));
        addRenderableWidget(new BrassButton(left, y, right - left, 16, Component.translatable("binnacle.land.back"), b -> land(false)));
    }

    private static Component doors() { return Component.translatable(LandView.mine.open() ? "binnacle.land.doors_open" : "binnacle.land.doors_closed"); }

    private void addFriend() {
        if (friend.getValue().isBlank()) return;
        LandNet.send(new LandNet.Friend(friend.getValue(), true));
        friend.setValue("");
    }

    /** The right plate in Land mode: how to use it, and the friend list. */
    private void landSide(GuiGraphics g, int mouseX, int mouseY) {
        int left = width - SIDE - GAP, middle = left + SIDE / 2;
        for (var w : children()) if (w instanceof BrassButton b && b.getY() == height - GAP - (tall() ? 82 : 12) - 37) b.setMessage(doors());
        Component title = Component.translatable("binnacle.land");
        g.drawString(font, title, middle - font.width(title) / 2, GAP + 11, Art.GOLD, false);
        g.fill(left + 20, GAP + 22, left + SIDE - 20, GAP + 23, 0xff64401a);
        int y = GAP + 27;
        if (howLines > 0) for (String k : HOW) for (var l : font.split(Component.translatable("binnacle.land.how." + k), SIDE - 22)) {
            g.drawString(font, l, left + 11, y, Art.DIM, false);
            y += 9;
        }
        g.drawString(font, Component.translatable("binnacle.land.friends"), left + 11, listTop - 11, Art.GOLD, false);
        List<String> all = LandView.mine.friends();
        scroll = Mth.clamp(scroll, 0, Math.max(0, all.size() * 17 - (listBottom - listTop)));
        g.enableScissor(left, listTop, left + SIDE, listBottom);
        Art.Pieces rows = new Art.Pieces(g);
        for (int i = 0; i < all.size(); i++) Art.box(rows, i == friendRow(mouseX, mouseY) ? Art.Box.ROW_LIT : Art.Box.ROW, left + 10, listTop + i * 17 - scroll, SIDE - 20, 15);
        rows.draw();
        for (int i = 0; i < all.size(); i++) {
            g.drawString(font, fit(all.get(i), SIDE - 42), left + 15, listTop + i * 17 - scroll + 4, Art.CREAM, false);
            g.drawString(font, "x", left + SIDE - 19, listTop + i * 17 - scroll + 3, Art.NORTH, false);
        }
        g.disableScissor();
        Art.Pieces box = new Art.Pieces(g);
        Art.box(box, Art.Box.ROW, left + 10, friend.getY() - 4, SIDE - 20, 15);
        box.draw();
    }

    private int friendRow(double x, double y) {
        if (x < width - SIDE - GAP + 10 || x >= width - GAP - 10 || y < listTop || y >= listBottom) return -1;
        int i = (int) (y - listTop + scroll) / 17;
        return i < LandView.mine.friends().size() ? i : -1;
    }

    /** Room for the compass rose? In a small window, the list needs the space. */
    private boolean tall() { return height >= 300; }

    @Override public void removed() {
        if (land != null) land.close();
        land = null;
        lastScale = scale;
        session.open(null, false);
        tiles.close();
        tiles = null;
    }

    private double gui() { return minecraft.getWindow().getGuiScale(); }
    double blockX(double mouseX) { return centerX + (mouseX - (x0 + x1) / 2.0) * gui() * scale; }
    double blockZ(double mouseY) { return centerZ + (mouseY - (y0 + y1) / 2.0) * gui() * scale; }
    double screenX(double blockX) { return (x0 + x1) / 2.0 + (blockX - centerX) / scale / gui(); }
    double screenY(double blockZ) { return (y0 + y1) / 2.0 + (blockZ - centerZ) / scale / gui(); }
    boolean onMap(double x, double y) { return x >= x0 && x < x1 && y >= y0 && y < y1; }

    void goTo(double x, double z) {
        follow = false;
        centerX = x;
        centerZ = z;
    }

    /** The block under the pointer stays under it. */
    private void zoom(double notches, double mouseX, double mouseY) {
        double bx = blockX(mouseX), bz = blockZ(mouseY);
        scale = Mth.clamp(scale * Math.pow(1.35, notches), NEAREST, FARTHEST);
        if (follow && away == null) return;
        centerX += bx - blockX(mouseX);
        centerZ += bz - blockZ(mouseY);
    }

    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float part) {
        g.fill(0, 0, width, height, 0xff0a0e18);
        Art.Pieces p = new Art.Pieces(g);
        Art.plate(p, GAP, GAP, x1 + FRAME - GAP, height - 2 * GAP);
        Art.plate(p, width - SIDE - GAP, GAP, SIDE, height - 2 * GAP);
        if (tall()) Art.rose(p, width - GAP - SIDE / 2 - 29, height - GAP - 74);
        p.draw();
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float part) {
        LocalPlayer p = minecraft.player;
        if (p == null || MapSession.current() != session) {       // changed dimension with the map open
            onClose();
            return;
        }
        long start = System.nanoTime();
        boolean list = bar != null && bar.open();
        int pointerX = mouseX, pointerY = mouseY;
        if (list) mouseX = mouseY = -1;      // the open list covers what is below
        double px = Mth.lerp(part, p.xo, p.getX()), pz = Mth.lerp(part, p.zo, p.getZ());
        if (follow && away == null) {
            centerX = px;
            centerZ = pz;
        }
        if (cave && !cavesAllowed()) cave(false);
        highest = Math.max(highest, p.getBlockY());
        if (cave && !pickedHeight) {
            int want = Mth.clamp(p.getBlockY() - 1, low(), high());
            if (want != chosen && (frames == 0 || Math.abs(want - chosen) >= 3)) {
                chosen = want;
                tiles.again();
            }
        }
        renderBackground(g, mouseX, mouseY, part);
        g.fill(x0 - 1, y0 - 1, x1 + 1, y1 + 1, 0xffbe9248);
        g.fill(x0, y0, x1, y1, 0xff0d121f);
        ruler(g);
        g.enableScissor(x0, y0, x1, y1);
        tiles.frame();
        terrain(g);
        if (land != null) land.draw(g);
        Art.Pieces over = new Art.Pieces(g);
        if (land == null && away == null) creatures(over, part);
        double ax = screenX(px), ay = screenY(pz);
        if (away == null) Art.arrow(over, (float) Mth.clamp(ax, x0 + 5, x1 - 5), (float) Mth.clamp(ay, y0 + 5, y1 - 5), p.getViewYRot(part), 6);
        labels(over, mouseX, mouseY);
        over.draw();
        if (land == null && away == null && scale <= CROWD) for (Creatures.Spot who : Creatures.all()) if (who.kind() == Creatures.Kind.PLAYER && (!cave || Creatures.near(who, chosen))) {
            float fx = (float) screenX(who.x(part)), fy = (float) screenY(who.z(part));
            if (onMap(fx, fy)) Creatures.face(g, who, fx, fy);
        }
        texts(g, mouseX, mouseY);
        if (cave) line(g);
        if (land != null) land.words(g, font, mouseX, mouseY);
        g.disableScissor();
        side(g, mouseX, mouseY);
        for (var w : renderables) w.render(g, mouseX, mouseY, part);
        String cut = bar == null ? null : bar.draw(g, pointerX, pointerY);
        if (cut != null) g.renderTooltip(font, Component.literal(cut), pointerX, pointerY);
        times[frames++ & times.length - 1] = System.nanoTime() - start;
    }

    /** Ruler around the map: each long mark is worth 100 dots. */
    private void ruler(GuiGraphics g) {
        g.drawManaged(() -> {
            for (int i = 0, x = x0; x < x1; i++, x += 6) {
                int n = i % 5 == 0 ? 4 : 2, c = i % 5 == 0 ? 0xffd6b66e : 0xff5c647a;
                g.fill(x, y0 - 2 - n, x + 1, y0 - 2, c);
                g.fill(x, y1 + 2, x + 1, y1 + 2 + n, c);
            }
            for (int i = 0, y = y0; y < y1; i++, y += 6) {
                int n = i % 5 == 0 ? 4 : 2, c = i % 5 == 0 ? 0xffd6b66e : 0xff5c647a;
                g.fill(x0 - 2 - n, y, x0 - 2, y + 1, c);
                g.fill(x1 + 2, y, x1 + 2 + n, y + 1, c);
            }
        });
    }

    private void terrain(GuiGraphics g) {
        // one tile dot per screen dot, or a bit finer; on a huge screen, go up a level to fit in memory
        int level = Mth.clamp(Mth.floor(Math.log(scale * 1.0001) / Math.log(2)), 0, Tiles.LEVELS - 1);
        double wide = (x1 - x0) * gui() * scale, high = (y1 - y0) * gui() * scale;
        while (level < Tiles.LEVELS - 1 && (wide / (512 << level) + 2) * (high / (512 << level) + 2) > TileCache.MAX - 6) level++;
        RenderSystem.enableBlend();
        for (int l = Math.min(Tiles.LEVELS - 1, level + 1); l > level; l--) layer(g, l, false);       // until the right one arrives, the level above will do
        layer(g, level, true);
    }

    private void layer(GuiGraphics g, int level, boolean want) {
        int size = 512 << level;
        int tx0 = Mth.floor(blockX(x0) / size), tx1 = Mth.floor(blockX(x1) / size), tz0 = Mth.floor(blockZ(y0) / size), tz1 = Mth.floor(blockZ(y1) / size);
        int mx = Mth.floor(centerX / size), mz = Mth.floor(centerZ / size), rings = Math.max(Math.max(tx1 - mx, mx - tx0), Math.max(tz1 - mz, mz - tz0));
        boolean smooth = scale > 1 << level || scale > 1;
        Matrix4f m = g.pose().last().pose();
        for (int ring = 0; ring <= rings; ring++)       // from the middle out, in the order one looks
            for (int tz = Math.max(tz0, mz - ring); tz <= Math.min(tz1, mz + ring); tz++) for (int tx = Math.max(tx0, mx - ring); tx <= Math.min(tx1, mx + ring); tx++) {
                if (Math.max(Math.abs(tx - mx), Math.abs(tz - mz)) != ring) continue;
                int id = tiles.texture(level, tx, tz, smooth, want);
                if (id == 0) continue;
                float ax = (float) screenX((double) tx * size), ay = (float) screenY((double) tz * size), bx = (float) screenX((tx + 1.0) * size), by = (float) screenY((tz + 1.0) * size);
                RenderSystem.setShaderTexture(0, id);
                RenderSystem.setShader(GameRenderer::getPositionTexShader);
                BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
                b.addVertex(m, ax, ay, 0).setUv(0, 0);
                b.addVertex(m, ax, by, 0).setUv(0, 1);
                b.addVertex(m, bx, by, 0).setUv(1, 1);
                b.addVertex(m, bx, ay, 0).setUv(1, 0);
                BufferUploader.drawWithShader(b.buildOrThrow());
            }
    }

    /** The waypoints of the dimension on the map, in list order. */
    private List<Waypoint> marks() {
        String here = shown;
        return Marks.all().stream().filter(w -> w.dimension().equals(here)).toList();
    }

    private static final int ROW = 24;
    private int listTop, listBottom, scroll;

    // --- places others sent, above the player's own
    private static final int CARD = 54, HEAD = 12;

    private static int offersHigh() { return Sharing.offers().isEmpty() ? 0 : 2 * HEAD + Sharing.offers().size() * CARD; }

    private boolean onList(double x, double y) { return land == null && x >= width - SIDE - GAP + 10 && x < width - GAP - 10 && y >= listTop && y < listBottom; }

    private Offers.Offer card(double x, double y) {
        double in = y - listTop + scroll - HEAD;
        if (!onList(x, y) || in < 0) return null;
        int i = (int) in / CARD;
        return i < Sharing.offers().size() && in % CARD < CARD - 3 ? Sharing.offers().get(i) : null;
    }

    /** Which button of a card is here: 0 keep, 1 refuse, -1 none. */
    private int choice(double x, double y) {
        double in = (y - listTop + scroll - HEAD) % CARD;
        int left = width - SIDE - GAP + 10;
        return card(x, y) == null || in < 32 || in >= 47 || x < left + 4 || x >= width - GAP - 14 ? -1 : x < left + (SIDE - 20) / 2.0 ? 0 : 1;
    }

    private void cards(GuiGraphics g, int mouseX, int mouseY) {
        List<Offers.Offer> all = Sharing.offers();
        if (all.isEmpty()) return;
        int left = width - SIDE - GAP + 10, wide = SIDE - 20, half = (wide - 10) / 2, top = listTop - scroll;
        Offers.Offer over = card(mouseX, mouseY), lit = over == null && picked instanceof Offers.Offer k ? k : over;
        int button = choice(mouseX, mouseY);
        Art.Pieces p = new Art.Pieces(g);
        for (int i = 0; i < all.size(); i++) {
            int y = top + HEAD + i * CARD;
            Art.box(p, all.get(i) == lit ? Art.Box.ROW_LIT : Art.Box.ROW, left, y, wide, CARD - 3);
            Art.marker(p, left + 10, y + 11.5f, all.get(i).place().color());
            for (int k = 0; k < 2; k++) Art.box(p, all.get(i) == lit && button == k ? Art.Box.BUTTON_LIT : Art.Box.BUTTON, left + 4 + k * (half + 2), y + 32, half, 15);
        }
        p.draw();
        Component[] words = {Component.translatable("binnacle.share.keep"), Component.translatable("binnacle.share.refuse")};
        LocalPlayer me = minecraft.player;
        g.drawManaged(() -> {
            g.drawString(font, Component.translatable("binnacle.share.received"), left + 1, top + 1, Art.GOLD, false);
            g.drawString(font, Component.translatable("binnacle.share.mine"), left + 1, top + HEAD + all.size() * CARD + 1, Art.GOLD, false);
            for (int i = 0; i < all.size(); i++) {
                Offers.Offer o = all.get(i);
                int y = top + HEAD + i * CARD;
                g.drawString(font, fit(o.place().name(), wide - 24), left + 20, y + 3, Art.CREAM, false);
                String where = o.place().dimension().equals(Marks.here()) ? (int) o.place().distance(me.getX(), me.getY(), me.getZ()) + " m" : Dimensions.name(o.place().dimension());
                g.drawString(font, fit(o.sender(), wide - 24), left + 20, y + 12, Art.CREAM, false);
                g.drawString(font, fit(where, wide - 24), left + 20, y + 21, Art.DIM, false);
                for (int k = 0; k < 2; k++) {
                    String word = fit(words[k].getString(), half - 4);
                    g.drawString(font, word, left + 4 + k * (half + 2) + (half - font.width(word) + 1) / 2, y + 36, 0xff2c1c0c, false);
                }
            }
        });
    }

    /** @return whether the click was on a card */
    private boolean clickCard(double x, double y, int button) {
        Offers.Offer o = card(x, y);
        if (o == null) return false;
        int k = choice(x, y);
        if (button != 0) return true;
        if (k < 0) {
            show(o.place().dimension(), new double[] {o.place().x() + .5, o.place().z() + .5});
        } else if (System.currentTimeMillis() - Sharing.moved > 300) {      // another card slid under the pointer: the click was meant for the one before
            Sharing.answer(o, k == 0);
        }
        return true;
    }

    private List<Offers.Offer> offersHere() {
        String here = shown;
        return Sharing.offers().stream().filter(o -> o.place().dimension().equals(here)).toList();
    }

    private Waypoint row(double x, double y) {
        if (x < width - SIDE - GAP + 10 || x >= width - GAP - 10 || y < listTop || y >= listBottom) return null;
        int in = (int) (y - listTop + scroll) - offersHigh(), i = Math.floorDiv(in, ROW);
        List<Waypoint> all = marks();
        return i >= 0 && i < all.size() && in % ROW < ROW - 3 ? all.get(i) : null;
    }

    private Waypoint pointed(double x, double y) {
        if (!onMap(x, y)) return null;
        Waypoint best = null;
        double near = 49;
        for (Waypoint w : marks()) {
            double dx = screenX(w.x() + .5) - x, dy = screenY(w.z() + .5) - y;
            if (w.visible() && dx * dx + dy * dy < near) {
                near = dx * dx + dy * dy;
                best = w;
            }
        }
        return best;
    }

    /** New waypoint at the pointer. Height comes from the map; if unknown, the player's is used. */
    private void create(double mouseX, double mouseY) {
        int bx = Mth.floor(blockX(mouseX)), bz = Mth.floor(blockZ(mouseY)), y = away != null ? 64 : minecraft.player.getBlockY();
        int from = chosen;
        Atlas other = away;
        String dimension = shown;
        (cave ? session.askCaves(c -> c.heightAt(bx, bz, from)) : session.ask(a -> (other != null ? other : a).heightAt(bx, bz))).thenAcceptAsync(h -> {
            if (minecraft.screen == this) minecraft.setScreen(new WaypointScreen(this, null, Marks.fresh(bx, h == null ? y : h + 1, bz, dimension)));
        }, minecraft);
    }

    private void edit(Waypoint w) { minecraft.setScreen(new WaypointScreen(this, w, w)); }

    private void creatures(Art.Pieces p, float part) {
        if (scale > CROWD) return;      // zoomed out, it would be a smear of dots
        for (Creatures.Spot who : Creatures.all()) {
            if (cave && !Creatures.near(who, chosen)) continue;
            float x = (float) screenX(who.x(part)), y = (float) screenY(who.z(part));
            if (!onMap(x, y)) continue;
            Creatures.draw(p, who, x, y);
            if (who.kind() == Creatures.Kind.PLAYER) {
                int wide = font.width(who.who().getName());
                Art.plaque(p, Math.round(x - (wide + 9) / 2f), Math.round(y + 7), wide + 9, 12);
            }
        }
    }

    private String under = "";
    private int underX = Integer.MIN_VALUE, underZ;

    private void labels(Art.Pieces p, int mouseX, int mouseY) {
        boolean on = onMap(mouseX, mouseY);
        int bx = on ? Mth.floor(blockX(mouseX)) : away != null ? Mth.floor(centerX) : minecraft.player.getBlockX(), bz = on ? Mth.floor(blockZ(mouseY)) : away != null ? Mth.floor(centerZ) : minecraft.player.getBlockZ();
        if (bx != underX || bz != underZ) {
            underX = bx;
            underZ = bz;
            under = bx + "  " + bz;
        }
        Art.plaque(p, x0 + 4, y1 - 18, font.width(under) + 11, 14);
        if (bar == null) Art.plaque(p, x0 + 4, y0 + 4, font.width(place()) + 11, 14);
        tags.clear();
        room.clear();
        // the one being pointed at always gets its name
        Waypoint lit = lit(mouseX, mouseY);
        if (lit != null && lit.visible()) name(lit.name(), lit, 7);
        if (land == null) for (Offers.Offer o : offersHere()) {
            float x = (float) screenX(o.place().x() + .5), y = (float) screenY(o.place().z() + .5);
            if (!onMap(x, y)) continue;
            Art.marker(p, x, y, o.place().color());
            Art.ring(p, x, y);
            name(o.place().name(), o.place(), 11);
        }
        for (Waypoint w : marks()) {
            if (!w.visible()) continue;
            float x = (float) screenX(w.x() + .5), y = (float) screenY(w.z() + .5);
            if (x < x0 - 60 || x > x1 + 60 || y < y0 - 20 || y > y1 + 20) continue;
            Art.marker(p, x, y, w.color());
            if (w != lit) name(w.name(), w, 7);
        }
        for (Tag n : tags) Art.plaque(p, n.x, n.y, n.wide, 12);
    }

    /** A name that found room on the map. */
    private record Tag(String name, int x, int y, int wide) {}
    private final List<Tag> tags = new ArrayList<>();
    private final Labels room = new Labels();

    /** From far away many places share a spot: only the names that fit are written, and the rest show when pointed at. */
    private void name(String name, Waypoint at, int below) {
        float x = (float) screenX(at.x() + .5), y = (float) screenY(at.z() + .5);
        if (x < x0 - 60 || x > x1 + 60 || y < y0 - 20 || y > y1 + 20) return;
        int wide = font.width(name) + 9, left = Math.round(x - wide / 2f), top = Math.round(y + below), over = Math.round(y - below) - 12;
        if (room.fits(left, top, wide, 12)) tags.add(new Tag(name, left, top, wide));
        else if (room.fits(left, over, wide, 12)) tags.add(new Tag(name, left, over, wide));
    }

    /** The waypoint under the pointer, in the list or on the map; otherwise, the one picked with the keyboard. */
    private Waypoint lit(double x, double y) {
        if (land != null) return null;
        Waypoint w = row(x, y);
        if (w == null) w = pointed(x, y);
        return w != null ? w : picked instanceof Waypoint k && marks().contains(k) ? k : null;
    }

    private Component place() { return cave ? Component.translatable("binnacle.map.place_caves", dimension()) : dimension(); }

    private Component dimension() { return Component.literal(Dimensions.name(shown)); }

    private void texts(GuiGraphics g, int mouseX, int mouseY) {
        g.drawManaged(() -> {
            g.drawString(font, under, x0 + 10, y1 - 15, Art.CREAM, false);
            if (bar == null) g.drawString(font, place(), x0 + 10, y0 + 7, Art.CREAM, false);
            if (land == null && away == null && scale <= CROWD) for (Creatures.Spot who : Creatures.all()) if (who.kind() == Creatures.Kind.PLAYER && (!cave || Creatures.near(who, chosen))) {
                float x = (float) screenX(who.x(1)), y = (float) screenY(who.z(1));
                if (onMap(x, y)) g.drawString(font, who.who().getName(), Math.round(x - (font.width(who.who().getName()) + 9) / 2f) + 5, Math.round(y + 7) + 2, Art.CREAM, false);
            }
            for (Tag n : tags) g.drawString(font, n.name, n.x + 5, n.y + 2, Art.CREAM, false);
        });
    }

    private void side(GuiGraphics g, int mouseX, int mouseY) {
        if (land != null) {
            landSide(g, mouseX, mouseY);
            return;
        }
        int left = width - SIDE - GAP, middle = left + SIDE / 2;
        Component title = Component.translatable("binnacle.map.waypoints");
        g.drawString(font, title, middle - font.width(title) / 2, GAP + 11, Art.GOLD, false);
        g.fill(left + 20, GAP + 22, left + SIDE - 20, GAP + 23, 0xff64401a);
        List<Waypoint> all = marks();
        scroll = Mth.clamp(scroll, 0, Math.max(0, offersHigh() + (all.isEmpty() && offersHigh() > 0 ? 40 : all.size() * ROW) - (listBottom - listTop)));
        Waypoint lit = lit(mouseX, mouseY);
        g.enableScissor(left, listTop, left + SIDE, listBottom);
        cards(g, mouseX, mouseY);
        LocalPlayer p = minecraft.player;
        int down = offersHigh(), first = Math.max(0, (scroll - down) / ROW), last = Math.min(all.size(), Math.max(0, (scroll - down + listBottom - listTop) / ROW + 1));
        Art.Pieces rows = new Art.Pieces(g);
        for (int i = first; i < last; i++) {
            Waypoint w = all.get(i);
            int y = listTop + down + i * ROW - scroll;
            Art.box(rows, w == lit ? Art.Box.ROW_LIT : Art.Box.ROW, left + 10, y, SIDE - 20, ROW - 3);
            Art.marker(rows, left + 20, y + 10.5f, w.visible() ? w.color() : 0x3a4256);
        }
        rows.draw();
        g.drawManaged(() -> {
            for (int i = first; i < last; i++) {
                Waypoint w = all.get(i);
                int y = listTop + down + i * ROW - scroll, color = w.visible() ? Art.CREAM : Art.DIM;
                g.drawString(font, fit(w.name(), SIDE - 44), left + 30, y + 2, color, false);
                g.drawString(font, away == null ? (int) w.distance(p.getX(), p.getY(), p.getZ()) + " m" : fit(w.x() + "  " + w.z(), SIDE - 54), left + 30, y + 11, Art.DIM, false);
                g.drawString(font, "...", left + SIDE - 22, y + 10, Art.GOLD, false);
            }
        });
        if (all.isEmpty()) g.drawWordWrap(font, Component.translatable("binnacle.map.empty"), left + 12, listTop + down + 2 - scroll, SIDE - 24, Art.DIM);
        g.disableScissor();
        Waypoint over = row(mouseX, mouseY);
        if (over != null) setTooltipForNextRenderPass(Tooltip.splitTooltip(minecraft, Component.literal(over.name() + "\n" + over.x() + "  " + over.y() + "  " + over.z() + "\n").append(Component.translatable("binnacle.map.row_hint"))));
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (bar != null && bar.open()) {
            bar.click(x, y);
            return true;
        }
        if (super.mouseClicked(x, y, button) || getChildAt(x, y).isPresent()) return true;       // a right click on a button does not count for the map below
        if (land != null) {
            int i = friendRow(x, y);
            if (i >= 0 && x > width - GAP - 26) LandNet.send(new LandNet.Friend(LandView.mine.friends().get(i), false));
            if (!onMap(x, y)) return false;
            setFocused(null);
            return button == 2 ? dragging = true : land.press(x, y, button);
        }
        if (onLine(x, y)) {
            if (button != 0) return true;
            sounding = true;
            sound(y);
            return true;
        }
        if (clickCard(x, y, button)) return true;
        Waypoint w = row(x, y);
        if (w != null) {
            if (button == 1 || x > width - GAP - 26) edit(w);
            else goTo(w.x() + .5, w.z() + .5);
            return true;
        }
        if (button == 1 && onMap(x, y)) {
            w = pointed(x, y);
            if (w != null) edit(w);
            else create(x, y);
            return true;
        }
        if (button == 0 && onMap(x, y)) return dragging = true;
        return false;
    }

    private void sound(double y) { height((int) Math.round(high() - (y - lineTop()) * (high() - low()) / (lineBottom() - lineTop()))); }

    @Override public boolean mouseReleased(double x, double y, int button) {
        dragging = false;
        sounding = false;
        if (land != null) land.release();
        return super.mouseReleased(x, y, button);
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (sounding) {
            sound(y);
            return true;
        }
        if (land != null && !dragging && land.drag(x, y)) return true;
        if (!dragging) return super.mouseDragged(x, y, button, dx, dy);
        follow = false;
        centerX -= dx * gui() * scale;
        centerZ -= dy * gui() * scale;
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double sideways, double notches) {
        if (bar != null && bar.open()) {
            bar.scroll(notches);
            return true;
        }
        if (x > width - SIDE - GAP) {
            scroll -= (int) (notches * ROW);
            return true;
        }
        if (!onMap(x, y)) return super.mouseScrolled(x, y, sideways, notches);
        if (cave && (hasControlDown() || onLine(x, y))) {
            height(chosen + (int) Math.signum(notches) * 4);
            return true;
        }
        zoom(-notches, x, y);
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (bar != null && bar.open()) {
            bar.key(key);
            return true;
        }
        if (land != null && getFocused() == friend) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) addFriend();
            else if (key != GLFW.GLFW_KEY_ESCAPE) friend.keyPressed(key, scan, modifiers);
            return key == GLFW.GLFW_KEY_ESCAPE ? super.keyPressed(key, scan, modifiers) : true;       // the letter M types instead of closing the map
        }
        if (!Keys.MAP.getKey().equals(InputConstants.getKey(key, scan)) && steer(key)) return true;
        if (super.keyPressed(key, scan, modifiers)) return true;
        if (!Keys.MAP.getKey().equals(InputConstants.getKey(key, scan))) return false;
        onClose();
        return true;
    }

    /** What the keyboard chose in the list: an {@link Offers.Offer}, a {@link Waypoint}, or nothing. */
    private Object picked;
    /** Where it was: after it is gone, the next one takes over from there. */
    private int pickedAt = -1;

    /** The map without a mouse. Tab still walks through the buttons. */
    private boolean steer(int key) {
        double step = 40 * gui() * scale;
        int up = key == GLFW.GLFW_KEY_UP ? 1 : key == GLFW.GLFW_KEY_DOWN ? -1 : 0;
        if (cave && land == null && up != 0 && hasControlDown()) {
            height(chosen + 4 * up);
            return true;
        }
        switch (key) {
            case GLFW.GLFW_KEY_LEFT -> goTo(centerX - step, centerZ);
            case GLFW.GLFW_KEY_RIGHT -> goTo(centerX + step, centerZ);
            case GLFW.GLFW_KEY_UP -> goTo(centerX, centerZ - step);
            case GLFW.GLFW_KEY_DOWN -> goTo(centerX, centerZ + step);
            case GLFW.GLFW_KEY_EQUAL, GLFW.GLFW_KEY_KP_ADD -> zoom(-1, (x0 + x1) / 2.0, (y0 + y1) / 2.0);
            case GLFW.GLFW_KEY_MINUS, GLFW.GLFW_KEY_KP_SUBTRACT -> zoom(1, (x0 + x1) / 2.0, (y0 + y1) / 2.0);
            case GLFW.GLFW_KEY_HOME -> home();
            case GLFW.GLFW_KEY_PAGE_UP, GLFW.GLFW_KEY_PAGE_DOWN -> { return land == null && pick(key == GLFW.GLFW_KEY_PAGE_DOWN ? 1 : -1); }
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> { return land == null && getFocused() == null && answer(true); }
            case GLFW.GLFW_KEY_DELETE -> { return land == null && getFocused() == null && answer(false); }
            default -> { return false; }
        }
        return true;
    }

    /** Received places first, then the player's own: the order of the list. */
    private boolean pick(int by) {
        List<Object> all = new ArrayList<>(Sharing.offers());
        all.addAll(marks());
        if (all.isEmpty()) return true;
        int at = all.indexOf(picked);
        if (at < 0) at = pickedAt < 0 ? by > 0 ? -1 : 0 : by > 0 ? pickedAt - 1 : pickedAt;
        pickedAt = Mth.clamp(at + by, 0, all.size() - 1);
        picked = all.get(pickedAt);
        setFocused(null);       // so that Enter is for what was picked, and not for a button
        Waypoint w = picked instanceof Offers.Offer o ? o.place() : (Waypoint) picked;
        show(w.dimension(), new double[] {w.x() + .5, w.z() + .5});
        int offers = Sharing.offers().size(), top = pickedAt < offers ? HEAD + pickedAt * CARD : offersHigh() + (pickedAt - offers) * ROW, high = pickedAt < offers ? CARD : ROW;
        scroll = Mth.clamp(scroll, top + high - (listBottom - listTop), top);
        return true;
    }

    /** Enter keeps a received place or opens a waypoint; Delete only refuses a received one. */
    private boolean answer(boolean yes) {
        if (picked instanceof Offers.Offer o && Sharing.offers().contains(o)) {
            Sharing.answer(o, yes);
            picked = null;
            return true;
        }
        if (!yes || !(picked instanceof Waypoint w) || !marks().contains(w)) return false;
        edit(w);
        return true;
    }

    /** For tests: the centre, the zoom, and whether all that should show has shown. */
    public void view(double x, double z, double blocksPerDot) {
        goTo(x, z);
        scale = blocksPerDot;
    }

    public double median() {
        int n = Math.min(frames, times.length);
        long[] t = Arrays.copyOf(times, n);
        Arrays.sort(t);
        return n == 0 ? 0 : t[n / 2] / 1e6;
    }

    public String shownDimension() { return shown; }
    public int choices() { return bar == null ? 0 : bar.size(); }
    public void look(String dimension) { show(dimension, null); }
    public boolean caves() { return cave; }
    public int chosenHeight() { return chosen; }
    public double lineAt(int h) { return lineY(h); }
    public double lineX() { return x1 - 15; }
    public double screenAt(double block, boolean x) { return x ? screenX(block) : screenY(block); }
    public double middleX() { return centerX; }
    public double middleZ() { return centerZ; }
    public double zoomed() { return scale; }
    public List<String> names() { return tags.stream().map(Tag::name).toList(); }
    public boolean idle() { return frames > 5 && tiles.idle(); }
    public int textures() { return tiles.textures(); }

    public String stats() {
        int n = Math.min(frames, times.length);
        long[] t = Arrays.copyOf(times, n);
        Arrays.sort(t);
        return n == 0 ? "" : String.format(Locale.ROOT, "world map: %.3f ms per frame at median, %.3f at 99%%, %d tiles", t[n / 2] / 1e6, t[(int) (n * .99)] / 1e6, textures());
    }
}

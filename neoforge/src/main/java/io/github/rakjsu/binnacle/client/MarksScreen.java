package io.github.rakjsu.binnacle.client;

import io.github.rakjsu.binnacle.core.Waypoint;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

/** Every waypoint of the world, of all dimensions, without opening the map. */
public final class MarksScreen extends Screen {
    private static final int W = 250, H = 206, ROW = 23, ROWS = 5;
    private static final String ALL = "";

    /** The dimension being shown, or {@link #ALL}. */
    private String only = ALL;
    private Waypoint picked;
    /** Where it is in the list: after a change or a removal, whoever is there now is picked. */
    private int place = -1;
    private long pickedAt;
    private List<Waypoint> marks = List.of();
    private int version = -1;
    private double turned;
    private DimensionBar bar;
    private BrassButton change, onMap, send;
    private int left, top, scroll;

    public MarksScreen() { super(Component.translatable("binnacle.map.waypoints")); }

    @Override public boolean isPauseScreen() { return false; }

    /** Otherwise Enter would press whatever the game chose. */
    @Override protected void setInitialFocus() {}

    @Override protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        List<Waypoint> marks = Marks.all();
        List<DimensionBar.Item> items = new ArrayList<>();
        List<String> dimensions = Dimensions.sorted(marks.stream().map(Waypoint::dimension).toList());
        var names = Dimensions.names(dimensions);
        for (String d : dimensions) items.add(new DimensionBar.Item(d, names.get(d), (int) marks.stream().filter(w -> w.dimension().equals(d)).count()));
        if (items.stream().noneMatch(i -> i.id().equals(only))) only = ALL;       // its last waypoint is gone
        Component all = Component.translatable("binnacle.marks.all");
        items.addFirst(new DimensionBar.Item(ALL, all.getString(), marks.size()));
        bar = new DimensionBar(this::addRenderableWidget, left + 16, top + 27, W - 32, top + H - 8, items, only, only.equals(ALL) ? all : Component.literal(Dimensions.name(only)), d -> {
            only = d;
            scroll = 0;
            place = version = -1;
            picked = null;
            int button = children().indexOf(getFocused());
            rebuildWidgets();
            if (button >= 0) setFocused(children().get(button));        // going on with the keyboard
        });
        int third = (W - 32 - 8) / 3, half = (W - 32 - 4) / 2;
        change = addRenderableWidget(new BrassButton(left + 16, top + 164, third, 15, Component.translatable("binnacle.marks.change"), b -> change()));
        onMap = addRenderableWidget(new BrassButton(left + 20 + third, top + 164, third, 15, Component.translatable("binnacle.marks.on_map"), b -> MapScreen.openAt(picked)));
        send = addRenderableWidget(new BrassButton(left + 24 + 2 * third, top + 164, third, 15, Component.translatable("binnacle.waypoint.share"), b -> minecraft.setScreen(new ShareScreen(this, picked))));
        addRenderableWidget(new BrassButton(left + 16, top + 182, half, 15, Component.translatable("binnacle.map.new"), b -> {
            var p = minecraft.player;
            minecraft.setScreen(new WaypointScreen(this, null, Marks.fresh(p.getBlockX(), p.getBlockY(), p.getBlockZ())));
        }));
        addRenderableWidget(new BrassButton(left + 20 + half, top + 182, half, 15, Component.translatable("binnacle.marks.close"), b -> onClose()));
    }

    /** In the order of the dimensions, and inside each, in the order they were made. */
    private List<Waypoint> marks() {
        if (version != Marks.version) {
            version = Marks.version;
            marks = made();
            if (picked != null && !marks.contains(picked)) picked = marks.isEmpty() || place < 0 ? null : marks.get(Math.min(place, marks.size() - 1));
        }
        return marks;
    }

    private void pick(int i) {
        place = i;
        picked = marks().get(i);
    }

    private List<Waypoint> made() {
        if (!only.equals(ALL)) return Marks.all().stream().filter(w -> w.dimension().equals(only)).toList();
        List<Waypoint> out = new ArrayList<>();
        for (String d : Dimensions.sorted(Marks.all().stream().map(Waypoint::dimension).toList())) for (Waypoint w : Marks.all()) if (w.dimension().equals(d)) out.add(w);
        return out;
    }

    private void change() { if (picked != null) minecraft.setScreen(new WaypointScreen(this, picked, picked)); }

    private int listTop() { return top + 46; }

    private int row(double x, double y) {
        if (x < left + 16 || x >= left + W - 16 || y < listTop() || y >= listTop() + ROWS * ROW) return -1;
        int in = (int) (y - listTop()) + scroll;
        return in % ROW < ROW - 2 && in / ROW < marks().size() ? in / ROW : -1;
    }

    private static String at(Waypoint w) { return w.x() + "  " + w.y() + "  " + w.z(); }

    private static Component shown(Waypoint w) { return Component.translatable(w.visible() ? "binnacle.waypoint.visible" : "binnacle.waypoint.hidden"); }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float part) {
        if (minecraft.player == null) return;
        boolean list = bar.open();
        int mx = list ? -1 : mouseX, my = list ? -1 : mouseY;
        List<Waypoint> all = marks();
        change.active = onMap.active = picked != null;
        send.active = picked != null && Sharing.on;
        super.render(g, mx, my, part);
        scroll = Mth.clamp(scroll, 0, Math.max(0, (all.size() - ROWS) * ROW));
        int over = row(mx, my), first = scroll / ROW, last = Math.min(all.size(), first + ROWS + 1);
        g.enableScissor(left, listTop(), left + W, listTop() + ROWS * ROW);
        Art.Pieces p = new Art.Pieces(g);
        for (int i = first; i < last; i++) {
            Waypoint w = all.get(i);
            int y = listTop() + i * ROW - scroll;
            Art.box(p, i == over || w.equals(picked) ? Art.Box.ROW_LIT : Art.Box.ROW, left + 16, y, W - 32, ROW - 2);
            Art.marker(p, left + 26, y + 10.5f, w.visible() ? w.color() : 0x3a4256);
        }
        p.draw();
        String here = Marks.here();
        for (int i = first; i < last; i++) {
            Waypoint w = all.get(i);
            int y = listTop() + i * ROW - scroll, room = W - 32 - 26 - font.width(shown(w)) - 8;
            var me = minecraft.player;
            String where = w.dimension().equals(here) ? (int) w.distance(me.getX(), me.getY(), me.getZ()) + " m" : DimensionBar.fit(font, at(w), room);
            String name = only.equals(ALL) ? DimensionBar.fit(font, Dimensions.name(w.dimension()), Math.max(40, room - font.width(", " + where))) + ", " : "";
            String line = DimensionBar.fit(font, name + where, room);
            g.drawString(font, DimensionBar.fit(font, w.name(), room), left + 36, y + 2, w.equals(picked) ? Art.GOLD : w.visible() ? Art.CREAM : Art.DIM, false);
            g.drawString(font, line, left + 36, y + 11, Art.DIM, false);
            g.drawString(font, shown(w), left + W - 21 - font.width(shown(w)), y + 7, w.visible() ? Art.GOLD : Art.DIM, false);
        }
        g.disableScissor();
        if (all.isEmpty()) g.drawWordWrap(font, Component.translatable("binnacle.marks.empty"), left + 18, listTop() + 4, W - 36, Art.DIM);
        if (all.size() > ROWS) {
            int high = ROWS * ROW - 2, knob = Math.max(10, high * ROWS / all.size()), from = listTop() + (high - knob) * scroll / ((all.size() - ROWS) * ROW);
            g.fill(left + W - 13, listTop(), left + W - 11, listTop() + high, 0xff2a3348);
            g.fill(left + W - 13, from, left + W - 11, from + knob, 0xffbe9248);
        }
        if (over >= 0) {
            Waypoint w = all.get(over);
            g.renderComponentTooltip(font, List.of(Component.literal(w.name()), Component.literal(Dimensions.name(w.dimension())).withStyle(ChatFormatting.GRAY), Component.literal(at(w)).withStyle(ChatFormatting.GRAY)), mouseX, mouseY);
        }
        String cut = bar.draw(g, mouseX, mouseY);
        if (cut != null) g.renderTooltip(font, Component.literal(cut), mouseX, mouseY);
    }

    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float part) {
        renderTransparentBackground(g);
        Art.Pieces p = new Art.Pieces(g);
        Art.plate(p, left, top, W, H);
        p.draw();
        g.drawString(font, title, left + (W - font.width(title)) / 2, top + 13, Art.GOLD, false);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (bar.open()) {
            bar.click(x, y);
            return true;
        }
        if (super.mouseClicked(x, y, button)) return true;
        int i = row(x, y);
        if (i < 0) return false;
        Waypoint w = marks().get(i);
        if (button == 0 && x >= left + W - 25 - font.width(shown(w))) {
            Waypoint now = w.show(!w.visible());
            Marks.change(m -> m.replace(w, now));
            pickedAt = 0;
            return true;
        }
        boolean twice = w.equals(picked) && System.currentTimeMillis() - pickedAt < 300;
        pick(i);
        pickedAt = System.currentTimeMillis();
        setFocused(null);
        if (twice || button == 1) change();
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double sideways, double notches) {
        if (bar.open()) bar.scroll(notches);
        else {
            turned += notches;
            scroll -= (int) turned * ROW;
            turned -= (int) turned;
        }
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (bar.open()) {
            bar.key(key);
            return true;
        }
        List<Waypoint> all = marks();
        switch (key) {
            case GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_PAGE_UP, GLFW.GLFW_KEY_PAGE_DOWN -> {
                if (all.isEmpty()) return true;
                int by = key == GLFW.GLFW_KEY_UP ? -1 : key == GLFW.GLFW_KEY_DOWN ? 1 : key == GLFW.GLFW_KEY_PAGE_UP ? -ROWS : ROWS, at = picked == null ? -1 : place;
                at = Mth.clamp(at < 0 ? 0 : at + by, 0, all.size() - 1);
                pick(at);
                scroll = Mth.clamp(scroll, (at - ROWS + 1) * ROW, at * ROW);
                setFocused(null);
                return true;
            }
            case GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_RIGHT -> {
                bar.step(key == GLFW.GLFW_KEY_LEFT ? -1 : 1);
                return true;
            }
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                if (getFocused() == null && picked != null) {
                    change();
                    return true;
                }
            }
            default -> { }
        }
        return super.keyPressed(key, scan, modifiers);
    }

    /** For tests. */
    public List<Waypoint> listed() { return marks(); }
    public String chosenDimension() { return only; }
    public int choices() { return bar.size(); }
}

package io.github.rakjsu.binnacle.client;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

/** Picks a dimension: arrows go one by one, and the name opens a list that scrolls, for modpacks with dozens of them. */
final class DimensionBar {
    /** @param count how many waypoints it has, or -1 not to say */
    record Item(String id, String name, int count) {}

    private static final int ROW = 14, ARROW = 15, HIGH = 14;

    private final Font font = Minecraft.getInstance().font;
    private final List<Item> items;
    private final Consumer<String> choose;
    private final int x, y, wide, rows;
    private int now, lit, scroll, lastX = Integer.MIN_VALUE, lastY;
    private double turned;
    private boolean open;

    /** @param add puts a button on the screen. @param bottom how far down the list may reach */
    DimensionBar(Consumer<BrassButton> add, int x, int y, int wide, int bottom, List<Item> items, String chosen, Component label, Consumer<String> choose) {
        this.x = x;
        this.y = y;
        this.wide = wide;
        this.items = items;
        this.choose = choose;
        rows = Mth.clamp((bottom - y - HIGH - 6) / ROW, 1, Math.min(9, items.size()));
        for (int i = 0; i < items.size(); i++) if (items.get(i).id.equals(chosen)) now = i;
        BrassButton name = new BrassButton(x + ARROW, y, wide - 2 * ARROW, HIGH, Component.literal(fit(font, label.getString(), wide - 2 * ARROW - 8)), b -> open(!open));
        if (font.width(label) > wide - 2 * ARROW - 8) name.setTooltip(Tooltip.create(label));
        add.accept(new BrassButton(x, y, ARROW, HIGH, Component.literal("<"), b -> step(-1)));
        add.accept(name);
        add.accept(new BrassButton(x + wide - ARROW, y, ARROW, HIGH, Component.literal(">"), b -> step(1)));
    }

    static String fit(Font font, String text, int wide) { return font.width(text) <= wide ? text : font.plainSubstrByWidth(text, wide - font.width("…")) + "…"; }

    boolean open() { return open; }

    private void open(boolean on) {
        open = on;
        lit = now;
        lastX = Integer.MIN_VALUE;
        scroll = Mth.clamp(now - rows / 2, 0, items.size() - rows);
    }

    void step(int by) {
        open = false;
        if (items.size() > 1) choose.accept(items.get(Math.floorMod(now + by, items.size())).id);
    }

    private int top() { return y + HIGH + 1; }

    private int row(double mx, double my) {
        int i = Mth.floor((my - top() - 3) / ROW);
        return mx < x || mx >= x + wide || i < 0 || i >= rows ? -1 : scroll + i;
    }

    /** With the list open, every click is for it: a row chooses, anywhere else closes. */
    void click(double mx, double my) {
        if (items.size() > rows && mx >= x + wide - 9 && mx < x + wide && my >= top() && my < top() + rows * ROW + 6) {      // the scroll bar
            scroll = Mth.clamp((int) Math.round((my - top()) / (rows * ROW + 6) * items.size() - rows / 2.0), 0, items.size() - rows);
            return;
        }
        int i = row(mx, my);
        open = false;
        if (i >= 0) choose.accept(items.get(i).id);
    }

    void scroll(double notches) {
        turned += notches;       // a touchpad sends fractions
        scroll = Mth.clamp(scroll - (int) turned, 0, items.size() - rows);
        turned -= (int) turned;
    }

    /** With the list open, so is the keyboard. */
    void key(int key) {
        switch (key) {
            case GLFW.GLFW_KEY_ESCAPE -> open = false;
            case GLFW.GLFW_KEY_UP -> lit = Math.max(0, lit - 1);
            case GLFW.GLFW_KEY_DOWN -> lit = Math.min(items.size() - 1, lit + 1);
            case GLFW.GLFW_KEY_PAGE_UP, GLFW.GLFW_KEY_HOME -> lit = 0;
            case GLFW.GLFW_KEY_PAGE_DOWN, GLFW.GLFW_KEY_END -> lit = items.size() - 1;
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                open = false;
                choose.accept(items.get(lit).id);
                return;
            }
            default -> { return; }
        }
        scroll = Mth.clamp(scroll, lit - rows + 1, lit);
    }

    /** Last of all: the list goes over everything. @return the full name of the row under the pointer, if it was cut */
    String draw(GuiGraphics g, int mouseX, int mouseY) {
        if (!open) return null;
        int over = row(mouseX, mouseY), top = top(), high = rows * ROW + 6;
        if ((mouseX != lastX || mouseY != lastY) && over >= 0 && lastX != Integer.MIN_VALUE) lit = over;       // mouse and keyboard move the same mark
        lastX = mouseX;
        lastY = mouseY;
        boolean more = items.size() > rows;
        String cut = null;
        g.pose().pushPose();
        g.pose().translate(0, 0, 100);
        g.fill(x + 1, top + 1, x + wide - 1, top + high - 1, 0xff182032);       // the plaque alone lets what is below show through
        Art.Pieces p = new Art.Pieces(g);
        Art.plaque(p, x, top, wide, high);
        for (int i = scroll; i < scroll + rows; i++) if (i == lit) Art.box(p, Art.Box.ROW_LIT, x + 3, top + 3 + (i - scroll) * ROW, wide - (more ? 12 : 6), ROW);
        p.draw();
        for (int i = scroll; i < scroll + rows; i++) {
            Item it = items.get(i);
            int at = top + 6 + (i - scroll) * ROW, right = x + wide - (more ? 14 : 8);
            String count = it.count < 0 ? "" : Integer.toString(it.count), name = fit(font, it.name, right - x - 8 - (count.isEmpty() ? 0 : font.width(count) + 6));
            if (i == over && !name.equals(it.name)) cut = it.name;
            g.drawString(font, name, x + 8, at, i == now ? Art.GOLD : Art.CREAM, false);
            g.drawString(font, count, right - font.width(count), at, Art.DIM, false);
        }
        if (more) {
            int bar = Math.max(8, (high - 8) * rows / items.size()), from = top + 4 + (high - 8 - bar) * scroll / (items.size() - rows);
            g.fill(x + wide - 7, top + 4, x + wide - 4, top + high - 4, 0xff2a3348);
            g.fill(x + wide - 7, from, x + wide - 4, from + bar, 0xffbe9248);
        }
        g.pose().popPose();
        return cut;
    }

    /** For tests. */
    int size() { return items.size(); }
}

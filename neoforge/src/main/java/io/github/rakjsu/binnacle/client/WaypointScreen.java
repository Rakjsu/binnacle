package io.github.rakjsu.binnacle.client;

import io.github.rakjsu.binnacle.core.Waypoint;
import net.minecraft.core.BlockPos;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import org.lwjgl.glfw.GLFW;

/** Create or edit a waypoint. */
public final class WaypointScreen extends Screen {
    private static final int W = 250, H = 178, STEP = 72, BOX = 62;

    private final Screen back;
    /** The existing waypoint, or null for a new one. */
    private final Waypoint old;
    private Waypoint now;
    private final EditBox[] place = new EditBox[3];
    private EditBox name;
    private BrassButton save, share;
    private int left, top, focus = -1;
    private boolean selected;

    WaypointScreen(Screen back, Waypoint old, Waypoint now) {
        super(Component.translatable(old == null ? "binnacle.waypoint.create" : "binnacle.waypoint.edit"));
        this.back = back;
        this.old = old;
        this.now = now;
    }

    @Override public boolean isPauseScreen() { return false; }

    /** The game would pick another field when arriving by keyboard. */
    @Override protected void setInitialFocus() {}

    @Override public void resize(net.minecraft.client.Minecraft mc, int w, int h) {
        focus = -1;
        for (int i = 0; i < 3; i++) if (getFocused() == place[i]) focus = i;
        super.resize(mc, w, h);
    }

    @Override protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        name = box(left + 16, top + 40, W - 32, Waypoint.LONGEST, name == null ? now.name() : name.getValue(), Component.translatable("binnacle.waypoint.name"));
        int[] at = {now.x(), now.y(), now.z()};
        String[] axis = {"X", "Y", "Z"};
        for (int i = 0; i < 3; i++) {
            place[i] = box(left + 28 + i * STEP, top + 66, BOX, 9, place[i] == null ? Integer.toString(at[i]) : place[i].getValue(), Component.literal(axis[i]));
            place[i].setFilter(s -> s.matches("-?\\d*"));
        }
        for (int i = 0; i < Waypoint.COLORS.length; i++) addRenderableWidget(new Swatch(left + 15 + i * (W - 44) / (Waypoint.COLORS.length - 1), top + 99, Waypoint.COLORS[i]));
        int half = (W - 32 - 4) / 2;
        addRenderableWidget(new BrassButton(left + 16, top + 120, half, 16, shown(), b -> {
            now = now.show(!now.visible());
            b.setMessage(shown());
        }));
        share = addRenderableWidget(new BrassButton(left + 20 + half, top + 120, half, 16, Component.translatable("binnacle.waypoint.share"), b -> minecraft.setScreen(new ShareScreen(this, typed()))));
        int third = (W - 32 - 8) / 3;
        save = addRenderableWidget(new BrassButton(left + 16, top + 142, third, 18, Component.translatable("binnacle.waypoint.save"), b -> save()));
        addRenderableWidget(new BrassButton(left + 20 + third, top + 142, third, 18, Component.translatable("binnacle.waypoint.cancel"), b -> onClose()));
        BrassButton delete = addRenderableWidget(new BrassButton(left + 24 + 2 * third, top + 142, third, 18, Component.translatable("binnacle.waypoint.delete"), b -> {
            Marks.change(w -> w.remove(old));
            onClose();
        }));
        delete.active = old != null;
        check();
        setFocused(focus < 0 ? name : place[focus]);
        if (selected) return;
        selected = true;         // only on open: after a window resize, it would erase what was typed
        name.moveCursorToEnd(false);
        name.setHighlightPos(0);
    }

    private EditBox box(int x, int y, int w, int longest, String text, Component what) {
        EditBox b = new EditBox(font, x + 4, y + 4, w - 8, 10, what);
        b.setBordered(false);
        b.setMaxLength(longest);
        b.setTextColor(Art.CREAM);
        b.setValue(text);
        b.setResponder(s -> check());
        return addRenderableWidget(b);
    }

    private Component shown() { return Component.translatable(now.visible() ? "binnacle.waypoint.visible" : "binnacle.waypoint.hidden"); }

    private static Integer number(EditBox b) {
        try {
            return Integer.parseInt(b.getValue());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void check() {
        if (save == null) return;
        save.active = !name.getValue().isBlank();
        for (EditBox b : place) save.active &= b != null && number(b) != null;
        boolean inWorld = save.active && Level.isInSpawnableBounds(new BlockPos(number(place[0]), number(place[1]), number(place[2])));
        share.active = inWorld && old != null && Sharing.on;
        String why = !Sharing.on ? "off" : old == null ? "new" : save.active && !inWorld ? "far" : null;
        share.setTooltip(why == null ? null : Tooltip.create(Component.translatable("binnacle.share." + why)));
    }

    private Waypoint typed() { return new Waypoint(name.getValue(), now.color(), number(place[0]), number(place[1]), number(place[2]), now.dimension(), now.visible(), now.death()); }

    private void save() {
        check();
        if (!save.active) return;
        Waypoint done = typed();
        Marks.change(w -> { if (old == null) w.add(done); else w.replace(old, done); });
        onClose();
    }

    /** A small colour square. */
    private final class Swatch extends AbstractButton {
        final int rgb;

        Swatch(int x, int y, int rgb) {
            super(x, y, 14, 14, Component.translatable("binnacle.waypoint.color"));
            this.rgb = rgb;
        }

        @Override public void onPress() { now = new Waypoint(now.name(), rgb, now.x(), now.y(), now.z(), now.dimension(), now.visible(), now.death()); }

        @Override protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float part) {
            g.fill(getX(), getY(), getX() + 14, getY() + 14, rgb == now.color() ? Art.GOLD : isHoveredOrFocused() ? Art.CREAM : 0xff34220f);
            g.fill(getX() + 1, getY() + 1, getX() + 13, getY() + 13, 0xff000000 | rgb);
        }

        @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
    }

    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float part) {
        if (back == null) renderTransparentBackground(g);
        else g.fill(0, 0, width, height, 0xff0a0e18);
        Art.Pieces p = new Art.Pieces(g);
        Art.plate(p, left, top, W, H);
        Art.box(p, Art.Box.ROW, left + 16, top + 40, W - 32, 16);
        for (int i = 0; i < 3; i++) Art.box(p, Art.Box.ROW, left + 28 + i * STEP, top + 66, BOX, 16);
        p.draw();
        g.drawString(font, title, left + (W - font.width(title)) / 2, top + 14, Art.GOLD, false);
        g.drawString(font, Component.translatable("binnacle.waypoint.name"), left + 17, top + 29, Art.DIM, false);
        String where = DimensionBar.fit(font, Dimensions.name(now.dimension()), 130);
        g.drawString(font, where, left + W - 17 - font.width(where), top + 29, Art.DIM, false);
        for (int i = 0; i < 3; i++) g.drawString(font, "XYZ".substring(i, i + 1), left + 18 + i * STEP, top + 71, Art.DIM, false);
        g.drawString(font, Component.translatable("binnacle.waypoint.color"), left + 17, top + 88, Art.DIM, false);
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            if (getFocused() instanceof EditBox) {
                save();
                return true;
            }
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override public void onClose() { minecraft.setScreen(back); }
}

package io.github.rakjsu.binnacle.client;

import io.github.rakjsu.binnacle.core.Waypoint;
import io.github.rakjsu.binnacle.share.ShareNet;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

/** Who should receive this waypoint? */
public final class ShareScreen extends Screen {
    private static final int W = 250, H = 178, ROW = 20, ROWS = 5, AGAIN = 40, PATIENCE = 100;

    private final Screen back;
    private final Waypoint what;
    private UUID chosen;
    private String name = "";
    private Component said;
    private boolean good;
    private BrassButton send;
    private int left, top, scroll, age;
    /** Ticks since a place was sent and not answered yet, or -1. */
    private int waiting = -1;

    ShareScreen(Screen back, Waypoint what) {
        super(Component.translatable("binnacle.share.title", what.name()));
        this.back = back;
        this.what = what;
        Sharing.people = null;
    }

    @Override public boolean isPauseScreen() { return false; }

    /** Otherwise Enter would press Back, the only lit button. */
    @Override protected void setInitialFocus() {}

    @Override protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        int half = (W - 32 - 4) / 2;
        send = addRenderableWidget(new BrassButton(left + 16, top + 148, half, 16, Component.translatable("binnacle.share.send"), b -> send()));
        addRenderableWidget(new BrassButton(left + 20 + half, top + 148, half, 16, Component.translatable("binnacle.share.back"), b -> onClose()));
        refresh();
    }

    private static List<ShareNet.Person> people() { return Sharing.people == null ? List.of() : Sharing.people; }

    @Override public void tick() {
        if (!Sharing.on) {
            onClose();
            return;
        }
        if (age++ % AGAIN == 0) Sharing.ask();
        if (waiting >= 0 && (Sharing.reply != null || ++waiting > PATIENCE)) {
            good = Boolean.TRUE.equals(Sharing.reply);
            said = Component.translatable(good ? "binnacle.share.sent" : "binnacle.share.not_sent", name);
            waiting = -1;
            if (good) chosen = null;        // a double click would send it twice
        }
        refresh();
    }

    private void refresh() { send.active = waiting < 0 && people().stream().anyMatch(p -> p.id().equals(chosen)); }

    private void send() {
        refresh();
        if (!send.active) return;
        said = null;
        waiting = 0;
        Sharing.send(chosen, what);
        refresh();
    }

    private void choose(ShareNet.Person p) {
        if (waiting >= 0) return;
        chosen = p.id();
        name = p.name();
        said = null;
        refresh();
    }

    private int listTop() { return top + 30; }

    private int row(double x, double y) {
        if (x < left + 16 || x >= left + W - 16 || y < listTop() || y >= listTop() + ROWS * ROW) return -1;
        int i = (int) (y - listTop() + scroll) / ROW;
        return i < people().size() ? i : -1;
    }

    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float part) {
        g.fill(0, 0, width, height, 0xff0a0e18);
        Art.Pieces p = new Art.Pieces(g);
        Art.plate(p, left, top, W, H);
        p.draw();
        String head = font.plainSubstrByWidth(title.getString(), W - 40);
        g.drawString(font, head, left + (W - font.width(head)) / 2, top + 14, Art.GOLD, false);
        List<ShareNet.Person> all = people();
        scroll = Mth.clamp(scroll, 0, Math.max(0, (all.size() - ROWS) * ROW));
        int over = row(mouseX, mouseY);
        g.enableScissor(left, listTop(), left + W, listTop() + ROWS * ROW);
        Art.Pieces rows = new Art.Pieces(g);
        for (int i = 0; i < all.size(); i++) Art.box(rows, i == over || all.get(i).id().equals(chosen) ? Art.Box.ROW_LIT : Art.Box.ROW, left + 16, listTop() + i * ROW - scroll, W - 32, ROW - 3);
        rows.draw();
        Component friend = Component.translatable("binnacle.share.friend");
        for (int i = 0; i < all.size(); i++) {
            ShareNet.Person who = all.get(i);
            int y = listTop() + i * ROW - scroll;
            if (y <= listTop() - ROW || y >= listTop() + ROWS * ROW) continue;
            var info = minecraft.getConnection() == null ? null : minecraft.getConnection().getPlayerInfo(who.id());
            if (info != null) PlayerFaceRenderer.draw(g, info.getSkin(), left + 21, y + 4, 9);
            g.drawString(font, who.name(), left + 35, y + 5, who.id().equals(chosen) ? Art.GOLD : Art.CREAM, false);
            if (who.friend()) g.drawString(font, friend, left + W - 22 - font.width(friend), y + 5, Art.DIM, false);
        }
        g.disableScissor();
        if (all.isEmpty()) g.drawWordWrap(font, Component.translatable(Sharing.people == null ? "binnacle.land.asking" : "binnacle.share.nobody"), left + 18, listTop() + 4, W - 36, Art.DIM);
        String line = font.plainSubstrByWidth((said != null ? said : Component.translatable("binnacle.share.hint")).getString(), W - 24);
        g.drawString(font, line, left + (W - font.width(line)) / 2, top + 135, said == null ? Art.DIM : good ? Art.GOLD : Art.NORTH, false);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) return true;
        int i = row(x, y);
        if (i < 0 || button != 0) return false;
        choose(people().get(i));
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        scroll -= (int) Math.round(dy * ROW);
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        List<ShareNet.Person> all = people();
        if ((key == GLFW.GLFW_KEY_DOWN || key == GLFW.GLFW_KEY_UP) && !all.isEmpty()) {
            int i = -1;
            for (int k = 0; k < all.size(); k++) if (all.get(k).id().equals(chosen)) i = k;
            i = Mth.clamp(i + (key == GLFW.GLFW_KEY_DOWN ? 1 : -1), 0, all.size() - 1);
            choose(all.get(i));
            scroll = Mth.clamp(scroll, (i - ROWS + 1) * ROW, i * ROW);
            return true;
        }
        if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && getFocused() == null) {
            send();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override public void onClose() { minecraft.setScreen(back); }
}

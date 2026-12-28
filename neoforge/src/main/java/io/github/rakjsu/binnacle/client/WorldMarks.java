package io.github.rakjsu.binnacle.client;

import io.github.rakjsu.binnacle.core.Waypoint;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
* The waypoints visible in the world. Drawn on the GUI, at the screen point where the place appears: so no shader erases them, and they
* cost world rendering nothing.
 */
public final class WorldMarks {
    /** How close to the crosshair, in screen dots, the name shows. */
    private static final float NEAR = 36;

    private static final Matrix4f TO_SCREEN = new Matrix4f();
    private static Vec3 eye = Vec3.ZERO;
    private static final Vector4f POINT = new Vector4f();

    private record Label(int meters, String text, int wide) {}
    private static final Map<Waypoint, Label> LABELS = new HashMap<>();

    private WorldMarks() {}

    /** The game says from where and which way it looks; we keep it for when the GUI is drawn. */
    public static void camera(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        TO_SCREEN.set(e.getProjectionMatrix()).mul(e.getModelViewMatrix());
        eye = e.getCamera().getPosition();
    }

    public static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.level == null || !Settings.IN_WORLD.get() || mc.screen instanceof MapScreen || Marks.all().isEmpty()) return;
        String here = Marks.here();
        Art.Pieces p = new Art.Pieces(g);
        float w = g.guiWidth(), h = g.guiHeight(), best = NEAR * NEAR, bx = 0, by = 0;
        Waypoint aimed = null;
        for (Waypoint m : Marks.all()) {
            if (!m.visible() || !m.dimension().equals(here)) continue;
            if (m.distance(eye.x, eye.y - 1.6, eye.z) < 3) continue;      // already there
            POINT.set((float) (m.x() + .5 - eye.x), (float) (m.y() + 1.5 - eye.y), (float) (m.z() + .5 - eye.z), 1).mul(TO_SCREEN);
            if (POINT.w <= .05f) continue;      // behind the viewer
            float x = (POINT.x / POINT.w * .5f + .5f) * w, y = (.5f - POINT.y / POINT.w * .5f) * h;
            if (x < -6 || y < -6 || x > w + 6 || y > h + 6) continue;
            Art.marker(p, x, y, m.color());
            float d = (x - w / 2) * (x - w / 2) + (y - h / 2) * (y - h / 2);
            if (d >= best) continue;
            best = d;
            aimed = m;
            bx = x;
            by = y;
        }
        if (aimed == null) {
            p.draw();
            return;
        }
        Label label = label(aimed, (int) aimed.distance(eye.x, eye.y, eye.z));
        int x = Math.round(bx - (label.wide + 11) / 2f), y = Math.round(by + 8);
        Art.plaque(p, x, y, label.wide + 11, 14);
        p.draw();
        mc.font.drawInBatch(label.text, x + 6, y + 3, Art.CREAM, false, g.pose().last().pose(), g.bufferSource(), net.minecraft.client.gui.Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        g.flush();
    }

    private static Label label(Waypoint m, int meters) {
        Label l = LABELS.get(m);
        if (l != null && l.meters == meters) return l;
        if (LABELS.size() > 200) LABELS.clear();
        String text = m.name() + "  " + meters + " m";
        l = new Label(meters, text, Minecraft.getInstance().font.width(text));
        LABELS.put(m, l);
        return l;
    }
}

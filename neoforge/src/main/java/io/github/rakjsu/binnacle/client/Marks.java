package io.github.rakjsu.binnacle.client;

import io.github.rakjsu.binnacle.Binnacle;
import io.github.rakjsu.binnacle.core.Waypoint;
import io.github.rakjsu.binnacle.core.Waypoints;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;

/** The waypoints of the player's world. */
public final class Marks {
    private static Path file;
    private static Waypoints marks = new Waypoints();
    private static boolean dead, unread;
    /** Goes up with every change, for whoever keeps a list made from these. */
    static int version;

    private Marks() {}

    /** Joined a world, or changed dimension: one file serves all of them. */
    static void open(Path world) {
        Path now = world.resolve("waypoints.txt");
        if (now.equals(file)) return;
        file = now;
        marks = new Waypoints();
        unread = true;
        read();
    }

    /** Reads the file, if not done yet. @return whether it may now be overwritten */
    private static boolean read() {
        if (!unread) return true;
        Waypoints old;
        try {
            old = Waypoints.load(file);
        } catch (IOException e) {
            Binnacle.LOG.warn("could not read waypoints in {}; the file is left as is", file, e);
            return false;
        }
        unread = false;
        marks.all().forEach(old::add);       // the ones made while it would not open
        marks = old;
        if (old.damaged()) try {
            Files.copy(file, file.resolveSibling("waypoints.txt.broken"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            Binnacle.LOG.warn("could not keep a copy of {}", file, e);
        }
        return true;
    }

    static void close() {
        file = null;
        marks = new Waypoints();
        dead = false;
    }

    public static List<Waypoint> all() { return marks.all(); }

    public static String here() { return Minecraft.getInstance().level.dimension().location().toString(); }

    public static void change(Consumer<Waypoints> how) {
        if (file == null) return;
        boolean known = read();
        how.accept(marks);
        version++;
        if (!known) return;
        Path to = file;
        String text = marks.text();
        MapSession.run(() -> {
            try {
                Waypoints.save(to, text);
            } catch (IOException e) {
                Binnacle.LOG.warn("could not save waypoints to {}", to, e);
            }
        });
    }

    /** A new waypoint here, with a name and colour not used yet. */
    static Waypoint fresh(int x, int y, int z) { return fresh(x, y, z, here()); }

    static Waypoint fresh(int x, int y, int z, String dimension) {
        int n = (int) marks.all().stream().filter(w -> !w.death()).count();
        return new Waypoint(I18n.get("binnacle.waypoint.new_name", n + 1), Waypoint.COLORS[n % (Waypoint.COLORS.length - 1)], x, y, z, dimension, true, false);
    }

    static void tick(LocalPlayer p) {
        boolean now = p.isDeadOrDying();
        if (now && !dead && Settings.DEATH.get()) change(w -> w.died(new Waypoint(I18n.get("binnacle.waypoint.death"), 0xf0f0f4, p.getBlockX(), p.getBlockY(), p.getBlockZ(), here(), true, true)));
        dead = now;
    }
}

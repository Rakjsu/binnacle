package io.github.rakjsu.binnacle.core;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The waypoints of a world, in all dimensions. On disk, a text with one waypoint per line. */
public final class Waypoints {
    private static final String HEAD = "binnacle waypoints 1";

    private final List<Waypoint> all = new ArrayList<>();
    private boolean damaged;

    public List<Waypoint> all() { return Collections.unmodifiableList(all); }
    public void add(Waypoint w) { all.add(w); }
    public void remove(Waypoint w) { all.remove(w); }

    /** Swaps one waypoint for another at the same list position; if the old one is gone, appends. */
    public void replace(Waypoint old, Waypoint now) {
        int i = all.indexOf(old);
        if (i < 0) all.add(now);
        else all.set(i, now);
    }

    /** Only the last death stays. */
    public void died(Waypoint w) {
        all.removeIf(Waypoint::death);
        all.add(w);
    }

    /** The file had lines that could not be understood: before writing over it, keep a copy. */
    public boolean damaged() { return damaged; }

    public String text() {
        StringBuilder b = new StringBuilder(HEAD).append('\n');
        for (Waypoint w : all)
            b.append(String.format("%06x", w.color())).append('\t').append(w.x()).append('\t').append(w.y()).append('\t').append(w.z()).append('\t').append(w.visible() ? "on" : "off").append('\t')
                .append(w.death() ? "death" : "place").append('\t').append(escape(w.dimension())).append('\t').append(escape(w.name())).append('\n');
        return b.toString();
    }

    public static Waypoints parse(String text) {
        Waypoints out = new Waypoints();
        String[] lines = text.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].endsWith("\r") ? lines[i].substring(0, lines[i].length() - 1) : lines[i];
            if (line.isBlank() || i == 0 && line.equals(HEAD)) continue;
            String[] p = line.split("\t", -1);
            try {
                if (p.length != 8) throw new IllegalArgumentException();
                out.all.add(new Waypoint(plain(p[7]), Integer.parseInt(p[0], 16), Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]), plain(p[6]), p[4].equals("on"), p[5].equals("death")));
            } catch (IllegalArgumentException e) {
                out.damaged = true;
            }
        }
        return out;
    }

    public static Waypoints load(Path file) throws IOException {
        try {
            SafeFile.recover(file);
            return parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
        } catch (NoSuchFileException e) {
            return new Waypoints();
        }
    }

    public static void save(Path file, String text) throws IOException {
        SafeFile.write(file, ByteBuffer.wrap(text.getBytes(StandardCharsets.UTF_8)));
    }

    private static String escape(String s) { return s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r"); }

    private static String plain(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 == s.length()) { b.append(c); continue; }
            char n = s.charAt(++i);
            b.append(n == 't' ? '\t' : n == 'n' ? '\n' : n == 'r' ? '\r' : n);
        }
        return b.toString();
    }
}

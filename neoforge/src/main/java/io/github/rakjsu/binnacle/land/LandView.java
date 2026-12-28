package io.github.rakjsu.binnacle.land;

import io.github.rakjsu.binnacle.core.land.Land;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What the server told the player about land. It only holds data, so it can exist on both sides. */
public final class LandView {
    /** A protected chunk. @param who the owner's number, given by the server */
    public record Plot(int who, boolean loaded) {}
    public record Person(UUID id, String name) {}

    public static boolean on;
    /** Does the server let its players see cave maps? Yes, unless it says otherwise. */
    public static boolean caves = true;
    public static boolean ready;
    public static final Map<Long, Plot> PLOTS = new HashMap<>();
    public static final Map<Integer, Person> PEOPLE = new HashMap<>();
    public static LandNet.Mine mine = LandNet.Mine.NOTHING;
    /** Until when the last note stays visible. */
    public static long noteUntil;

    private LandView() {}

    public static Plot at(int cx, int cz) { return PLOTS.get(Land.key(cx, cz)); }

    static void plots(LandNet.Plots m) {
        if (m.first()) PLOTS.clear();
        for (int i = 0; i < m.keys().length; i++) PLOTS.put(m.keys()[i], new Plot(m.who()[i] >> 1, (m.who()[i] & 1) != 0));
        if (m.last()) ready = true;
    }

    static void change(LandNet.Change m) {
        long key = Land.key(m.cx(), m.cz());
        if (m.who() < 0) PLOTS.remove(key);
        else PLOTS.put(key, new Plot(m.who(), m.loaded()));
    }

    static void mine(LandNet.Mine m) {
        mine = m;
        if (m.note() != LandNet.Note.NONE) noteUntil = System.currentTimeMillis() + 3000;
    }

    static void people(List<LandNet.Known> all) { for (LandNet.Known k : all) PEOPLE.put(k.number(), new Person(k.id(), k.name())); }

    /** Left the server. */
    public static void forget() {
        on = false;
        caves = true;
        leave();
    }

    /** Closed Land mode, or changed dimension: the server stops sending updates, and what was known goes stale. */
    public static void leave() {
        ready = false;
        PLOTS.clear();
        PEOPLE.clear();
        mine = LandNet.Mine.NOTHING;
    }
}

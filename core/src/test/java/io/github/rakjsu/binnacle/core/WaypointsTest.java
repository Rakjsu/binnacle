package io.github.rakjsu.binnacle.core;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WaypointsTest {
    @TempDir Path dir;

    private static Waypoint at(String name, boolean death) { return new Waypoint(name, 0x42a4dc, -30_000_000, -64, 12, "minecraft:overworld", true, death); }

    @Test void comesBackFromDiskEvenWithStrangeNames() throws Exception {
        Waypoints w = new Waypoints();
        for (String name : new String[] {"Casa", "дом", "家", "a\tb\\n\\\\c", "", "linha\nnova"}) w.add(at(name, false));
        w.add(at("fim", true).show(false));
        Path f = dir.resolve("a/waypoints.txt");
        Waypoints.save(f, w.text());
        Waypoints q = Waypoints.load(f);
        assertEquals(w.all(), q.all());
        assertFalse(q.damaged());
        assertEquals(0, Waypoints.load(dir.resolve("nenhum")).all().size());
    }

    @Test void onlyTheLastDeathStays() {
        Waypoints w = new Waypoints();
        w.add(at("Casa", false));
        w.died(at("1", true));
        w.died(at("2", true));
        assertEquals(2, w.all().size());
        assertEquals("2", w.all().getLast().name());
    }

    @Test void aBrokenLineDoesNotTakeTheOthersWithIt() {
        Waypoints w = new Waypoints();
        w.add(at("Casa", false));
        w.add(at("Mina", false));
        String text = w.text().replace("Mina", "Mina\textra") + "lixo\n";
        Waypoints q = Waypoints.parse(text.replace("\n", "\r\n"));
        assertEquals(1, q.all().size());
        assertTrue(q.damaged());
    }

    @Test void replacingKeepsThePlaceInTheList() {
        Waypoints w = new Waypoints();
        Waypoint a = at("a", false), b = at("b", false);
        w.add(a);
        w.add(b);
        w.replace(a, at("c", false));
        assertEquals("c", w.all().getFirst().name());
        w.replace(a, at("d", false));
        assertEquals(3, w.all().size());
    }

    @Test void halfAnEmojiDoesNotStopTheSaving() throws Exception {
        Waypoints w = new Waypoints();
        w.add(at("x".repeat(39) + "\ud83d\ude00", false));
        assertEquals(39, w.all().getFirst().name().length());
        w.add(at("a\ud83db", false));
        w.add(at("\ud83d\ude00", false));
        Path f = dir.resolve("w.txt");
        Waypoints.save(f, w.text());
        assertEquals(3, Waypoints.load(f).all().size());
        assertEquals("\ud83d\ude00", Waypoints.load(f).all().getLast().name());
    }

    @Test void aLongNameIsCut() { assertEquals(Waypoint.LONGEST, at("x".repeat(200), false).name().length()); }
}

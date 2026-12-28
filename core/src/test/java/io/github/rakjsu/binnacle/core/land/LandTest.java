package io.github.rakjsu.binnacle.core.land;

import static org.junit.jupiter.api.Assertions.*;

import io.github.rakjsu.binnacle.core.land.Land.Answer;
import java.io.IOException;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LandTest {
    static final UUID ANA = new UUID(1, 1), BIA = new UUID(2, 2), CAIO = new UUID(3, 3);
    static final String WORLD = "minecraft:overworld", NETHER = "minecraft:the_nether";

    private static Land land() {
        Land l = new Land();
        l.limits(4, 2);
        l.meet(ANA, "Ana", 10);
        l.meet(BIA, "Bia", 10);
        l.meet(CAIO, "Caio", 10);
        return l;
    }

    @Test void whoArrivesFirstKeepsThePlace() {
        Land l = land();
        Land.Realm w = l.realm(WORLD);
        assertEquals(Answer.DONE, w.claim(ANA, -1, 5));
        assertEquals(Answer.SAME, w.claim(ANA, -1, 5));
        assertEquals(Answer.TAKEN, w.claim(BIA, -1, 5));
        assertEquals("Ana", w.at(-1, 5).owner().name());
        assertNull(w.at(-1, 6));
        assertNull(l.realm(NETHER).at(-1, 5));
        assertEquals(Answer.NOT_YOURS, w.release(BIA, -1, 5));
        assertEquals(Answer.DONE, w.release(ANA, -1, 5));
        assertEquals(Answer.SAME, w.release(ANA, -1, 5));
        assertEquals(Answer.DONE, w.claim(BIA, -1, 5));
    }

    @Test void theLimitCountsAllDimensionsAndReleasingGivesItBack() {
        Land l = land();
        for (int i = 0; i < 2; i++) assertEquals(Answer.DONE, l.realm(WORLD).claim(ANA, i, 0));
        for (int i = 0; i < 2; i++) assertEquals(Answer.DONE, l.realm(NETHER).claim(ANA, i, 0));
        assertEquals(Answer.FULL, l.realm(WORLD).claim(ANA, 9, 9));
        l.realm(NETHER).release(ANA, 0, 0);
        assertEquals(Answer.DONE, l.realm(WORLD).claim(ANA, 9, 9));
        l.owner(ANA).extra(1, 0);
        assertEquals(5, l.mostClaims(l.owner(ANA)));
        assertEquals(Answer.DONE, l.realm(WORLD).claim(ANA, 8, 8));
        assertEquals(Answer.DONE, l.realm(WORLD).claim(BIA, 7, 7));
    }

    @Test void onlyOwnLandIsKeptLoadedAndReleasingStopsIt() {
        Land l = land();
        Land.Realm w = l.realm(WORLD);
        assertEquals(Answer.NOT_YOURS, w.load(ANA, 0, 0, true));
        for (int i = 0; i < 3; i++) w.claim(ANA, i, 0);
        assertEquals(Answer.DONE, w.load(ANA, 0, 0, true));
        assertEquals(Answer.SAME, w.load(ANA, 0, 0, true));
        assertEquals(Answer.DONE, w.load(ANA, 1, 0, true));
        assertEquals(Answer.FULL, w.load(ANA, 2, 0, true));
        w.release(ANA, 0, 0);
        assertEquals(1, l.owner(ANA).loads());
        assertEquals(Answer.DONE, w.load(ANA, 2, 0, true));
        assertEquals(Answer.NOT_YOURS, w.load(BIA, 2, 0, false));
        assertEquals(Answer.DONE, w.load(ANA, 2, 0, false));
        assertEquals(1, l.owner(ANA).loads());
    }

    @Test void loweringTheLimitTakesNothingAway() {
        Land l = land();
        for (int i = 0; i < 4; i++) l.realm(WORLD).claim(ANA, i, 0);
        l.limits(1, 0);
        assertEquals(4, l.owner(ANA).claims());
        assertEquals(Answer.FULL, l.realm(WORLD).claim(ANA, 5, 0));
    }

    @Test void friendsMayAndStrangersMayNot() {
        Land l = land();
        Land.Realm w = l.realm(WORLD);
        w.claim(ANA, 0, 0);
        Land.Plot p = w.at(0, 0);
        assertTrue(p.lets(ANA));
        assertFalse(p.lets(BIA));
        assertFalse(p.lets(null));
        l.owner(ANA).befriend(BIA, true);
        assertTrue(p.lets(BIA));
        assertEquals(Answer.NOT_YOURS, w.release(BIA, 0, 0));
        w.claim(BIA, 1, 0);
        assertFalse(w.at(1, 0).lets(ANA), "friendship only counts for whoever gave it");
        l.owner(ANA).befriend(BIA, false);
        assertFalse(p.lets(BIA));
        l.owner(ANA).befriend(ANA, true);
        assertTrue(l.owner(ANA).friends().isEmpty());
    }

    @Test void whatMovesByItselfAsksTheLandItComesFrom() {
        Land l = land();
        Land.Realm w = l.realm(WORLD);
        w.claim(ANA, 0, 0);
        w.claim(ANA, 1, 0);
        w.claim(BIA, 2, 0);
        Land.Plot a = w.at(0, 0), a2 = w.at(1, 0), b = w.at(2, 0), wild = w.at(9, 9);
        assertTrue(Land.flows(a, a2));
        assertTrue(Land.flows(a, wild));
        assertTrue(Land.flows(wild, wild));
        assertFalse(Land.flows(wild, a));
        assertFalse(Land.flows(b, a));
        l.owner(ANA).befriend(BIA, true);
        assertTrue(Land.flows(b, a));
        assertFalse(Land.flows(a, b));
    }

    @Test void comesBackFromDiskEqual() throws IOException {
        Land l = land();
        l.realm(WORLD).claim(ANA, -1_875_000, 1_875_000);
        l.realm(NETHER).claim(ANA, 3, -3);
        l.realm(NETHER).load(ANA, 3, -3, true);
        l.realm(WORLD).claim(BIA, 0, 0);
        l.owner(ANA).befriend(CAIO, true);
        l.owner(ANA).open(true);
        l.owner(BIA).extra(7, 2);
        Land q = Land.read(l.bytes());
        q.limits(4, 2);
        assertEquals("Ana", q.realm(WORLD).at(-1_875_000, 1_875_000).owner().name());
        assertTrue(q.realm(NETHER).at(3, -3).loaded());
        assertEquals(2, q.owner(ANA).claims());
        assertEquals(1, q.owner(ANA).loads());
        assertTrue(q.realm(NETHER).at(3, -3).lets(CAIO));
        assertTrue(q.owner(ANA).open());
        assertEquals(11, q.mostClaims(q.owner(BIA)));
        assertEquals(10, q.owner(BIA).lastSeen());
        assertArrayEquals(l.bytes(), q.bytes());
        assertEquals(0, Land.read(new Land().bytes()).owners().size());
    }

    @Test void aBrokenFileIsAnErrorAndNeverALandWithHoles() throws IOException {
        Land l = land();
        for (int i = 0; i < 4; i++) l.realm(WORLD).claim(ANA, i, i);
        byte[] good = l.bytes();
        Random random = new Random(3);
        for (int i = 0; i < 400; i++) {
            byte[] bad = i % 2 == 0 ? java.util.Arrays.copyOf(good, random.nextInt(good.length)) : good.clone();
            if (i % 2 == 1) bad[random.nextInt(bad.length)] ^= (byte) (1 << random.nextInt(8));
            assertThrows(IOException.class, () -> Land.read(bad), "case " + i);
        }
    }

    @Test void clearingSomeoneFreesEverything() {
        Land l = land();
        l.realm(WORLD).claim(ANA, 0, 0);
        l.realm(NETHER).claim(ANA, 0, 0);
        l.realm(WORLD).claim(BIA, 1, 0);
        assertEquals(2, l.clear(ANA));
        assertNull(l.realm(WORLD).at(0, 0));
        assertNotNull(l.realm(WORLD).at(1, 0));
        assertEquals(0, l.owner(ANA).claims());
    }
}

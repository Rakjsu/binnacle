package io.github.rakjsu.binnacle.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class ExchangeTest {
    private final UUID ana = new UUID(0, 1), bia = new UUID(0, 2), caio = new UUID(0, 3);
    private final Exchange x = new Exchange();

    @Test void onlyThoseWhoWantReceive() {
        assertEquals(0, x.offer(ana, bia));
        x.open(bia, true);
        assertTrue(x.offer(ana, bia) > 0);
        x.open(bia, false);
        assertEquals(0, x.offer(ana, bia));
        x.open(ana, true);
        assertEquals(0, x.offer(ana, ana));
    }

    @Test void threeWaitingWithEachPersonAndAnAnswerMakesRoom() {
        x.open(bia, true);
        x.open(caio, true);
        int first = x.offer(ana, bia);
        x.offer(ana, bia);
        x.offer(ana, bia);
        assertEquals(0, x.offer(ana, bia));
        assertTrue(x.offer(ana, caio) > 0, "the queue is per person");
        assertTrue(x.offer(caio, bia) > 0, "others still can");
        x.done(caio, first);
        assertEquals(0, x.offer(ana, bia), "only the receiver answers");
        x.done(bia, first);
        x.done(bia, first);
        assertTrue(x.offer(ana, bia) > 0);
        assertEquals(0, x.offer(ana, bia));
    }

    @Test void leavingEarnsTheSenderNothing() {
        x.open(bia, true);
        for (int i = 0; i < 3; i++) x.offer(ana, bia);
        x.left(ana);
        assertEquals(0, x.offer(ana, bia));
        x.left(bia);
        assertEquals(0, x.offer(ana, bia), "whoever left receives nothing");
        x.open(bia, true);
        assertTrue(x.offer(ana, bia) > 0, "the queue of whoever left is gone");
    }

    @Test void nobodyIsBuried() {
        x.open(bia, true);
        int sent = 0;
        for (int i = 10; i < 60; i++) if (x.offer(new UUID(0, i), bia) > 0) sent++;
        assertEquals(Exchange.MOST, sent);
    }

    @Test void aNameFromOutsideIsPlain() {
        assertEquals("Casa", Exchange.clean(" \u00a7k\u00a7cCasa\n\t"));
        assertEquals("abc", Exchange.clean("a\u202eb\u2066c\u0007"));
        assertEquals("", Exchange.clean("\u00a7"));
        assertEquals("дом 家 \ud83d\ude00", Exchange.clean("дом 家 \ud83d\ude00"));
        assertEquals("", Exchange.clean("\u200d\u3164 \u2800"));
        assertEquals("ab", Exchange.clean("a\ud83db"));
        assertEquals("", Exchange.clean("\u00a7\n"));
    }

    @Test void theQueueHasALimitAndNoTwins() {
        Offers o = new Offers();
        Waypoint w = new Waypoint("Casa", 0xff0000, 1, 2, 3, "minecraft:overworld", true, false);
        for (int i = 1; i <= Exchange.MOST; i++) assertTrue(o.add(new Offers.Offer(i, ana, "Ana", w)));
        assertFalse(o.add(new Offers.Offer(99, ana, "Ana", w)));
        assertEquals(Exchange.MOST, o.all().getFirst().number());
        assertTrue(o.remove(o.all().getFirst()));
        assertFalse(o.add(new Offers.Offer(5, bia, "Bia", w)));
    }
}

package io.github.rakjsu.binnacle.core;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class LabelsTest {
    @Test void theFirstKeepsThePlace() {
        Labels l = new Labels();
        assertTrue(l.fits(0, 0, 50, 12));
        assertFalse(l.fits(49, 11, 50, 12));
        assertFalse(l.fits(10, 2, 5, 5), "inside another");
        assertTrue(l.fits(50, 0, 50, 12), "side by side");
        assertTrue(l.fits(0, 12, 50, 12), "right below");
        assertFalse(l.fits(-10, -10, 500, 500), "around all");
        l.clear();
        assertTrue(l.fits(49, 11, 50, 12));
    }

    @Test void aRefusedNameTakesNoRoom() {
        Labels l = new Labels();
        l.fits(0, 0, 50, 12);
        l.fits(40, 0, 50, 12);
        assertTrue(l.fits(60, 0, 50, 12));
    }
}

package io.github.rakjsu.binnacle.core;

import java.util.ArrayList;
import java.util.List;

/** Which names fit on the map without covering one another. Whoever asks first keeps the place. */
public final class Labels {
    private final List<float[]> taken = new ArrayList<>();

    public void clear() { taken.clear(); }

    /** @return whether there is room; if so, the place is taken */
    public boolean fits(float x, float y, float wide, float high) {
        for (float[] t : taken) if (x < t[2] && x + wide > t[0] && y < t[3] && y + high > t[1]) return false;
        taken.add(new float[] {x, y, x + wide, y + high});
        return true;
    }
}

package io.github.rakjsu.binnacle.share;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** How many requests each player has left: refills one per tick, up to {@link #BURST}. No human gets close; a malicious program does. */
public final class Patience {
    private static final int BURST = 40;
    private final Map<UUID, long[]> left = new HashMap<>();

    public boolean spend(UUID who, int cost, long tick) {
        long[] has = left.computeIfAbsent(who, k -> new long[] {BURST, tick});
        has[0] = Math.min(BURST, has[0] + tick - has[1]);
        has[1] = tick;
        if (has[0] < cost) return false;
        has[0] -= cost;
        return true;
    }

    public void forget(UUID who) { left.remove(who); }
    public void clear() { left.clear(); }
}

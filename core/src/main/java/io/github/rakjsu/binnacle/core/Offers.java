package io.github.rakjsu.binnacle.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** The places others sent and the player has not answered yet. They live only while the world is open. */
public final class Offers {
    /** @param number how the server knows it */
    public record Offer(int number, UUID from, String sender, Waypoint place) {}

    private final List<Offer> all = new ArrayList<>();

    /** Newest first. */
    public List<Offer> all() { return Collections.unmodifiableList(all); }

    /** @return false if there is no room, or it is already here */
    public boolean add(Offer o) {
        if (all.size() >= Exchange.MOST || all.stream().anyMatch(x -> x.number == o.number)) return false;
        all.addFirst(o);
        return true;
    }

    public boolean remove(Offer o) { return all.remove(o); }
    public void clear() { all.clear(); }
}

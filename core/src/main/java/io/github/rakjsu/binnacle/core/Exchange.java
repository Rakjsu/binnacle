package io.github.rakjsu.binnacle.core;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Who may send a waypoint to whom, on the server. It counts what waits for an answer, and never keeps the places. */
public final class Exchange {
    /** How many places one person may have waiting with another, and how many anyone may have waiting in all. */
    public static final int EACH = 3, MOST = 20;

    private final Set<UUID> open = new HashSet<>();
    /** For each receiver, who sent each unanswered place. */
    private final Map<UUID, Map<Integer, UUID>> waiting = new HashMap<>();
    private int last;

    /** Does this person want to receive places? Nobody does until they say so. */
    public void open(UUID who, boolean on) {
        if (on) open.add(who);
        else open.remove(who);
    }

    public boolean takes(UUID who) { return open.contains(who); }

    /** @return the number of the place, or 0 if it cannot be delivered */
    public int offer(UUID from, UUID to) {
        if (from.equals(to) || !takes(to)) return 0;
        Map<Integer, UUID> queue = waiting.computeIfAbsent(to, k -> new LinkedHashMap<>());
        if (queue.size() >= MOST || queue.values().stream().filter(from::equals).count() >= EACH) return 0;
        queue.put(++last, from);
        return last;
    }

    /** The receiver kept or refused it: which one is nobody else's business. */
    public void done(UUID who, int number) {
        Map<Integer, UUID> queue = waiting.get(who);
        if (queue != null) queue.remove(number);
    }

    /** Left the game. What they had sent keeps waiting: leaving and coming back does not earn anyone more turns. */
    public void left(UUID who) {
        open.remove(who);
        waiting.remove(who);
    }

    public void clear() {
        open.clear();
        waiting.clear();
    }

    /** A name that came from someone else: no colors, line breaks or invisible characters. */
    public static String clean(String name) {
        StringBuilder b = new StringBuilder();
        name.codePoints().forEach(new java.util.function.IntConsumer() {
            boolean code;

            @Override public void accept(int c) {
                if (code) code = false;
                else if (c == '\u00a7') code = true;
                else {
                    int type = Character.getType(c);
                    boolean joiner = c == 0x200d;      // holds emoji together
                    if (joiner || type != Character.CONTROL && type != Character.FORMAT && type != Character.LINE_SEPARATOR && type != Character.PARAGRAPH_SEPARATOR && type != Character.SURROGATE) b.appendCodePoint(c);
                }
            }
        });
        // letters that draw nothing
        boolean blank = b.codePoints().allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c) || c == 0x200d || c == 0x2800 || c == 0x3164 || c == 0xffa0 || c == 0x115f || c == 0x1160);
        return blank ? "" : b.toString().strip();
    }
}

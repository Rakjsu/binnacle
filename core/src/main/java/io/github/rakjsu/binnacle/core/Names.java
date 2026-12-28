package io.github.rakjsu.binnacle.core;

import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;

/** A number for each name, while the game is open. The file stores the names: the mod list may change between sessions. */
public final class Names {
    private final ConcurrentHashMap<String, Integer> ids = new ConcurrentHashMap<>();
    private final int max;
    private volatile String[] names = {""};

    public Names(int max) { this.max = max; }

    /** Zero is "unknown", and also the answer for anyone who arrives when the table is full. */
    public int id(String name) {
        Integer known = ids.get(name);
        return known != null ? known : add(name);
    }

    private synchronized int add(String name) {
        Integer known = ids.get(name);
        if (known != null) return known;
        int id = names.length;
        if (name.isEmpty() || id > max) return 0;
        String[] more = Arrays.copyOf(names, id + 1);
        more[id] = name;
        names = more;
        ids.put(name, id);
        return id;
    }

    public String name(int id) {
        String[] all = names;
        return id < all.length ? all[id] : "";
    }

    public int size() { return names.length; }
}

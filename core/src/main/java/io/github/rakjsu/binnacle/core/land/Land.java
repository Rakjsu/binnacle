package io.github.rakjsu.binnacle.core.land;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.zip.CRC32;

/** Who owns each chunk of a world, in all dimensions. Only the server thread touches this. */
public final class Land {
    public enum Answer { DONE, SAME, TAKEN, FULL, NOT_YOURS }

    private static final int MAGIC = 0x424e4c44, VERSION = 1;

    private final Map<UUID, Owner> owners = new LinkedHashMap<>();
    private final Map<String, Realm> realms = new TreeMap<>();
    private int claims = 64, loads = 9;

    /** Someone who has joined the world. Only the server changes it. */
    public static final class Owner {
        private final UUID id;
        private String name;
        private final Set<UUID> friends = new TreeSet<>();
        private boolean open;
        private int extraClaims, extraLoads, claims, loads;
        private long lastSeen;

        private Owner(UUID id, String name) {
            this.id = id;
            this.name = name;
        }

        public UUID id() { return id; }
        public String name() { return name; }
        public Set<UUID> friends() { return Collections.unmodifiableSet(friends); }
        /** Doors, buttons and levers free for anyone. */
        public boolean open() { return open; }
        public void open(boolean on) { open = on; }
        public int claims() { return claims; }
        public int loads() { return loads; }
        public long lastSeen() { return lastSeen; }

        public void extra(int claims, int loads) {
            extraClaims = claims;
            extraLoads = loads;
        }

        public void befriend(UUID who, boolean on) {
            if (!on) friends.remove(who);
            else if (!who.equals(id)) friends.add(who);
        }
    }

    /** A protected chunk. */
    public static final class Plot {
        private final Owner owner;
        private boolean loaded;

        private Plot(Owner owner) { this.owner = owner; }

        public Owner owner() { return owner; }
        public boolean loaded() { return loaded; }
        /** May this person touch things here? Null is nobody: mob, dispenser, liquid. */
        public boolean lets(UUID who) { return who != null && (owner.id.equals(who) || owner.friends.contains(who)); }
    }

    /** May what moves by itself, like liquid and pistons, pass from one place to another? Unclaimed land is null. */
    public static boolean flows(Plot from, Plot to) { return to == null || from != null && (from.owner == to.owner || to.owner.friends.contains(from.owner.id)); }

    /** A dimension. */
    public final class Realm {
        private final String name;
        private final Map<Long, Plot> plots = new HashMap<>();

        private Realm(String name) { this.name = name; }

        public String name() { return name; }
        public Map<Long, Plot> plots() { return Collections.unmodifiableMap(plots); }
        public Plot at(int cx, int cz) { return plots.isEmpty() ? null : plots.get(key(cx, cz)); }

        public Answer claim(UUID who, int cx, int cz) {
            Owner o = owner(who);
            Plot p = at(cx, cz);
            if (p != null) return p.owner == o ? Answer.SAME : Answer.TAKEN;
            if (o == null || o.claims >= mostClaims(o)) return Answer.FULL;
            plots.put(key(cx, cz), new Plot(o));
            o.claims++;
            return Answer.DONE;
        }

        public Answer release(UUID who, int cx, int cz) {
            Plot p = at(cx, cz);
            if (p == null) return Answer.SAME;
            if (!p.owner.id.equals(who)) return Answer.NOT_YOURS;
            remove(cx, cz, p);
            return Answer.DONE;
        }

        private void remove(int cx, int cz, Plot p) {
            plots.remove(key(cx, cz));
            p.owner.claims--;
            if (p.loaded) p.owner.loads--;
        }

        public Answer load(UUID who, int cx, int cz, boolean on) {
            Plot p = at(cx, cz);
            if (p == null || !p.owner.id.equals(who)) return Answer.NOT_YOURS;
            if (p.loaded == on) return Answer.SAME;
            if (on && p.owner.loads >= mostLoads(p.owner)) return Answer.FULL;
            p.loaded = on;
            p.owner.loads += on ? 1 : -1;
            return Answer.DONE;
        }
    }

    public static long key(int cx, int cz) { return (long) cx << 32 | cz & 0xffffffffL; }
    public static int x(long key) { return (int) (key >> 32); }
    public static int z(long key) { return (int) key; }

    public Realm realm(String name) { return realms.computeIfAbsent(name, Realm::new); }
    public Collection<Realm> realms() { return Collections.unmodifiableCollection(realms.values()); }
    public Owner owner(UUID who) { return owners.get(who); }
    public Collection<Owner> owners() { return Collections.unmodifiableCollection(owners.values()); }

    /** How much each one may have by default. Lowering the limit takes nothing from those who have it. */
    public void limits(int claims, int loads) {
        this.claims = claims;
        this.loads = loads;
    }

    public int mostClaims(Owner o) { return Math.max(0, claims + o.extraClaims); }
    public int mostLoads(Owner o) { return Math.max(0, loads + o.extraLoads); }

    /** Someone joined or left: note the current name and the time. */
    public Owner meet(UUID who, String name, long now) {
        Owner o = owners.computeIfAbsent(who, id -> new Owner(id, name));
        o.name = name;
        o.lastSeen = now;
        return o;
    }

    /** @return how many chunks were freed */
    public int clear(UUID who) {
        int n = 0;
        for (Realm r : realms.values()) for (var e : Map.copyOf(r.plots).entrySet()) if (e.getValue().owner.id.equals(who)) {
            r.remove(x(e.getKey()), z(e.getKey()), e.getValue());
            n++;
        }
        return n;
    }

    public byte[] bytes() {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(body)) {
            out.writeInt(owners.size());
            Map<Owner, Integer> number = new HashMap<>();
            for (Owner o : owners.values()) {
                number.put(o, number.size());
                id(out, o.id);
                out.writeUTF(o.name);
                out.writeBoolean(o.open);
                out.writeInt(o.extraClaims);
                out.writeInt(o.extraLoads);
                out.writeLong(o.lastSeen);
                out.writeInt(o.friends.size());
                for (UUID f : o.friends) id(out, f);
            }
            out.writeInt((int) realms.values().stream().filter(r -> !r.plots.isEmpty()).count());
            for (Realm r : realms.values()) {
                if (r.plots.isEmpty()) continue;
                out.writeUTF(r.name);
                out.writeInt(r.plots.size());
                for (var e : new TreeMap<>(r.plots).entrySet()) {
                    out.writeLong(e.getKey());
                    out.writeInt(number.get(e.getValue().owner));
                    out.writeBoolean(e.getValue().loaded);
                }
            }
        } catch (IOException e) {
            throw new AssertionError(e);        // cannot fail in memory
        }
        byte[] data = body.toByteArray();
        ByteArrayOutputStream all = new ByteArrayOutputStream(data.length + 16);
        try (DataOutputStream out = new DataOutputStream(all)) {
            out.writeInt(MAGIC);
            out.writeInt(VERSION);
            out.writeInt(data.length);
            out.writeInt(sum(data));
            out.write(data);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        return all.toByteArray();
    }

    /** Any damage is an error: getting half the land back would leave the other half open with nobody knowing. */
    public static Land read(byte[] all) throws IOException {
        try (DataInputStream head = new DataInputStream(new ByteArrayInputStream(all))) {
            if (head.readInt() != MAGIC) throw new IOException("not a land file");
            if (head.readInt() != VERSION) throw new IOException("land from another mod version");
            int length = head.readInt(), sum = head.readInt();
            if (length != all.length - 16) throw new IOException("land file cut off");
            byte[] data = Arrays.copyOfRange(all, 16, all.length);
            if (sum(data) != sum) throw new IOException("land file damaged");
            return body(new DataInputStream(new ByteArrayInputStream(data)));
        } catch (RuntimeException e) {
            throw new IOException("land file damaged", e);
        }
    }

    private static Land body(DataInputStream in) throws IOException {
        Land l = new Land();
        Owner[] number = new Owner[in.readInt()];
        for (int i = 0; i < number.length; i++) {
            Owner o = number[i] = new Owner(id(in), in.readUTF());
            o.open = in.readBoolean();
            o.extraClaims = in.readInt();
            o.extraLoads = in.readInt();
            o.lastSeen = in.readLong();
            for (int f = in.readInt(); f > 0; f--) o.friends.add(id(in));
            l.owners.put(o.id, o);
        }
        for (int n = in.readInt(); n > 0; n--) {
            Realm r = l.realm(in.readUTF());
            for (int p = in.readInt(); p > 0; p--) {
                long key = in.readLong();
                Plot plot = new Plot(number[in.readInt()]);
                plot.loaded = in.readBoolean();
                plot.owner.claims++;
                if (plot.loaded) plot.owner.loads++;
                r.plots.put(key, plot);
            }
        }
        return l;
    }

    private static void id(DataOutputStream out, UUID id) throws IOException {
        out.writeLong(id.getMostSignificantBits());
        out.writeLong(id.getLeastSignificantBits());
    }

    private static UUID id(DataInputStream in) throws IOException { return new UUID(in.readLong(), in.readLong()); }

    private static int sum(byte[] data) {
        CRC32 crc = new CRC32();
        crc.update(data);
        return (int) crc.getValue();
    }
}

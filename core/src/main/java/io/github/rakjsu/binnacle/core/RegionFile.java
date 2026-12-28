package io.github.rakjsu.binnacle.core;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * A region on disk: header and sections with name, size and checksum. An unknown section is skipped, so a newer version can
 * add things. Columns are stored split by subject (blocks, heights, water...), because they compress much better that way.
 */
public final class RegionFile {
    private static final int MAGIC = 0x424e434c, VERSION = 1, COLUMNS = 0x434f4c53, SMALL = 0x4d494e49, WHERE = 0x57484552;

    private RegionFile() {}

    public static void write(Path file, Region r, Names blocks, Names biomes) throws IOException {
        // the small version goes first: from far away, only the start of the file is read
        byte[] small = pack(Mini.of(r).columns, blocks, biomes), data = pack(r.columns, blocks, biomes);
        ByteBuffer all = ByteBuffer.allocate(16 + 24 + small.length + data.length);
        all.putInt(MAGIC).putInt(VERSION).putInt(r.rx).putInt(r.rz).putInt(SMALL).putInt(small.length).putInt(sum(small)).put(small).putInt(COLUMNS).putInt(data.length).putInt(sum(data)).put(data);
        SafeFile.write(file, all.flip());
    }

    private static byte[] pack(long[] columns, Names blocks, Names biomes) throws IOException {
        Table b = new Table(blocks), o = new Table(biomes);
        Planes p = new Planes(columns.length);
        int y = 0, blockId = -1, block = 0, biomeId = -1, biome = 0;
        for (long c : columns) {
            if (!Column.seen(c)) { p.kind[p.n++] = (byte) (c == 0 ? 0 : 64); continue; }
            int water = Column.water(c), id = Column.block(c);
            p.kind[p.n++] = (byte) (32 | water);
            if (id != blockId) block = b.of(blockId = id);
            if ((id = Column.biome(c)) != biomeId) biome = o.of(biomeId = id);
            int up = Column.y(c) - y;
            y += up;
            // up and down as small numbers: so the high byte is almost always zero, and goes away
            p.add(block, up << 1 ^ up >> 31, biome, water > 0 ? b.of(Column.floor(c)) : -1);
        }
        ByteArrayOutputStream body = new ByteArrayOutputStream(1 << 17);
        Deflater deflater = new Deflater(2);
        try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(body, deflater, 1 << 14))) {
            b.write(out);
            o.write(out);
            p.write(out);
        } finally {
            deflater.end();
        }
        return body.toByteArray();
    }

    /** The caves: which pieces exist, and then the columns of all of them in a row. */
    static void writeCaves(Path file, CaveRegion r, Names blocks, Names biomes) throws IOException {
        int n = 0;
        for (CaveRegion.Chunk c : r.chunks) if (c != null) n += c.n;
        ByteBuffer where = ByteBuffer.allocate(4 * n);
        long[] columns = new long[256 * n];
        n = 0;
        for (int s = 0; s < r.chunks.length; s++) if (r.chunks[s] != null) for (int i = 0; i < r.chunks[s].n; i++) {
            where.putInt(r.chunks[s].bands[i] << 10 | s);
            System.arraycopy(r.chunks[s].parts[i], 0, columns, 256 * n++, 256);
        }
        byte[] at = where.array(), data = pack(columns, blocks, biomes);
        ByteBuffer all = ByteBuffer.allocate(16 + 24 + at.length + data.length);
        all.putInt(MAGIC).putInt(VERSION).putInt(r.rx).putInt(r.rz).putInt(WHERE).putInt(at.length).putInt(sum(at)).put(at).putInt(COLUMNS).putInt(data.length).putInt(sum(data)).put(data);
        SafeFile.write(file, all.flip());
    }

    static CaveRegion readCaves(Path file, int rx, int rz, Names blocks, Names biomes) throws IOException {
        CaveRegion r = new CaveRegion(rx, rz);
        try (FileChannel in = FileChannel.open(file, StandardOpenOption.READ)) {
            byte[] at = section(in, file, rx, rz, WHERE);
            in.position(0);
            byte[] data = section(in, file, rx, rz, COLUMNS);
            if (at == null || data == null || at.length % 4 != 0 || at.length > 4 * 1024 * CaveRegion.BANDS) throw new BrokenFileException("map without columns: " + file, null);
            long[] columns = new long[at.length * 64];
            try {
                columns(data, columns, blocks, biomes);
                ByteBuffer where = ByteBuffer.wrap(at);
                for (int i = 0; where.hasRemaining(); i++) {
                    int k = where.getInt();
                    System.arraycopy(columns, 256 * i, r.chunk(k & 1023).part(k >> 10), 0, 256);
                }
            } catch (IOException | RuntimeException e) {
                throw new BrokenFileException("file damaged: " + file, e);
            }
        }
        return r;
    }

    /** Damaged content becomes {@link BrokenFileException}; failing to open, another IOException. */
    public static Region read(Path file, int rx, int rz, Names blocks, Names biomes) throws IOException {
        Region r = new Region(rx, rz);
        try (FileChannel in = FileChannel.open(file, StandardOpenOption.READ)) {
            if (!unpack(in, file, rx, rz, COLUMNS, r.columns, blocks, biomes)) throw new BrokenFileException("map without columns: " + file, null);
        }
        return r;
    }

    /** Only the small version, without reading the rest of the file. */
    static Mini readSmall(Path file, int rx, int rz, Names blocks, Names biomes) throws IOException {
        Mini m = new Mini();
        try (FileChannel in = FileChannel.open(file, StandardOpenOption.READ)) {
            if (unpack(in, file, rx, rz, SMALL, m.columns, blocks, biomes)) return m;
        } catch (NoSuchFileException e) {
            throw e;
        } catch (IOException e) {
            // only it is damaged? the columns are enough to rebuild it
        }
        return Mini.of(read(file, rx, rz, blocks, biomes));
    }

    private static boolean unpack(FileChannel in, Path file, int rx, int rz, int wanted, long[] out, Names blocks, Names biomes) throws IOException {
        byte[] data = section(in, file, rx, rz, wanted);
        if (data == null) return false;
        try {
            columns(data, out, blocks, biomes);
        } catch (IOException | RuntimeException e) {
            throw new BrokenFileException("file damaged: " + file, e);
        }
        return true;
    }

    /** The content of one section, already checked, or null if the file does not have it. */
    private static byte[] section(FileChannel in, Path file, int rx, int rz, int wanted) throws IOException {
        try {
            ByteBuffer head = take(in, 16, file);
            if (head.getInt() != MAGIC) throw new BrokenFileException("not a map: " + file, null);
            int version = head.getInt();
            if (version > VERSION && version < 1000) throw new IOException("map from a newer mod version: " + file);     // it is fine; we just do not understand it
            if (version != VERSION) throw new BrokenFileException("unknown version: " + file, null);
            if (head.getInt() != rx || head.getInt() != rz) throw new BrokenFileException("map of another place: " + file, null);
            while (in.position() < in.size()) {
                ByteBuffer section = take(in, 12, file);
                int tag = section.getInt(), length = section.getInt(), sum = section.getInt();
                if (length < 0 || length > in.size() - in.position()) throw new BrokenFileException("file cut off: " + file, null);
                if (tag != wanted) {
                    in.position(in.position() + length);
                    continue;
                }
                byte[] data = take(in, length, file).array();
                if (sum(data) != sum) throw new BrokenFileException("file damaged: " + file, null);
                return data;
            }
            return null;
        } catch (RuntimeException e) {
            throw new BrokenFileException("file damaged: " + file, e);
        }
    }

    private static ByteBuffer take(FileChannel in, int n, Path file) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(n);
        while (b.hasRemaining()) if (in.read(b) < 0) throw new BrokenFileException("file cut off: " + file, null);
        return b.flip();
    }

    private static void columns(byte[] data, long[] out, Names blocks, Names biomes) throws IOException {
        try (DataInputStream in = new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(data)))) {
            int[] b = Table.read(in, blocks), o = Table.read(in, biomes);
            Planes p = Planes.read(in, out.length);
            for (int i = 0, k = 0, f = 0, y = 0; i < out.length; i++) {
                int kind = p.kind[i];
                if (kind == 0) continue;
                if (kind == 64) { out[i] = Column.EMPTY; continue; }
                int up = p.up.at(k), water = kind & 31;
                y += up >>> 1 ^ -(up & 1);
                out[i] = Column.pack(b[p.block.at(k)], water > 0 ? b[p.floor.at(f++)] : 0, o[p.biome.at(k++)], y, water);
            }
        }
    }

    /** Numbers of up to 16 bits, high bytes kept apart: when all are zero, they do not even go to the file. */
    private static final class Shorts {
        final byte[] low, high;
        int n;
        boolean wide;

        Shorts(int max) {
            low = new byte[max];
            high = new byte[max];
        }

        void add(int v) {
            low[n] = (byte) v;
            if ((high[n++] = (byte) (v >> 8)) != 0) wide = true;
        }

        int at(int i) { return low[i] & 255 | (high[i] & 255) << 8; }

        void write(DataOutputStream out) throws IOException {
            out.writeInt(n);
            out.writeBoolean(wide);
            out.write(low, 0, n);
            if (wide) out.write(high, 0, n);
        }

        static Shorts read(DataInputStream in, int max) throws IOException {
            int n = in.readInt();
            if (n < 0 || n > max) throw new IOException("too many columns");
            Shorts s = new Shorts(n);
            s.wide = in.readBoolean();
            in.readFully(s.low);
            if (s.wide) in.readFully(s.high);
            return s;
        }
    }

    /** The columns split by subject. Only read ones take space, and only water ones have a floor. */
    private static final class Planes {
        final byte[] kind;
        Shorts block, up, biome, floor;
        int n;

        Planes(int size) { kind = new byte[size]; }

        void add(int blockId, int step, int biomeId, int floorId) {
            if (block == null) {
                block = new Shorts(kind.length);
                up = new Shorts(kind.length);
                biome = new Shorts(kind.length);
                floor = new Shorts(kind.length);
            }
            block.add(blockId);
            up.add(step);
            biome.add(biomeId);
            if (floorId >= 0) floor.add(floorId);
        }

        void write(DataOutputStream out) throws IOException {
            out.write(kind);
            for (Shorts s : new Shorts[] {block, up, biome, floor}) (s == null ? new Shorts(0) : s).write(out);
        }

        static Planes read(DataInputStream in, int size) throws IOException {
            Planes p = new Planes(size);
            in.readFully(p.kind);
            p.block = Shorts.read(in, size);
            p.up = Shorts.read(in, size);
            p.biome = Shorts.read(in, size);
            p.floor = Shorts.read(in, size);
            return p;
        }
    }

    private static int sum(byte[] data) {
        CRC32 crc = new CRC32();
        crc.update(data);
        return (int) crc.getValue();
    }

    /** The names this region uses, with its own numbers. */
    private static final class Table {
        final Names names;
        final int[] local;
        final List<String> used = new ArrayList<>();

        Table(Names names) {
            this.names = names;
            local = new int[names.size()];
            used.add("");
        }

        int of(int id) {
            if (id == 0 || id >= local.length) return 0;
            if (local[id] == 0) {
                local[id] = used.size();
                used.add(names.name(id));
            }
            return local[id];
        }

        void write(DataOutputStream out) throws IOException {
            out.writeInt(used.size());
            for (String s : used) out.writeUTF(s);
        }

        static int[] read(DataInputStream in, Names names) throws IOException {
            int n = in.readInt();
            if (n < 1 || n > 65536) throw new IOException("name table damaged");
            int[] ids = new int[n];
            for (int i = 0; i < n; i++) ids[i] = names.id(in.readUTF());
            return ids;
        }
    }
}

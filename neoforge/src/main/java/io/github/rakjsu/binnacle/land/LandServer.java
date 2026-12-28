package io.github.rakjsu.binnacle.land;

import com.mojang.logging.LogUtils;
import io.github.rakjsu.binnacle.core.land.Land;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;

/** The land of the world open on this server. Everything here belongs to the server thread. */
public final class LandServer {
    static final Logger LOG = LogUtils.getLogger();
    private static final String FILE = "binnacle_land";
    private static LandServer now;
    /** Where land data that could not be read was saved. Admins are warned when they join. */
    static Path lost;

    final MinecraftServer server;
    final Land land;
    private final Saved saved;
    private final Map<ResourceKey<Level>, Land.Realm> realms = new IdentityHashMap<>();
    /** Admins who asked to bypass protection, until they leave the game. */
    final Set<UUID> bypass = new HashSet<>();

    private LandServer(MinecraftServer server) {
        this.server = server;
        saved = server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(() -> new Saved(new Land()), (tag, registries) -> Saved.load(tag, server.getWorldPath(LevelResource.ROOT)), null), FILE);
        land = saved.land;
        limits();
    }

    /** The land in use, or null: server closed, or protection off. */
    public static LandServer get() { return now; }

    static void open(MinecraftServer server) {
        lost = null;
        now = LandRules.active() ? new LandServer(server) : null;
        LOG.info("land protection {}", now == null ? "off" : "on: " + now.land.owners().stream().mapToInt(Land.Owner::claims).sum() + " chunks protected");
        if (now != null) Loader.start(now);
    }

    static void close() { now = null; }

    /** A name is not identity: it may have changed hands, and on offline-mode servers "bia" and "Bia" are two people. Whoever is online wins, then the exact name, then the last seen. */
    Land.Owner find(String name) {
        Land.Owner best = null;
        for (Land.Owner o : land.owners()) if (o.name().equalsIgnoreCase(name) && (best == null || rank(o, name) > rank(best, name) || rank(o, name) == rank(best, name) && o.lastSeen() > best.lastSeen())) best = o;
        return best;
    }

    private int rank(Land.Owner o, String name) { return (o.name().equals(name) ? 1 : 0) + (server.getPlayerList().getPlayer(o.id()) != null ? 2 : 0); }

    void limits() { land.limits(LandRules.CLAIMS.get(), LandRules.LOADS.get()); }

    void changed() { saved.setDirty(); }

    /** Whoever this person lets on their land; nobody, if protection is off. */
    public static Set<UUID> friends(UUID who) {
        Land.Owner o = now == null ? null : now.land.owner(who);
        return o == null ? Set.of() : Set.copyOf(o.friends());
    }

    Land.Realm realm(Level level) { return realms.computeIfAbsent(level.dimension(), k -> land.realm(k.location().toString())); }

    /** Whose block this is; null means no one's, or protection off, or the client side. */
    public static Land.Plot at(Level level, BlockPos pos) { return now == null || level.isClientSide ? null : now.realm(level).at(pos.getX() >> 4, pos.getZ() >> 4); }

    /** Is this person forbidden to change things here? Null is nobody: never allowed on anyone's land. */
    static boolean denies(Level level, BlockPos pos, Player who) {
        Land.Plot p = at(level, pos);
        return p != null && !p.lets(who == null ? null : who.getUUID()) && (who == null || !now.bypass.contains(who.getUUID()));
    }

    private static final class Saved extends SavedData {
        final Land land;

        Saved(Land land) { this.land = land; }

        static Saved load(CompoundTag tag, Path world) {
            byte[] bytes = tag.getByteArray("land");
            try {
                return new Saved(Land.read(bytes));
            } catch (IOException e) {
                lost = world.resolve("data").resolve(FILE + "." + System.currentTimeMillis() + ".broken");
                Path aside = lost;
                LOG.error("this world's land could not be read and STARTS EMPTY; the old data was saved to {}", aside, e);
                try {
                    Files.write(aside, bytes);
                } catch (IOException also) {
                    LOG.error("the copy could not be saved either", also);
                }
                return new Saved(new Land());
            }
        }

        @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putByteArray("land", land.bytes());
            return tag;
        }
    }
}

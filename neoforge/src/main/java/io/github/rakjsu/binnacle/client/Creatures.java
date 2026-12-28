package io.github.rakjsu.binnacle.client;

import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.LightLayer;

/**
 * Who is around, for the map to show. Only what the player could see: under open sky, or in sight. Mobs in closed caves,
 * invisible creatures and sneaking players do not show: the map gives away nobody who is hidden.
 */
public final class Creatures {
    public enum Kind { CALM, HOSTILE, PLAYER }

    /** @param base the body colour and @param spot the spot colour, from the spawn egg: works for other mods too */
    public record Spot(Entity who, Kind kind, int base, int spot) {
        double x(float part) { return Mth.lerp(part, who.xo, who.getX()); }
        double z(float part) { return Mth.lerp(part, who.zo, who.getZ()); }
    }

    private static final int EVERY = 5, MOST = 150, LOOKS = 6, REMEMBER = 40, FAR = 48, OPEN_SKY = 8;

    private static List<Spot> spots = List.of();
    /** Until when each creature counts as seen, after being in line of sight. */
    private static final Int2LongOpenHashMap SEEN = new Int2LongOpenHashMap();
    private static ClientLevel world;
    private static int from;

    private Creatures() {}

    public static List<Spot> all() { return spots; }

    /** On a cave map, whoever is on another floor would float over solid rock. */
    static boolean near(Spot s, int height) { return Math.abs(s.who.getY() - height) <= 12; }

    static void tick(ClientLevel level, LocalPlayer me) {
        if (level != world) {
            world = level;
            SEEN.clear();
            spots = List.of();
        }
        long now = level.getGameTime();
        if (me.tickCount % EVERY != 0) return;
        boolean calm = Settings.CALM.get(), hostile = Settings.HOSTILE.get(), players = Settings.PLAYERS.get();
        if (!calm && !hostile && !players) {
            spots = List.of();
            return;
        }
        List<Spot> found = new ArrayList<>();
        int looks = LOOKS, i = 0, skipped = from;
        for (Entity e : level.entitiesForRendering()) {
            if (e == me || e.isRemoved() || e.isInvisible() || e.isSpectator()) continue;
            Kind kind = e instanceof AbstractClientPlayer ? Kind.PLAYER : e instanceof Enemy ? Kind.HOSTILE : e instanceof Mob ? Kind.CALM : null;
            if (kind == null || !(kind == Kind.PLAYER ? players && !e.isDiscrete() : kind == Kind.HOSTILE ? hostile : calm)) continue;
            boolean shown = level.dimensionType().hasSkyLight() && level.getBrightness(LightLayer.SKY, BlockPos.containing(e.getX(), e.getEyeY(), e.getZ())) >= OPEN_SKY;
            if (!shown && e.distanceToSqr(me) < FAR * FAR) {
                // looking is costly: a few at a time, in turns, and a sighting lasts two seconds
                if (i++ >= skipped && looks > 0) {
                    looks--;
                    from = i;
                    if (me.hasLineOfSight(e)) SEEN.put(e.getId(), now + REMEMBER);
                }
                shown = SEEN.get(e.getId()) > now;
            }
            if (shown) found.add(spot(e, kind));
        }
        if (looks > 0) from = 0;
        if (found.size() > MOST) {
            found.sort((a, b) -> Double.compare(a.who.distanceToSqr(me), b.who.distanceToSqr(me)));
            found = new ArrayList<>(found.subList(0, MOST));
        }
        found.sort(Comparator.comparing(Spot::kind));       // calm ones below, hostile ones above, people on top of all
        if (SEEN.size() > 500) SEEN.clear();
        spots = found;
    }

    private static Spot spot(Entity e, Kind kind) {
        SpawnEggItem egg = kind == Kind.PLAYER ? null : SpawnEggItem.byId(e.getType());
        if (egg == null) return kind == Kind.HOSTILE ? new Spot(e, kind, 0x7a3a34, 0x2a1210) : new Spot(e, kind, 0xd8cdb4, 0x7c6a50);
        return new Spot(e, kind, egg.getColor(0) & 0xffffff, egg.getColor(1) & 0xffffff);
    }

    static void draw(Art.Pieces p, Spot s, float x, float y) {
        if (s.kind == Kind.PLAYER) Art.night(p, x - 5, y - 5, 10, 10);
        else Art.creature(p, x, y, s.kind == Kind.HOSTILE, s.base, s.spot);
    }

    /** Each player's face, over the small dark box. Each has its own texture, so it is drawn apart. */
    static void face(GuiGraphics g, Spot s, float x, float y) {
        g.pose().pushPose();
        g.pose().translate(x - 4, y - 4, 0);
        PlayerFaceRenderer.draw(g, ((AbstractClientPlayer) s.who).getSkin(), 0, 0, 8);
        g.pose().popPose();
    }

    static void close() {
        world = null;
        spots = List.of();
        SEEN.clear();
    }
}

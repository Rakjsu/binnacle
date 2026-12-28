package io.github.rakjsu.binnacle.client;

import io.github.rakjsu.binnacle.core.Exchange;
import io.github.rakjsu.binnacle.core.Offers;
import io.github.rakjsu.binnacle.core.Waypoint;
import io.github.rakjsu.binnacle.share.ShareNet;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;

/** Waypoints sent and received by this player. */
public final class Sharing implements ShareNet.Ears {
    private static final int NOTICE = 8000;
    private static final Offers OFFERS = new Offers();
    /** Does the server pass places on? */
    public static boolean on;
    /** Who can receive, or null while the server has not answered. */
    public static List<ShareNet.Person> people;
    /** What became of the last place sent: null while waiting. */
    public static Boolean reply;
    /** What the server was last told about receiving. */
    private static Boolean told;
    private static final StillText NEWS = new StillText(), HOW = new StillText();
    private static long noticeUntil;
    private static String newest = "";
    /** The number of the last place sent. */
    private static int asked;
    /** When the list of received places last moved under the pointer. */
    static long moved;

    @Override public void rule(boolean now) {
        on = now;
        told = null;
    }

    @Override public void people(List<ShareNet.Person> all) { people = all; }

    @Override public void reply(int ask, boolean sent) { if (ask == asked) reply = sent; }

    /** Asks about those the player list shows, and nobody else: someone an admin mod hides stays hidden. */
    static void ask() { tell(new ShareNet.Ask(Minecraft.getInstance().getConnection().getListedOnlinePlayers().stream().map(p -> p.getProfile().getId()).limit(ShareNet.Ask.MOST).toList())); }

    static void send(UUID to, Waypoint what) {
        reply = null;
        tell(new ShareNet.Send(++asked, to, ShareNet.Place.of(what)));
    }

    public static void tell(CustomPacketPayload m) {
        var c = Minecraft.getInstance().getConnection();
        if (c != null && c.hasChannel(m.type())) PacketDistributor.sendToServer(m);
    }

    @Override public void offer(ShareNet.Offer o) {
        Waypoint w = o.place().waypoint();
        // whoever was hidden in the game's Social Interactions is hidden here too, and nobody is told
        boolean welcome = Settings.RECEIVE.get() && !w.name().isEmpty() && ResourceLocation.tryParse(w.dimension()) != null && !Minecraft.getInstance().getPlayerSocialManager().shouldHideMessageFrom(o.from());
        String sender = Exchange.clean(o.sender());
        if (!welcome || !OFFERS.add(new Offers.Offer(o.number(), o.from(), sender, w))) {
            tell(new ShareNet.Done(o.number()));
            return;
        }
        moved = System.currentTimeMillis();
        noticeUntil = moved + NOTICE;
        newest = sender;
        words();
    }

    /** Also when the language or the textures change. */
    static void words() {
        if (noticeUntil == 0) return;
        NEWS.set(Minecraft.getInstance().font, I18n.get("binnacle.share.notice", newest));
        HOW.set(Minecraft.getInstance().font, I18n.get("binnacle.share.open_map", Keys.MAP.getTranslatedKeyMessage().getString()));
    }

    public static List<Offers.Offer> offers() { return OFFERS.all(); }

    /** Keeps the place as an ordinary waypoint, or drops it. */
    static void answer(Offers.Offer o, boolean keep) {
        if (!OFFERS.remove(o)) return;
        moved = System.currentTimeMillis();
        if (keep) Marks.change(w -> w.add(o.place()));
        tell(new ShareNet.Done(o.number()));
        if (OFFERS.all().isEmpty()) noticeUntil = 0;
    }

    static void tick() {
        if (!on || Settings.RECEIVE.get().equals(told)) return;
        told = Settings.RECEIVE.get();
        tell(new ShareNet.Open(told));
    }

    /** Left the world. */
    public static void forget() {
        on = false;
        people = null;
        reply = told = null;
        OFFERS.clear();
        noticeUntil = 0;
    }

    /** The small plaque below the minimap, or in its corner when it is hidden. */
    public static void render(GuiGraphics g) {
        if (noticeUntil == 0) return;
        Minecraft mc = Minecraft.getInstance();
        if (System.currentTimeMillis() > noticeUntil) {
            noticeUntil = 0;
            return;
        }
        if (mc.options.hideGui || mc.screen instanceof MapScreen || mc.getDebugOverlay().showDebugScreen()) return;
        Settings.Corner corner = Settings.CORNER.get();
        int w = Math.max(NEWS.wide, HOW.wide) + 28, h = 28, edge = Minimap.edge(g);
        int x = corner.right() ? g.guiWidth() - w - 4 : 4, y = corner.bottom() ? edge - h - 3 : edge + 3;
        if (y < 0 || y + h > g.guiHeight()) {       // no room above or below: beside the minimap
            int aside = 2 * Settings.SIZE.get().radius + 9;
            x += corner.right() ? -aside : aside;
            y = Mth.clamp(y, 4, g.guiHeight() - h - 4);
        }
        Art.Pieces p = new Art.Pieces(g);
        Art.plaque(p, x, y, w, h);
        Art.marker(p, x + 11.5f, y + h / 2f, OFFERS.all().isEmpty() ? 0xffffff : OFFERS.all().getFirst().place().color());
        p.draw();
        StillText.Batch words = new StillText.Batch(g.pose().last().pose());
        words.add(NEWS, x + 21, y + 5, Art.CREAM);
        words.add(HOW, x + 21, y + 15, Art.DIM);
        words.draw();
    }
}

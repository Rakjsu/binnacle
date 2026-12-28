package io.github.rakjsu.binnacle.land;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import io.github.rakjsu.binnacle.core.land.Land;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** /binnacle land: for server admins. Players without the mod get the replies in English. */
final class LandCommands {
    private LandCommands() {}

    private interface Act { int run(LandServer s, Land.Owner o); }

    static void register(RegisterCommandsEvent e) {
        var who = Commands.argument("player", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(LandServer.get() == null ? java.util.List.<String>of() : LandServer.get().land.owners().stream().map(Land.Owner::name).toList(), b));
        e.getDispatcher().register(Commands.literal("binnacle").requires(s -> s.hasPermission(2)).then(Commands.literal("land")
            .then(Commands.literal("info").then(Commands.argument("player", StringArgumentType.word()).suggests(who.getSuggestionsProvider()).executes(c -> on(c, (s, o) -> say(c, "info", "%s: %s of %s chunks protected, %s of %s loaded", o.name(), o.claims(), s.land.mostClaims(o), o.loads(), s.land.mostLoads(o))))))
            .then(Commands.literal("clear").then(Commands.argument("player", StringArgumentType.word()).suggests(who.getSuggestionsProvider()).executes(c -> on(c, (s, o) -> {
                Loader.refresh(s, o, false);
                var before = s.land.realms().stream().flatMap(r -> r.plots().entrySet().stream().filter(p -> p.getValue().owner() == o).map(p -> new Object[] {r, p.getKey()})).toList();
                int n = s.land.clear(o.id());
                s.changed();
                for (Object[] p : before) LandNet.tell(s, (Land.Realm) p[0], Land.x((long) p[1]), Land.z((long) p[1]));
                return say(c, "cleared", "%s chunks of %s are free again", n, o.name());
            }))))
            .then(Commands.literal("limit").then(Commands.argument("player", StringArgumentType.word()).suggests(who.getSuggestionsProvider())
                .then(Commands.argument("protected", IntegerArgumentType.integer(0, 1_000_000)).then(Commands.argument("loaded", IntegerArgumentType.integer(0, 1_000_000)).executes(c -> on(c, (s, o) -> {
                    int claims = IntegerArgumentType.getInteger(c, "protected"), loads = IntegerArgumentType.getInteger(c, "loaded");
                    o.extra(claims - LandRules.CLAIMS.get(), loads - LandRules.LOADS.get());
                    s.changed();
                    ServerPlayer p = s.server.getPlayerList().getPlayer(o.id());
                    if (p != null) LandNet.tellMine(s, p, LandNet.Note.NONE);
                    return say(c, "limit", "%s may now protect %s chunks and keep %s loaded", o.name(), claims, loads);
                }))))))
            .then(Commands.literal("bypass").executes(c -> {
                LandServer s = LandServer.get();
                ServerPlayer p = c.getSource().getPlayerOrException();
                if (s == null) return off(c);
                boolean on = !s.bypass.remove(p.getUUID()) && s.bypass.add(p.getUUID());
                return on ? say(c, "bypass_on", "You now ignore land protection, until you leave the game") : say(c, "bypass_off", "Land protection applies to you again");
            }))));
    }

    private static int on(CommandContext<CommandSourceStack> c, Act act) {
        LandServer s = LandServer.get();
        if (s == null) return off(c);
        String name = StringArgumentType.getString(c, "player");
        Land.Owner o = s.find(name);
        if (o != null) return act.run(s, o);
        c.getSource().sendFailure(Component.translatableWithFallback("binnacle.land.note.unknown_name", "Nobody with that name has been here"));
        return 0;
    }

    private static int off(CommandContext<CommandSourceStack> c) {
        c.getSource().sendFailure(Component.translatableWithFallback("binnacle.land.command.off", "Land protection is off on this server"));
        return 0;
    }

    private static int say(CommandContext<CommandSourceStack> c, String key, String english, Object... with) {
        c.getSource().sendSuccess(() -> Component.translatableWithFallback("binnacle.land.command." + key, english, with), true);
        return 1;
    }
}

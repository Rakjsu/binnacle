package io.github.rakjsu.binnacle.client;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.resources.ResourceLocation;

/** The dimensions of the player's world, by name. A large modpack may have dozens. */
final class Dimensions {
    private static final String OVERWORLD = "minecraft:overworld", NETHER = "minecraft:the_nether", END = "minecraft:the_end";
    private static final List<String> FIRST = List.of(OVERWORLD, NETHER, END);

    private Dimensions() {}

    /** The translation, if the mod that made it has one; otherwise its id, made readable. */
    static String name(String id) {
        ResourceLocation at = ResourceLocation.tryParse(id);
        if (at == null) return id;
        String key = at.toLanguageKey("dimension");
        if (I18n.exists(key)) return I18n.get(key);
        String last = at.getPath().substring(at.getPath().lastIndexOf('/') + 1);
        String words = Stream.of(last.split("_")).filter(s -> !s.isEmpty()).map(s -> Character.toUpperCase(s.charAt(0)) + s.substring(1)).collect(Collectors.joining(" "));
        return words.isEmpty() ? id : words;
    }

    /** Names for a list: two mods may have a dimension with the same one, and then each says whose it is. */
    static Map<String, String> names(Collection<String> all) {
        Map<String, Long> times = all.stream().collect(Collectors.groupingBy(Dimensions::name, Collectors.counting()));
        return all.stream().distinct().collect(Collectors.toMap(d -> d, d -> times.get(name(d)) < 2 ? name(d) : name(d) + " (" + d.substring(0, Math.max(0, d.indexOf(':'))) + ")"));
    }

    /** Where the player is, then the game's three, then the others by name. */
    static List<String> sorted(Collection<String> all) {
        String here = Marks.here();
        return all.stream().distinct().sorted(Comparator.comparingInt((String d) -> d.equals(here) ? -1 : FIRST.contains(d) ? FIRST.indexOf(d) : 3).thenComparing(Dimensions::name, String.CASE_INSENSITIVE_ORDER).thenComparing(Comparator.naturalOrder())).toList();
    }

    /** Those worth showing on the map: visited, or with a waypoint. */
    static List<String> onMap(MapSession session, String shown) {
        Set<String> all = new LinkedHashSet<>(List.of(Marks.here(), shown));
        Marks.all().forEach(w -> all.add(w.dimension()));
        var c = Minecraft.getInstance().getConnection();
        if (c != null) c.levels().stream().map(k -> k.location().toString()).filter(session::visited).forEach(all::add);
        return sorted(all);
    }

    /** How many overworld blocks one block here is worth, or 0 when the two have no matching places. */
    static double worth(String id) { return id.equals(OVERWORLD) ? 1 : id.equals(NETHER) ? 8 : 0; }
}

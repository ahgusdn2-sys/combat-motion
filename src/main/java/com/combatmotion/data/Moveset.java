package com.combatmotion.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One weapon type: which items use it, which move each input starts with, and every move.
 * Loaded from data/&lt;namespace&gt;/movesets/*.json (see MovesetLoader). All ticks are 1/20 s.
 */
public record Moveset(Identifier id, TagKey<Item> weapons, Map<String, String> start, Map<String, Move> moves) {

    public static final String TAP = "tap";
    public static final String HOLD = "hold";

    public boolean matches(ItemStack stack) {
        return !stack.isEmpty() && stack.is(weapons);
    }

    @Nullable
    public Move move(@Nullable String id) {
        return id == null ? null : moves.get(id);
    }

    /**
     * @param animation   player animation to play, or null for none
     * @param length      ticks the move lasts (ignored while a charge is held)
     * @param chain       tick from which the next input is taken
     * @param moveSlow    walking speed reduction while the move plays (0..1)
     * @param next        input -> move id, available from {@code chain} and for a short grace after the move ends
     * @param charge      present for a hold-to-charge move
     */
    public record Move(String id, @Nullable Identifier animation, int length, int chain, double moveSlow,
                       Map<String, String> next, List<Hit> hits, List<Slash> slashes, @Nullable Charge charge) {}

    /**
     * Damage area at {@code tick}. Values with several entries are picked by charge level (0 = uncharged).
     * shape "cone": from the player, {@code arc} degrees wide. shape "circle": centred {@code offset} blocks ahead.
     */
    public record Hit(int tick, float[] damage, float[] range, float[] arc, float[] knockback,
                      boolean circle, float offset, boolean impact) {
        public float damage(int level) { return pick(damage, level); }
        public float range(int level) { return pick(range, level); }
        public float arc(int level) { return pick(arc, level); }
        public float knockback(int level) { return pick(knockback, level); }
    }

    /**
     * Client slash effect at {@code tick}. Vectors are in the player's frame: [right, up, forward].
     * "arc": crescent on the circle around {@code a} (pivot) from direction {@code b} to {@code c}, radius {@code size}.
     * "plane": crescent centred at {@code a}, running along {@code b}, bulging towards {@code c}, half size {@code size}.
     */
    public record Slash(int tick, boolean arc, float[] a, float[] b, float[] c, float size) {
        public float[] pack() {
            return new float[]{arc ? 1 : 0, tick, a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], size};
        }
    }

    /** Hold to charge: level 1..n is reached at {@code levels[n-1]}; past {@code over} it drops to {@code overLevel}. */
    public record Charge(int[] levels, int over, int overLevel, String release) {
        public int level(int tick) {
            if (over > 0 && tick >= over) return overLevel;
            int level = 0;
            for (int t : levels) if (tick >= t) level++;
            return level;
        }
    }

    static float pick(float[] values, int level) {
        return values[Math.min(Math.max(level, 0), values.length - 1)];
    }

    // ---------------------------------------------------------------- parsing

    public static Moveset parse(Identifier id, JsonObject json) {
        String weapons = string(json, "weapons");
        if (!weapons.startsWith("#")) throw new IllegalArgumentException("\"weapons\" must be an item tag like #namespace:path");
        TagKey<Item> tag = TagKey.create(Registries.ITEM, Identifier.parse(weapons.substring(1)));
        Map<String, String> start = inputs(json.getAsJsonObject("start"));
        Map<String, Move> moves = new HashMap<>();
        for (var entry : json.getAsJsonObject("moves").entrySet()) {
            moves.put(entry.getKey(), move(entry.getKey(), entry.getValue().getAsJsonObject()));
        }
        Moveset set = new Moveset(id, tag, Map.copyOf(start), Map.copyOf(moves));
        set.validate();
        return set;
    }

    private void validate() {
        for (String target : start.values()) require(target, "start");
        for (Move m : moves.values()) {
            for (String target : m.next().values()) require(target, m.id());
            if (m.charge() != null) require(m.charge().release(), m.id() + ".charge.release");
        }
    }

    private void require(String target, String where) {
        if (!moves.containsKey(target)) throw new IllegalArgumentException(where + " refers to unknown move \"" + target + "\"");
    }

    private static Move move(String id, JsonObject o) {
        Identifier animation = o.has("animation") ? Identifier.parse(o.get("animation").getAsString()) : null;
        int length = o.get("length").getAsInt();
        int chain = o.has("chain") ? o.get("chain").getAsInt() : length;
        double slow = o.has("move_slow") ? o.get("move_slow").getAsDouble() : 0.5;
        Map<String, String> next = o.has("next") ? inputs(o.getAsJsonObject("next")) : Map.of();
        List<Hit> hits = new ArrayList<>();
        if (o.has("hits")) for (JsonElement e : o.getAsJsonArray("hits")) hits.add(hit(e.getAsJsonObject()));
        List<Slash> slashes = new ArrayList<>();
        if (o.has("slashes")) for (JsonElement e : o.getAsJsonArray("slashes")) slashes.add(slash(e.getAsJsonObject()));
        Charge charge = null;
        if (o.has("charge")) {
            JsonObject c = o.getAsJsonObject("charge");
            JsonArray arr = c.getAsJsonArray("levels");
            int[] levels = new int[arr.size()];
            for (int i = 0; i < levels.length; i++) levels[i] = arr.get(i).getAsInt();
            charge = new Charge(levels, c.has("over") ? c.get("over").getAsInt() : 0,
                    c.has("over_level") ? c.get("over_level").getAsInt() : levels.length, string(c, "release"));
        }
        return new Move(id, animation, length, chain, slow, Map.copyOf(next), List.copyOf(hits), List.copyOf(slashes), charge);
    }

    private static Hit hit(JsonObject o) {
        boolean circle = o.has("shape") && o.get("shape").getAsString().equals("circle");
        return new Hit(o.get("tick").getAsInt(),
                floats(o, "damage", 1f), floats(o, "range", 3f), floats(o, "arc", circle ? 360f : 90f),
                floats(o, "knockback", 0.4f), circle,
                o.has("offset") ? o.get("offset").getAsFloat() : 0f,
                o.has("impact") && o.get("impact").getAsBoolean());
    }

    private static Slash slash(JsonObject o) {
        boolean arc = !o.has("type") || o.get("type").getAsString().equals("arc");
        return arc
                ? new Slash(o.get("tick").getAsInt(), true, vec(o, "pivot"), vec(o, "from"), vec(o, "to"), o.get("radius").getAsFloat())
                : new Slash(o.get("tick").getAsInt(), false, vec(o, "centre"), vec(o, "along"), vec(o, "bulge"), o.get("size").getAsFloat());
    }

    private static Map<String, String> inputs(@Nullable JsonObject o) {
        Map<String, String> map = new HashMap<>();
        if (o == null) return map;
        for (var e : o.entrySet()) {
            if (!e.getKey().equals(TAP) && !e.getKey().equals(HOLD)) {
                throw new IllegalArgumentException("Unknown input \"" + e.getKey() + "\" (use tap or hold)");
            }
            map.put(e.getKey(), e.getValue().getAsString());
        }
        return map;
    }

    private static float[] floats(JsonObject o, String key, float fallback) {
        if (!o.has(key)) return new float[]{fallback};
        JsonElement e = o.get(key);
        if (e.isJsonArray()) {
            JsonArray a = e.getAsJsonArray();
            float[] out = new float[a.size()];
            for (int i = 0; i < out.length; i++) out[i] = a.get(i).getAsFloat();
            return out;
        }
        return new float[]{e.getAsFloat()};
    }

    private static float[] vec(JsonObject o, String key) {
        JsonArray a = o.getAsJsonArray(key);
        if (a == null || a.size() != 3) throw new IllegalArgumentException("\"" + key + "\" must be [right, up, forward]");
        return new float[]{a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat()};
    }

    private static String string(JsonObject o, String key) {
        if (!o.has(key)) throw new IllegalArgumentException("Missing \"" + key + "\"");
        return o.get(key).getAsString();
    }
}

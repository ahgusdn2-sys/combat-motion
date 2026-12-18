package com.combatmotion.data;

import com.combatmotion.CombatMotion;
import com.google.gson.JsonParser;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddServerReloadListenersEvent;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Reads data/&lt;namespace&gt;/movesets/*.json on every /reload. A broken file is skipped with a log line. */
@EventBusSubscriber(modid = CombatMotion.MODID)
public final class MovesetLoader extends SimplePreparableReloadListener<List<Moveset>> {
    public static final String DIRECTORY = "movesets";
    private static volatile List<Moveset> movesets = List.of();

    @SubscribeEvent
    static void register(AddServerReloadListenersEvent event) {
        event.addListener(CombatMotion.id("movesets"), new MovesetLoader());
    }

    /** The moveset for the item in hand, or null if it is not a combat weapon. */
    @Nullable
    public static Moveset forItem(ItemStack stack) {
        if (stack.isEmpty()) return null;
        for (Moveset set : movesets) {
            if (set.matches(stack)) return set;
        }
        return null;
    }

    @Override
    protected List<Moveset> prepare(ResourceManager manager, ProfilerFiller profiler) {
        Map<Identifier, Moveset> loaded = new TreeMap<>();
        for (var entry : manager.listResources(DIRECTORY, id -> id.getPath().endsWith(".json")).entrySet()) {
            Identifier file = entry.getKey();
            String path = file.getPath();
            Identifier id = Identifier.fromNamespaceAndPath(file.getNamespace(),
                    path.substring(DIRECTORY.length() + 1, path.length() - ".json".length()));
            try (InputStream in = entry.getValue().open()) {
                var json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                loaded.put(id, Moveset.parse(id, json));
            } catch (Exception e) {
                CombatMotion.LOGGER.error("Skipped moveset {}: {}", file, e.getMessage());
            }
        }
        return new ArrayList<>(loaded.values());
    }

    @Override
    protected void apply(List<Moveset> prepared, ResourceManager manager, ProfilerFiller profiler) {
        movesets = List.copyOf(prepared);
        CombatMotion.LOGGER.info("Loaded {} combat movesets", prepared.size());
    }
}

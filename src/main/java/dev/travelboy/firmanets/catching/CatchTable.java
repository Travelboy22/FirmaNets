package dev.travelboy.firmanets.catching;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import dev.travelboy.firmanets.FirmaNets;

/**
 * Loads every {@code data/<any namespace>/tfc_catch/*.json} into one list. A file can be replaced or emptied by a
 * datapack like any data file; to remove a default entry, override it with {@code {"weight": 0}}.
 * Server side only: catches are always worked out on the server.
 */
public class CatchTable extends SimpleJsonResourceReloadListener {
    private static final Gson GSON = new GsonBuilder().create();
    private static volatile List<Map.Entry<ResourceLocation, CatchEntry>> entries = List.of();

    public CatchTable() {
        super(GSON, "tfc_catch");
    }

    public static List<Map.Entry<ResourceLocation, CatchEntry>> entries() {
        return entries;
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        List<Map.Entry<ResourceLocation, CatchEntry>> loaded = new ArrayList<>();
        files.forEach((id, json) -> CatchEntry.CODEC.parse(JsonOps.INSTANCE, json)
            .resultOrPartial(err -> FirmaNets.LOGGER.error("Bad catch entry {}: {}", id, err))
            .filter(e -> e.weight() > 0)
            .ifPresent(e -> loaded.add(Map.entry(id, e))));
        entries = List.copyOf(loaded);
        FirmaNets.LOGGER.info("Loaded {} catch table entries", loaded.size());
    }
}

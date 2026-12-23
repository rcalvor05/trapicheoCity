package com.trapicheocity.worldgen.city.mesa;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Catálogo de piezas de un estilo, leído de un {@code pieces.json} del classpath. */
public final class PieceCatalog {
    /** Profesión por defecto de los aldeanos de la villa: pazguato (aldeano verde, sin puesto de trabajo). */
    public static final String DEFAULT_VILLAGER_PROFESSION = "minecraft:nitwit";

    private final Map<String, PieceSpec> pieces;
    private final String villagerProfession;

    private PieceCatalog(Map<String, PieceSpec> pieces, String villagerProfession) {
        this.pieces = pieces;
        this.villagerProfession = villagerProfession;
    }

    public static PieceCatalog load(String classpathResource) {
        try (InputStream in = PieceCatalog.class.getResourceAsStream(classpathResource)) {
            if (in == null) {
                throw new IllegalStateException("Missing piece catalog: " + classpathResource);
            }
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            Map<String, PieceSpec> map = new LinkedHashMap<>();
            for (JsonElement e : root.getAsJsonArray("pieces")) {
                JsonObject o = e.getAsJsonObject();
                List<int[]> villagers = new ArrayList<>();
                for (JsonElement v : o.getAsJsonArray("villagers")) {
                    JsonArray a = v.getAsJsonArray();
                    villagers.add(new int[]{a.get(0).getAsInt(), a.get(1).getAsInt()});
                }
                PieceSpec spec = new PieceSpec(o.get("id").getAsString(), o.get("kind").getAsString(),
                        o.get("w").getAsInt(), o.get("d").getAsInt(), o.get("h").getAsInt(),
                        o.get("frontX").isJsonNull() ? -1 : o.get("frontX").getAsInt(),
                        o.get("beds").getAsInt(), List.copyOf(villagers), o.get("singleChunk").getAsBoolean());
                map.put(spec.id(), spec);
            }
            String profession = root.has("villager_profession")
                    ? root.get("villager_profession").getAsString() : DEFAULT_VILLAGER_PROFESSION;
            if (!profession.contains(":")) {
                profession = "minecraft:" + profession;
            }
            return new PieceCatalog(Map.copyOf(map), profession);
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot read piece catalog " + classpathResource, ex);
        }
    }

    /** Id de la profesión de los aldeanos de la villa (por defecto {@code minecraft:nitwit}, aldeano verde). */
    public String villagerProfession() {
        return villagerProfession;
    }

    public PieceSpec get(String id) {
        PieceSpec spec = pieces.get(id);
        if (spec == null) {
            throw new IllegalArgumentException("Unknown piece: " + id);
        }
        return spec;
    }

    public Map<String, PieceSpec> all() {
        return pieces;
    }
}

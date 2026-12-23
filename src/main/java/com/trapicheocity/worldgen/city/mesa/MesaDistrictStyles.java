package com.trapicheocity.worldgen.city.mesa;

import java.util.Map;
import java.util.function.Supplier;

/** Registro de estilos de meseta por id. Para añadir uno: una clase nueva y una línea aquí. */
public final class MesaDistrictStyles {
    public static final String TAIGA_VILLAGE = "taiga_village";

    private static final Map<String, Supplier<MesaDistrictStyle>> STYLES = Map.of(
            TAIGA_VILLAGE, TaigaVillageStyle::new
    );

    private MesaDistrictStyles() {}

    public static MesaDistrictStyle byId(String id) {
        Supplier<MesaDistrictStyle> supplier = STYLES.get(id);
        if (supplier == null) {
            throw new IllegalArgumentException("Unknown mesa style '" + id + "', available: " + STYLES.keySet());
        }
        return supplier.get();
    }
}

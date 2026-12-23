package com.trapicheocity.worldgen.city.mesa;

import com.trapicheocity.worldgen.city.CityConfig;

/** Una meseta concreta: índice en la rejilla de mesetas y esquina noroeste (coordenadas de mundo). */
public record MesaSite(int indexX, int indexZ, int originX, int originZ, int size) {

    /** Meseta que contiene la columna dada. Solo tiene sentido para columnas de chunks de meseta. */
    public static MesaSite containing(CityConfig config, int worldX, int worldZ) {
        int period = config.periodBlocks();
        int ix = Math.floorDiv(worldX, period);
        int iz = Math.floorDiv(worldZ, period);
        // Misma convención que CityLayout#mesaLocal: la meseta empieza 16 bloques (un chunk de calle) dentro del periodo.
        return new MesaSite(ix, iz, ix * period + 16, iz * period + 16, config.mesaSizeBlocks());
    }

    public int localX(int worldX) {
        return worldX - originX;
    }

    public int localZ(int worldZ) {
        return worldZ - originZ;
    }
}

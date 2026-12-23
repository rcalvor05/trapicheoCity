package com.trapicheocity.worldgen.city.chunk;

import com.trapicheocity.worldgen.city.DecorationContext;
import com.trapicheocity.worldgen.city.asset.AssetPlacer;

/**
 * Paso de decoración propio de un tipo de chunk, para lo que no encaja en un {@code AssetScatter} (piezas que cruzan
 * chunks y se recortan por chunk). Se ejecuta una vez por chunk, tras los scatters.
 */
@FunctionalInterface
public interface ChunkDecorator {
    void decorate(DecorationContext ctx, AssetPlacer placer);
}

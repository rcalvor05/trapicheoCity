package com.trapicheocity.worldgen.city.mesa;

/** Bloque de superficie planificado (se coloca donde estaba el ladrillo de piedra de la meseta). */
public enum Ground {
    GRASS, PODZOL, COARSE_DIRT, DIRT_PATH, GRAVEL, COBBLESTONE;

    /** Suelos de camino: no necesitan nada encima para contar como "construido". */
    public boolean isWalkway() {
        return this == DIRT_PATH || this == GRAVEL || this == COBBLESTONE;
    }
}

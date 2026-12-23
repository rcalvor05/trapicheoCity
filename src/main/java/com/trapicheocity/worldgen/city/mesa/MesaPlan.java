package com.trapicheocity.worldgen.city.mesa;

import java.util.List;

/**
 * Resultado puro (sin bloques de Minecraft) de planificar una meseta: uso, suelo y decoración de cada columna,
 * piezas con plantilla y puntos de aparición de aldeanos. Es una función determinista de (semilla, meseta, máscara),
 * así que cada chunk de la meseta puede recalcularla y colocar solo su parte.
 */
public final class MesaPlan {
    /** Aparición de un aldeano: celda local de la meseta. */
    public record VillagerSpawn(int lx, int lz, String pieceId) {}

    private final MesaSite site;
    private final Zone[][] zones;
    private final Ground[][] ground;
    private final Detail[][] details;
    private final List<PlacedPiece> pieces;
    private final List<VillagerSpawn> villagers;

    public MesaPlan(MesaSite site, Zone[][] zones, Ground[][] ground, Detail[][] details,
                    List<PlacedPiece> pieces, List<VillagerSpawn> villagers) {
        this.site = site;
        this.zones = zones;
        this.ground = ground;
        this.details = details;
        this.pieces = List.copyOf(pieces);
        this.villagers = List.copyOf(villagers);
    }

    public MesaSite site() {
        return site;
    }

    public Zone zone(int lx, int lz) {
        return zones[lx][lz];
    }

    public Ground ground(int lx, int lz) {
        return ground[lx][lz];
    }

    public Detail detail(int lx, int lz) {
        return details[lx][lz];
    }

    public List<PlacedPiece> pieces() {
        return pieces;
    }

    public List<VillagerSpawn> villagers() {
        return villagers;
    }

    public boolean inside(int lx, int lz) {
        return lx >= 0 && lz >= 0 && lx < site.size() && lz < site.size();
    }
}

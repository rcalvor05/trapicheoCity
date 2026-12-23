package com.trapicheocity.worldgen.city.mesa;

import java.util.List;

/**
 * Metadatos de una plantilla NBT de {@code data/trapicheocity/structure/city/taiga/}, generados por
 * {@code tools/taiga_village/gen_pieces.py} junto a las plantillas.
 *
 * @param w          tamaño en x de la caja (incluye el alero del tejado)
 * @param d          tamaño en z de la caja
 * @param h          alto de la caja
 * @param frontX     columna x de la celda delante de la puerta, en la fila z = d-1; {@code -1} si no tiene entrada
 * @param beds       camas que contiene
 * @param villagers  celdas (x, z) interiores donde aparecen aldeanos
 * @param singleChunk la pieza lleva puertas/camas y no puede cortarse entre dos chunks
 */
public record PieceSpec(String id, String kind, int w, int d, int h, int frontX, int beds,
                        List<int[]> villagers, boolean singleChunk) {
    public boolean hasEntrance() {
        return frontX >= 0;
    }

    public boolean isHouse() {
        return kind.equals("house");
    }
}

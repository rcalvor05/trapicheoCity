package com.trapicheocity.worldgen.city.mesa;

/** Uso planificado de cada columna de la meseta. */
public enum Zone {
    /** Escalera de borde o fuera del bioma city: el distrito no toca la columna. */
    UNUSABLE,
    /** Anillo exterior de la meseta (valla). */
    RIM,
    /** Calle entre parcelas. */
    ROAD,
    /** Plaza central. */
    PLAZA,
    /** Camino de entrada de un edificio hasta la calle. */
    PATH,
    /** Parcela libre: césped, flores, arbustos. */
    YARD,
    /** Caja de una pieza con plantilla. */
    BUILDING;

    public boolean walkable() {
        return this == ROAD || this == PLAZA || this == PATH;
    }
}

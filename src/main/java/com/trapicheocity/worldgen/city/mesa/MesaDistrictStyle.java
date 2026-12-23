package com.trapicheocity.worldgen.city.mesa;

/**
 * Estilo de meseta: decide qué se construye encima de cada meseta. La villa de taiga es una implementación;
 * una ciudad con edificios sería otra, elegida con {@code CityConfig#mesaStyle()} (ver {@link MesaDistrictStyles}).
 *
 * <p>Contrato: {@link #plan} es una función pura y determinista de (semilla, meseta, máscara). No puede mirar el
 * mundo ni guardar estado: se llama una vez por cada chunk de la meseta y todas las llamadas deben dar el mismo plan.
 * El plan debe cubrir todas las columnas utilizables de la máscara y no tocar las que no lo son.
 */
public interface MesaDistrictStyle {
    /** Identificador usado en la configuración. */
    String id();

    /** Catálogo de plantillas NBT que usa este estilo. */
    PieceCatalog catalog();

    MesaPlan plan(MesaSite site, MesaMask mask, long worldSeed);
}

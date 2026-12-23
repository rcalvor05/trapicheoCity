package com.trapicheocity.worldgen.city.mesa;

import com.trapicheocity.worldgen.city.CityLayout;

/** Columnas de una meseta donde se puede construir: dentro del bioma city y fuera de las escaleras de borde. */
public final class MesaMask {
    /** Decide si una columna de mundo pertenece al bioma city (misma lógica en todos los chunks de la meseta). */
    @FunctionalInterface
    public interface CityColumns {
        boolean isCity(int worldX, int worldZ);
    }

    private final int size;
    private final boolean[][] usable;

    private MesaMask(int size, boolean[][] usable) {
        this.size = size;
        this.usable = usable;
    }

    public static MesaMask build(CityLayout layout, MesaSite site, CityColumns city) {
        int size = site.size();
        boolean[][] usable = new boolean[size][size];
        for (int lx = 0; lx < size; lx++) {
            for (int lz = 0; lz < size; lz++) {
                int wx = site.originX() + lx;
                int wz = site.originZ() + lz;
                usable[lx][lz] = !layout.isStair(wx, wz) && city.isCity(wx, wz);
            }
        }
        return new MesaMask(size, usable);
    }

    /** Máscara con todo utilizable salvo las escaleras (tests). */
    public static MesaMask allCity(CityLayout layout, MesaSite site) {
        return build(layout, site, (x, z) -> true);
    }

    public int size() {
        return size;
    }

    public boolean usable(int lx, int lz) {
        return lx >= 0 && lz >= 0 && lx < size && lz < size && usable[lx][lz];
    }
}

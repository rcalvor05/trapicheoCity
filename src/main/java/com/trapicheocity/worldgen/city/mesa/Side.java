package com.trapicheocity.worldgen.city.mesa;

/**
 * Lado de una parcela / dirección horizontal en coordenadas de meseta (x = este, z = sur).
 * Las plantillas se autoran con la entrada mirando al SUR; {@link #doorRotation()} es el número de giros de 90°
 * en sentido horario que hacen falta para que esa entrada mire hacia este lado.
 */
public enum Side {
    NORTH(0, -1, 2),
    EAST(1, 0, 3),
    SOUTH(0, 1, 0),
    WEST(-1, 0, 1);

    private final int dx;
    private final int dz;
    private final int doorRotation;

    Side(int dx, int dz, int doorRotation) {
        this.dx = dx;
        this.dz = dz;
        this.doorRotation = doorRotation;
    }

    public int dx() {
        return dx;
    }

    public int dz() {
        return dz;
    }

    public int doorRotation() {
        return doorRotation;
    }
}

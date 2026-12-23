package com.trapicheocity.worldgen.city.mesa;

/**
 * Una pieza colocada: plantilla + giro (cuartos de vuelta horarios, 0..3) + esquina noroeste de su caja
 * ya girada, en coordenadas locales de la meseta. Aritmética pura (sin clases de Minecraft).
 */
public record PlacedPiece(PieceSpec spec, int rotation, int minX, int minZ) {

    public int sizeX() {
        return rotation % 2 == 0 ? spec.w() : spec.d();
    }

    public int sizeZ() {
        return rotation % 2 == 0 ? spec.d() : spec.w();
    }

    public int maxX() {
        return minX + sizeX() - 1;
    }

    public int maxZ() {
        return minZ + sizeZ() - 1;
    }

    /** Giro de una celda de plantilla (misma fórmula que StructureTemplate#transform con pivote 0). */
    private int rx(int tx, int tz) {
        return switch (rotation) {
            case 0 -> tx;
            case 1 -> -tz;
            case 2 -> -tx;
            default -> tz;
        };
    }

    private int rz(int tx, int tz) {
        return switch (rotation) {
            case 0 -> tz;
            case 1 -> tx;
            case 2 -> -tz;
            default -> -tx;
        };
    }

    private int minRx() {
        return Math.min(rx(0, 0), rx(spec.w() - 1, spec.d() - 1));
    }

    private int minRz() {
        return Math.min(rz(0, 0), rz(spec.w() - 1, spec.d() - 1));
    }

    /** Origen de la plantilla (su celda 0,0,0) en coordenadas locales de meseta, para colocarla con ese giro. */
    public int originX() {
        return minX - minRx();
    }

    public int originZ() {
        return minZ - minRz();
    }

    public int localX(int tx, int tz) {
        return originX() + rx(tx, tz);
    }

    public int localZ(int tx, int tz) {
        return originZ() + rz(tx, tz);
    }

    /** Lado hacia el que mira la entrada tras el giro. */
    public Side frontSide() {
        for (Side s : Side.values()) {
            if (s.doorRotation() == rotation) {
                return s;
            }
        }
        throw new IllegalStateException();
    }

    public boolean contains(int lx, int lz) {
        return lx >= minX && lx <= maxX() && lz >= minZ && lz <= maxZ();
    }
}

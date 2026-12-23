package com.trapicheocity.worldgen.city.mesa;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Comprobaciones puras sobre un {@link MesaPlan}: las usan los tests unitarios y el validador del servidor de
 * desarrollo. Devuelven una lista de fallos (vacía = todo bien).
 */
public final class MesaPlanChecks {
    /** Fracción mínima de columnas utilizables con algo construido o decorado. */
    public static final double MIN_COVERAGE = 0.95;

    private MesaPlanChecks() {}

    /** Columna "construida o decorada": todo menos parcela libre sin ninguna planta encima. */
    public static boolean decorated(MesaPlan plan, int lx, int lz) {
        return switch (plan.zone(lx, lz)) {
            case UNUSABLE -> false;
            case YARD -> plan.detail(lx, lz) != Detail.NONE;
            default -> true;
        };
    }

    public static double coverage(MesaPlan plan, MesaMask mask) {
        int usable = 0;
        int covered = 0;
        for (int x = 0; x < mask.size(); x++) {
            for (int z = 0; z < mask.size(); z++) {
                if (mask.usable(x, z)) {
                    usable++;
                    if (decorated(plan, x, z)) {
                        covered++;
                    }
                }
            }
        }
        return usable == 0 ? 1.0 : (double) covered / usable;
    }

    public static List<String> check(MesaPlan plan, MesaMask mask) {
        List<String> errors = new ArrayList<>();
        int n = mask.size();

        // Cobertura: toda columna utilizable tiene zona y suelo; las no utilizables no se tocan.
        for (int x = 0; x < n; x++) {
            for (int z = 0; z < n; z++) {
                boolean usable = mask.usable(x, z);
                if (usable && (plan.zone(x, z) == Zone.UNUSABLE || plan.ground(x, z) == null)) {
                    errors.add("columna utilizable sin plan: " + x + "," + z);
                }
                if (!usable && plan.zone(x, z) != Zone.UNUSABLE) {
                    errors.add("columna no utilizable con plan: " + x + "," + z);
                }
            }
        }
        double coverage = coverage(plan, mask);
        if (coverage < MIN_COVERAGE) {
            errors.add("cobertura " + coverage + " < " + MIN_COVERAGE);
        }

        // Piezas: dentro de la meseta, solo sobre columnas utilizables, sin solapes.
        int[][] owner = new int[n][n];
        for (int i = 0; i < plan.pieces().size(); i++) {
            PlacedPiece p = plan.pieces().get(i);
            if (p.minX() < 0 || p.minZ() < 0 || p.maxX() >= n || p.maxZ() >= n) {
                errors.add("pieza fuera de la meseta: " + p.spec().id());
                continue;
            }
            for (int x = p.minX(); x <= p.maxX(); x++) {
                for (int z = p.minZ(); z <= p.maxZ(); z++) {
                    if (!mask.usable(x, z)) {
                        errors.add("pieza sobre columna no utilizable (escalera o fuera de city): " + p.spec().id() + " " + x + "," + z);
                    }
                    if (owner[x][z] != 0) {
                        errors.add("solape de piezas en " + x + "," + z + ": " + p.spec().id());
                    }
                    owner[x][z] = i + 1;
                }
            }
            if (p.spec().singleChunk() && (p.minX() / 16 != p.maxX() / 16 || p.minZ() / 16 != p.maxZ() / 16)) {
                errors.add("pieza con camas/puertas cruza chunks: " + p.spec().id() + " " + p.minX() + "," + p.minZ());
            }
        }

        // Casas: cama(s), entrada y camino hasta la plaza.
        boolean[][] reach = reachable(plan, mask);
        for (PlacedPiece p : plan.pieces()) {
            PieceSpec s = p.spec();
            if (s.isHouse() && s.beds() < 1) {
                errors.add("casa sin cama: " + s.id());
            }
            if (s.hasEntrance() && (s.isHouse() || s.kind().equals("workshop"))) {
                int fx = p.localX(s.frontX(), s.d() - 1);
                int fz = p.localZ(s.frontX(), s.d() - 1);
                Side out = p.frontSide();
                int ox = fx + out.dx();
                int oz = fz + out.dz();
                if (!plan.inside(ox, oz) || !reach[ox][oz]) {
                    errors.add("entrada sin camino hasta la plaza: " + s.id() + " en " + fx + "," + fz);
                }
                if (!plan.ground(fx, fz).isWalkway()) {
                    errors.add("delante de la puerta no hay camino: " + s.id());
                }
            }
        }
        for (MesaPlan.VillagerSpawn v : plan.villagers()) {
            if (plan.zone(v.lx(), v.lz()) != Zone.BUILDING) {
                errors.add("aldeano fuera de un edificio: " + v);
            }
        }
        return errors;
    }

    /** Columnas transitables (calle, plaza, camino) conectadas con la plaza, o con la calle más grande si no hay plaza. */
    public static boolean[][] reachable(MesaPlan plan, MesaMask mask) {
        int n = mask.size();
        boolean[][] seen = new boolean[n][n];
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        for (int x = 0; x < n && queue.isEmpty(); x++) {
            for (int z = 0; z < n; z++) {
                if (plan.zone(x, z) == Zone.PLAZA) {
                    seen[x][z] = true;
                    queue.add(new int[]{x, z});
                    break;
                }
            }
        }
        if (queue.isEmpty()) {
            // Sin plaza (meseta parcial): se parte de la primera calle encontrada.
            outer:
            for (int x = 0; x < n; x++) {
                for (int z = 0; z < n; z++) {
                    if (plan.zone(x, z) == Zone.ROAD) {
                        seen[x][z] = true;
                        queue.add(new int[]{x, z});
                        break outer;
                    }
                }
            }
        }
        while (!queue.isEmpty()) {
            int[] c = queue.poll();
            for (Side side : Side.values()) {
                int nx = c[0] + side.dx();
                int nz = c[1] + side.dz();
                if (plan.inside(nx, nz) && !seen[nx][nz] && plan.zone(nx, nz).walkable()) {
                    seen[nx][nz] = true;
                    queue.add(new int[]{nx, nz});
                }
            }
        }
        return seen;
    }
}

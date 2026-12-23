package com.trapicheocity.worldgen.city.mesa;

import com.trapicheocity.worldgen.city.asset.ScatterRandom;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Villa de taiga que cubre toda la meseta.
 *
 * <p>Estructura (la meseta mide 64x64 y es múltiplo de chunk, así que el plano se alinea con la rejilla de chunks):
 * <ul>
 *   <li>Anillo exterior de 1 bloque ({@link Zone#RIM}) con valla.</li>
 *   <li>Calles de 2 bloques en las fronteras entre chunks ({@link Zone#ROAD}); cuatro parcelas de 14x14 por fila.</li>
 *   <li>Plaza central de 6x6 con el pozo y la campana ({@link Zone#PLAZA}).</li>
 *   <li>Cada parcela recibe una pieza principal (casa, taller, granja, corral) con la puerta hacia una calle
 *       y un camino de entrada, más relleno (farolas, árboles, pajares, leña). Todo lo demás es césped con plantas.</li>
 * </ul>
 * Cada columna utilizable termina con una zona, un suelo y (casi siempre) algo encima: no queda terreno sin tratar.
 * Las casas y talleres caben dentro de una parcela, es decir, dentro de un solo chunk, así que camas y puertas
 * nunca se parten entre chunks. Solo el pozo cruza chunks y no lleva bloques de dos mitades.
 */
public final class TaigaVillageStyle implements MesaDistrictStyle {
    private static final long SALT_PLAN = 0x7A16A5E11L;
    private static final long SALT_NOISE = 0x51DE5EEDL;

    private static final String CATALOG = "/data/trapicheocity/city/taiga/pieces.json";

    /** Receta de parcelas: una por cada una de las 16 parcelas de la meseta. "grove" = arboleda sin edificio. */
    private static final List<String> RECIPE = List.of(
            "house_large", "house_medium", "house_medium", "house_medium", "house_small", "house_small", "house_small",
            "library", "smithy", "storehouse", "farm_wheat", "farm_veg", "farm_wheat", "paddock", "grove", "grove");

    /** Cuanto menor, más cerca de la plaza. */
    private static final Map<String, Integer> RANK = Map.ofEntries(
            Map.entry("house_large", 0), Map.entry("library", 0), Map.entry("smithy", 0),
            Map.entry("storehouse", 1), Map.entry("house_medium", 1), Map.entry("house_small", 2),
            Map.entry("paddock", 3), Map.entry("farm_wheat", 4), Map.entry("farm_veg", 4), Map.entry("grove", 5));

    private static final Map<String, List<String>> FALLBACKS = Map.of(
            "house_large", List.of("house_medium", "house_small"),
            "house_medium", List.of("house_small"),
            "library", List.of("house_small"),
            "smithy", List.of("house_small"),
            "storehouse", List.of("house_small"),
            "farm_wheat", List.of("paddock"),
            "farm_veg", List.of("paddock"));

    private final PieceCatalog catalog = PieceCatalog.load(CATALOG);

    @Override
    public String id() {
        return MesaDistrictStyles.TAIGA_VILLAGE;
    }

    @Override
    public PieceCatalog catalog() {
        return catalog;
    }

    @Override
    public MesaPlan plan(MesaSite site, MesaMask mask, long worldSeed) {
        Builder b = new Builder(site, mask, ScatterRandom.scatterSeed(worldSeed, site.indexX(), site.indexZ(), SALT_PLAN));
        b.layoutZones();
        b.placePlaza();
        b.placePlots();
        return b.finish();
    }

    // ------------------------------------------------------------------------------------------------------

    private record Plot(int i, int j, int x0, int z0, int x1, int z1) {
        boolean roadOn(Side side, int cells) {
            return switch (side) {
                case WEST -> i > 0;
                case EAST -> i < cells - 1;
                case NORTH -> j > 0;
                case SOUTH -> j < cells - 1;
            };
        }
    }

    private final class Builder {
        private static final int CELL = 16;

        private final MesaSite site;
        private final MesaMask mask;
        private final int n;
        private final long seed;
        private final Random rng;
        private final Zone[][] zones;
        private final Ground[][] ground;
        private final Detail[][] details;
        private final Set<Integer> pathCells = new HashSet<>();
        private final List<PlacedPiece> pieces = new ArrayList<>();
        private final List<MesaPlan.VillagerSpawn> villagers = new ArrayList<>();

        Builder(MesaSite site, MesaMask mask, long seed) {
            this.site = site;
            this.mask = mask;
            this.n = site.size();
            this.seed = seed;
            this.rng = new Random(seed);
            this.zones = new Zone[n][n];
            this.ground = new Ground[n][n];
            this.details = new Detail[n][n];
        }

        private int key(int lx, int lz) {
            return lx * n + lz;
        }

        private static boolean roadLine(int c) {
            int m = c % CELL;
            return m == 0 || m == CELL - 1;
        }

        void layoutZones() {
            for (int lx = 0; lx < n; lx++) {
                for (int lz = 0; lz < n; lz++) {
                    Zone z;
                    if (!mask.usable(lx, lz)) {
                        z = Zone.UNUSABLE;
                    } else if (lx == 0 || lz == 0 || lx == n - 1 || lz == n - 1) {
                        z = Zone.RIM;
                    } else if (roadLine(lx) || roadLine(lz)) {
                        z = Zone.ROAD;
                    } else {
                        z = Zone.YARD;
                    }
                    zones[lx][lz] = z;
                }
            }
        }

        private boolean free(int lx, int lz) {
            return lx >= 0 && lz >= 0 && lx < n && lz < n && zones[lx][lz] == Zone.YARD;
        }

        private boolean boxFree(PlacedPiece p) {
            if (p.minX() < 0 || p.minZ() < 0 || p.maxX() >= n || p.maxZ() >= n) {
                return false;
            }
            for (int x = p.minX(); x <= p.maxX(); x++) {
                for (int z = p.minZ(); z <= p.maxZ(); z++) {
                    if (!free(x, z)) {
                        return false;
                    }
                }
            }
            return true;
        }

        private void commit(PlacedPiece p) {
            for (int x = p.minX(); x <= p.maxX(); x++) {
                for (int z = p.minZ(); z <= p.maxZ(); z++) {
                    zones[x][z] = Zone.BUILDING;
                }
            }
            pieces.add(p);
            for (int[] v : p.spec().villagers()) {
                villagers.add(new MesaPlan.VillagerSpawn(p.localX(v[0], v[1]), p.localZ(v[0], v[1]), p.spec().id()));
            }
        }

        void placePlaza() {
            PieceSpec well = catalog.get("well");
            int start = n / 2 - well.w() / 2;
            PlacedPiece p = new PlacedPiece(well, 0, start, start);
            for (int x = p.minX(); x <= p.maxX(); x++) {
                for (int z = p.minZ(); z <= p.maxZ(); z++) {
                    if (!mask.usable(x, z)) {
                        return; // sin plaza completa no hay pozo; el hueco se queda como calle/parcela
                    }
                }
            }
            for (int x = p.minX(); x <= p.maxX(); x++) {
                for (int z = p.minZ(); z <= p.maxZ(); z++) {
                    zones[x][z] = Zone.PLAZA;
                }
            }
            pieces.add(p);
        }

        void placePlots() {
            int cells = n / CELL;
            List<Plot> plots = new ArrayList<>();
            for (int i = 0; i < cells; i++) {
                for (int j = 0; j < cells; j++) {
                    plots.add(new Plot(i, j, i * CELL + 1, j * CELL + 1, i * CELL + CELL - 2, j * CELL + CELL - 2));
                }
            }
            double c = (cells - 1) / 2.0;
            Map<Plot, Double> dist = new HashMap<>();
            for (Plot p : plots) {
                dist.put(p, Math.hypot(p.i() - c, p.j() - c) + rng.nextDouble() * 0.4);
            }
            plots.sort(Comparator.comparingDouble(dist::get));

            List<String> kinds = new ArrayList<>(RECIPE);
            List<double[]> keyed = new ArrayList<>();
            for (int k = 0; k < kinds.size(); k++) {
                keyed.add(new double[]{RANK.get(kinds.get(k)) + rng.nextDouble() * 1.5, k});
            }
            keyed.sort(Comparator.comparingDouble(a -> a[0]));

            for (int idx = 0; idx < plots.size(); idx++) {
                Plot plot = plots.get(idx);
                String kind = kinds.get((int) keyed.get(idx)[1]);
                fillPlot(plot, kind);
            }
        }

        private void fillPlot(Plot plot, String kind) {
            boolean built = false;
            if (!kind.equals("grove")) {
                List<String> chain = new ArrayList<>();
                chain.add(kind);
                chain.addAll(FALLBACKS.getOrDefault(kind, List.of()));
                for (String id : chain) {
                    if (tryPlaceMain(plot, catalog.get(id))) {
                        built = true;
                        break;
                    }
                }
            }
            // Relleno: farolas en esquinas y decoración suelta.
            for (int[] corner : new int[][]{{plot.x0(), plot.z0()}, {plot.x1(), plot.z0()}, {plot.x0(), plot.z1()}, {plot.x1(), plot.z1()}}) {
                if (rng.nextDouble() < 0.55) {
                    PlacedPiece lamp = new PlacedPiece(catalog.get("lamp_post"), 0, corner[0], corner[1]);
                    if (boxFree(lamp)) {
                        commit(lamp);
                    }
                }
            }
            int attempts = !built ? 14 : kind.startsWith("farm") || kind.equals("paddock") ? 3 : 7;
            String[] decor = !built ? new String[]{"tree_small", "tree_tall", "tree_small", "haystack", "woodpile"}
                    : new String[]{"tree_small", "haystack", "woodpile", "tree_small", "tree_tall"};
            for (int a = 0; a < attempts; a++) {
                PieceSpec spec = catalog.get(decor[rng.nextInt(decor.length)]);
                int rot = rng.nextInt(4);
                PlacedPiece probe = new PlacedPiece(spec, rot, 0, 0);
                int rangeX = plot.x1() - plot.x0() - probe.sizeX() + 2;
                int rangeZ = plot.z1() - plot.z0() - probe.sizeZ() + 2;
                if (rangeX <= 0 || rangeZ <= 0) {
                    continue;
                }
                PlacedPiece p = new PlacedPiece(spec, rot, plot.x0() + rng.nextInt(rangeX), plot.z0() + rng.nextInt(rangeZ));
                if (boxFree(p)) {
                    commit(p);
                }
            }
        }

        /** Coloca la pieza con entrada hacia una calle; devuelve false si no cabe en ninguna posición. */
        private boolean tryPlaceMain(Plot plot, PieceSpec spec) {
            int cells = n / CELL;
            int preferredGap = rng.nextInt(3) == 0 ? 2 : 1;
            record Cand(PlacedPiece piece, Side side, int gap) {}
            List<Cand> cands = new ArrayList<>();
            for (Side side : Side.values()) {
                if (!plot.roadOn(side, cells)) {
                    continue;
                }
                int rot = side.doorRotation();
                PlacedPiece probe = new PlacedPiece(spec, rot, 0, 0);
                int sx = probe.sizeX();
                int sz = probe.sizeZ();
                for (int gap = 0; gap <= 2; gap++) {
                    if (side == Side.NORTH || side == Side.SOUTH) {
                        int z = side == Side.SOUTH ? plot.z1() - gap - sz + 1 : plot.z0() + gap;
                        for (int x = plot.x0(); x + sx - 1 <= plot.x1(); x++) {
                            cands.add(new Cand(new PlacedPiece(spec, rot, x, z), side, gap));
                        }
                    } else {
                        int x = side == Side.EAST ? plot.x1() - gap - sx + 1 : plot.x0() + gap;
                        for (int z = plot.z0(); z + sz - 1 <= plot.z1(); z++) {
                            cands.add(new Cand(new PlacedPiece(spec, rot, x, z), side, gap));
                        }
                    }
                }
            }
            Collections.shuffle(cands, rng);
            cands.sort(Comparator.comparingInt(cd -> Math.abs(cd.gap() - preferredGap)));
            for (Cand cd : cands) {
                if (!boxFree(cd.piece())) {
                    continue;
                }
                if (!pathOk(cd.piece(), cd.side(), cd.gap())) {
                    continue;
                }
                commit(cd.piece());
                int fx = cd.piece().localX(spec.frontX(), spec.d() - 1);
                int fz = cd.piece().localZ(spec.frontX(), spec.d() - 1);
                pathCells.add(key(fx, fz));
                for (int t = 1; t <= cd.gap(); t++) {
                    int px = fx + cd.side().dx() * t;
                    int pz = fz + cd.side().dz() * t;
                    zones[px][pz] = Zone.PATH;
                    pathCells.add(key(px, pz));
                }
                return true;
            }
            return false;
        }

        private boolean pathOk(PlacedPiece p, Side side, int gap) {
            int fx = p.localX(p.spec().frontX(), p.spec().d() - 1);
            int fz = p.localZ(p.spec().frontX(), p.spec().d() - 1);
            for (int t = 1; t <= gap; t++) {
                if (!free(fx + side.dx() * t, fz + side.dz() * t)) {
                    return false;
                }
            }
            int ex = fx + side.dx() * (gap + 1);
            int ez = fz + side.dz() * (gap + 1);
            return ex >= 0 && ez >= 0 && ex < n && ez < n && zones[ex][ez] == Zone.ROAD;
        }

        MesaPlan finish() {
            for (int lx = 0; lx < n; lx++) {
                for (int lz = 0; lz < n; lz++) {
                    Zone z = zones[lx][lz];
                    if (z == Zone.UNUSABLE) {
                        continue;
                    }
                    long h = ScatterRandom.mix64(seed ^ SALT_NOISE ^ ScatterRandom.mix64(
                            ((long) (site.originX() + lx) << 32) ^ ((site.originZ() + lz) & 0xffffffffL)));
                    int r1 = (int) ((h >>> 8) & 0xffff) % 100;
                    int r2 = (int) ((h >>> 28) & 0xffff) % 100;
                    details[lx][lz] = Detail.NONE;
                    switch (z) {
                        case RIM -> {
                            ground[lx][lz] = Ground.GRASS;
                            details[lx][lz] = Detail.FENCE;
                        }
                        case ROAD -> ground[lx][lz] = r1 < 62 ? Ground.DIRT_PATH : r1 < 82 ? Ground.GRAVEL : Ground.COARSE_DIRT;
                        case PATH -> ground[lx][lz] = r1 < 80 ? Ground.DIRT_PATH : Ground.GRAVEL;
                        case PLAZA -> ground[lx][lz] = Ground.COBBLESTONE;
                        case BUILDING -> ground[lx][lz] = pathCells.contains(key(lx, lz)) ? Ground.DIRT_PATH : Ground.GRASS;
                        case YARD -> {
                            ground[lx][lz] = r1 < 78 ? Ground.GRASS : r1 < 91 ? Ground.PODZOL : Ground.COARSE_DIRT;
                            details[lx][lz] = r2 < 40 ? Detail.SHORT_GRASS : r2 < 54 ? Detail.FERN : r2 < 60 ? Detail.DANDELION
                                    : r2 < 66 ? Detail.POPPY : r2 < 70 ? Detail.CORNFLOWER : r2 < 78 ? Detail.SWEET_BERRY_BUSH
                                    : r2 < 97 ? Detail.SHORT_GRASS : Detail.NONE;
                        }
                        default -> throw new IllegalStateException();
                    }
                }
            }
            return new MesaPlan(site, zones, ground, details, pieces, villagers);
        }
    }
}

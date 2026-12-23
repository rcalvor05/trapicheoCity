package com.trapicheocity.debug;

import com.trapicheocity.worldgen.ModBiomes;
import com.trapicheocity.worldgen.city.CityConfig;
import com.trapicheocity.worldgen.city.CityGenerator;
import com.trapicheocity.worldgen.city.CityLayout;
import com.trapicheocity.worldgen.city.mesa.MesaBlocks;
import com.trapicheocity.worldgen.city.mesa.MesaDistrictStyle;
import com.trapicheocity.worldgen.city.mesa.MesaDistrictStyles;
import com.trapicheocity.worldgen.city.mesa.MesaMask;
import com.trapicheocity.worldgen.city.mesa.MesaPlan;
import com.trapicheocity.worldgen.city.mesa.MesaPlanChecks;
import com.trapicheocity.worldgen.city.mesa.MesaSite;
import com.trapicheocity.worldgen.city.mesa.PlacedPiece;
import com.trapicheocity.worldgen.city.mesa.Zone;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerType;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayDeque;
import java.util.List;

import static com.trapicheocity.debug.CityRuntimeValidation.check;
import static com.trapicheocity.debug.CityRuntimeValidation.fail;
import static com.trapicheocity.debug.CityRuntimeValidation.log;

/**
 * Validación en el servidor de desarrollo de la villa de taiga: genera una meseta entera de verdad (16 chunks) y
 * comprueba el mundo contra el plan puro: cobertura, suelo, piezas, camas, puertas, caminos, aldeanos, sin bloques
 * flotando ni nada sobre las escaleras, y que cada chunk se decoró una sola vez.
 */
final class VillageRuntimeValidation {
    private static final CityConfig CONFIG = CityConfig.defaults();
    private static final CityLayout LAYOUT = new CityLayout(CONFIG);
    private static final int TOP = 24; // alto máximo (sobre la superficie) que se inspecciona

    private VillageRuntimeValidation() {}

    static void run(ServerLevel level) {
        MesaDistrictStyle style = MesaDistrictStyles.byId(CONFIG.mesaStyle());
        MesaSite site = findFullCityMesa(level);
        if (site == null) {
            fail("village: no mesa fully inside the city biome found near spawn");
            return;
        }
        MesaMask mask = MesaMask.build(LAYOUT, site, (x, z) -> isCity(level, x, z));
        MesaPlan plan = style.plan(site, mask, level.getSeed());
        log("village: validating mesa " + site + " pieces=" + plan.pieces().size() + " villagers=" + plan.villagers().size());

        int firstChunkX = site.originX() >> 4;
        int firstChunkZ = site.originZ() >> 4;
        int chunks = site.size() / 16;
        for (int cx = 0; cx < chunks; cx++) {
            for (int cz = 0; cz < chunks; cz++) {
                level.getChunk(firstChunkX + cx, firstChunkZ + cz);
            }
        }
        int onceMismatch = 0;
        for (int cx = 0; cx < chunks; cx++) {
            for (int cz = 0; cz < chunks; cz++) {
                if (CityGenerator.decorationCount(firstChunkX + cx, firstChunkZ + cz) != 1) onceMismatch++;
            }
        }
        check(onceMismatch == 0, "village: every mesa chunk decorated exactly once (" + onceMismatch + " different)");

        List<String> planErrors = MesaPlanChecks.check(plan, mask);
        check(planErrors.isEmpty(), "village: plan self-checks " + planErrors);

        int surfaceY = CONFIG.cityHeight() + CONFIG.mesaHeight() - 1;
        checkGroundAndCoverage(level, plan, site, surfaceY);
        checkNoFloating(level, site, surfaceY);
        checkStairsUntouched(level, site);
        checkPieces(level, plan, site, surfaceY);
        checkPaths(level, plan, site, surfaceY);
        checkVillagers(level, plan, site, surfaceY);
    }

    private static boolean isCity(ServerLevel level, int wx, int wz) {
        return level.getUncachedNoiseBiome(wx >> 2, CONFIG.cityHeight() >> 2, wz >> 2).is(ModBiomes.CITY);
    }

    private static MesaSite findFullCityMesa(ServerLevel level) {
        int period = CONFIG.periodBlocks();
        for (int r = 0; r <= 40; r++) {
            for (int ix = -r; ix <= r; ix++) {
                for (int iz = -r; iz <= r; iz++) {
                    if (Math.max(Math.abs(ix), Math.abs(iz)) != r) continue;
                    MesaSite site = MesaSite.containing(CONFIG, ix * period + 40, iz * period + 40);
                    MesaMask mask = MesaMask.build(LAYOUT, site, (x, z) -> isCity(level, x, z));
                    int usable = 0;
                    for (int x = 0; x < site.size(); x++)
                        for (int z = 0; z < site.size(); z++) if (mask.usable(x, z)) usable++;
                    if (usable == site.size() * site.size() - 4 * (9 + 2 * 18)) return site;
                }
            }
        }
        return null;
    }

    private static BlockState at(ServerLevel level, MesaSite site, int lx, int y, int lz) {
        return level.getBlockState(new BlockPos(site.originX() + lx, y, site.originZ() + lz));
    }

    private static void checkGroundAndCoverage(ServerLevel level, MesaPlan plan, MesaSite site, int surfaceY) {
        int usable = 0;
        int bare = 0;
        int decorated = 0;
        int groundMismatch = 0;
        for (int lx = 0; lx < site.size(); lx++) {
            for (int lz = 0; lz < site.size(); lz++) {
                if (plan.zone(lx, lz) == Zone.UNUSABLE) continue;
                usable++;
                BlockState surface = at(level, site, lx, surfaceY, lz);
                if (surface.is(Blocks.STONE_BRICKS) || surface.isAir()) bare++;
                Zone zone = plan.zone(lx, lz);
                if (zone != Zone.BUILDING && zone != Zone.PLAZA
                        && surface.getBlock() != MesaBlocks.of(plan.ground(lx, lz)).getBlock()) {
                    groundMismatch++;
                }
                boolean above = false;
                for (int y = surfaceY + 1; y <= surfaceY + TOP && !above; y++) {
                    above = !at(level, site, lx, y, lz).isAir();
                }
                boolean walkway = surface.is(Blocks.DIRT_PATH) || surface.is(Blocks.GRAVEL)
                        || surface.is(Blocks.COBBLESTONE) || surface.is(Blocks.COARSE_DIRT);
                if (above || walkway) decorated++;
            }
        }
        check(bare == 0, "village: no bare mesa surface left (" + bare + " of " + usable + " columns)");
        check(groundMismatch == 0, "village: ground matches plan (" + groundMismatch + " mismatches)");
        double coverage = usable == 0 ? 0 : (double) decorated / usable;
        check(coverage >= MesaPlanChecks.MIN_COVERAGE,
                "village: >=95% of mesa columns built or decorated (" + Math.round(coverage * 1000) / 10.0 + "% of " + usable + ")");
    }

    /** Todo bloque por encima del suelo tiene que estar conectado (por caras) con el suelo de la meseta. */
    private static void checkNoFloating(ServerLevel level, MesaSite site, int surfaceY) {
        int n = site.size();
        int height = TOP + 1;
        boolean[][][] seen = new boolean[n][height][n];
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        for (int x = 0; x < n; x++) {
            for (int z = 0; z < n; z++) {
                if (!at(level, site, x, surfaceY, z).isAir() && !LAYOUT.isStair(site.originX() + x, site.originZ() + z)) {
                    seen[x][0][z] = true;
                    queue.add(new int[]{x, 0, z});
                }
            }
        }
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!queue.isEmpty()) {
            int[] c = queue.poll();
            for (int[] d : dirs) {
                int x = c[0] + d[0];
                int y = c[1] + d[1];
                int z = c[2] + d[2];
                if (x < 0 || z < 0 || x >= n || z >= n || y < 0 || y >= height || seen[x][y][z]) continue;
                if (at(level, site, x, surfaceY + y, z).isAir()) continue;
                seen[x][y][z] = true;
                queue.add(new int[]{x, y, z});
            }
        }
        int floating = 0;
        for (int x = 0; x < n; x++)
            for (int y = 1; y < height; y++)
                for (int z = 0; z < n; z++)
                    if (!seen[x][y][z] && !at(level, site, x, surfaceY + y, z).isAir()) floating++;
        check(floating == 0, "village: no floating blocks (" + floating + " found)");
    }

    private static void checkStairsUntouched(ServerLevel level, MesaSite site) {
        int bad = 0;
        for (int lx = 0; lx < site.size(); lx++) {
            for (int lz = 0; lz < site.size(); lz++) {
                var info = LAYOUT.stairInfo(site.originX() + lx, site.originZ() + lz);
                if (!info.present()) continue;
                for (int y = info.surfaceY() + 1; y <= info.surfaceY() + TOP; y++) {
                    if (!at(level, site, lx, y, lz).isAir()) bad++;
                }
                if (at(level, site, lx, info.surfaceY(), lz).isAir()) bad++;
            }
        }
        check(bad == 0, "village: nothing built on stair columns (" + bad + " blocks)");
    }

    private static void checkPieces(ServerLevel level, MesaPlan plan, MesaSite site, int surfaceY) {
        int houses = 0;
        int houseProblems = 0;
        int bells = 0;
        for (PlacedPiece p : plan.pieces()) {
            int beds = 0;
            boolean bell = false;
            for (int x = p.minX(); x <= p.maxX(); x++) {
                for (int z = p.minZ(); z <= p.maxZ(); z++) {
                    for (int y = surfaceY; y <= surfaceY + p.spec().h(); y++) {
                        BlockState s = at(level, site, x, y, z);
                        if (s.getBlock() instanceof BedBlock && s.getValue(BedBlock.PART) == net.minecraft.world.level.block.state.properties.BedPart.HEAD) beds++;
                        if (s.is(Blocks.BELL)) bell = true;
                    }
                }
            }
            if (bell) bells++;
            if (p.spec().isHouse() || p.spec().kind().equals("workshop")) {
                if (p.spec().isHouse()) houses++;
                int dx = p.localX(p.spec().frontX(), p.spec().d() - 2);
                int dz = p.localZ(p.spec().frontX(), p.spec().d() - 2);
                boolean door = at(level, site, dx, surfaceY + 1, dz).getBlock() instanceof DoorBlock;
                if (beds != p.spec().beds() || !door) {
                    houseProblems++;
                    fail("village: piece " + p.spec().id() + " at " + p.minX() + "," + p.minZ() + " beds=" + beds + "/"
                            + p.spec().beds() + " door=" + door);
                }
            }
        }
        check(houseProblems == 0, "village: every house/workshop has its bed(s) and a door (" + houses + " houses)");
        check(bells == 1, "village: exactly one bell (meeting point) in the plaza (" + bells + ")");
    }

    /** BFS por columnas de camino desde la plaza: cada puerta tiene que ser alcanzable. */
    private static void checkPaths(ServerLevel level, MesaPlan plan, MesaSite site, int surfaceY) {
        int n = site.size();
        boolean[][] seen = new boolean[n][n];
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        for (int x = 0; x < n; x++)
            for (int z = 0; z < n; z++)
                if (plan.zone(x, z) == Zone.PLAZA) {
                    seen[x][z] = true;
                    queue.add(new int[]{x, z});
                }
        while (!queue.isEmpty()) {
            int[] c = queue.poll();
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int x = c[0] + d[0];
                int z = c[1] + d[1];
                if (x < 0 || z < 0 || x >= n || z >= n || seen[x][z] || !walkable(level, site, x, z, surfaceY)) continue;
                seen[x][z] = true;
                queue.add(new int[]{x, z});
            }
        }
        int unreachable = 0;
        for (PlacedPiece p : plan.pieces()) {
            if (!p.spec().hasEntrance() || !(p.spec().isHouse() || p.spec().kind().equals("workshop"))) continue;
            int fx = p.localX(p.spec().frontX(), p.spec().d() - 1);
            int fz = p.localZ(p.spec().frontX(), p.spec().d() - 1);
            var out = p.frontSide();
            if (!seen[fx + out.dx()][fz + out.dz()] || !walkable(level, site, fx, fz, surfaceY)) unreachable++;
        }
        check(unreachable == 0, "village: every door reachable from the plaza over built paths (" + unreachable + " unreachable)");
    }

    private static boolean walkable(ServerLevel level, MesaSite site, int lx, int lz, int surfaceY) {
        BlockState ground = at(level, site, lx, surfaceY, lz);
        boolean path = ground.is(Blocks.DIRT_PATH) || ground.is(Blocks.GRAVEL) || ground.is(Blocks.COBBLESTONE)
                || ground.is(Blocks.COARSE_DIRT);
        return path && at(level, site, lx, surfaceY + 1, lz).isAir() && at(level, site, lx, surfaceY + 2, lz).isAir();
    }

    private static void checkVillagers(ServerLevel level, MesaPlan plan, MesaSite site, int surfaceY) {
        AABB box = new AABB(site.originX(), surfaceY - 2, site.originZ(), site.originX() + site.size(), surfaceY + 6,
                site.originZ() + site.size());
        List<Villager> found = level.getEntitiesOfClass(Villager.class, box);
        check(found.size() == plan.villagers().size(),
                "village: villagers spawned once per planned spot (" + found.size() + " vs " + plan.villagers().size() + ")");
        int notTaiga = 0;
        for (Villager v : found) {
            if (!v.getVillagerData().type().is(VillagerType.TAIGA)) notTaiga++;
        }
        check(notTaiga == 0, "village: all villagers are taiga villagers (" + notTaiga + " are not)");
        String expected = new com.trapicheocity.worldgen.city.mesa.TaigaVillageStyle().catalog().villagerProfession();
        int wrongProfession = 0;
        for (Villager v : found) {
            if (!v.getVillagerData().profession().unwrapKey().map(k -> k.identifier().toString()).orElse("").equals(expected)) wrongProfession++;
        }
        check(wrongProfession == 0, "village: all villagers have profession " + expected + " (" + wrongProfession + " differ)");
    }
}

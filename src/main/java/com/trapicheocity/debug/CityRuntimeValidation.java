package com.trapicheocity.debug;

import com.trapicheocity.TrapicheoCity;
import com.trapicheocity.worldgen.ModBiomes;
import com.trapicheocity.worldgen.city.ChunkOrientation;
import com.trapicheocity.worldgen.city.CityBiomeMask;
import com.trapicheocity.worldgen.city.CityConfig;
import com.trapicheocity.worldgen.city.CityGenerator;
import com.trapicheocity.worldgen.city.CityLayout;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;

/**
 * Dev-server only validation of the real generated world: loads fresh CITY chunks,
 * checks terrain/biome/asset results and exercises the /place template command.
 */
public final class CityRuntimeValidation {
    private static final CityConfig CONFIG = CityConfig.defaults();
    private static final CityLayout LAYOUT = new CityLayout(CONFIG);
    private static final CityBiomeMask MASK = new CityBiomeMask(CONFIG);
    private static final List<String> FAILURES = new ArrayList<>();

    private CityRuntimeValidation() {}

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTED.register(CityRuntimeValidation::run);
    }

    private static void run(MinecraftServer server) {
        ServerLevel level = server.overworld();
        Map<String, ChunkPos> chunks = findChunks(level);
        if (chunks.size() < 7) {
            fail("could not find required chunk set: " + chunks);
            finish();
            return;
        }

        LevelChunk streetX = loadOnce(level, chunks.get("streetX"), "streetX");
        LevelChunk streetXNeg = loadOnce(level, chunks.get("streetXNeg"), "streetXNeg");
        LevelChunk streetZ = loadOnce(level, chunks.get("streetZ"), "streetZ");
        LevelChunk streetZNeg = loadOnce(level, chunks.get("streetZNeg"), "streetZNeg");
        LevelChunk intersection = loadOnce(level, chunks.get("intersection"), "intersection");
        LevelChunk mesa = loadOnce(level, chunks.get("mesa"), "mesa");
        LevelChunk outside = loadOnce(level, chunks.get("nonCity"), "nonCity");

        checkStreetTerrain(streetX, ChunkOrientation.EAST, "streetX");
        checkStreetTerrain(streetXNeg, ChunkOrientation.EAST, "streetXNeg");
        checkStreetTerrain(streetZ, ChunkOrientation.SOUTH, "streetZ");
        checkStreetTerrain(streetZNeg, ChunkOrientation.SOUTH, "streetZNeg");
        checkStreetTerrain(intersection, ChunkOrientation.EAST, "intersection");
        checkMesaTerrain(mesa, "mesa");
        checkStairs(mesa, "mesa");
        checkAssets(streetX, ChunkOrientation.EAST, "streetX");
        checkAssets(streetXNeg, ChunkOrientation.EAST, "streetXNeg");
        checkAssets(streetZ, ChunkOrientation.SOUTH, "streetZ");
        checkAssets(streetZNeg, ChunkOrientation.SOUTH, "streetZNeg");

        check(assetCount(streetX, Blocks.REDSTONE_LAMP) == 8, "streetX has exactly one lamp per scatter request");
        check(assetCount(streetZ, Blocks.REDSTONE_LAMP) == 8, "streetZ has exactly one lamp per scatter request");
        check(assetCount(intersection, Blocks.REDSTONE_LAMP) == 0, "intersection has no lamp scatters");

        checkSeam(level, streetX, ChunkOrientation.EAST, "streetX+x");
        checkSeam(level, streetZ, ChunkOrientation.SOUTH, "streetZ+z");

        checkOutsideCity(outside);
        checkPlaceTemplate(server, level, mesa);
        VillageRuntimeValidation.run(level);

        finish();
    }

    private static Map<String, ChunkPos> findChunks(ServerLevel level) {
        Map<String, ChunkPos> found = new LinkedHashMap<>();

        // Coarse pass finds a solid CITY area; fine pass picks the four chunk types inside it.
        ChunkPos center = null;
        for (int radius = 0; radius <= 256 && center == null; radius += 4) {
            for (int cx = -radius; cx <= radius && center == null; cx += 4) {
                for (int cz = -radius; cz <= radius && center == null; cz += 4) {
                    if (Math.max(Math.abs(cx), Math.abs(cz)) == radius && isCityArea(level, cx, cz)) {
                        center = new ChunkPos(cx, cz);
                    }
                }
            }
        }
        if (center == null) return found;

        BiPredicate<Integer, Integer> streetX = (cx, cz) -> LAYOUT.chunkEsCalleX(cx, cz)
                && Math.floorMod(cx, CONFIG.mesaRange()) <= CONFIG.mesaRange() - 2;
        BiPredicate<Integer, Integer> streetZ = (cx, cz) -> LAYOUT.chunkEsCalleZ(cx, cz)
                && Math.floorMod(cz, CONFIG.mesaRange()) <= CONFIG.mesaRange() - 2;

        for (int dx = -48; dx <= 48; dx++) {
            for (int dz = -48; dz <= 48; dz++) {
                int cx = center.x() + dx;
                int cz = center.z() + dz;
                if (!isCityArea(level, cx, cz)) continue;
                if (!found.containsKey("streetX") && streetX.test(cx, cz)) {
                    found.put("streetX", new ChunkPos(cx, cz));
                }
                if (!found.containsKey("streetZ") && streetZ.test(cx, cz)) {
                    found.put("streetZ", new ChunkPos(cx, cz));
                }
                if (!found.containsKey("intersection") && LAYOUT.chunkEsInterseccion(cx, cz)) {
                    found.put("intersection", new ChunkPos(cx, cz));
                }
                if (!found.containsKey("mesa") && !LAYOUT.esCarreteraChunk(cx, cz) && hasStairs(cx, cz)) {
                    found.put("mesa", new ChunkPos(cx, cz));
                }
            }
        }

        // Negative-coordinate variants are searched separately so the sign is really exercised.
        for (int cx = -384; cx < 0 && (!found.containsKey("streetXNeg") || !found.containsKey("streetZNeg")); cx++) {
            for (int cz = -384; cz < 0 && (!found.containsKey("streetXNeg") || !found.containsKey("streetZNeg")); cz++) {
                if (!isCityArea(level, cx, cz)) continue;
                if (!found.containsKey("streetXNeg") && LAYOUT.chunkEsCalleX(cx, cz)) {
                    found.put("streetXNeg", new ChunkPos(cx, cz));
                }
                if (!found.containsKey("streetZNeg") && LAYOUT.chunkEsCalleZ(cx, cz)) {
                    found.put("streetZNeg", new ChunkPos(cx, cz));
                }
            }
        }

        for (int cx = -256; cx <= 256 && !found.containsKey("nonCity"); cx++) {
            for (int cz = -256; cz <= 256 && !found.containsKey("nonCity"); cz++) {
                if (!isChunkCity(level, cx, cz)) {
                    found.put("nonCity", new ChunkPos(cx, cz));
                }
            }
        }
        return found;
    }

    private static boolean hasStairs(int cx, int cz) {
        int startX = cx * 16;
        int startZ = cz * 16;
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                if (LAYOUT.stairInfo(startX + lx, startZ + lz).present()) return true;
            }
        }
        return false;
    }

    private static boolean isChunkCity(ServerLevel level, int cx, int cz) {
        int bx = cx * 16 + 8;
        int bz = cz * 16 + 8;
        return level.getUncachedNoiseBiome(bx >> 2, CONFIG.cityHeight() >> 2, bz >> 2).is(ModBiomes.CITY);
    }

    private static boolean isCityArea(ServerLevel level, int cx, int cz) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!isChunkCity(level, cx + dx, cz + dz)) return false;
            }
        }
        return true;
    }

    private static LevelChunk loadOnce(ServerLevel level, ChunkPos pos, String label) {
        LevelChunk chunk = level.getChunk(pos.x(), pos.z());
        int base = CityGenerator.baseCount(pos.x(), pos.z());
        int decoration = CityGenerator.decorationCount(pos.x(), pos.z());
        check(base == 1, label + " terrain generated once for this chunk (count=" + base + ")");
        check(decoration == 1, label + " decoration executed once for this chunk (count=" + decoration + ")");
        log("loaded " + label + " at chunk " + pos + " base=" + base + " decoration=" + decoration);
        return chunk;
    }

    private static void checkStreetTerrain(LevelChunk chunk, ChunkOrientation orientation, String label) {
        int h = CONFIG.cityHeight();
        int startX = chunk.getPos().getMinBlockX();
        int startZ = chunk.getPos().getMinBlockZ();
        int mismatches = 0;
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int wx = startX + lx;
                int wz = startZ + lz;
                if (LAYOUT.stairInfo(wx, wz).present()) continue;
                boolean expectedSidewalk = LAYOUT.esAcera(wx, wz);
                BlockState below = chunk.getBlockState(new BlockPos(wx, h, wz));
                BlockState surface = chunk.getBlockState(new BlockPos(wx, h + 1, wz));
                if (below.getBlock() != Blocks.STONE) mismatches++;
                if (expectedSidewalk) {
                    if (surface.getBlock() != Blocks.SMOOTH_STONE) mismatches++;
                } else if (!surface.isAir()) {
                    mismatches++;
                }
            }
        }
        check(mismatches == 0, label + " terrain parity (" + mismatches + " mismatches)");
        log(label + " terrain checked, orientation=" + orientation);
    }

    private static void checkMesaTerrain(LevelChunk chunk, String label) {
        int h = CONFIG.cityHeight();
        int m = CONFIG.mesaHeight();
        int startX = chunk.getPos().getMinBlockX();
        int startZ = chunk.getPos().getMinBlockZ();
        int mismatches = 0;
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int wx = startX + lx;
                int wz = startZ + lz;
                if (LAYOUT.stairInfo(wx, wz).present()) continue;
                BlockState top = chunk.getBlockState(new BlockPos(wx, h + m - 1, wz));
                BlockState below = chunk.getBlockState(new BlockPos(wx, h + m - 2, wz));
                // La superficie la rehace la villa de taiga (suelo / piezas), así que solo se exige que no sea aire.
                if (top.isAir() || below.getBlock() != Blocks.STONE) {
                    mismatches++;
                }
            }
        }
        check(mismatches == 0, label + " mesa terrace parity (" + mismatches + " mismatches)");
    }

    private static void checkStairs(LevelChunk chunk, String label) {
        int startX = chunk.getPos().getMinBlockX();
        int startZ = chunk.getPos().getMinBlockZ();
        int checked = 0;
        int mismatches = 0;
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                var info = LAYOUT.stairInfo(startX + lx, startZ + lz);
                if (!info.present()) continue;
                checked++;
                BlockState state = chunk.getBlockState(new BlockPos(startX + lx, info.surfaceY(), startZ + lz));
                boolean ok = info.facing() == null
                        ? state.getBlock() == Blocks.SMOOTH_STONE
                        : state.getBlock() == Blocks.STONE_BRICK_STAIRS;
                if (!ok) mismatches++;
            }
        }
        check(checked > 0, label + " has procedural stair columns");
        check(mismatches == 0, label + " stair surfaces match layout (" + mismatches + " mismatches)");
        log(label + " stairs checked: " + checked + " columns");
    }

    private static void checkAssets(LevelChunk chunk, ChunkOrientation orientation, String label) {
        int startX = chunk.getPos().getMinBlockX();
        int startZ = chunk.getPos().getMinBlockZ();
        int lampY = CONFIG.lampHeight();

        for (int u : new int[]{0, 7, 8, 15}) {
            for (int v : new int[]{0, 15}) {
                int wx = startX + orientation.toLocalX(u, v);
                int wz = startZ + orientation.toLocalZ(u, v);
                BlockState lamp = chunk.getBlockState(new BlockPos(wx, lampY, wz));
                BlockState detector = chunk.getBlockState(new BlockPos(wx, lampY + 1, wz));
                check(lamp.getBlock() == Blocks.REDSTONE_LAMP && !lamp.getValue(BlockStateProperties.LIT),
                        label + " lamp at u=" + u + ",v=" + v + " (unlit redstone lamp)");
                check(detector.getBlock() == Blocks.DAYLIGHT_DETECTOR
                                && detector.getValue(BlockStateProperties.INVERTED),
                        label + " inverted daylight detector above u=" + u + ",v=" + v);
            }
        }

        checkAsset(chunk, orientation, "bench", 4, 1, Blocks.OAK_SLAB, 0, label);
        checkAsset(chunk, orientation, "bench", 12, 14, Blocks.OAK_SLAB, 0, label);
        checkAsset(chunk, orientation, "bin", 2, 2, Blocks.STONE, 0, label);
        checkAsset(chunk, orientation, "statue", 3, 13, Blocks.CHISELED_STONE_BRICKS, 2, label);
        log(label + " assets checked, orientation=" + orientation);
    }

    private static void checkAsset(LevelChunk chunk, ChunkOrientation orientation, String asset,
                                   int u, int v, net.minecraft.world.level.block.Block expected,
                                   int yOffset, String label) {
        int wx = chunk.getPos().getMinBlockX() + orientation.toLocalX(u, v);
        int wz = chunk.getPos().getMinBlockZ() + orientation.toLocalZ(u, v);
        int y = LAYOUT.groundFreeY(wx, wz) + yOffset;
        BlockState state = chunk.getBlockState(new BlockPos(wx, y, wz));
        check(state.getBlock() == expected,
                label + " " + asset + " at u=" + u + ",v=" + v + " -> " + expected);
    }

    private static int assetCount(LevelChunk chunk, net.minecraft.world.level.block.Block block) {
        int startX = chunk.getPos().getMinBlockX();
        int startZ = chunk.getPos().getMinBlockZ();
        int minY = chunk.getMinY();
        int maxY = minY + chunk.getHeight();
        int count = 0;
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                for (int y = minY; y < maxY; y++) {
                    if (chunk.getBlockState(new BlockPos(startX + lx, y, startZ + lz)).getBlock() == block) {
                        count++;
                    }
                }
            }
        }
        return count;
    }

    private static void checkSeam(ServerLevel level, LevelChunk chunk, ChunkOrientation orientation, String label) {
        ChunkPos pos = chunk.getPos();
        int nx = orientation == ChunkOrientation.EAST ? pos.x() + 1 : pos.x();
        int nz = orientation == ChunkOrientation.SOUTH ? pos.z() + 1 : pos.z();
        if (!isCityArea(level, nx, nz)) {
            log(label + " skipped: neighbor is not fully CITY");
            return;
        }
        LevelChunk neighbor = level.getChunk(nx, nz);
        int h = CONFIG.cityHeight();
        int edgeA = orientation == ChunkOrientation.EAST ? pos.getMinBlockX() + 15 : pos.getMinBlockX();
        int edgeB = orientation == ChunkOrientation.EAST ? pos.getMinBlockX() + 16 : pos.getMinBlockX() + 16;
        int zA = orientation == ChunkOrientation.SOUTH ? pos.getMinBlockZ() + 15 : pos.getMinBlockZ();
        int zB = orientation == ChunkOrientation.SOUTH ? pos.getMinBlockZ() + 16 : pos.getMinBlockZ();
        int mismatches = 0;
        for (int i = 0; i < 16; i++) {
            int wxA = orientation == ChunkOrientation.EAST ? edgeA : pos.getMinBlockX() + i;
            int wzA = orientation == ChunkOrientation.SOUTH ? zA : pos.getMinBlockZ() + i;
            int wxB = orientation == ChunkOrientation.EAST ? edgeB : pos.getMinBlockX() + i;
            int wzB = orientation == ChunkOrientation.SOUTH ? zB : pos.getMinBlockZ() + i;
            BlockState a = chunk.getBlockState(new BlockPos(wxA, h + 1, wzA));
            BlockState b = neighbor.getBlockState(new BlockPos(wxB, h + 1, wzB));
            if (a.getBlock() != b.getBlock()) mismatches++;
        }
        check(mismatches == 0, label + " chunk seam continuous (" + mismatches + " mismatches)");
        check(assetCount(neighbor, Blocks.REDSTONE_LAMP) == 8, label + " neighbor decorated exactly once");
    }

    private static void checkOutsideCity(LevelChunk chunk) {
        ChunkPos pos = chunk.getPos();
        check(!MASK.isCity(chunk, pos.getMinBlockX() + 8, pos.getMinBlockZ() + 8),
                "nonCity chunk excluded by CITY biome mask");
        int stoneAtCityHeight = 0;
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                BlockState state = chunk.getBlockState(
                        new BlockPos(pos.getMinBlockX() + lx, CONFIG.cityHeight(), pos.getMinBlockZ() + lz));
                if (state.getBlock() == Blocks.STONE) stoneAtCityHeight++;
            }
        }
        check(stoneAtCityHeight < 200,
                "nonCity chunk not flattened by city generator (stone@y64=" + stoneAtCityHeight + ")");
        check(assetCount(chunk, Blocks.REDSTONE_LAMP) == 0, "nonCity chunk has no city assets");
    }

    private static void checkPlaceTemplate(MinecraftServer server, ServerLevel level, LevelChunk mesa) {
        int x = mesa.getPos().getMinBlockX() + 8;
        int z = mesa.getPos().getMinBlockZ() + 8;
        int y = 100;
        String command = "place template trapicheocity:city/lamp " + x + " " + y + " " + z;
        server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack().withLevel(level).withPosition(new Vec3(x, y, z)),
                command);
        BlockState lamp = level.getBlockState(new BlockPos(x, y, z));
        BlockState detector = level.getBlockState(new BlockPos(x, y + 1, z));
        check(lamp.getBlock() == Blocks.REDSTONE_LAMP, "/place template produced lamp at " + x + "," + y + "," + z);
        check(detector.getBlock() == Blocks.DAYLIGHT_DETECTOR
                        && detector.getValue(BlockStateProperties.INVERTED),
                "/place template produced inverted daylight detector");
        log("command verified: " + command);
    }

    static void check(boolean condition, String description) {
        if (condition) {
            TrapicheoCity.LOGGER.info("[city-validate] ok - " + description);
        } else {
            fail(description);
        }
    }

    static void fail(String description) {
        FAILURES.add(description);
        TrapicheoCity.LOGGER.error("[city-validate] FAIL - " + description);
    }

    static void log(String message) {
        TrapicheoCity.LOGGER.info("[city-validate] " + message);
    }

    private static void finish() {
        log("VALIDATION COMPLETE - " + (FAILURES.isEmpty() ? "ALL CHECKS PASSED" : FAILURES.size() + " FAILURES"));
        for (String failure : FAILURES) {
            TrapicheoCity.LOGGER.error("[city-validate] failure: " + failure);
        }
    }
}

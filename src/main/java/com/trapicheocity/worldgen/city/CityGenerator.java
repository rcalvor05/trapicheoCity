package com.trapicheocity.worldgen.city;

import com.trapicheocity.worldgen.city.asset.AssetCatalog;
import com.trapicheocity.worldgen.city.asset.AssetPlacer;
import com.trapicheocity.worldgen.city.asset.AssetPlacement;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.WorldGenLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Orchestrates terrain and decoration passes; no layout math duplicated here. */
public final class CityGenerator {
    private static final AtomicInteger BASE_CALLS = new AtomicInteger();
    private static final AtomicInteger DECORATION_CALLS = new AtomicInteger();

    // Per-chunk diagnostics are enabled only by the dev-server validation JVM flag.
    private static final boolean TRACK_CHUNKS = Boolean.getBoolean("trapicheo.validate");
    private static final Map<ChunkPos, Counts> COUNTS = TRACK_CHUNKS ? new ConcurrentHashMap<>() : Map.of();

    /** Diagnostic counters used by the dev-server validation; safe to read in production. */
    public static int baseCalls() {
        return BASE_CALLS.get();
    }

    public static int decorationCalls() {
        return DECORATION_CALLS.get();
    }

    public static int baseCount(int chunkX, int chunkZ) {
        Counts counts = COUNTS.get(new ChunkPos(chunkX, chunkZ));
        return counts == null ? 0 : counts.base().get();
    }

    public static int decorationCount(int chunkX, int chunkZ) {
        Counts counts = COUNTS.get(new ChunkPos(chunkX, chunkZ));
        return counts == null ? 0 : counts.decoration().get();
    }

    private static Counts countsFor(ChunkPos pos) {
        return COUNTS.computeIfAbsent(pos, ignored -> new Counts(new AtomicInteger(), new AtomicInteger()));
    }

    private record Counts(AtomicInteger base, AtomicInteger decoration) {}
    private final CityConfig config;
    private final CityLayout layout;
    private final CityChunkTypes types;
    private final CityBiomeMask biomeMask;
    private final AssetPlacer assetPlacer;

    public CityGenerator() {
        this(CityConfig.defaults());
    }

    public CityGenerator(CityConfig config) {
        this.config = config;
        this.layout = new CityLayout(config);
        this.types = new CityChunkTypes(config);
        this.biomeMask = new CityBiomeMask(config);
        this.assetPlacer = new AssetPlacer(new AssetCatalog());
    }

    public CityConfig config() {
        return config;
    }

    public ChunkPlan classify(int chunkX, int chunkZ) {
        return classifyFromLayout(chunkX, chunkZ);
    }

    private ChunkPlan classifyFromLayout(int chunkX, int chunkZ) {
        if (layout.chunkEsInterseccion(chunkX, chunkZ)) {
            return new ChunkPlan(types.intersection(), ChunkOrientation.EAST);
        }
        if (layout.chunkEsCalleX(chunkX, chunkZ)) {
            return new ChunkPlan(types.street(), ChunkOrientation.EAST);
        }
        if (layout.chunkEsCalleZ(chunkX, chunkZ)) {
            return new ChunkPlan(types.street(), ChunkOrientation.SOUTH);
        }
        return new ChunkPlan(types.mesa(), ChunkOrientation.EAST);
    }

    public void generateBase(ChunkAccess chunk) {
        BASE_CALLS.incrementAndGet();
        if (TRACK_CHUNKS) countsFor(chunk.getPos()).base().incrementAndGet();
        ChunkPlan plan = classify(chunk.getPos().x(), chunk.getPos().z());
        plan.type().baseGenerator().generate(new TerrainContext(chunk, plan, config, layout, biomeMask));
    }

    public void decorate(WorldGenLevel level, ChunkAccess chunk) {
        DECORATION_CALLS.incrementAndGet();
        if (TRACK_CHUNKS) countsFor(chunk.getPos()).decoration().incrementAndGet();
        int chunkX = chunk.getPos().x();
        int chunkZ = chunk.getPos().z();
        ChunkPlan plan = classify(chunkX, chunkZ);
        ScatterContext scatter = new ScatterContext(chunkX, chunkZ, plan, config, layout, level.getSeed());
        DecorationContext ctx = new DecorationContext(level, chunk, scatter, biomeMask);

        List<AssetPlacement> placements = new ArrayList<>();
        record Pending(String scatterId, AssetPlacement placement) {}
        List<Pending> pending = new ArrayList<>();
        for (var scatterStrategy : plan.type().assetScatters()) {
            for (AssetPlacement placement : scatterStrategy.scatter(scatter)) {
                pending.add(new Pending(scatterStrategy.id(), placement));
            }
        }
        List<net.minecraft.world.level.levelgen.structure.BoundingBox> acceptedBounds = new ArrayList<>();
        for (Pending pendingPlacement : pending) {
            AssetPlacement placement = pendingPlacement.placement();
            var planned = assetPlacer.plan(ctx, placement, pendingPlacement.scatterId());
            if (planned == null) {
                continue;
            }
            // Collision policy: scatters run in registered order; later overlapping requests are rejected.
            boolean overlaps = false;
            for (var accepted : acceptedBounds) {
                if (accepted.intersects(planned.bounds())) {
                    overlaps = true;
                    break;
                }
            }
            if (overlaps) {
                continue;
            }
            assetPlacer.place(ctx, placement, pendingPlacement.scatterId());
            acceptedBounds.add(planned.bounds());
        }
        for (var decorator : plan.type().decorators()) {
            decorator.decorate(ctx, assetPlacer);
        }
    }
}

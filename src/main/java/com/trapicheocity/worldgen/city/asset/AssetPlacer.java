package com.trapicheocity.worldgen.city.asset;

import com.trapicheocity.worldgen.city.DecorationContext;
import com.trapicheocity.worldgen.city.ChunkPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.List;

/** Central (and only) service that converts placement requests into NBT template writes. */
public final class AssetPlacer {
    private final AssetCatalog catalog;

    public AssetPlacer(AssetCatalog catalog) {
        this.catalog = catalog;
    }

    public AssetPlacementResult place(DecorationContext ctx, AssetPlacement placement, String scatterId) {
        PlannedPlacement planned = plan(ctx, placement, scatterId);
        if (planned == null) return AssetPlacementResult.FAILED;

        boolean placed = templatePlace(ctx, placement, scatterId, planned);
        if (!placed) {
            TrapLog.warn("Template placement failed: " + planned.def().templateId() + " anchor=" + planned.worldAnchor());
        }
        return placed ? AssetPlacementResult.ok(planned.bounds()) : AssetPlacementResult.FAILED;
    }

    /**
     * Escribe una plantilla recortada a {@code clip} (normalmente el chunk en decoración). Sirve para piezas que
     * ocupan varios chunks: cada chunk escribe solo su parte, así nada se corta mal ni se coloca dos veces.
     * No actualiza formas de bloques vecinos (la plantilla ya guarda sus conexiones), por lo que no escribe fuera de {@code clip}.
     *
     * @param origin posición de mundo de la celda (0,0,0) de la plantilla, antes de girar (pivote en 0,0,0)
     * @return false si falta la plantilla
     */
    public boolean placeClipped(DecorationContext ctx, AssetDefinition def, BlockPos origin, Rotation rotation,
                                BoundingBox clip, long seed) {
        var optional = ctx.level().getLevel().getStructureTemplateManager().get(def.templateId());
        if (optional.isEmpty()) {
            TrapLog.warn("Missing city template: " + def.templateId());
            return false;
        }
        StructurePlaceSettings settings = new StructurePlaceSettings()
                .setRotation(rotation)
                .setRotationPivot(BlockPos.ZERO)
                .setIgnoreEntities(true)
                .setKnownShape(true)
                .setBoundingBox(clip);
        return optional.get().placeInWorld(ctx.level(), origin, origin, settings, RandomSource.create(seed), Block.UPDATE_CLIENTS);
    }

    public PlannedPlacement plan(DecorationContext ctx, AssetPlacement placement, String scatterId) {
        AssetDefinition def = catalog.get(placement.assetId());

        var serverLevel = ctx.level().getLevel();
        var manager = serverLevel.getStructureTemplateManager();
        var optional = manager.get(def.templateId());
        if (optional.isEmpty()) {
            TrapLog.warn("Missing city template: " + def.templateId());
            return null;
        }
        StructureTemplate template = optional.get();

        BlockPos worldAnchor = resolveWorldAnchor(ctx, placement);
        int anchorY = resolveY(ctx, placement, worldAnchor);
        worldAnchor = new BlockPos(worldAnchor.getX(), anchorY, worldAnchor.getZ());

        if ((placement.facing() == Facing.INWARDS || placement.facing() == Facing.OUTWARDS)
                && !isEdgeBand(placement.v(), ctx.scatterContext().config().aceraWidth())) {
            TrapLog.debug("Rejected " + placement.facing() + " placement away from sidewalk edge: v=" + placement.v());
            return null;
        }

        Direction canonicalFacing = Facing.resolveCanonical(placement.facing(), placement.v());
        Direction worldFacing = ctx.scatterContext().plan().orientation().rotate(canonicalFacing);
        Rotation rotation = rotationFromTo(def.authoredFacing(), worldFacing);

        int localX = ctx.scatterContext().plan().orientation().toLocalX(placement.u(), placement.v());
        int localZ = ctx.scatterContext().plan().orientation().toLocalZ(placement.u(), placement.v());
        int chunkStartX = ctx.chunk().getPos().getMinBlockX();
        int chunkStartZ = ctx.chunk().getPos().getMinBlockZ();
        int chunkEndX = chunkStartX + 15;
        int chunkEndZ = chunkStartZ + 15;

        BlockPos pivot = def.templateAnchor();
        BlockPos origin = worldAnchor.subtract(pivot);
        StructurePlaceSettings settings = new StructurePlaceSettings()
                .setRotation(rotation)
                .setRotationPivot(pivot)
                .setIgnoreEntities(true);

        BoundingBox bounds = template.getBoundingBox(settings, origin);
        if (bounds.minX() < chunkStartX || bounds.maxX() > chunkEndX
                || bounds.minZ() < chunkStartZ || bounds.maxZ() > chunkEndZ
                || bounds.minY() < ctx.chunk().getMinY() || bounds.maxY() >= ctx.chunk().getMinY() + ctx.chunk().getHeight()) {
            TrapLog.debug("Rejected template outside owner chunk / height: " + def.templateId() + " bounds=" + bounds);
            return null;
        }
        if (!allColumnsCity(ctx, bounds)) {
            TrapLog.debug("Rejected template outside CITY biome mask: " + def.templateId() + " bounds=" + bounds);
            return null;
        }

        return new PlannedPlacement(def, template, worldAnchor, origin, settings, bounds);
    }

    private boolean templatePlace(DecorationContext ctx, AssetPlacement placement, String scatterId, PlannedPlacement p) {
        long seed = ScatterRandom.placementSeed(ctx.scatterContext().worldSeed(),
                scatterId, placement.assetId(), p.worldAnchor().getX(), p.worldAnchor().getY(), p.worldAnchor().getZ());
        return p.template().placeInWorld(ctx.level(), p.origin(), p.origin(), p.settings(),
                RandomSource.create(seed), Block.UPDATE_CLIENTS);
    }

    public record PlannedPlacement(
            AssetDefinition def,
            StructureTemplate template,
            BlockPos worldAnchor,
            BlockPos origin,
            StructurePlaceSettings settings,
            BoundingBox bounds
    ) {}

    private BlockPos resolveWorldAnchor(DecorationContext ctx, AssetPlacement placement) {
        ChunkPlan plan = ctx.scatterContext().plan();
        int localX = plan.orientation().toLocalX(placement.u(), placement.v());
        int localZ = plan.orientation().toLocalZ(placement.u(), placement.v());
        int worldX = ctx.chunk().getPos().getMinBlockX() + localX;
        int worldZ = ctx.chunk().getPos().getMinBlockZ() + localZ;
        return new BlockPos(worldX, 0, worldZ);
    }

    private int resolveY(DecorationContext ctx, AssetPlacement placement, BlockPos anchor) {
        return switch (placement.heightReference()) {
            case ABSOLUTE -> placement.y();
            case CHUNK_BASE -> ctx.scatterContext().config().cityHeight() + placement.y();
            case GROUND -> ctx.scatterContext().layout().groundFreeY(anchor.getX(), anchor.getZ()) + placement.y();
        };
    }

    private static boolean isEdgeBand(int v, int sidewalkWidth) {
        return v < sidewalkWidth || v >= 16 - sidewalkWidth;
    }

    private boolean allColumnsCity(DecorationContext ctx, BoundingBox bounds) {
        for (int x = bounds.minX(); x <= bounds.maxX(); x++) {
            for (int z = bounds.minZ(); z <= bounds.maxZ(); z++) {
                if (!ctx.biomeMask().isCity(ctx.chunk(), x, z)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static Rotation rotationFromTo(Direction authored, Direction target) {
        if (authored == target) return Rotation.NONE;
        if (authored == target.getClockWise()) return Rotation.CLOCKWISE_90;
        if (authored == target.getOpposite()) return Rotation.CLOCKWISE_180;
        if (authored == target.getCounterClockWise()) return Rotation.COUNTERCLOCKWISE_90;
        throw new IllegalArgumentException("Cannot rotate " + authored + " to " + target);
    }

    private static final class TrapLog {
        static void warn(String message) {
            com.trapicheocity.TrapicheoCity.LOGGER.warn("[city-assets] " + message);
        }

        static void debug(String message) {
            com.trapicheocity.TrapicheoCity.LOGGER.debug("[city-assets] " + message);
        }
    }
}

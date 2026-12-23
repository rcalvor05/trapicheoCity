package com.trapicheocity.worldgen.city.mesa;

import com.trapicheocity.TrapicheoCity;
import com.trapicheocity.worldgen.ModBiomes;
import com.trapicheocity.worldgen.city.CityConfig;
import com.trapicheocity.worldgen.city.CityLayout;
import com.trapicheocity.worldgen.city.DecorationContext;
import com.trapicheocity.worldgen.city.asset.AssetDefinition;
import com.trapicheocity.worldgen.city.asset.AssetPlacer;
import com.trapicheocity.worldgen.city.asset.ScatterRandom;
import com.trapicheocity.worldgen.city.chunk.ChunkDecorator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.npc.villager.VillagerType;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Ejecuta el plan de un {@link MesaDistrictStyle} en el chunk que se está decorando.
 *
 * <p>Cada chunk de la meseta recalcula el plan completo (es puro y determinista) y escribe solo lo que cae dentro
 * de sí mismo: suelo y decoración por columna, plantillas recortadas al chunk y los aldeanos cuya celda está en él.
 * Así la villa cubre la meseta entera sin escribir nunca en chunks vecinos y sin duplicar nada.
 */
public final class MesaDistrictDecorator implements ChunkDecorator {
    private static final String TEMPLATE_PATH = "city/taiga/";

    private final CityConfig config;
    private final MesaDistrictStyle style;

    public MesaDistrictDecorator(CityConfig config, MesaDistrictStyle style) {
        this.config = config;
        this.style = style;
    }

    @Override
    public void decorate(DecorationContext ctx, AssetPlacer placer) {
        WorldGenLevel level = ctx.level();
        int minX = ctx.chunk().getPos().getMinBlockX();
        int minZ = ctx.chunk().getPos().getMinBlockZ();
        CityLayout layout = ctx.scatterContext().layout();
        MesaSite site = MesaSite.containing(config, minX, minZ);

        int cityQuartY = config.cityHeight() >> 2;
        Boolean[][] quarts = new Boolean[site.size() / 4][site.size() / 4];
        MesaMask mask = MesaMask.build(layout, site, (wx, wz) -> {
            int qx = site.localX(wx) >> 2;
            int qz = site.localZ(wz) >> 2;
            if (quarts[qx][qz] == null) {
                quarts[qx][qz] = level.getUncachedNoiseBiome(wx >> 2, cityQuartY, wz >> 2).is(ModBiomes.CITY);
            }
            return quarts[qx][qz];
        });
        MesaPlan plan = style.plan(site, mask, ctx.scatterContext().worldSeed());

        int surfaceY = config.cityHeight() + config.mesaHeight() - 1;
        placeColumns(level, ctx, plan, site, minX, minZ, surfaceY);
        placePieces(level, ctx, placer, plan, site, minX, minZ, surfaceY);
        spawnVillagers(level, plan, site, minX, minZ, surfaceY);
    }

    private void placeColumns(WorldGenLevel level, DecorationContext ctx, MesaPlan plan, MesaSite site,
                              int minX, int minZ, int surfaceY) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int lx = site.localX(minX + x);
                int lz = site.localZ(minZ + z);
                if (plan.zone(lx, lz) == Zone.UNUSABLE) {
                    continue;
                }
                pos.set(minX + x, surfaceY, minZ + z);
                level.setBlock(pos, MesaBlocks.of(plan.ground(lx, lz)), Block.UPDATE_CLIENTS);
                Detail detail = plan.detail(lx, lz);
                if (detail == Detail.NONE) {
                    continue;
                }
                pos.set(minX + x, surfaceY + 1, minZ + z);
                BlockState state = detail == Detail.FENCE ? fenceAt(plan, lx, lz) : MesaBlocks.of(detail);
                level.setBlock(pos, state, Block.UPDATE_CLIENTS);
            }
        }
    }

    /** Valla con las conexiones calculadas a partir del plan (no se actualizan formas al escribir). */
    private static BlockState fenceAt(MesaPlan plan, int lx, int lz) {
        BlockState fence = Blocks.SPRUCE_FENCE.defaultBlockState();
        for (Side side : Side.values()) {
            int nx = lx + side.dx();
            int nz = lz + side.dz();
            boolean connects = plan.inside(nx, nz) && plan.detail(nx, nz) == Detail.FENCE;
            Direction dir = switch (side) {
                case NORTH -> Direction.NORTH;
                case EAST -> Direction.EAST;
                case SOUTH -> Direction.SOUTH;
                case WEST -> Direction.WEST;
            };
            fence = fence.setValue(FenceBlock.PROPERTY_BY_DIRECTION.get(dir), connects);
        }
        return fence;
    }

    private void placePieces(WorldGenLevel level, DecorationContext ctx, AssetPlacer placer, MesaPlan plan,
                             MesaSite site, int minX, int minZ, int surfaceY) {
        for (PlacedPiece piece : plan.pieces()) {
            int x0 = site.originX() + piece.minX();
            int z0 = site.originZ() + piece.minZ();
            int x1 = site.originX() + piece.maxX();
            int z1 = site.originZ() + piece.maxZ();
            if (x1 < minX || x0 > minX + 15 || z1 < minZ || z0 > minZ + 15) {
                continue;
            }
            BoundingBox clip = new BoundingBox(Math.max(x0, minX), surfaceY, Math.max(z0, minZ),
                    Math.min(x1, minX + 15), surfaceY + piece.spec().h(), Math.min(z1, minZ + 15));
            BlockPos origin = new BlockPos(site.originX() + piece.originX(), surfaceY, site.originZ() + piece.originZ());
            AssetDefinition def = new AssetDefinition(Identifier.fromNamespaceAndPath(TrapicheoCity.MOD_ID,
                    TEMPLATE_PATH + piece.spec().id()), BlockPos.ZERO, Direction.SOUTH);
            long seed = ScatterRandom.placementSeed(ctx.scatterContext().worldSeed(), "mesa_district",
                    piece.spec().id(), origin.getX(), origin.getY(), origin.getZ());
            placer.placeClipped(ctx, def, origin, rotation(piece.rotation()), clip, seed);
        }
    }

    private static Rotation rotation(int quarterTurns) {
        return switch (quarterTurns) {
            case 0 -> Rotation.NONE;
            case 1 -> Rotation.CLOCKWISE_90;
            case 2 -> Rotation.CLOCKWISE_180;
            default -> Rotation.COUNTERCLOCKWISE_90;
        };
    }

    private void spawnVillagers(WorldGenLevel level, MesaPlan plan, MesaSite site, int minX, int minZ, int surfaceY) {
        ResourceKey<VillagerProfession> profession = ResourceKey.create(Registries.VILLAGER_PROFESSION,
                Identifier.parse(style.catalog().villagerProfession()));
        for (MesaPlan.VillagerSpawn spawn : plan.villagers()) {
            int wx = site.originX() + spawn.lx();
            int wz = site.originZ() + spawn.lz();
            if (wx < minX || wx > minX + 15 || wz < minZ || wz > minZ + 15) {
                continue;
            }
            Villager villager = EntityTypes.VILLAGER.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
            if (villager == null) {
                continue;
            }
            BlockPos pos = new BlockPos(wx, surfaceY + 1, wz);
            villager.setPos(wx + 0.5, surfaceY + 1, wz + 0.5);
            villager.setYRot((ScatterRandom.mix64(pos.asLong()) & 3) * 90.0F);
            villager.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), EntitySpawnReason.STRUCTURE, null);
            // Aldeanos de taiga (finalizeSpawn los saca del bioma, que aquí es city) con la profesión del catálogo:
            // pazguatos (aldeano verde) por defecto, que no reclaman puestos de trabajo ni cambian de oficio.
            villager.setVillagerData(villager.getVillagerData()
                    .withType(level.registryAccess(), VillagerType.TAIGA)
                    .withProfession(level.registryAccess(), profession));
            villager.setPersistenceRequired();
            level.addFreshEntityWithPassengers(villager);
        }
    }
}

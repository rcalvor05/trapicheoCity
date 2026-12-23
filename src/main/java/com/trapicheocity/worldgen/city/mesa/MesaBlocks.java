package com.trapicheocity.worldgen.city.mesa;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Traduce los enums puros del plan a estados de bloque. */
public final class MesaBlocks {
    private MesaBlocks() {}

    public static BlockState of(Ground ground) {
        Block block = switch (ground) {
            case GRASS -> Blocks.GRASS_BLOCK;
            case PODZOL -> Blocks.PODZOL;
            case COARSE_DIRT -> Blocks.COARSE_DIRT;
            case DIRT_PATH -> Blocks.DIRT_PATH;
            case GRAVEL -> Blocks.GRAVEL;
            case COBBLESTONE -> Blocks.COBBLESTONE;
        };
        return block.defaultBlockState();
    }

    /** Estado de la decoración; null si no hay nada que poner. La valla se resuelve aparte (conexiones). */
    public static BlockState of(Detail detail) {
        return switch (detail) {
            case NONE, FENCE -> null;
            case SHORT_GRASS -> Blocks.SHORT_GRASS.defaultBlockState();
            case FERN -> Blocks.FERN.defaultBlockState();
            case DANDELION -> Blocks.DANDELION.defaultBlockState();
            case POPPY -> Blocks.POPPY.defaultBlockState();
            case CORNFLOWER -> Blocks.CORNFLOWER.defaultBlockState();
            case SWEET_BERRY_BUSH -> Blocks.SWEET_BERRY_BUSH.defaultBlockState().setValue(SweetBerryBushBlock.AGE, 3);
        };
    }
}

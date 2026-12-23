package com.trapicheocity.worldgen.city.chunk;

import com.trapicheocity.worldgen.city.CityConfig;
import com.trapicheocity.worldgen.city.asset.AssetScatter;
import com.trapicheocity.worldgen.city.base.AirGenerator;
import com.trapicheocity.worldgen.city.base.ChunkBaseGenerator;
import com.trapicheocity.worldgen.city.base.GenerationLayer;
import com.trapicheocity.worldgen.city.base.MesaGenerator;
import com.trapicheocity.worldgen.city.base.SolidGenerator;
import com.trapicheocity.worldgen.city.base.StairGenerator;
import com.trapicheocity.worldgen.city.mesa.MesaDistrictDecorator;
import com.trapicheocity.worldgen.city.mesa.MesaDistrictStyles;
import net.minecraft.world.level.block.Blocks;

import java.util.List;

public final class MesaChunk extends CityChunkType {
    private MesaChunk(ChunkBaseGenerator base, List<AssetScatter> scatters, List<ChunkDecorator> decorators) {
        super(base, scatters, decorators);
    }

    public static MesaChunk create(CityConfig config) {
        int h = config.cityHeight();
        int m = config.mesaHeight();
        // Whole-column stair override wins; otherwise mesa layers.
        ChunkBaseGenerator base = new ChunkBaseGenerator(List.of(
                new GenerationLayer(ctx -> ctx.chunk().getMinY(), ctx -> h + 1,
                        new SolidGenerator(Blocks.STONE.defaultBlockState())),
                GenerationLayer.fixed(h + 1, h + m, new MesaGenerator()),
                new GenerationLayer(ctx -> h + m, ctx -> ctx.chunk().getMinY() + ctx.chunk().getHeight(),
                        new AirGenerator())
        ), List.of(new StairGenerator()));
        // Lo que se construye encima lo decide el estilo de meseta configurado (villa de taiga por defecto).
        return new MesaChunk(base, List.of(), List.of(new MesaDistrictDecorator(config, MesaDistrictStyles.byId(config.mesaStyle()))));
    }
}

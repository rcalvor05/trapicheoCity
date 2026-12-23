package com.trapicheocity.worldgen.city.mesa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Los tejados de casas y puestos son a dos aguas: cargadas con el registro real de bloques, las escaleras de cada
 * vertiente tienen el lado alto (su {@code facing}) hacia la cumbrera, y no hay troncos por encima de los muros.
 * (Regresión: con el facing al revés el tejado salía como columnas verticales.)
 */
class RoofShapeTest {
    private static final int WALL_H = 3;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static StructureTemplate load(String id) throws Exception {
        try (InputStream in = RoofShapeTest.class.getResourceAsStream("/data/trapicheocity/structure/city/taiga/" + id + ".nbt")) {
            assertNotNull(in, id);
            CompoundTag tag = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
            StructureTemplate template = new StructureTemplate();
            template.load(BuiltInRegistries.BLOCK, tag);
            return template;
        }
    }

    @Test
    void roofsAreGablesWithStairsRisingToTheRidge() throws Exception {
        PieceCatalog catalog = PieceCatalog.load("/data/trapicheocity/city/taiga/pieces.json");
        StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(Rotation.NONE);
        int checked = 0;
        for (PieceSpec spec : catalog.all().values()) {
            if (!spec.isHouse() && !spec.kind().equals("workshop")) {
                continue;
            }
            checked++;
            StructureTemplate template = load(spec.id());
            int w = spec.w();
            int d = spec.d();
            List<StructureTemplate.StructureBlockInfo> stairs =
                    template.filterBlocks(BlockPos.ZERO, settings, Blocks.SPRUCE_STAIRS).stream()
                            .filter(b -> b.pos().getY() >= WALL_H).toList();
            int layers = (d + 1) / 2;
            // Cada capa de la cubierta tiene escaleras en todo el largo (alero de 1 bloque incluido).
            for (int j = 0; j < layers; j++) {
                int zl = j;
                int zr = d - 1 - j;
                int y = WALL_H + j;
                for (int x = 0; x < w; x++) {
                    int fx = x;
                    String where = spec.id() + " capa " + j + " x=" + x;
                    if (zl == zr) {
                        assertTrue(stairs.stream().noneMatch(b -> b.pos().equals(new BlockPos(fx, y, zl))), where + " cumbrera");
                        assertEquals(1, template.filterBlocks(BlockPos.ZERO, settings, Blocks.SPRUCE_PLANKS).stream()
                                .filter(b -> b.pos().equals(new BlockPos(fx, y, zl))).count(), where + " cumbrera de tablones");
                        continue;
                    }
                    var north = stairs.stream().filter(b -> b.pos().equals(new BlockPos(fx, y, zl))).findFirst();
                    assertTrue(north.isPresent(), where + " falta escalera norte");
                    assertEquals(Direction.SOUTH, north.get().state().getValue(StairBlock.FACING), where + " norte sube hacia la cumbrera");
                    {
                        var south = stairs.stream().filter(b -> b.pos().equals(new BlockPos(fx, y, zr))).findFirst();
                        assertTrue(south.isPresent(), where + " falta escalera sur");
                        assertEquals(Direction.NORTH, south.get().state().getValue(StairBlock.FACING), where + " sur sube hacia la cumbrera");
                    }
                }
            }
            // Todas las escaleras del tejado: mitad norte mira al sur, mitad sur al norte, siempre "bottom".
            for (var b : stairs) {
                Direction expected = b.pos().getZ() < d / 2 ? Direction.SOUTH : Direction.NORTH;
                assertEquals(expected, b.state().getValue(StairBlock.FACING), spec.id() + " " + b.pos());
                assertEquals("bottom", b.state().getValue(StairBlock.HALF).getSerializedName(), spec.id() + " half");
            }
            // El tejado sobresale 1 bloque por cada lado: la fila del alero ocupa toda la caja.
            assertTrue(stairs.stream().anyMatch(b -> b.pos().getX() == 0) && stairs.stream().anyMatch(b -> b.pos().getX() == w - 1), spec.id() + " alero lateral");
            // Sin troncos por encima de los muros.
            for (var log : template.filterBlocks(BlockPos.ZERO, settings, Blocks.SPRUCE_LOG)) {
                assertTrue(log.pos().getY() <= WALL_H, spec.id() + " tronco en el tejado " + log.pos());
            }
            // Cumbrera: la última capa es una fila de tablones (fondo impar) o dos escaleras enfrentadas (par).
            int ridgeY = WALL_H + layers - 1;
            assertEquals(spec.h(), ridgeY + 2, spec.id() + " la caja acaba una capa sobre la cumbrera");
        }
        assertTrue(checked >= 6, "casas y puestos comprobados: " + checked);
    }

    @Test
    void villagersAreNitwitsByDefaultAndTheProfessionExists() {
        PieceCatalog catalog = PieceCatalog.load("/data/trapicheocity/city/taiga/pieces.json");
        assertEquals("minecraft:nitwit", catalog.villagerProfession());
        var key = net.minecraft.resources.Identifier.parse(catalog.villagerProfession());
        assertTrue(BuiltInRegistries.VILLAGER_PROFESSION.containsKey(key), "profesión registrada: " + key);
        assertEquals(net.minecraft.world.entity.npc.villager.VillagerProfession.NITWIT.identifier(), key);
    }
}

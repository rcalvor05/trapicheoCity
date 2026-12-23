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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Carga las plantillas con el registro real de bloques de Minecraft y comprueba que la aritmética de giro de
 * {@link PlacedPiece} coincide con la de StructureTemplate (caja, puerta, celdas de aldeano) en los cuatro giros.
 */
class TemplateGeometryTest {
    private static final Rotation[] ROTATIONS = {
            Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90};
    private static final Direction[] SIDE_OF_ROTATION = {Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST};

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static StructureTemplate load(String id) throws Exception {
        try (InputStream in = TemplateGeometryTest.class.getResourceAsStream(
                "/data/trapicheocity/structure/city/taiga/" + id + ".nbt")) {
            assertNotNull(in, id);
            CompoundTag tag = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
            for (var entry : tag.getListOrEmpty("palette")) {
                var state = net.minecraft.nbt.NbtUtils.readBlockState(BuiltInRegistries.BLOCK, (CompoundTag) entry);
                assertTrue(!state.isAir() || entry.toString().contains("air"), id + ": bloque inválido " + entry);
            }
            StructureTemplate template = new StructureTemplate();
            template.load(BuiltInRegistries.BLOCK, tag);
            return template;
        }
    }

    @Test
    void rotatedBoxDoorAndSpawnCellsMatchMinecraft() throws Exception {
        PieceCatalog catalog = PieceCatalog.load("/data/trapicheocity/city/taiga/pieces.json");
        for (PieceSpec spec : catalog.all().values()) {
            StructureTemplate template = load(spec.id());
            assertEquals(spec.w(), template.getSize().getX());
            assertEquals(spec.d(), template.getSize().getZ());
            for (int rot = 0; rot < 4; rot++) {
                PlacedPiece piece = new PlacedPiece(spec, rot, 30 + rot, 17 + 2 * rot);
                BlockPos origin = new BlockPos(piece.originX(), 71, piece.originZ());
                StructurePlaceSettings settings = new StructurePlaceSettings()
                        .setRotation(ROTATIONS[rot]).setRotationPivot(BlockPos.ZERO);
                BoundingBox box = template.getBoundingBox(settings, origin);
                String label = spec.id() + " rot " + rot;
                assertEquals(piece.minX(), box.minX(), label + " minX");
                assertEquals(piece.maxX(), box.maxX(), label + " maxX");
                assertEquals(piece.minZ(), box.minZ(), label + " minZ");
                assertEquals(piece.maxZ(), box.maxZ(), label + " maxZ");
                assertEquals(SIDE_OF_ROTATION[rot].getStepX(), piece.frontSide().dx(), label);

                // Ningún bloque desconocido (una propiedad o nombre inválido se carga como aire).
                assertTrue(template.filterBlocks(origin, settings, Blocks.AIR).isEmpty(), label + " tiene aire/bloque inválido");

                if (spec.isHouse() || spec.kind().equals("workshop")) {
                    List<StructureTemplate.StructureBlockInfo> doors = template.filterBlocks(origin, settings, Blocks.SPRUCE_DOOR);
                    assertEquals(2, doors.size(), label + " puerta");
                    for (var d : doors) {
                        if (d.state().getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER) {
                            assertEquals(piece.localX(spec.frontX(), spec.d() - 2), d.pos().getX(), label + " puerta x");
                            assertEquals(piece.localZ(spec.frontX(), spec.d() - 2), d.pos().getZ(), label + " puerta z");
                            assertEquals(SIDE_OF_ROTATION[rot], d.state().getValue(DoorBlock.FACING), label + " puerta mira hacia fuera");
                        }
                    }
                }
            }
        }
    }
}

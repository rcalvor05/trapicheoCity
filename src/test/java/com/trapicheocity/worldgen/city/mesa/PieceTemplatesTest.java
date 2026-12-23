package com.trapicheocity.worldgen.city.mesa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.Test;

/** Las plantillas NBT generadas por tools/taiga_village deben coincidir con lo que dice pieces.json. */
class PieceTemplatesTest {
    private record Block(String name, Map<String, String> props) {}

    @Test
    void everyTemplateMatchesItsSpec() throws Exception {
        PieceCatalog catalog = PieceCatalog.load("/data/trapicheocity/city/taiga/pieces.json");
        assertTrue(catalog.all().size() >= 15);
        for (PieceSpec spec : catalog.all().values()) {
            String path = "/data/trapicheocity/structure/city/taiga/" + spec.id() + ".nbt";
            CompoundTag root;
            try (InputStream in = PieceTemplatesTest.class.getResourceAsStream(path)) {
                assertNotNull(in, "falta " + path);
                root = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
            }
            ListTag size = root.getListOrEmpty("size");
            assertEquals(spec.w(), size.getIntOr(0, -1), spec.id() + " w");
            assertEquals(spec.h(), size.getIntOr(1, -1), spec.id() + " h");
            assertEquals(spec.d(), size.getIntOr(2, -1), spec.id() + " d");

            ListTag palette = root.getListOrEmpty("palette");
            Map<String, Block> byKey = new HashMap<>();
            Map<String, Block> grid = new HashMap<>();
            int beds = 0;
            for (var blockTag : root.getListOrEmpty("blocks")) {
                CompoundTag b = (CompoundTag) blockTag;
                CompoundTag p = palette.getCompoundOrEmpty(b.getIntOr("state", -1));
                String name = p.getStringOr("id", "");
                assertTrue(name.startsWith("minecraft:"), name);
                Map<String, String> props = new HashMap<>();
                CompoundTag pr = p.getCompoundOrEmpty("properties");
                for (String k : pr.keySet()) {
                    props.put(k, pr.getStringOr(k, ""));
                }
                ListTag pos = b.getListOrEmpty("pos");
                int x = pos.getIntOr(0, -1);
                int y = pos.getIntOr(1, -1);
                int z = pos.getIntOr(2, -1);
                assertTrue(x >= 0 && x < spec.w() && y >= 0 && y < spec.h() && z >= 0 && z < spec.d(), spec.id() + " bloque fuera de caja");
                grid.put(x + "," + y + "," + z, new Block(name, props));
                if (name.endsWith("_bed") && "head".equals(props.get("part"))) {
                    beds++;
                }
            }
            assertEquals(spec.beds(), beds, spec.id() + " camas");
            if (spec.isHouse() || spec.kind().equals("workshop")) {
                Block door = grid.get(spec.frontX() + ",1," + (spec.d() - 2));
                assertNotNull(door, spec.id() + " puerta inferior");
                assertTrue(door.name().endsWith("_door") && "lower".equals(door.props().get("half")), spec.id() + " puerta");
                assertNotNull(grid.get(spec.frontX() + ",2," + (spec.d() - 2)), spec.id() + " puerta superior");
                assertTrue(!grid.containsKey(spec.frontX() + ",0," + (spec.d() - 1)), "delante de la puerta no hay suelo propio");
            }
            for (int[] v : spec.villagers()) {
                assertNotNull(grid.get(v[0] + ",0," + v[1]), spec.id() + " suelo bajo el aldeano");
                assertTrue(!grid.containsKey(v[0] + ",1," + v[1]) && !grid.containsKey(v[0] + ",2," + v[1]),
                        spec.id() + " aldeano atrapado en " + v[0] + "," + v[1]);
            }
        }
    }
}

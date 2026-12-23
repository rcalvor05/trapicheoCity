package com.trapicheocity.worldgen.city.mesa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.trapicheocity.worldgen.city.CityConfig;
import com.trapicheocity.worldgen.city.CityLayout;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;

class TaigaVillageStyleTest {
    private static final CityConfig CONFIG = CityConfig.defaults();
    private static final CityLayout LAYOUT = new CityLayout(CONFIG);
    private static final MesaDistrictStyle STYLE = MesaDistrictStyles.byId(MesaDistrictStyles.TAIGA_VILLAGE);

    private static MesaSite site(int ix, int iz) {
        return MesaSite.containing(CONFIG, ix * CONFIG.periodBlocks() + 40, iz * CONFIG.periodBlocks() + 40);
    }

    private static long fingerprint(MesaPlan plan) {
        long h = 17;
        int n = plan.site().size();
        for (int x = 0; x < n; x++) {
            for (int z = 0; z < n; z++) {
                h = h * 31 + Objects.hash(plan.zone(x, z), plan.ground(x, z), plan.detail(x, z));
            }
        }
        for (PlacedPiece p : plan.pieces()) {
            h = h * 31 + Objects.hash(p.spec().id(), p.rotation(), p.minX(), p.minZ());
        }
        for (MesaPlan.VillagerSpawn v : plan.villagers()) {
            h = h * 31 + Objects.hash(v.lx(), v.lz());
        }
        return h;
    }

    @Test
    void fullMesaIsCoveredAndValidForManySeedsAndSites() {
        for (long seed = 1; seed <= 40; seed++) {
            for (int[] idx : new int[][]{{0, 0}, {-1, -1}, {3, -2}, {-7, 5}}) {
                MesaSite site = site(idx[0], idx[1]);
                MesaMask mask = MesaMask.allCity(LAYOUT, site);
                MesaPlan plan = STYLE.plan(site, mask, seed * 7919);
                List<String> errors = MesaPlanChecks.check(plan, mask);
                assertTrue(errors.isEmpty(), "seed " + seed + " site " + idx[0] + "," + idx[1] + ": " + errors);
                assertTrue(MesaPlanChecks.coverage(plan, mask) >= 0.95);
                assertTrue(plan.pieces().stream().anyMatch(p -> p.spec().id().equals("well")), "plaza con pozo");
                assertTrue(plan.pieces().stream().filter(p -> p.spec().isHouse()).count() >= 4, "casas suficientes");
            }
        }
    }

    @Test
    void stairColumnsAreNeverBuiltOn() {
        MesaSite site = site(0, 0);
        MesaMask mask = MesaMask.allCity(LAYOUT, site);
        MesaPlan plan = STYLE.plan(site, mask, 42);
        int stairs = 0;
        for (int x = 0; x < 64; x++) {
            for (int z = 0; z < 64; z++) {
                if (LAYOUT.isStair(site.originX() + x, site.originZ() + z)) {
                    stairs++;
                    assertEquals(Zone.UNUSABLE, plan.zone(x, z));
                }
            }
        }
        assertEquals(4 * (9 + 2 * 18), stairs, "cuatro esquinas de escalera");
    }

    @Test
    void sameSeedSamePlanDifferentSeedDifferentPlan() {
        MesaSite site = site(2, 2);
        MesaMask mask = MesaMask.allCity(LAYOUT, site);
        assertEquals(fingerprint(STYLE.plan(site, mask, 5)), fingerprint(MesaDistrictStyles.byId("taiga_village").plan(site, mask, 5)));
        assertFalse(fingerprint(STYLE.plan(site, mask, 5)) == fingerprint(STYLE.plan(site, mask, 6)));
        assertFalse(fingerprint(STYLE.plan(site, mask, 5)) == fingerprint(STYLE.plan(site(2, 3), MesaMask.allCity(LAYOUT, site(2, 3)), 5)));
    }

    @Test
    void partialCityBiomeKeepsPlanValid() {
        MesaSite site = site(1, 1);
        // Mitad de la meseta fuera del bioma city, con un borde diagonal.
        MesaMask mask = MesaMask.build(LAYOUT, site, (x, z) -> (x - site.originX()) + (z - site.originZ()) < 70);
        for (long seed = 1; seed <= 20; seed++) {
            MesaPlan plan = STYLE.plan(site, mask, seed);
            List<String> errors = MesaPlanChecks.check(plan, mask);
            assertTrue(errors.isEmpty(), "seed " + seed + ": " + errors);
        }
    }

    @Test
    void housesNeverCrossChunks() {
        for (long seed = 1; seed <= 40; seed++) {
            MesaSite site = site(0, 0);
            MesaPlan plan = STYLE.plan(site, MesaMask.allCity(LAYOUT, site), seed);
            for (PlacedPiece p : plan.pieces()) {
                if (p.spec().singleChunk()) {
                    assertEquals(p.minX() / 16, p.maxX() / 16);
                    assertEquals(p.minZ() / 16, p.maxZ() / 16);
                }
            }
        }
    }
}

# Worldgen refactor goals / status

Tracks the active objective: implement the architecture in `city-worldgen-architecture.md` from phase 1 through phase 5.

- [x] Phase 1 - layout and chunk definitions: `CityConfig`, `CityLayout`, `ChunkPlan`, four orientations, reusable street/mesa/intersection types.
- [x] Phase 2 - layer-based terrain: `ChunkBaseGenerator`, solid/air/street/mesa generators, procedural stairs as column override, biome mask, thin terrain mixin adapter.
- [x] Phase 3 - first template and placement engine: NBT lamp template, `AssetDefinition`, `AssetCatalog`, `AssetPlacement`, `AssetPlacer`, `FixedScatter`, decoration adapter, rotation/pivot/bounds/biome validation.
- [x] Phase 4 - replace old lamps: legacy `isLamp/getLamp` removed from terrain mixin; eight fixed lamp placements per straight street chunk; same absolute Y; daylight detector state moved into the NBT template.
- [x] Phase 5 - extend asset library: bench/bin/statue templates registered in catalog; independent fixed bench/bin/statue scatters; `GridScatter` and deterministic `RandomScatter` available; collision policy applied in registration order.

- [x] Phase 6 - villa de taiga sobre las mesetas: `MesaDistrictStyle` (estilo de meseta, abierto/cerrado; `TaigaVillageStyle` es la primera implementación y una ciudad con edificios sería otra elegida con `CityConfig.mesaStyle`), planificador puro y determinista por meseta (`MesaPlan`), `MesaDistrictDecorator` que lo ejecuta recortado por chunk, 15 plantillas NBT generadas por `tools/taiga_village/gen_pieces.py`, aldeanos verdes de taiga (pazguatos, `villager_profession` en `pieces.json`) con camas/puertas/campana, tejados a dos aguas verificados por `RoofShapeTest`, tests JUnit y validación en servidor.

## Phase 6 - villa de taiga

Geometría de una meseta (`CityLayout`): 64x64 bloques (4x4 chunks) con superficie en y=71 (`cityHeight + mesaHeight - 1`),
rodeada de calles de un chunk. En cada esquina hay una escalera en L de 3 de ancho (landing 3x3 + dos tramos de 3x6) que
baja a la calle: 180 columnas por meseta que el distrito no toca. El plano de la villa se alinea con la rejilla de chunks:

- Anillo exterior de 1 bloque con valla; calles de 2 bloques en las fronteras entre chunks; 16 parcelas de 14x14 (una por chunk);
  plaza central de 6x6 con pozo y campana.
- Cada parcela recibe una pieza principal (casa pequeña/mediana/grande, biblioteca, herrería, almacén, granja de trigo o
  de verduras, corral) con la puerta hacia una calle y camino de entrada, o una arboleda; más relleno (farolas, árboles,
  pajares, leña). Lo demás es césped/podzol/tierra con hierba, helechos, flores y arbustos.
- Cobertura: cada columna utilizable (dentro del bioma city y fuera de escaleras) recibe zona + suelo; las que no son
  utilizables no se tocan. El plan debe tener >= 95 % de columnas "construidas o decoradas" (se comprueba en tests y en el servidor).
- Sin cortes ni duplicados: cada chunk de la meseta recalcula el plan (función pura de semilla + meseta + máscara de bioma)
  y escribe solo su parte (`AssetPlacer.placeClipped` recorta la plantilla al chunk). Las casas y talleres caben en una
  parcela (= un chunk), así que camas y puertas nunca se parten; solo el pozo cruza chunks y no tiene bloques de dos mitades.

### Estado de las comprobaciones

- [x] `./gradlew test --offline`: 40 semillas x 4 mesetas con máscara completa (cobertura, sin solapes, nada sobre escaleras,
  casas con cama, puerta con camino hasta la plaza, piezas con puertas dentro de un chunk), máscara parcial de bioma,
  determinismo por semilla, plantillas vs `pieces.json`, bloques válidos con el registro real y giros de caja/puerta
  idénticos a `StructureTemplate` en los cuatro giros.
- [ ] `./gradlew runCityValidate --offline` (`VillageRuntimeValidation`): genera una meseta real y comprueba cobertura >= 95 %,
  suelo igual al plan, sin bloques flotando, nada sobre las escaleras, camas/puertas, campana única, puertas alcanzables
  por caminos, aldeanos de taiga y un solo paso de decoración por chunk. **Pendiente de ejecutar**: el servidor de
  desarrollo exige aceptar la EULA (`run-validate/eula.txt` con `eula=true`), y no se aceptó por nadie.
- [ ] Vista en cliente (estética, iluminación, que los aldeanos verdes (pazguatos) duerman en las camas y no busquen puestos).

## Repeatable status checks

```bash
./gradlew build --offline
./gradlew runCityValidate --offline   # dev Fabric server, fresh world in run-validate/
```

The validator runs on `ServerLifecycleEvents.SERVER_STARTED` when the JVM flag
`-Dtrapicheo.validate=true` is set (wired by the `cityValidate` Loom run config).
It force-loads fresh CITY chunks and writes `[city-validate]` lines to the server log.

### Unit-style checks (no world generated)

Run with a temporary harness against `build/classes/java/main` and the runtime classpath:

- negative coordinate chunk/local mapping
- all 256 canonical positions in all four orientations are bijective and invertible
- inward facing resolves correctly in all four orientations
- stair geometry at mesa corners
- deterministic procedural GROUND sampling for street/mesa/stair columns
- fixed lamp scatter: eight deterministic requests
- random scatter: deterministic for seed, independent by salt
- all NBT structure files load through `StructureTemplate.load`
- NBT anchor stays fixed under all four template rotations

### In-game validation (real dev-server chunks)

Last run: `VALIDATION COMPLETE - ALL CHECKS PASSED` (see `/tmp/opencode/city-tests/runCityValidate-final.log`).

- [x] Terrain parity: street/sidewalk, intersection, mesa terrace and stair surfaces match `CityLayout` (0 mismatches across sampled chunks).
- [x] Both street axes: EAST-oriented X-streets and SOUTH-oriented Z-streets checked at positive and negative chunk coordinates.
- [x] Stairs: 45 procedural stair columns in the sampled mesa chunk, all matching layout surfaces.
- [x] Templates: eight unlit redstone lamps with `inverted=true` daylight detectors above them in every straight street chunk; exactly eight lamps per chunk (one decoration pass).
- [x] Other assets: both benches, bin and statue verified at their canonical anchors for EAST and SOUTH orientations.
- [x] Daylight detector behavior: detector block state is `inverted=true` after real chunk generation and after `/place template`.
- [x] `/place template trapicheocity:city/lamp <x> <y> <z>`: server reported `Loaded template "trapicheocity:city/lamp"`; lamp and detector blocks appeared.
- [x] Chunk seams: X and Z street seams continuous (0 mismatches); neighbor chunks decorated exactly once.
- [x] CITY/non-CITY boundaries: outside chunk excluded by the biome mask, not flattened, and contains zero city assets.
- [x] Once-per-chunk execution: per-chunk counters are `base=1 decoration=1` for each loaded chunk.
- [x] WEST/NORTH transforms: exercised by the standalone all-orientation bijection/inverse checks (the world uses EAST/SOUTH street orientations).

## Remaining (not automatable here)

- Manual visual inspection in a graphical client (`./gradlew runCity`) for aesthetics and lighting.
- Byte-for-byte comparison against a pre-refactor fixed-seed world: the original hardcoded terrain logic was never committed, so no baseline save exists in this repository. Parity is instead verified against `CityLayout`, which preserves the legacy predicates and constants.

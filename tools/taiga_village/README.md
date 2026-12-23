# Piezas de la villa de taiga

`gen_pieces.py` genera, de forma reproducible (gzip con mtime 0, así que no ensucia git):

- las plantillas NBT en `src/main/resources/data/trapicheocity/structure/city/taiga/*.nbt`
- el catálogo `src/main/resources/data/trapicheocity/city/taiga/pieces.json` (tamaño, entrada, camas y
  celdas de aparición de aldeanos de cada pieza), que lee el planificador `TaigaVillageStyle`.

```bash
python3 -I tools/taiga_village/gen_pieces.py
```

Convenciones: x este, z sur, y=0 es la capa de suelo de la meseta (y=71); la entrada mira siempre al SUR y la celda
delante de la puerta es `(frontX, d-1)`; la caja incluye el alero del tejado. Las plantillas usan el formato de
paleta actual de 26.3 (`id` / `properties`, DataVersion 5023). Los tests (`PieceTemplatesTest`, `TemplateGeometryTest`)
comprueban que plantillas y `pieces.json` coinciden y que todos los bloques existen.

Para una pieza nueva: una función `make_*` en el script que devuelva su entrada de `pieces.json`, añadirla a `main()`
y, si debe usarse, a la receta de `TaigaVillageStyle`.

## Aldeanos de la villa

Los aldeanos que aparecen en las casas son **aldeanos verdes** (pazguatos, `minecraft:nitwit`, adultos, túnica de
taiga): no reclaman puestos de trabajo ni cambian de oficio, para que en el mod de Trapicheo solo algunos sean Dealers.
La profesión sale de `"villager_profession"` en `pieces.json` (constante `VILLAGER_PROFESSION` de `gen_pieces.py`);
cámbiala por otra profesión (`minecraft:farmer`, …) para variar. Las camas siguen en las casas.

## Tejados

Las escaleras de cada vertiente llevan el `facing` hacia la **cumbrera** (el `facing` de una escalera es el lado alto:
el alero norte lleva `facing=south`). `RoofShapeTest` lo comprueba cargando cada plantilla con el registro real.

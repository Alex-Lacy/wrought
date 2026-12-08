# Wrought rebuild

Wrought is being rebuilt from a clean slate. This version of the mod loads and adds nothing to the game: no items,
blocks, recipes, entities, world generation, mixins or mechanics. Each step of the realistic metalworking process
will be added on its own and tested in game before the next one starts.

## Steps done

1. **Ore types** (`ore/`, `chem/`). Raw iron, copper and gold carry the ore type of the biome they were mined in:
   an assay of minerals (by mass) plus trace elements, turned into elements from the minerals' formulas. Datapack
   registries `wrought:ore_type` and `wrought:metal_grade`, biome data map `wrought:ore_types` keyed by the region tags
   `#wrought:ore_region/<region>`, item data map `wrought:metal_grade` (vanilla metal is trade grade), item component
   `wrought:ore_type`. Furnace recycling of gear is removed. Test command: `/wrought orechest [iron|copper|gold]`.

2. **Sorting bench** (`sort/`, `chem/Sorting`). Sorts one raw ore into 3 or 4 pieces (`wrought:sorted_<metal>_ore`),
   each holding 1 ingot of metal and its own assay (component `wrought:assay`), plus one waste item (cobblestone, sand
   or a clay ball). Every sort uses water from the bench's gauge. Start values in `data/wrought/wrought/sorting.json`.

3. **Roasting** (`roast/`, `chem/Roasting`). Hours of heat on sorted pieces, in steps: each mineral reacts by
   its own reaction (datapack registry `wrought:roast_reaction`, checked to balance at load), and sulfides need the
   hidden roast front (component `wrought:roast_front`) to reach them. Steps are a quarter hour. A campfire cook is
   20 steps at 550 °C (soul campfire 750 °C); the 2-block roasting kiln holds 54 pieces, each with its own clock from
   when it went in, and gives each a 750 °C step every 80 heated ticks while a block in `#wrought:kiln_heat_sources`
   is under it, catching up after its chunk was unloaded. `chem/Roasting` is a port of
   the reference model `physics.py`; `src/test/resources/roasting_fixtures.json` holds its outputs. Numbers in
   `data/wrought/wrought/roasting.json`.

4. **Bloomery** (`smelt/`, `chem/Bloomery`, `metal/`). A 2-block clay shaft of 6 layers (2 pieces and up to 4
   charcoal each) over a hearth. Only the top 2 rows are loaded by hand; charges settle to the bottom. "Fill with
   charcoal" fills the empty lower layers from the fuel slot. The fire burns the bottom layer's charcoal at the
   bellows' rate, then the fuel bed; when the layer's own charcoal is gone the column sinks (a layer loaded with no
   charcoal first rests on the bed for 1 charcoal's burn) and that layer's pieces smelt (`chem/Bloomery`, a port of `smelting/bloomery.py`, with an element ledger
   that balances). The hearth's metal is split by the old `PhaseSolver` (from v0.1.0-beta.9) into the bloom (solid,
   pull it any time) and the pool, which freezes into a metal cake when the hearth cools; slag and matte freeze into
   their own slots. Products carry the `wrought:metal` component. The bellows runs only with a redstone signal at a
   speed picked in its screen (1 to 5; reinforced 1 to 8). Iron reduces over time in the reduction zone, faster in
   porous pieces (hidden component `wrought:porosity`, set by sorting and raised by roasting), and the shaft's heat
   is paid in charcoal. Every game quarter hour each piece reacts at its own layer's temperature (150 °C cooler per
   layer up), its progress kept in the hidden `wrought:shaft` component. Carbon is an element in the phase solver,
   so cast iron and multiple liquid metals emerge from it; the screen's molten bar stacks them by density. Numbers in `data/wrought/wrought/bloomery.json`.

## Where the old mod is

Everything from before the rebuild is in git history, unchanged:

- **Release tag `v0.1.0-beta.9`** (commit `b03db33`, the merge of PR #15) is the last full version.
- Browse it: <https://github.com/Alex-Lacy/wrought/tree/v0.1.0-beta.9>
- Copy a file back: `git show v0.1.0-beta.9:<path> > <path>`, or a folder: `git checkout v0.1.0-beta.9 -- <path>`

## Parts worth reusing

Bring a part back only when the rebuild reaches the step that needs it, and re-check it then.

### Metal visuals

- [`look/MetalLook.java`](https://github.com/Alex-Lacy/wrought/blob/v0.1.0-beta.9/src/main/java/io/github/alexlacy/wrought/look/MetalLook.java): Minecraft-free colour maths. Alloy colour from composition,
  finishes (cast, forged, quenched), temper colours, inclusion grain, layered onto a greyscale 16x16 shape.
- [`tools/textures/`](https://github.com/Alex-Lacy/wrought/blob/v0.1.0-beta.9/tools/textures): the Python sprite generator (`sprites.py`, `draw.py`, `assets.py`) that drew
  the greyscale shapes and wrote item/block JSON.
- [`client/MeltDraw.java`](https://github.com/Alex-Lacy/wrought/blob/v0.1.0-beta.9/src/main/java/io/github/alexlacy/wrought/client/MeltDraw.java), [`client/CrucibleRenderer.java`](https://github.com/Alex-Lacy/wrought/blob/v0.1.0-beta.9/src/main/java/io/github/alexlacy/wrought/client/CrucibleRenderer.java),
  [`client/SmelterRenderer.java`](https://github.com/Alex-Lacy/wrought/blob/v0.1.0-beta.9/src/main/java/io/github/alexlacy/wrought/client/SmelterRenderer.java): drawing molten pools, crust, dross and glowing
  solid pieces inside vessels.
- [`forge/Glow.java`](https://github.com/Alex-Lacy/wrought/blob/v0.1.0-beta.9/src/main/java/io/github/alexlacy/wrought/forge/Glow.java): heat and glow colour helpers.
- [`tools/review/`](https://github.com/Alex-Lacy/wrought/blob/v0.1.0-beta.9/tools/review): offline render scripts used for visual review sheets.

### Physics simulation

- [`tools/alloysim/`](https://github.com/Alex-Lacy/wrought/blob/v0.1.0-beta.9/tools/alloysim): the Python prototype (CALPHAD-style phase solver plus steel formulas),
  validated against reference phase diagrams and handbook hardness. See its README and `results/`.
- [`metal/`](https://github.com/Alex-Lacy/wrought/blob/v0.1.0-beta.9/src/main/java/io/github/alexlacy/wrought/metal): the Java port. `PhaseSolver` (Gibbs energy minimisation), `Alloy` (phases, hardness,
  toughness, flaws, colour, melting range), `Steel` (iron-carbon with alloy effects), `AlloyData` + `Lbfgs`.
  Data file: [`resources/wrought/alloy_model.json`](https://github.com/Alex-Lacy/wrought/blob/v0.1.0-beta.9/src/main/resources/wrought/alloy_model.json).
  Unit tests: [`src/test/`](https://github.com/Alex-Lacy/wrought/blob/v0.1.0-beta.9/src/test).
- [`forge/Heat.java`](https://github.com/Alex-Lacy/wrought/blob/v0.1.0-beta.9/src/main/java/io/github/alexlacy/wrought/forge/Heat.java): a piece's temperature worked out on read with Newton cooling, so hot
  pieces need no ticking.
- [`forge/Thermal.java`](https://github.com/Alex-Lacy/wrought/blob/v0.1.0-beta.9/src/main/java/io/github/alexlacy/wrought/forge/Thermal.java): soaking, tempering, annealing, decarburisation and quenching
  rules for every metal.
- [`forge/MeltBlockEntity.java`](https://github.com/Alex-Lacy/wrought/blob/v0.1.0-beta.9/src/main/java/io/github/alexlacy/wrought/forge/MeltBlockEntity.java): shared melting and pool chemistry for vessels.
- [`forge/SmelterBlockEntity.java`](https://github.com/Alex-Lacy/wrought/blob/v0.1.0-beta.9/src/main/java/io/github/alexlacy/wrought/forge/SmelterBlockEntity.java): the shaft-furnace smelter (ore, charcoal,
  bellows, taps).

### Design notes

- [`docs/`](https://github.com/Alex-Lacy/wrought/blob/v0.1.0-beta.9/docs): smelter, first pour, steel and spike notes, and the player wiki pages (alloys, ore signatures,
  made-up metals, sources).

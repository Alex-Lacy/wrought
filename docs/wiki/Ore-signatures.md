# Ore signatures

Raw iron, copper and gold carry the traces of where they were mined. Most biomes share the ore of their climate
band, so ore from plains and forest stacks; a few biomes have ore of their own. A biome the table doesn't know
(another mod's) is placed in a band by its temperature. The data is `wrought/ore_signatures.json`.

Dross: 2 is clean, 3 medium, 4 dirty.

## Climate bands

### Frozen

frozen peaks, frozen river, grove, ice spikes, jagged peaks, snowy plains, snowy slopes, snowy taiga.

| Ore | Mix | Dross | Carries |
|---|---|---|---|
| Iron | Fe 99.5%, Ni 0.3%, Co 0.1%, S 0.1% | 3 | nickel and a little cobalt (cold-country sulfide iron): tougher in the cold |
| Copper | Cu 98.5%, Ni 1.2%, S 0.3% | 3 | nickel: pale, heading towards white copper |
| Gold | Au 85.0%, Ag 15.0% | 2 | plenty of silver: pale gold |

### Boreal

dappled forest, old growth pine taiga, old growth spruce taiga, taiga, windswept forest, windswept gravelly hills, windswept hills.

| Ore | Mix | Dross | Carries |
|---|---|---|---|
| Iron | Fe 99.6%, Mn 0.4% | 2 | a little manganese: clean northern magnetite |
| Copper | Cu 99.0%, Fe 0.5%, S 0.5% | 3 | iron and sulfur (chalcopyrite) |
| Gold | Au 90.0%, Ag 8.0%, Cu 2.0% | 2 | silver and a touch of copper |

### Temperate

birch forest, cherry grove, dark forest, flower forest, forest, meadow, old growth birch forest, pale garden, plains, river, stony peaks, sunflower plains.

| Ore | Mix | Dross | Carries |
|---|---|---|---|
| Iron | Fe 99.5%, P 0.4%, Si 0.1% | 3 | phosphorus (bog iron): hard but cold-brittle, etches bright |
| Copper | Cu 99.0%, As 1.0% | 2 | a little arsenic: slightly harder copper |
| Gold | Au 92.0%, Ag 8.0% | 2 | river gold with a little silver |

### Wet

bamboo jungle, jungle, mangrove swamp, mushroom fields, sparse jungle, swamp.

| Ore | Mix | Dross | Carries |
|---|---|---|---|
| Iron | Fe 99.0%, Ni 0.6%, Cr 0.3%, S 0.1% | 4 | nickel and chromium (laterite iron, like the Luwu iron of kris blades): rust-resistant, tough, but dirty |
| Copper | Cu 97.5%, Fe 1.0%, S 1.5% | 4 | sulfur and iron: sulfide copper, lots of dross |
| Gold | Au 95.0%, Ag 5.0% | 2 | very pure jungle placer gold |

### Arid

badlands, desert, eroded badlands, savanna, savanna plateau, windswept savanna, wooded badlands.

| Ore | Mix | Dross | Carries |
|---|---|---|---|
| Iron | Fe 99.2%, Si 0.6%, Ti 0.2% | 3 | silicon and a trace of titanium (red hematite) |
| Copper | Cu 99.5%, Ag 0.5% | 2 | native copper with a trace of silver: clean and soft |
| Gold | Au 90.0%, Ag 6.0%, Cu 4.0% | 2 | silver and copper: warm-toned gold |

### Sea

beach, cold ocean, deep cold ocean, deep frozen ocean, deep lukewarm ocean, deep ocean, frozen ocean, lukewarm ocean, ocean, snowy beach, stony shore, warm ocean.

| Ore | Mix | Dross | Carries |
|---|---|---|---|
| Iron | Fe 98.5%, Ti 1.0%, V 0.5% | 3 | titanium and vanadium (ironsand, the source of tamahagane): hard, fine-grained steel |
| Copper | Cu 97.0%, Mn 1.5%, Ni 1.0%, Co 0.5% | 3 | manganese, nickel and cobalt (seabed nodules) |
| Gold | Au 88.0%, Ag 12.0% | 2 | silver-rich beach gold |

## Biomes with ore of their own

Any ore not listed for a biome here comes from its band.

| Biome | Ore | Mix | Dross | Carries |
|---|---|---|---|---|
| Windswept hills | Iron | Fe 99.4%, Mn 0.6% | 2 | a little manganese: clean mountain iron, the best base for steel |
| Badlands | Iron | Fe 99.0%, Si 0.8%, Ti 0.2% | 3 | silicon and a trace of titanium (red hematite) |
| Swamp | Iron | Fe 99.6%, P 0.4% | 4 | phosphorus (bog iron): hard but brittle in the cold |
| Stony peaks | Copper | Cu 97.5%, As 2.5% | 2 | arsenic, which hardens it (arsenical bronze) |
| Mangrove swamp | Copper | Cu 96.0%, Fe 2.0%, S 2.0% | 4 | sulfur and iron, and a lot of dross |
| Windswept savanna | Copper | Cu 98.5%, Co 1.5% | 3 | cobalt (copper belt ore): a blue-tinged, harder copper |
| Jagged peaks | Gold | Au 75.0%, Ag 25.0% | 2 | a lot of silver: pale, soft, close to electrum |
| Wooded badlands | Gold | Au 92.0%, Cu 8.0% | 2 | copper: red gold, harder than pure gold |
| Old growth pine taiga | Iron | Fe 99.5%, Mn 0.4%, Cr 0.1% | 2 | manganese and a trace of chromium: clean, slightly tougher steel base |
| Mushroom fields | Iron | Fe 94.0%, Ni 5.5%, Co 0.5% | 2 | a lot of nickel (like meteoric iron, the 'sky iron' of the ancients): naturally tough and bright |
| Pale garden | Iron | Fe 99.7%, Mn 0.2%, P 0.1% | 2 | unusually clean, pale iron |
| Dripstone caves | Iron | Fe 99.3%, Mn 0.4%, Si 0.3% | 3 | manganese and silicon (karst iron) |
| Dripstone caves | Copper | Cu 97.0%, Sn 3.0% | 3 | tin (a rare natural bronze ore): the only natural tin source |
| Dripstone caves | Gold | Au 85.0%, Ag 14.0%, As 1.0% | 3 | silver and a trace of arsenic |
| Lush caves | Iron | Fe 99.6%, P 0.2%, Mn 0.2% | 3 | a little phosphorus and manganese |
| Lush caves | Copper | Cu 99.0%, As 0.5%, Ag 0.5% | 2 | a little arsenic and silver |
| Lush caves | Gold | Au 93.0%, Ag 7.0% | 2 | clean gold with a little silver |
| Deep dark | Iron | Fe 99.0%, V 0.6%, Cr 0.4% | 3 | vanadium and chromium: the trace that makes wootz-style banding, the best steel ore |
| Deep dark | Copper | Cu 97.5%, Ag 2.0%, As 0.5% | 3 | a lot of silver: a bright, faintly pale copper |
| Deep dark | Gold | Au 70.0%, Ag 30.0% | 2 | natural electrum: almost a third silver |
| Sulfur caves | Iron | Fe 98.5%, S 1.5% | 4 | a lot of sulfur (pyrite iron): cracks when hot unless the smelter's draft burns it off |
| Sulfur caves | Copper | Cu 95.0%, Fe 2.0%, S 3.0% | 4 | heavy sulfur and iron: the dirtiest copper, smelter only |
| Sulfur caves | Gold | Au 90.0%, Ag 6.0%, As 3.0%, S 1.0% | 3 | arsenic and sulfur (refractory gold): poisonous fumes when smelted indoors |

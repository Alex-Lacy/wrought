# First pour (milestone 1): copper, gold and silver

The first playable loop. Iron and steel come next (milestone 2). All numbers are placeholders until the balance pass.

## Playing it

1. **Ore.** Raw copper, gold and iron remember the biome they were mined in. Some biomes give a signature mix
   (stony peaks copper carries arsenic, jagged peaks gold is electrum, wooded badlands gold carries copper, windswept
   hills iron carries manganese); the tooltip says so. Vanilla ingots, nuggets and blocks go in the crucible at full
   value. Raw ore goes in too, but it is mostly rock: a crucible gets a third of its metal and the rest crowds the
   pot as dross. The smelter (a later milestone) is the proper ore route; until then the vanilla furnace gives full
   yield but plain metal.
2. **Crucible.** Craft from 7 bricks (cauldron pattern). Set it on a heat source: lava (about 1120 C), soul fire
   (850), fire or a lit soul campfire (800), a lit campfire (750), magma (550). Right-click with metal, or toss it in.
   It holds 9 ingots, metal and dross together. An empty hand reads it (in chat); a shovel skims the dross off as
   slag (a little metal clings to it; that slag remembers its metal and can be remelted). Copper (1085 C) needs lava; gold (1064 C) too; most copper-gold and gold-silver mixes melt lower.
3. **Moulds.** Cut sandstone or red sandstone on the stonecutter: an ingot mould and eight head moulds (pickaxe,
   axe, shovel, hoe, spear, sword, katana, dagger; 3 ingots each). Put one in front of the crucible's spout (the
   same level or one down) and sneak-use the crucible with an empty hand to pour. A pool that is still mushy (between
   its solidus and liquidus) pours, but the casting comes out porous; pouring onto metal that has already set in the
   mould leaves a cold shut. Both show as more inclusions, which cost toughness. A mould wears out after 16 pours.
4. **Casting.** When the metal has set, an empty hand lifts it out. It comes out hot and glows; it cools in a
   minute or so. A part-filled mould gives a cake, which remelts.
5. **Anvil.** Sneak-use a vanilla anvil holding a piece to set it there; sneak-use with the smithing hammer to strike;
   sneak-use with an empty hand to take it back. Any metal, any heat; what a blow does depends on the piece's
   temperature against its own melting point (in kelvin). Cold blows work-harden it (9 blows for a 3-ingot head);
   warm blows harden less; hot blows anneal away any hardening but close up the casting's flaws. So hot-forge first,
   finish cold; hammering only hot wastes the hardening. Cast copper mines like wood; fully hammered
   copper like stone; hammered arsenical copper like copper; hammered red gold (75/25 gold-copper) like iron.
6. **Assembly.** Handles are crafted from planks and a stick (2 per craft, 13 woods; the wood changes durability and
   a little speed). At the smithing table: head plus one handle for hafted tools; for swords, katanas and daggers a
   handle in the template slot and one in the addition slot, the same wood. A head still hot from the mould can be
   fitted, but it chars the handle (from about 150 C; badly by 600 C), which costs durability. Crimson and warped
   handles don't char.

## Where things are

- `metal/`: the alloy model (a port of `tools/alloysim`, checked against it by `AlloyTest`).
- `forge/`: the crucible, moulds, anvil work, assembly recipe, tool stats, ore signatures and game tests.
- `client/ForgeClient.java`: the `wrought:metal` item tint (alloy colour with its heat glow, or the handle's wood)
  and the crucible and mould pool tints.
- `tools/textures/sprites.py` draws every sprite from hand-made pixel grids; `tools/textures/assets.py` writes the
  item definitions, models, blockstates, recipes, loot tables and English names. CI regenerates both and fails if
  the committed files differ. `python3 tools/textures/sprites.py preview` writes `build/sprite-preview.png`.

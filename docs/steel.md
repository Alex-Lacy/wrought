# Iron and steel (milestone 2, first part)

The forge, carbon, quenching and tempering. The smelter has its own page, [smelter.md](smelter.md). All numbers are placeholders.

## Playing it

1. **Forge.** Three blocks. The **hearth** (8 bricks around a campfire) burns charcoal or coal: add fuel by hand, light
   it with flint and steel, read it with an empty hand. It idles around 850 C. A **bellows** (planks, leather, a copper
   ingot or iron nugget) set against the hearth blows it towards 1,600 C; each stroke adds a little blast that dies down
   over several seconds, so the pumping rhythm sets the heat, and fuel burns up to three times as fast. A redstone
   clock (a torch loop with repeaters at full delay) holds the fire at about 1,410 / 1,240 / 1,160 / 1,100 C with
   4 / 6 / 8 / 10 repeaters, and near full blast with 1 to 3;
   with no pumping it settles back to 850 C. The place in the fire follows the hearth down as well as up. A **forge shelf** (6 bricks) set against the hearth
   holds two pieces: the place nearest the hearth is in the fire (85% of the hearth's heat), the other is a warm ledge
   (22%: about 200 C at idle, up to about 350 C at full blast).
2. **Steel in the crucible.** Set the crucible on top of the hearth. Pure iron melts at 1,538 C, which the forge
   barely reaches; carbon brings that down. Toss in iron with charcoal: above about 900 C the solid iron soaks up
   carbon, and melts when its melting point drops to the crucible's heat. Charcoal crafts into 9 pieces for fine
   steps: in 3 ingots of iron, 1 piece is about 0.4% carbon, 2 pieces 0.8%, a whole charcoal 3.7% (cast iron, which
   melts near 1,200 C). Coal works too but leaves sulfur, which makes steel crack when forged hot. Carbon that has
   nothing to dissolve into (a copper melt) just burns away.
3. **Fining.** Molten iron slowly loses carbon to the air once no fuel floats on it (about 0.25% a minute). A bellows
   aimed at the crucible itself burns it out fast (about 3% a minute) and the burning carbon heats the melt. So one
   route is to make easy-melting cast iron and blow it down to steel, reading the crucible as you go.
   The same blast carries sulfur and arsenic off from any molten metal (about 1% a minute), so coal-fouled iron can
   be cleaned, and arsenical copper can be blown down to plain copper if you would rather not keep it as bronze.
4. **Hardening.** A steel piece's tooltip gives the temperature it hardens from (about 750 to 850 C) and its crack risk.
   Heat it in the fire past that, then toss it into water (a pool or a filled cauldron). It hisses and hardens;
   quenched from too cold it only cools. More carbon means harder steel but more risk: a warped piece is heated past
   critical again and hammered true on the anvil; a cracked one can only be remelted. Thick edges (pickaxe, axe)
   harden less deeply than thin ones. Manganese (windswept hills iron) hardens deeper.
5. **Tempering.** Fresh from the quench steel is glass-hard and chips (a tool made from it is close to useless). Lay
   it on the warm ledge: its temper is the hottest it gets there, shown as temper colours on the sprite and in the
   tooltip. A straw temper (about 230 C) keeps most of the hardness; a blue temper (about 300 C) is softer but tougher
   and lasts longer. Heating past critical loses the quench altogether.
6. **Everything else follows the same rules for every metal.** Cold-worked copper left in the fire anneals; any piece
   left past its melting point slumps into a cake; brittle metal (cast iron, glass-hard steel) can crack under a cold
   hammer; steel with sulfur can crack under a hot one.

## Balance (placeholders, as of this milestone)

Mining level comes from edge hardness with a toughness floor: stone 90 HV, copper 120, iron 170, diamond 700.

| Head (pickaxe, oak handle) | HV | Level | Uses | Speed |
| --- | --- | --- | --- | --- |
| Cast copper | 50 | wood | about 120 | 4.5 |
| Hammered copper | 113 | stone | 273 | 5.4 |
| Hammered arsenical copper | 126 | copper | 307 | 5.5 |
| Pure iron as cast | 100 | stone | 240 | 5.4 |
| 0.4% carbon as cast | 181 | iron | 456 | 6.2 |
| 0.8% carbon, quenched, untempered | 772 | wood (brittle) | 12 | 9.0 |
| 0.8% carbon, straw temper | 595 | iron | 682 | 8.4 |
| 0.8% carbon, blue temper | 495 | iron | 740 | 8.0 |

For reference vanilla iron is 250 uses at speed 6 and diamond 1,561 at speed 8. Plain carbon steel stops short of
diamond level (700 HV) on purpose: that is left for alloyed and crucible steels.

## Small crucible and spark test

The **small crucible** (three bricks in a V) holds three ingots (the smallest tool head), with lines inside at one and two. It works like the block
crucible but heats faster, breaks at a touch, and keeps its contents on the item: fill it anywhere, carry it to the
hearth, carry it hot to the mould, set it down facing the mould and sneak-use to pour. What is in it keeps cooling
while you carry it (from a hot fire, roughly 15 seconds before it sets), and reheating melts it again. A piece out of
the fire cools slowly while it glows (about a minute to lose most of its glow) and faster once dark.

**Spark test:** sneak-use a piece on a vanilla grindstone. Iron throws long plain streaks, more carbon makes them
burst, cast iron gives short dull red sparks, and other metals give none. It costs nothing and tells you the band.

## Bigger heads

| Tier | Ingots | Types | Inlay slots |
| --- | --- | --- | --- |
| 1 | 3 | pickaxe, axe, shovel, hoe, spear, sword, katana, dagger | 2 |
| 2 | 6 | shovel-pickaxe, pickaxe-axe, shovel-axe, shovel-hoe, battleaxe, scythe | 2 |
| 3 | 9 | sledgehammer, greatsword, naginata | 3 |
| 4 | 18 | ultra greatsword, oodachi, greatshield | 4 |

Each has its own sandstone mould on the stonecutter; a tier 3 mould takes a whole block crucible. The type only sets
the shape; the metal sets how good it is. Weight does the rest: a head of twice the metal digs about 16% slower,
swings slower, and adds about 40% to the metal's damage bonus.

- **Combination tools** dig both of their kinds of block. Their right-click is the first tool's (path, strip or till).
- **Sledgehammer** breaks three blocks square, across the way you are looking. It takes along only pickaxe blocks it
  could mine anyway, nothing much harder than the block you aimed at, and no containers. Each block costs a use and
  goes through the usual break checks, so claims hold. Sneak for a single block.
- **Scythe** (tier 2 by default, open to change) reaps the ripe crops three blocks square around the one you cut,
  drops the harvest less one seed each, and leaves them replanted. Unripe crops are left alone. Sneak to dig a
  single plant out as a hoe would.
- **Greatsword** reaches a block further, the **naginata** a block and a half, the scythe half a block. The great
  weapons are held larger than vanilla tools (1.25x to 1.6x), which I haven't been able to check in the client.

### Tier 4: moulds of two halves

An 18-ingot shape is too big for one block of sandstone. The stonecutter carves a left half and a right half; set
them side by side (a half placed next to its other half turns to match it) and they are one mould with one cavity,
whichever half you pour into.

- It holds two block crucibles' worth. The metal has to arrive before the first of it sets, or the casting carries a
  **cold shut**, a seam that costs toughness. So set a crucible at each half and tip both, or run it from a
  smelter's tap with the metal well above its melting point (a taller stack). Big castings hold their heat longer
  than small ones, which gives a few seconds between two pours.
- A half on its own still takes metal, half as much, and only ever gives a cake. Nothing is refused and nothing is
  lost: break a half and the metal stays in the other, or drops as a cake.
- **Ultra greatsword**: reach +1.5, the heaviest hitter and the slowest swing. **Oodachi**: reach +2, lighter and
  faster. Both take two handles. **Greatshield**: a plate and one handle; it blocks like a shield over a wider arc
  (120 degrees to each side against 90), comes up a little slower, and slows whoever carries it in either hand, more
  the denser the metal. Brittle metal lets part of every blocked blow through. It is a flat sprite for now.

### Abilities from the shape

Vanilla controls, nothing to fit. Numbers are placeholders.

- **Blades sweep** (sword, katana, greatsword, ultra greatsword, oodachi). The share of the blow the sweep carries
  runs from 20% for soft copper to 75% (Sweeping Edge III) at a hardness of 600 HV.
- **Spears lunge**. A jab throws you forward as vanilla's Lunge does, with the same rules (it tires you; not while
  hungry, riding, gliding or in water). A head as heavy as three ingots of copper gives Lunge I; lighter heads go
  further (up to 1.8 times), heavier ones less (gold about half).
- **Axes cleave** (axe, the combination axes, battleaxe). A heavier head keeps a shield down longer (5 s for a
  copper axe as in vanilla, 3 to 10 s) and adds a little damage (+1 for a copper axe, +0.5 to +2.5).

## Additives

An additive is dissolved into the metal, where an inlay is set into the finished head. Toss the item into a crucible
or smelter (or feed it by hopper): each one is a nugget's worth, and it dissolves as soon as there is molten metal to
take it. From then on it is part of the mix. It pours, dilutes and re-melts with the metal, and shows in the
tooltip beside the elements.

Effects scale with the additive's share of the metal: its **level** is 1 at one percent, about 3 at five and 5 at
ten, with no cap. The price is toughness, since every additive counts as an inclusion and the first percent costs the
most. Effects apply while the tool is in the main hand unless noted. All numbers are placeholders for the balance pass.

| Additive | Effect per level |
| --- | --- |
| Echo shard | +1.5 damage to the warden |
| Netherite scrap | Any amount: the tool won't burn in fire. At 10% or more it survives lava too |
| Amethyst shard | Flavour text only |
| Blaze powder or rod | +0.5 damage; fire hurts the holder 8% less (to 80%) |
| Lapis lazuli | Fortune and looting: one level per two additive levels, to at most 3 |
| Glowstone dust | The tool gives off light, 3 per level |
| Redstone | Mines 8% faster |
| Prismarine crystals | Mines 30% faster underwater |
| Nautilus shell | 2% faster on foot, and swims more easily |
| Armadillo or turtle scute, diamond | Unbreaking, one level each |
| Ominous bottle | +1.5 damage to illagers |
| Sculk vein | 2% lifesteal |
| Emerald | Villagers ask 5% less (to 30%) while the tool is anywhere in your pack |
| Gilded blackstone | Any amount: piglins (not brutes) leave the holder alone unless struck |
| Crying obsidian | +1 damage, 5% slower swings, a little knockback |
| Obsidian | +0.6 damage, 3% slower swings, a little knockback |
| Nether quartz | +0.25 damage |
| Flint | +0.4 damage |
| Gunpowder | Volatile: 5% chance (to 50%) a hit sets off a small blast that breaks nothing and spares you. Costs twice the toughness |
| Spider eye | +1.25 damage to arthropods |
| Slime ball | Hits slow for a second per level and knock back 20% less |
| Bone or bone meal | 10% chance a crop the tool replants (scythe, fertilizer charm) gets a pinch of bone meal |
| Pointed dripstone | Ignores 3% of armour (to 60%) |
| Phosphophyllite | Mends itself, slowly, wherever it is carried |
| World essence, universal essence (Dark Torch) | A flux: the other additives cost 15% less toughness (to 75%), and it costs none itself |
| Grove essence (Dark Torch) | Wood breaks 10% faster |
| Terra essence (Dark Torch) | Soft materials break 10% faster |

Two real metals act the same way by their share of the alloy: **silver** smites the undead (+6 for pure silver) and
**gold** mends itself wherever it is carried (2 points a minute for pure gold).

## Touchstone and salt cementation

Gold and silver mix in every proportion, so melting never parts them. Two tools deal with that.

**Touchstone** (stonecut from blackstone or basalt): hold it and use it with a piece of metal in the other hand.
The streak's colour gives a rough band for the gold and silver in the piece (fine gold, about a tenth, about a
quarter, electrum, mostly silver, fine silver, and a reddish tinge for copper). Nothing is used up and it never
gives numbers.

**Cementation pot** (five terracotta): hold the empty pot and use it with clean metal in the other hand, with sand
(standing in for salt) and a clay ball in the pack. Bake the packed pot in a forge shelf at 700 C or hotter but below
the metal's melting point. A run takes 20 s times the square root of the nuggets inside. Use the pot again to open
it: the metal comes back with half its silver gone, along with spent cement that melts down to that silver. Repeat
for purity. If the metal melts in the pot the run stalls and the metal comes back as it went in.

## Netherite, mithril and hihiirokane

The advanced metals (`Fantasy.java`). Mithril and hihiirokane sit above netherite and are sidegrades to each other.
The alloy model doesn't know them: each has fixed base properties, and a mix with real metal sits between the two
by weight.

| | as cast HV | quenched HV | toughness | density | melts (C) | hardens above (C) |
|---|---|---|---|---|---|---|
| netherite | 700 | 1050 | 0.9 | 9.0 | 1350 to 1400 | 850 |
| mithril | 600 | 1000 | 1.15 | 4.2 | 1180 to 1230 | 700 |
| hihiirokane | 750 | 1250 | 1.0 | 13.5 | 1450 to 1500 | 1000 |

All three follow iron where carbon and process are concerned:

- **Carbon is what hardens.** With under 0.05% carbon a quench does nothing. The response grows in a straight line
  to the full quenched hardness: at 0.8% carbon for netherite, at 0.5% for mithril and hihiirokane. Carbon also
  hardens the metal as cast, 20% at 0.8%.
- **Too much carbon is cast metal.** Past a safe limit (0.6% for netherite, 1.2% for mithril and hihiirokane)
  toughness falls by up to 40% on the way to 2.1%. Past 2.1% only a quarter of the toughness is left, a quench
  can't harden it and usually cracks it. Fine it back down with an air blast.
- **Mithril and hihiirokane are a cut above.** Their good window is 0.5 to 1.2% carbon against steel's narrow
  band around 0.8%, so a smith who is roughly right gets full results.
- **They get carbon the way iron does.** A molten pool that is more than half iron or advanced metal takes carbon
  from the fuel and loses it to blown air; a solid piece packed in charcoal carburises; a piece held above 900 C
  in open air decarburises. Each percent of carbon lowers the melting range by 70 C.
- **Quench and temper.** Quench from above the critical temperature (as quenched, full response leaves 35% of the
  toughness), then temper. Toughness is all back 45% of the way from 150 C to critical, and hardness falls off
  slowly past that. Heating past critical again undoes the quench.
- **Quench shock.** More forgiving than steel: no crack risk up to the safe limit, then rising to
  `0.5 * severity * sqrt(section)` at 2.1%, so high carbon wants oil, tallow or honey. Warp chance is
  `0.1 * severity * warpiness`.

Each also carries an attack edge beyond what hardness and weight give (netherite +1.2, mithril +1.8, hihiirokane
+1.2, by its share of the metal). Netherite is tuned against the vanilla netherite tool (2031 uses, speed 9, damage
bonus 4): cast and left alone it is diamond level with about 1800 uses, speed 8.4 and +3.7; carburised, quenched
and tempered around 470 C it is netherite level with about 2800 uses, speed 9.4 and +4.1. Tempered mithril steel
and hihiirokane steel are netherite level with about 4100 uses: mithril is light and fast (speed 11.5, +4.1 and a
quicker swing), hihiirokane hits hardest (+5.0) and swings slowest. A tool at least half hihiirokane or netherite
survives fire and lava. A diamond inlay lifts tempered steel to netherite level too.

**Netherite**: a netherite ingot melts as nine nuggets of netherite, a block as 81. It needs 1400 C. Netherite
scrap is still an additive for other metals.

**Mithril**: put a dragon egg into a crucible or smelter that has metal in it. The whole batch, molten or solid,
becomes mithril; its carbon and the additives dissolved in it stay, so steel turns into mithril steel. The egg is
used up.

**Hihiirokane**: raw hihiirokane from hihiiro ore (under the bedrock, needs a netherite-level tool) melts like any
raw ore: a third of it in a crucible, all of it in a smelter. It needs 1500 C: the tallest smelter or a hearth at
full blast.

**The egg chain** (secret): nine eggs make a dense egg (an ordinary recipe). Nine of each tier make the next, by a
special recipe that recipe viewers don't list: dense, denser, densest, impossibly dense, and nine of those make a
dragon egg (59,049 eggs). Only the dense egg is in the creative tab. Every tier throws like an egg.

## Quench liquids, finishes and woods

A hot piece is quenched by what it is dropped into. Severity decides how far plain steel hardens and how likely it
is to crack or warp:

| liquid | where | severity |
|---|---|---|
| tallow | a cauldron of tallow (use 3 tallow on an empty cauldron; an empty hand scoops it back) | 0.3 |
| honey | in or on a honey block | 0.5 |
| water | water, or a water cauldron | 1 |
| brine | water in an ocean or beach biome | 2 |
| dark water, brightwater | Dark Torch's fluids, when it is installed | 3 |

Tallow is crafted from raw porkchop, beef or mutton. A tool hardened in dark water does up to 3 more damage the
darker it is where its holder stands (nothing from light 7 up); one hardened in brightwater up to 3 more the brighter
it is (nothing from light 8 down), and it glows faintly in the hand (light 7). Reheating past critical loses the
quench and the trait with it. Not built: dark water absorbing light, clay coating (differential hardening) and the
lodestone test, which the design doc still lists as proposals.

**Finish**: craft a forged tool with tallow or honeycomb. The tool comes back unchanged with 300 uses of finish
(`Handles.java`). While it lasts, each point of wear has a 20% chance not to reach the tool. Renew it the same way.

**Woods** (shown on the handle and the tool): oak plain; dark oak durability x1.15, a little slower; bamboo
durability x0.9, a little faster; birch finish spares 35%; cherry finish lasts 600 uses; jungle finish doesn't wear
in rain or water; spruce stops freezing while held; mangrove +0.3 submerged mining speed; acacia +0.5 damage and
+0.5 knockback; pale oak makes its holder silent to sculk and the warden; crimson and warped don't burn; poplar soaks up shock (35% less knockback for its holder; a block with it wears 40% less and lets a quarter less through).

## Antarcticite heads

Antarcticite grows as crystal clusters on ice, packed ice, blue ice and snow blocks in ice spikes, frozen oceans
and snowy slopes (`AntarcticiteFeature.java`, biome tag `wrought:has_antarcticite`): two tries a chunk, each one
in four, so about one cluster in every two chunks at most. A cluster drops one crystal, breaks if its ice goes,
melts if it ends up in warm air and boils off in the Nether, so it can't be farmed or moved. Ice itself no longer
drops crystals.

A crystal melts down as one ingot of antarcticite (`Frost.java`): a salt that melts at 30 C, so any
fire melts it. Poured into a mould it only sets in the cold (the biome tag `wrought:antarcticite_stays_frozen`,
above y 160, or anywhere in the End); in warm air the mould stays liquid, and in the Nether it boils away.

A head or tool at least half antarcticite is light (density 1.7), quick and sharp (650 HV, iron level) but fragile
(toughness 0.5). Frozen, it does 3 more damage and frosts what it hits. Carried or dropped outside the cold for 10
seconds it goes slushy and neither hurts nor digs until about 4 seconds back in the cold. In the Nether it boils
away and a tool leaves its handle. Nothing changes in a chest or frame. The slushy sprite is for the visual pass.

## Return to Nothing (secret)

A forged tool of any type and handle becomes the white sword Return to Nothing the moment it is assembled or its
last inlay is set (`Nothing.java`) when: its head is at least 75% gold with no made-up metal and under 0.5% slag; it
holds lapis lazuli, phosphophyllite and a nautilus shell, each as an inlay or dissolved in the metal, and an ender
pearl inlay; and it holds no other inlay or additive. The sword is its own item (no remelting, no setting bench). It
always does 3.5 damage that armour, enchantments and effects don't reduce, has no swing wait (targets keep their
usual half second between hits), and whatever it kills drops a phosphophyllite crystal. It is in the creative tab
with no recipe.

## Inlays

Inlays sit in the head and go with it onto the tool; effects follow the Wrought ideas sheet and work while the tool
is in the main hand. These work so far (numbers are placeholders for the balance pass):

| Inlay | Effect |
| --- | --- |
| Echo shard | Swift sneak |
| Nether quartz | +1 damage |
| Flint | +2 damage, and the tool has a fifth less life |
| Prismarine crystals | No mining slowdown underwater; impaling (+2.5 damage to sea creatures) |
| Diamond | One mining level higher and a flat 250 uses that doesn't scale with the metal |
| Wither rose | A quarter of hits wither the target for 5 s |
| Spider eye (or fermented) | Hits poison for 4 s |
| Blaze rod | Fire aspect: hits set the target alight for 4 s |
| Pointed dripstone | Ignores 15% of the target's armour (Breach I) |
| Sculk catalyst | Heals 8% of the damage dealt, and a heart on a kill |
| Ender pearl | Whatever it hits blinks up to 8 blocks away (not bosses) |
| Emerald | A monster killed by a player with it has a 5% chance to drop an emerald |
| Obsidian | The tool, as an item, survives fire, lava and explosions |
| Slime ball | Its hits deal no knockback (the weapon holds on to the target) |
| Totem of undying | In the main hand it saves you from dying, as a totem does, then cracks. A cracked totem holds its slot until punched out |
| Heart of the sea | Water breathing while held, and it lights the water around your head |
| Shulker shell (nacre) | 20% chance a hit levitates the target for 2 s |
| Lapis lazuli | Fortune and looting +2, on top of anything else |
| Gilded blackstone | Piglin brutes don't attack the holder unless struck |
| Crying obsidian | The finished tool stays with you through death |
| Redstone | 8% of blocks broken set off 4 s of haste II; 25% of hits leave the target with no hit delay |
| Ominous bottle | Illagers within 10 blocks lose their nerve (25% a second each) and run for 4 s |
| Sculk shrieker or sensor | Shrieks, for the holder alone, while a monster is within 8 blocks |
| Muted shrieker (shrieker + clay ball) | The same warning as a silent pulse |
| Feather charm (phantom membrane, 4 feathers, 2 string) | Silk touch |
| Fertilizer charm (4 planks around bone meal) | Crops it cuts are replanted with one of their own seeds |
| Gunpowder injector (flint over 2 iron ingots) | A hit spends up to 5 gunpowder from your pack; four seconds on the target bursts, and again every four seconds, once for each (radius 3, TNT is 4; breaks blocks as TNT does, with you as the source). Lasts 5 to 50 hits, rolled when set, then breaks |
| Glow gem (glowstone dust + stained glass, 16 colours) | The tool lights your way (light 12). The colour shows in the visual pass |
| Phosphophyllite | Mending. Found very rarely (1%) when slag is put in a composter, which takes slag as scrap (30% a layer) |
| Antarcticite | In cold biomes, above y 160 and in the End: +4 damage, mining half again as fast, frost on a hit and frost walking. Melted and idle anywhere warmer. Boils out of the tool for good in the Nether, wherever it is carried. Found in ice broken by hand in the cold (1% ice, 2% packed, 5% blue) |
| Darkness matter (Dark Torch) | Hits blind for 4 s |
| Grove essence (Dark Torch) | Wood, leaves and anything an axe mines break 60% faster |
| Terra essence (Dark Torch) | Anything that needs no stone tool or better breaks 60% faster |
| Universal essence (Dark Torch) | Mending, plus one more point mended per point of experience picked up |
| Micro sun (Dark Torch) | Monsters within 3 blocks catch fire; fire aspect; +2 damage |
| Singularity (Dark Torch) | Hits bring darkness for 6 s. Stand-in: Dark Torch has no darkness that can be put on a creature yet |
| Corrupt singularity (Dark Torch) | Darkness and blindness for 6 s. Same stand-in |
| Nautilus shell | Ability key: riptide. Hold the key half a second and let go, in water or rain |
| Eye of ender | Ability key: everything alive within 24 blocks glows through walls for 6 s; rests 20 s. The glow is a plain glowing effect, so others see it too |
| Nether star (Subaru) | Opens two floating slots (see below) |
| Maia (star + feather or sugar) | 15% faster on foot and 15% faster attacks |
| Electra (star + lightning rod) | A bolt on every hit, in any weather: +5 damage. The bolt is for show, so no fires |
| Sterope (star + gunpowder or TNT) | Every hit sets off a blast (radius 2) that breaks nothing; every block mined sets off a bigger one (radius 3) that breaks rock as TNT does but hurts no more than the small one. Neither hurts you. Sneak to mine quietly |
| Alcyone (star + ghast tear) | Regeneration I while held |
| Celaeno (star + creaking heart) | Ability key: what you look at within 8 blocks is held in place 3 s (a boss half a second) by chains and roots that come up around it, and glows while held; rests 8 s |
| Taygeta (star + rabbit's foot) | 15% chance to dodge a blow or shot; fortune +1, luck +1 |
| Merope (no recipe) | Crouched on the ground, nothing that looks for you finds you, and you are invisible to players too: armour, held items and name tag are hidden. Jumping or falling shows you for that moment |
| Atlas (star + obsidian) | Explosions don't harm you and nothing knocks you back |
| Pleione (star + heart of the sea) | Water breathing, and dolphin's grace in water |
| Amethyst shard | Chimes softly, for the holder only, while ore or crystal is within 3 blocks (not coal or redstone). The glow is left for the visual pass |

On-hit effects need a direct blow with the tool; arrows and other indirect damage carry none of them.

### The setting bench

Inlays are set at the **setting bench** (two copper ingots over four planks). Put a finished tool in the middle (a
bare head is refused). Around it are its four possible head slots, and beyond each the two floating slots a star
there would open; positions the tool doesn't have are crossed out. Lay an inlay in the slot you want, one item from
the stack, no levels. **Nothing happens to the tool until you press Confirm**: a laid inlay is ringed in green and can
be picked up again, and taking the tool away or closing the bench gives it back. The slot you pick is remembered on
the tool (for the look, later). Each inlay goes in a tool only once.

Once confirmed, nothing comes back out by hand. To remove one, click it with an **inlay punch** (iron ingot over a
stick, 64 uses) on the cursor: it is ringed in red (click again to take the mark off), and Confirm knocks it out and
destroys it. The anvil and grindstone don't touch inlays.

The **tool ability key** (default R, rebindable under Controls, Wrought) works the active inlays: riptide, the eye of
ender and Celaeno. A tool holds only one of them. The worked stars (the Pleiades) take a head slot each, like Subaru,
but open no floating slots and can't go in one.

**Nether star (Subaru)** takes a head slot and opens two floating slots beside it, which take any inlay but a star.
Several stars may be set, one per head slot (a tier 4 head can reach eight floating slots). Punching a star out
destroys whatever floats under it too.

Every inlay carries its look from the sheet (strip or gem, colour and accent) and floating inlays are meant to
show as orbs of their colour; none of that is drawn yet. The bench block and its screen use stand-in art.

### Two-handed weapons

The **ultra greatsword** and **oodachi** take both hands: with one in the main hand, nothing in the off hand can be
used. The ultra greatsword's right-click raises it as a guard that blocks like a shield (it wears the sword).
Hold right-click and crouch to wind up a heavy blow, then left-click: it strikes what is in reach ahead for double
damage with extra knockback, then the heavy blow rests a second and a half. The wind-up takes a second and a half
(you flash when it is done); click sooner and the blow goes the moment it is ready. Let go of right-click without
clicking and nothing happens.

The **oodachi**'s and the **naginata**'s right-click is a parry: for 0.3 s a melee blow or a projectile that reaches
you is turned aside. A parried blow is answered at once with a counter for your full attack damage, and arrows and
the like coming at you from ahead within 4 blocks are sent back at whoever shot them. A parry that meets
something has no wait, and for one second your next swing reaches 1.5 blocks further and is a sure critical. A parry
that meets nothing locks the parry out for five seconds; swings and the draw cut are not held back. Sneak and hold right-click to settle into a draw (you flash after one
second), then left-click: you dash about three blocks and cut everything along four blocks ahead for one and a half
times your damage, then the draw cut rests six seconds. Click before the draw has settled and the cut goes the
moment it has; let go without clicking and nothing happens.

Each move keeps its own wait. None of them holds back plain swings or the weapon's other moves.

The **greatshield**'s right-click blocks as before. Sneaking (before or during the block), it is planted, standing
on the ground a step ahead of you under a dome of light: you can't move or jump and can't be
knocked back, and it stops blows and shots from every side.

## Where things are

`forge/Thermal.java` (soaking and quenching rules, Minecraft-free), `HearthBlock*`, `BellowsBlock`, `ShelfBlock*`,
`Quenching.java` (pieces tossed in water), the chemistry step in `CrucibleBlockEntity`, and the steel tests in
`ForgeGameTests`. Two-half moulds are in `MouldBlock*`, the setting bench in `SettingMenu`, `SettingBenchBlock` and `client/SettingScreen`, the innate abilities and two-handed rules in `Abilities.java`
(the spear's lunge is hooked with the mod's one mixin, `mixin/LivingEntityMixin`, because vanilla has no event after
a jab).

## Playtest changes (Dec 2)

- **Crouch during a guard.** The ultra greatsword's heavy blow and the greatshield's plant no longer need the sneak
  key down before the right-click: crouching part way through a guard starts them, and the charge counts from then.
  A heavy blow that isn't dead on still catches the nearest thing in front, and the swing shows either way.
- **Hollow shaft.** Once a smelter's shaft is complete its fire bricks become shaft quarters (`SmelterShaftBlock`):
  two thin outer walls each, so a layer is a hollow stack 24 pixels across. What is tossed in falls to the fire bed.
  Anything alive that falls down a burning shaft burns. Break one and its layer is plain fire bricks again.
- **Bellows.** A smelter takes one, at its tuyere (the base corner's outer side). They tell you what they did (blast percent, not lit, or
  aimed at nothing), and each new redstone pulse is one stroke.
- **Crucible clicks.** Only the main hand puts metal in. An empty main hand reads, and so does sneaking with anything
  but a shovel; sneaking with an empty main hand pours. Tossed metal the pot can't take is tipped back out.
- **Coal smoke.** A hearth, smelter or crucible burning mostly coal puts yellow puffs into its smoke; charcoal doesn't.
- **Creative tab.** No example alloys: one mithril example of each head and tool, named "Example".

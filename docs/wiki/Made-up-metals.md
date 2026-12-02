# Made-up metals

Four materials the alloy simulator knows nothing about. Each has fixed numbers, and a mix with real metal sits
between the two by weight. All numbers are first guesses for the balance pass.

| | As cast HV | Quenched HV | Toughness | Density | Melts (C) | Hardens above (C) |
|---|---|---|---|---|---|---|
| Netherite | 700 | 1050 | 0.9 | 9.0 | 1350 to 1400 | 850 |
| Mithril | 500 (1110 cold-hammered) | no quench | 0.95 | 6.0 | 1180 to 1230 | never |
| Hihiirokane | 750 | 1250 | 0.82 | 7.5 | 1450 to 1500 | 1000 |
| Antarcticite | 650 | no quench | 0.5 | 1.7 | 29 to 30 | never |

## Mining level 7

Tools show their mining level as a number, 1 (wood) to 6 (netherite), with the vanilla tier it matches in the Shift
view. Level 7 is above netherite: an edge of at least 1100 HV that keeps a toughness of 0.7 or more. Well-made
mithril and hihiirokane get there; the best netherite, at about 1050 HV, never does on its own, though a diamond
inlay can lift it there. Level 7 mines what netherite mines, and can carry a **bedrock charm**.

The bedrock charm is an inlay: four netherite ingots, a piston and a cast ingot with any mithril in it, in the shape
N P N / N M N. Only a worthy tool takes it: one with any mithril in its metal, even a trace, that reaches level 7
with its inlays counted. Confirm it into any other tool at the setting bench and it comes back to you: "This tool is
unworthy". It mines the overworld's bedrock floor (Y -64 to -60) for no drop. Bedrock digs like stone: a pickaxe (or
a tool that digs as one) takes about 30 seconds a block, any other tool about four minutes, as the wrong tool on
obsidian does. Bedrock anywhere else, the Nether roof and the End's portal included, stays put, and a block someone
guards (a Dominion claim) is guarded from it too.

## Their own effects

Mithril and hihiirokane each give effects of their own, by their share of the metal, as gold's mending does: full
strength times the share to the power 0.7. A pure piece has them all, half gets about 60%, a tenth about 20%. In a
mix each metal's effects go by its own share, and they don't stack.

- **Mithril:** up to 25% faster mining, +0.3 attack speed, 50% more uses, and a silvery shine.
- **Hihiirokane:** up to +2 damage, a 25% chance a hit sets the target alight for 4 seconds, burns it lit that hurt
  twice as much, and a faint red glow.

A tool at least half netherite, mithril and hihiirokane together survives fire and lava. Glows are only seen, not
lights: the tool takes on the colour and faint motes of it drift around whoever holds it. A glow gem gives the tool
its colour the same way. Glowstone in the metal still gives off real light.

## They work like steel

Netherite and hihiirokane treat carbon the way iron does. Mithril works like copper: it takes up no carbon (carbon in
the pot floats off as dross), no quench hardens it, and it hardens under the cold hammer, from 500 HV as cast to 1110
fully worked. Without carbon they are plain metal and no
quench hardens them. Melt them over charcoal and they take carbon up; blow air through the melt and it burns out
again. In a mix the carbon sits in the part that takes it. Netherite keeps steel's numbers: the table's quenched
hardness needs 0.8% carbon, and past 0.6% it starts to get brittle and to crack in a hard quench, so use oil, tallow
or honey. Hihiirokane is far more forgiving: full hardness from 0.5% carbon, and nothing goes wrong up to 1.2%. For all three, past 2.1% it is cast
metal: brittle, and a quench only cracks it. Straight from the quench they are glass-hard and brittle, so temper
them.

## Netherite

Melt netherite ingots: nine nuggets each, and it needs 1400 C. Cast and left alone it is already close to a
vanilla netherite tool (diamond level, about 1800 uses). With 0.8% carbon, quenched from above 850 C and tempered
around 470 C, it holds about 1020 HV and beats vanilla a little on every count: netherite level, about 2800 uses
against 2031, mining speed 9.4 against 9, damage bonus 4.1 against 4. A tool at least half netherite survives fire
and lava.

## Mithril

Drop a dragon egg into a crucible or smelter with metal in it. The whole batch becomes mithril, whatever it was.
Anything dissolved in it stays, but its carbon floats off: mithril holds none. The tougher of the two. Cast it and
cold-hammer it fully: about 1110 HV, mining level 7, and a pure pick lasts about 5100 uses and digs at 13.4.

## Hihiirokane

Smelted from raw hihiirokane, which comes from hihiiro ore under the bedrock floor (it needs a netherite-level
tool). It needs 1500 C to pour: the tallest smelter, or a hearth at full blast. The harder of the two. With 0.5%
carbon or more, quenched from above 1000 C and tempered around 530 C, it holds about 1220 HV (mining level 7), and a
pure pick lasts about 2800 uses and hits harder than anything else.

## Antarcticite

A salt, not a metal. It grows as small crystal clusters on ice and snow in ice spikes, frozen oceans and snowy slopes, roughly one
cluster in every few chunks. Break one for a crystal. A cluster melts if the air around it turns warm and breaks
if the ice under it goes. It melts over any fire and only sets in
a mould in the cold: a snowy or icy biome, above y 160, or anywhere in the End. A head of it is light, quick and
sharp but fragile. While frozen it hits harder and frosts what it strikes. Carried in warm air for ten seconds it
turns to slush and does nothing until it has been back in the cold for a few seconds. In the Nether it boils away.

# The smelter

The smelter is the bulk route from ore to metal. A crucible will take raw ore, but it has no slag tap and no draft:
it keeps a third of the metal, the rest is dross, and the ore's sulfur stays in the melt. The smelter gets all the
metal, runs the rock off as slag, vents the sulfur, and holds far more.

All numbers are placeholders until the balance pass.

## Building it

| Recipe | Makes |
| --- | --- |
| clay ball + sand (shapeless) | 2 unfired fire bricks |
| unfired fire brick in a furnace | fire brick |
| 4 fire bricks (2x2) | fire bricks block |
| 7 fire bricks around a clay ball (open top) | smelter base |

The smelter base is one corner of a two-by-two square. Place it with its taps facing you, complete the square with
three fire brick blocks (behind it and to either side), then add one to five two-by-two layers of fire bricks on top.
Use an empty hand on the base to read it; it says so if the shaft isn't complete.

| Layers | Holds | Fuel | Full blast |
| --- | --- | --- | --- |
| 1 | 16 ingots | 16 charcoal | about 1,100 C |
| 2 | 32 | 32 | 1,200 C |
| 3 | 48 | 48 | 1,300 C |
| 4 | 64 | 64 | 1,400 C |
| 5 | 80 | 80 | 1,550 C |

Leave the top open to the sky. Under a roof the smoke fills whatever room the top opens into: slowly in a big hall,
within seconds in a closet. Thin smoke is a warning, thick smoke poisons whoever stands in it, and it clears once
there is a way out. A space of more than about 600 air blocks counts as the open air.

## Running it

1. Charge it: toss charcoal (or coal) and ore onto the top of the shaft, feed it with a hopper, or use them on the base. Ingots, cakes, old
   tools and metal-bearing slag go in too. Charcoal and coal are only ever fuel: they lie in the fuel bed and burn,
   whichever way they went in. Iron resting in that bed soaks up carbon from it (see below); no other metal does.
   The smelter's screen shows the fuel bed as its own gauge and says so.
2. Light the base with flint and steel. On its own it idles at 700 to 900 C, which melts nothing useful.
3. Set a bellows against the tuyere and pump. The tuyere is in the base corner's outer side, away from the shaft; a
   smelter takes one bellows, and one set anywhere else says "Set it against the smelter's tuyere". A taller shaft burns more
   fuel: five layers at full blast go through about seven charcoal a minute.
4. The base has two taps, each with a clay plug. Sneak-use the upper half of the base with an empty hand to open the
   slag tap: the slag runs out onto the ground in front and the tap plugs itself when it is gone. The pieces that
   carried metal off give it back when they are charged again.
5. Then put a crucible or a mould in front and sneak-use the lower half to open the metal tap. The metal runs out at
   twenty-four nuggets a second. The tap plugs itself when what is in front is full; sneak-use again to plug it by hand.

Consequences rather than refusals:

- Tap the metal with slag still in the shaft and some of it follows the metal (dross in the crucible, inclusions in a mould).
- Open the tap with nothing in front and the metal runs out on the ground as cakes.
- Coal works as fuel, but about a third of its sulfur ends up in iron.

## Iron

The metal sits in the fuel, so iron soaks up carbon as it heats (above about 900 C), which is what lets it melt well
below pure iron's 1,538 C. It always leaves the smelter as cast iron, saturated with carbon. Tap it into a crucible on
a hearth and blow it with a bellows to fine it down to steel (see [steel.md](steel.md)), or cast it as it is: hard,
brittle, and it cracks under the hammer.

A crucible off the heat stays pourable for a while (about 20 s for a small one, 30 s for a full block crucible, more
if the metal went in well above its melting point), so tapped metal can be poured before it sets. Standing the
crucible on a lit hearth in front of the taps keeps it molten.

## Hopper feed

A hopper standing over the top of the shaft and pointing down feeds it, one item at a time. It covers only a
quarter of the top, so the smoke still gets out. Cover all four and the smoke comes back out around the base.

## The lining

The lining burns away while the furnace is above 1,000 C: about two hours of running at copper heat, about half an
hour at full iron heat. Reading the base tells you when it is worn or cracked, and a cracked lining smokes at the
base. Use a clay ball on the base to patch a tenth of it. A breached lining leaks molten metal onto the ground.

## Running too hot

Pump only as hard as the charge needs. More than about 150 C over the metal's melting point, metal burns into the
slag (about 5% a minute at 300 C over), and iron above 1,400 C picks up silicon, which makes it brittle. Fuel and
lining go faster as well. Reading the base says when it is running hotter than it needs to.

## Not in yet

The dragon egg.

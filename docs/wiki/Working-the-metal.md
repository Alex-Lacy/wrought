# Working the metal

How you treat a metal often matters more than what's in it. These are the levers, all real, and all
modelled in the simulator.

## Steel: quench and temper

Steel is iron with roughly 0.2 to 1.5% carbon. Above about 727 to 900 C (depending on carbon) it turns
into a form that holds carbon (austenite). What happens as it cools decides everything.

| Treatment | What forms | Example: 0.8% carbon steel |
|---|---|---|
| Slow cool (left in the forge or ashes) | Ferrite and pearlite, soft | about 265 HV, easy to file and shape |
| Quench in brine or water | Martensite, glass-hard | about 850 HV, chips and snaps |
| Quench, then temper to straw (about 220 C) | Tempered martensite | about 615 HV, edge tools |
| Quench, then temper to blue (about 300 C) | Tougher tempered martensite | about 525 HV, springs and swords |

Untempered high-carbon steel counts as too brittle for a tool. Tempering is not optional. Most of the
hardness loss happens in the first gentle temper: high-carbon steel drops about a quarter by 200 C
(handbook: 1095 steel goes from about 66 to 58 HRC), then softens slowly until about 450 C.

### Quench media

Harsher quenches harden deeper but risk cracks.

| Medium | Severity | Notes |
|---|---|---|
| Dark water, brightwater (Dark Torch) | 3 | Harshest. Dark water blades hit harder in the dark; brightwater blades hit harder in the light and glow faintly |
| Brine | 2 | Water in an ocean or beach biome. Hardens plain carbon steel best of the real liquids; most cracking risk |
| Water | 1 | Water or a water cauldron |
| Honey | 0.5 | A honey block |
| Tallow | 0.3 | A cauldron of tallow. Needs manganese, nickel or chromium in the steel to fully harden thicker pieces |
| Air | 0.02 | Only hardens highly alloyed steel |

### Thickness and hardenability

A thick piece cools too slowly in the middle to harden. Manganese, chromium, nickel and silicon
raise **hardenability**, so a thicker piece or a gentler quench still hardens. Plain steel from very
clean iron (no manganese) only hardens in thin edges, which is historically accurate.

### Temper colours

Polish the steel and reheat it gently. The oxide film shows the temperature:

| Colour | About | Use |
|---|---|---|
| Faint straw | 200 C | Razors, files |
| Straw | 220 C | Knives, chisels, drill bits |
| Dark straw | 240 C | Punches, axes |
| Brown | 255 C | Hammer faces |
| Purple | 270 C | Cold chisels |
| Dark blue | 290 C | Swords, springs |
| Light blue | 310 C | Springs, saws |
| Grey | 340 C+ | Over-tempered, soft |

## Copper, gold and silver: hammer it cold

These metals don't harden by quenching. Their lever is **cold hammering** (work hardening), which
roughly doubles to triples hardness. Copper goes from 45 to about 115 HV, and arsenical copper
from 66 to about 140. Heating them again (annealing) softens them right back, so you shape them
hot or soft and hammer the edge cold last. That's how Bronze Age edges were made.

## Cast iron: pour only

Above about 2.1% carbon, iron becomes cast iron. It melts at a much lower temperature (about 1150 C),
so it pours well, but it **cannot be forged**. With plenty of silicon (sand) it goes grey: softer,
machinable, fine for anvils and pots. With little silicon it goes white: very hard but shatters.

## Flaws to watch for

| Flaw | Cause | Effect |
|---|---|---|
| Hot short | Sulfur without enough manganese (coal), or copper over about 0.3% | Cracks while forging hot |
| Cold short | Phosphorus (bog iron) | Brittle in the cold |
| High silicon | Too much sand in steel | Brittle |
| Too much arsenic | Over about 8% in copper | Brittle compound forms |
| Overheating | Holding too long too hot | Coarse grain, burnt carbon (planned) |

## Folding and forge welding (planned)

Folding evens out the metal and squeezes out slag, but each fold burns off a little carbon and loses
some metal to scale. This is not in the simulator yet.

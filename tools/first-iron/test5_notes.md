# Technical test 5: the rule against the four reference smelts

The four whole-smelt references are those of `hearth_smelt_fixtures.json` (the old per-tick hearth model). The rule
was run at their conditions (sorted pieces with 0.6 of the gangue removed, 1,260 C, 6 pieces).

| Smelt | Reference | Rule | Verdict |
|---|---|---|---|
| Bog iron, roasted | Yield 76%. Slag Fe 48.4%, Si 12.4%. Bloom P 0.35% | At 2 charcoal per ore: yield 80%. Slag Fe 46.9%, Si 13.2%. Bloom P 1.02% | Yield and slag agree. Phosphorus differs: the rule sends more of it to the metal. |
| Bog iron, raw | Yield 87%. Slag Fe 41.4%, Si 16.8%. Bloom P 0.89% | At 2: yield 75%, slag Fe 51.3%, Si 11.3%. At 2.5: yield 80%, slag Fe 47.7%, Si 13.2%. Bloom P 1.02% | Within the range charcoal per ore spans. |
| Oxide copper | Liquid copper, silica and lime silicate | Liquid copper 100% of the copper, silica and lime silicate | Agrees. |
| Sulfide copper, raw | Matte Cu 48.4% and an iron sponge of 1,460 g | All matte (Cu 35.6, S 29.2, Fe 35.2), no sponge | Differs. Off the stage 1 path: copper is refused by the bloomery. To be settled with the crucible in Milestone 3. |

The hard blast question (direction document): at a fixed gas, 1,350 C and a short time in the shaft gives less iron
and a much runnier slag; 1,150 C and a long time gives more iron, stiffer slag and more carbon. A real trade, but along
the same line as lean against rich, so stage 1 keeps one bellows pace.

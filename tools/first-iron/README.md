# First iron (Milestone 1, stage 1): reference files

Spec: "Wrought: First iron spec (Milestone 1, stage 1)" https://claude.ai/artifact/RRG9tGYGpJsHukFx9nByhn

| File | Holds |
|---|---|
| `bloomery_rule.py` | The smelt (spec section 9), ore traits, the roast step, the game mapping, the why line. |
| `bloomery_rule_fixtures.json` | 236 smelts: inputs, chemistry, game result, and the constants used (`numbers`). |
| `forge_metals.py` | Spec section 11: working table per metal kind, the hot-short blow, durability, `bloom_of`. Needs `forge_rule.py` (in `../anvil/`) beside it. |
| `forge_metals_fixtures.json` | Retired with the metal kinds. The anvil's reference since First iron stage A is `anvil_m1_rule.py`, `worth_rule.py` and `forge_bot.py` (spec folder `first-iron-whole/reference/`); the mod's copies of their outputs are `src/test/resources/anvil_m1_fixtures.json` and `src/main/resources/wrought/forge_bot_out.txt`. |
| `code-brief.md` | The hand-over to the Code thread. |
| `test4.py` | The random-charge test (Python side of technical test 4). |
| `test4_results.txt` | Its output. |
| `test5_notes.md` | Technical test 5: the rule against the four reference smelts. |

## Running

Needs Python 3 with numpy and scipy, and the existing chemistry reference (`hearth/`, `smelting/`, `roasting/`,
`ore-types/` under `/mnt/project-files/wrought/`).

    OMP_NUM_THREADS=1 python3 bloomery_rule.py [path to the wrought reference folder]

writes `bloomery_rule_fixtures.json` beside itself and prints one line per case (about two minutes on 4 cores).

    python3 forge_metals.py          # self-test, writes forge_metals_fixtures.json
    python3 test4.py 600 iron 2000   # 600 random iron-ore charges, seeds 2000 to 2599 (about 15 minutes)

The reference folder path inside `test4.py` is set on its line 4.

## Notes for the Java

- Every solve is scaled to 20 moles first (`SOLVE_MOL`): the solver's tolerances are absolute, and small charges
  failed to converge without this.
- This Python reference uses 20 starting points for the open solve (`LADDER[0]`) and for the closed carbon solve
  (`CARBON_STARTS`). With 4 it had not finished converging on small phases: phosphorus in a lean bog iron bloom
  stopped at 0.25% where 20 and 32 starts, and the Java from any number of starts, give 0.49% (spec section 18).
  The Java solver is called with 4.
- Elements the solver cannot place (`unmodelled`) go to the slag.
- Viscosity is infinite when there is no liquid slag; the slag-share lookup then takes the last row.
- `feo_pct` in the fixtures is the iron oxide of the solve's own melt plus its grit, without the unreacted ore.
  It drives the carbon step and the pale slag. `slag_pct` is the whole slag block, for the log.
- `why` is a list of one or two keys. The game adds `no_pit` after `sulfur` when the slag had nowhere to run.
- `roasts_to_finish` is how many 30-second steps the campfire gives the piece; 0 means it is refused.

## Changes after the panel's review of build 1 (18 Dec, evening)

Three rule changes, all in `bloomery_rule.py` and the new fixtures (236 cases). Details and the full change list for
the build are in `design/03-build-1-review.md`.

- Scrap counts in the charcoal ratio: `SCRAP_PIECE_G` (60 g) of scrap metal is one piece.
- A slag is pale when the whole block's iron oxide (`feo_bulk` in the fixtures' `chem`) is under 25%, not the melt's.
  `feo_pct` (the melt) still drives the carbon step.
- Why lines: `ran` whenever no bloom is left and iron ran; new key `lean_flux` replaces `lean` (and suppresses
  `stiff_slag`) when the slag is also stiff or the metal is already steel.
- The four old scrap cases are replaced by six (`scrap_*_6`, `scrap_half_iron_hematite_9`, `scrap_iron_bog_4_lean`,
  `scrap_fifteen_hematite_7`).

## The Java random-charge run (technical test 4, Java side)

`random_charges.py` writes the charges `test4.py` draws, without solving them, so the Java run smelts the same
charges from the same generator. The run itself is the JUnit test `wrought.bloomery.RandomChargeRun`, which only
runs when it is given a charges file:

    python3 tools/first-iron/random_charges.py iron 10000 0 > build/charges_iron.json
    ./gradlew test --tests wrought.bloomery.RandomChargeRun -Dwrought.randomCharges=build/charges_iron.json

    python3 tools/first-iron/random_charges.py all 2000 100000 > build/charges_all.json
    ./gradlew test --tests wrought.bloomery.RandomChargeRun -Dwrought.randomCharges=build/charges_all.json

The report is written to `build/reports/random_charges_<pool>.txt`. The pass marks of spec section 17 are asserted
for the iron pool; the run over all ore types is reported and not judged.

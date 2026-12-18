# First iron (Milestone 1, stage 1): reference files

Spec: "Wrought: First iron spec (Milestone 1, stage 1)" https://claude.ai/artifact/RRG9tGYGpJsHukFx9nByhn

| File | Holds |
|---|---|
| `bloomery_rule.py` | The smelt (spec section 9), ore traits, the roast step, the game mapping, the why line. |
| `bloomery_rule_fixtures.json` | 234 smelts: inputs, chemistry, game result, and the constants used (`numbers`). |
| `forge_metals.py` | Spec section 11: working table per metal kind, the hot-short blow, durability, `bloom_of`. Needs `forge_rule.py` (in `../anvil/`) beside it. |
| `forge_metals_fixtures.json` | 24 cases, 496 steps. |
| `code-brief.md` | The hand-over to the Code thread. |
| `test4.py` | The random-charge test (Python side of technical test 4). |
| `test4_results.txt` | Its output. |
| `test5_notes.md` | Technical test 5: the rule against the four reference smelts. |

## Running

Needs Python 3 with numpy and scipy, and the existing chemistry reference (`hearth/`, `smelting/`, `roasting/`,
`ore-types/` under `/mnt/project-files/wrought/`).

    OMP_NUM_THREADS=1 python3 bloomery_rule.py [path to the wrought reference folder]

writes `bloomery_rule_fixtures.json` beside itself and prints one line per case (about a minute on 4 cores).

    python3 forge_metals.py          # self-test, writes forge_metals_fixtures.json
    python3 test4.py 600 iron 2000   # 600 random iron-ore charges, seeds 2000 to 2599 (about 15 minutes)

The reference folder path inside `test4.py` is set on its line 4.

## Notes for the Java

- Every solve is scaled to 20 moles first (`SOLVE_MOL`): the solver's tolerances are absolute, and small charges
  failed to converge without this.
- The open solve uses 4 starting points (`LADDER[0]`), the closed carbon solve 4 (`CARBON_STARTS`). With 2, sulfide
  charges sometimes stopped in a worse answer.
- Elements the solver cannot place (`unmodelled`) go to the slag.
- Viscosity is infinite when there is no liquid slag; the slag-share lookup then takes the last row.
- `feo_pct` in the fixtures is the iron oxide of the solve's own melt plus its grit, without the unreacted ore.
  It drives the carbon step and the pale slag. `slag_pct` is the whole slag block, for the log.
- `why` is a list of one or two keys. The game adds `no_pit` after `sulfur` when the slag had nowhere to run.
- `roasts_to_finish` is how many 30-second steps the campfire gives the piece; 0 means it is refused.

# Wrought: burn feel-check, reference files

Kept by Wrought: Design. Read `/mnt/project-files/wrought/principles.md` first. The spec is the Claude Doc
"Wrought: burn feel-check spec" (https://claude.ai/artifact/7QQUiGM63WqdNKrywB94Jz); `spec.md` beside this file is a copy.

| File | What it is |
|---|---|
| `spec.md` | A copy of the spec (the Claude Doc is the master). |
| `burn_rule.py` | The live burn, as a reference. Numbers at the top (Balance owns them). `python3 burn_rule.py` rewrites the fixtures and prints one line per case. |
| `hematite_table.json` | The whole-charge rule (`first-iron/bloomery_rule.py`, unchanged) run for 6 clean hematite with 6 to 27 charcoal: 22 rows, per piece. The burn reads four columns: `c`, `bloom_g` + `cast_g` (iron won), `carbon_in` (the carbon that fire gives), `slag_g`. |
| `table.py` | Makes that table from the whole-charge rule. The game makes the same table for any ore type and roast count from the Java rule, when first needed, and caches it. |
| `burn_rule_fixtures.json` | `numbers`, `bed_knots`, the `table` used, `worth` (label, spark level, hardness, mining level, uses, speed and the anvil's working table at 28 carbon values) and 40 `cases`. |
| `sweep4.py`, `sweep4_out.txt` | The lever sweep: 200 burns per row with uneven charcoal, by a player who reads the signs, by one who counts, and (part B4) by one who does only what the hints say. Part B5 is the shimmer on a held flame. |
| `beat.py`, `beat_out.txt` | When each sign first shows, over 200 burns: the timings behind the spec's beat sheet. |
| `cases_out.txt` | One line per fixture case, then the scrap check and the cases that reach a stall. The time shown is the last sample, not the pull. |
| `draft1/` to `draft6/` | Earlier drafts' rule and spec, kept for the record. Do not build from them. |

## How a case is replayed

Each case has `events`: `[step, action]` in the order the furnace took them. Actions: `["C", worth]` charcoal,
`"O"` ore, `["S", units, carbon, slag units]` scrap, `"light"`, `"tap"`, `"pull"`. The two charcoal before `light` are
loaded cold. To replay: before taking step number k + 1, apply every event whose step is k, in order, then call
`step()`. Keep stepping until the burn is dead. `samples` holds `read()` after every
fourth step (each whole second), `result` holds `result()` at the end.

The stepper is plain arithmetic in a fixed order. For the Java port: doubles, the statement order of `step()` as
written, time kept as whole step counts, and rounding only where the reference calls `r2()` and `half_up()`
(`Math.floor(x + 0.5)`, never `Math.round` on a negative or `Math.rint`). Compare `c`, `bed`, `carbon` and `pool` to
within 0.006 of the printed value and every whole number and flag exactly. The Java table for clean hematite should
match `hematite_table.json` to within 2% on the four columns; the fixture test feeds the stepper the reference table.

## The rule in one paragraph

The fire has one number the player steers: the charcoal bed. A fed charcoal adds its worth (1, give or take a
quarter) over 1.5 s. The blast burns the bed away (time constant 30 s). Each piece of ore or scrap takes 1 out of it
over 6 s. The bed sets the fire's richness c, the whole-charge rule's charcoal per ore, along `BED_KNOTS`: under 1.5
pieces starved, to 3.5 iron, to 5.5 steel, over that too rich. The flame shows c, 2.5 s behind. Each ore piece gives
up iron and slag over 16 s at whatever c the fire has at that moment. New iron comes in at the carbon that fire
gives. The bloom's carbon then follows the fire's: up with a 10 s constant scaled by how empty the slag pool is (none
at all from 35 g, the slag line's half mark), down with an 8 s constant. Over 1.5% carbon the bloom melts and iron runs out of it.
Slag pools and is tapped; a full pool drowns the fire, which then takes nothing until it is tapped. One bloom per
burn, 126 units at most: ore is taken while the bloom, with the iron still coming, is short of the notch (85 units).

This is draft 7 (19 Dec), after two cold plays of Code's build (`cold-play-report.md`, `cold-play-report-2.md`). AL has answered the six open choices (spec section 1): the burn is played in the world with
no screen. A tool's worth comes from hardness and toughness, worked out from the metal's makeup (spec section 5, and
the `worth` block of `burn_rule.py`): mining level by hardness steps, uses and speed on smooth curves. This is the old
mod's rule (`metal/Steel.java` and `forge/ToolStats.java` at commit b03db33, before the clean slate), less its copper
level: in Minecraft 26.3 a copper pick mines what a stone pick mines, so `mining_level` is `stone`, `iron` or `diamond`.

Since draft 4 the burn itself has not changed: every draft 4 case replays to the same bloom. What changed is two flags
in `read()` and the hints that hang on them (spec section 8), and the speed power (0.26, from Balance).

- `rising` is the bloom's shimmer. It no longer tests the climb of the moment. It shows new ground: step 9 of `step()`
  keeps a mark under the carbon (`RISE_GAIN`, `RISE_HOLD_STEPS`, `RISE_SLACK`).
- `stalled` is new: a grown bloom whose flame has reached white tips and which has then gone `STALL_STEPS` without
  shimmering. It starts one hint and is not sent to the client.
- `dying` is the dying-fire line. `result()` gives `nuggets`.

A case is replayed until the burn is dead: events after that are not in the fixtures.

Draft 6 changed three things in the reference, all in `burn_rule.py`: `feed()` takes ore while
`half_up(units_coming()) < PICK_MARK` (it used to test room against `BLOOM_CAP` in the fire of the moment);
`BLOOM_CAP` is 126; `label()` has a fifth name, brittle steel, from `LABEL_BRITTLE`. One new case,
`short_takes_fourth_ore`. Every draft 5 case replays to the same samples except `melting_cooled_with_ore` (more room)
and the `label` of `rich_hold_48`.

Draft 7 changed two numbers: `GUTTER_STEPS` is 40 (a guttering fire lives 10 s), and `SLAG_WARN_G` (17.5) is new and
is read only by the game's slag warning, not by `step()`. Against draft 6, the cases that burn out run 4 s longer
(`sound_left_to_die`, `charcoal_only`, `bellows_never_fed`) and `ore_first` now lives to be pulled.

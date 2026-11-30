# Wrought alloy simulator (prototype)

A Python prototype of the metal simulation for Wrought. Whatever goes into the crucible, it works out
which phases form, how hard the metal is as cast, cold-hammered and heat-treated, how tough it is,
what flaws it has, its colour, and a provisional tool tier. There are no fixed alloy recipes and no
"majority metal" rule. Results come from a simplified real phase calculation (CALPHAD style) plus
standard metallurgy formulas, and are checked against real phase diagrams and handbook hardness values.

Nothing here is game code. It's the reference that a Java version in the mod would be checked against.

## Try a mix

    pip install pycalphad          # only needed for extract_reference_data.py and validate_steel.py
    python3 alloy.py CU=97.5 AS=2.5
    python3 alloy.py FE=98.9 C=0.8 MN=0.3 quench=brine temper=220

Values are weight percents. Quench media: `brine`, `water`, `oil`, `air`, and placeholders for Dark Torch's
`dark_water` and `brightwater`. `thickness` is the edge thickness in inches (default 0.15).

## How it works

1. **Phase solver** (`solver.py`). It finds the lowest Gibbs energy split of the metallic elements into
   liquid, fcc, bcc and hcp solutions, pure dross solids (silicon, arsenic) and compounds (Cu3As).
   This is the standard CALPHAD solution model: pure-element energies, ideal mixing, and
   Redlich-Kister pair terms.
2. **Pair data** (`pairs.py`). Each element pair uses, in order of trust:
   - **assessed:** open CALPHAD databases bundled with pycalphad (gold-copper, iron-chromium,
     iron-titanium, chromium-nickel, copper-nickel solids, and others);
   - **literature:** published assessments typed in by hand (silver-copper, silver-gold,
     copper-iron, iron-nickel, iron-manganese);
   - **fitted:** two pairs fitted to known diagram points (iron-silicon, copper-arsenic);
   - **estimate:** the Miedema model plus an elastic size-mismatch term, for everything else.

   Pure-element energies are the SGTE unary data from those databases. Silver and arsenic use small
   hand models.
3. **Iron-carbon** (`steel.py`). Carbon, phosphorus and sulfur go into the iron-rich phases, since
   copper, gold and silver dissolve essentially none. The steel model covers:
   - critical temperatures (Andrews, plus a binary fit to the open Fe-C database);
   - liquidus;
   - slow-cooled ferrite, pearlite and cementite;
   - grey vs white cast iron;
   - Grossmann hardenability against quench medium and thickness;
   - martensite hardness (Maynier form);
   - Hollomon-Jaffe tempering and temper colours;
   - hot shortness (sulfur, copper), cold shortness (phosphorus) and high-silicon brittleness.
4. **Properties** (`alloy.py`). Non-iron solid solutions use Labusch-type solid-solution strengthening.
   Size misfit is why gold-copper is hard and gold-silver (electrum) is soft. That rule has one
   constant, calibrated on gold-copper 50 at%. Phases combine by weight fraction, and a large brittle
   share makes the whole piece brittle.

Speed: one six-element equilibrium takes about 0.2 to 0.5 s in plain Python with several restarts.
A Java version only runs it on a pour or a temperature change, with a warm start from the last
result, so it should take milliseconds.

## Results

| Check | Result | File |
|---|---|---|
| Phase diagram facts (melting points, iron allotropes, eutectics, solubilities, immiscibility, austenite and ferrite stabilisers) | 32 of 32 pass; 2 of them were used for fitting | `results/phase_checks.md` |
| Iron-carbon phases vs full CALPHAD calculation with the open Fe-C database | 42 of 42 points agree | `results/steel_checks.md` |
| Steel hardness vs handbook (normalized, quenched, tempered, cast irons) | 12 of 12 in range; 3 constants were tuned on this set | `results/steel_checks.md` |
| Whole pipeline vs real alloys (copper, gold, silver, 18k gold, electrum, sterling, cupronickel, arsenical copper, steels, cast iron) | 13 of 14 in range; cupronickel predicts 65 HV vs 75 to 95 real | `results/alloy_checks.md` |
| Wrought examples (regional ores, mistakes, stretched iron) | see file | `results/examples.md` |

## Known limits

- **Ordering and intermetallics are mostly missing.** Cu3Au and CuAu ordering (age hardening of
  gold-copper), iron-chromium sigma, iron-silicon B2 ordering, and titanium and nickel intermetallics
  are not modelled. Only Cu3As is. This matters for titanium and high-alloy mixes.
- **Estimated pairs are rough.** Miedema estimates are known to be good to tens of kJ, so pairs like
  gold-iron or silver-titanium should be treated as placeholders until checked.
- **Some numbers come from memory.** Hand-entered literature parameters and handbook ranges were typed
  from memory. Each one is exercised by a check, but the checks use the same memory for the real values.
- **Cupronickel is too soft.** Solid-solution strengthening uses size misfit only, with no modulus
  misfit, so it under-predicts this alloy.
- **Some fits are approximate.** The Cu-As eutectic is not reproduced. Fe dissolved in Cu comes out
  low (1.9 at% vs 3 to 4).
- **Steel model limits.** Bainite, retained austenite and grain size are only approximated, and the
  300 C temper on high-carbon steel reads about 15% hard.
- **Tiers are placeholders.** The tier thresholds (stone 90 HV, iron 170 HV, diamond 550 HV) are
  placeholders for design step 11.

## Files

- `extract_reference_data.py`: pulls unary and pair data from the open databases into `data/`
- `elements.py`, `pairs.py`: element data, compounds, and pair parameters with their sources
- `solver.py`: the phase solver
- `steel.py`: the iron-carbon model
- `alloy.py`: the pipeline and command line
- `validate_phases.py`, `validate_steel.py`, `validate_alloys.py`: the checks; they write `results/`

The open databases are COST 507, the MatCalc steel subset (ODbL), and published Calphad assessments,
as bundled in pycalphad's test data. Any numbers that ship in the mod need their licences checked first.

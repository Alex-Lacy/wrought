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
   - **literature:** published assessments checked against open TDB files (silver-copper from SSOL2,
     copper-iron from COST507R, iron-nickel, iron-manganese, iron-silicon from Lacaze and Sundman,
     silver-gold);
   - **fitted:** copper-arsenic only, fitted to known diagram points (no open assessment exists);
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
4. **Properties** (`alloy.py`). Game additives count as inclusions: toughness is multiplied by
   (0.002 / (0.002 + f))^(1/6) for inclusion volume fraction f (Hahn and Rosenfield, 1975). Non-iron solid solutions use Labusch-type solid-solution strengthening.
   Size misfit is why gold-copper is hard and gold-silver (electrum) is soft. That rule has one
   Size and shear-modulus misfit both count; the two constants are calibrated on gold-copper 50 at% and
   cupronickel 70/30. Phases combine by weight fraction, and a large brittle
   share makes the whole piece brittle.

Speed: one six-element equilibrium takes about 0.2 to 0.5 s in plain Python with several restarts.
A Java version only runs it on a pour or a temperature change, with a warm start from the last
result, so it should take milliseconds.

## Results

| Check | Result | File |
|---|---|---|
| Phase diagram facts (melting points, iron allotropes, eutectics, solubilities, immiscibility, austenite and ferrite stabilisers) | 32 of 32 pass; 1 was used for fitting | `results/phase_checks.md` |
| Iron-carbon phases vs full CALPHAD calculation with the open Fe-C database | 42 of 42 points agree | `results/steel_checks.md` |
| Steel hardness vs handbook (normalized, quenched, tempered, cast irons) | 14 of 14 in range; 4 constants were tuned on this set | `results/steel_checks.md` |
| Whole pipeline vs real alloys (copper, gold, silver, 18k gold, electrum, sterling, cupronickel, arsenical copper, steels, cast iron) | 14 of 14 in range; 5 rows were used for calibration | `results/alloy_checks.md` |
| Wrought examples (regional ores, mistakes, stretched iron) | see file | `results/examples.md` |

## Known limits

- **Ordering and intermetallics are mostly missing.** Cu3Au and CuAu ordering (age hardening of
  gold-copper), iron-chromium sigma, iron-silicon B2 ordering, and titanium and nickel intermetallics
  are not modelled. Only Cu3As is. This matters for titanium and high-alloy mixes.
- **Estimated pairs are rough.** Miedema estimates are known to be good to tens of kJ, so pairs like
  gold-iron or silver-titanium should be treated as placeholders until checked.
- **Sources.** Pair parameters and hardness targets are now checked against open sources, listed in
  `docs/wiki/Sources.md`. Cu in austenite (7 to 9 at% near 1092 C) is still from memory.
- **Magnetism is missing.** Magnetic terms for iron are not modelled, so the iron-silicon gamma loop
  closes near 3 at% Si instead of about 4.
- **Some fits are approximate.** The Cu-As eutectic is not reproduced. No hardness data was found for
  electrum, shakudo, tumbaga or cold-worked arsenical copper.
- **Steel model limits.** Bainite, retained austenite and grain size are only approximated. The fast
  early drop when tempering high-carbon steel is a fitted term.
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

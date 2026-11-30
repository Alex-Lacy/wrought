# Sources

Where the simulator's numbers come from. Open data only; any numbers shipped in the mod need their
licences checked first.

## Phase data (how elements mix)

| Pair | Source |
|---|---|
| Gold-copper, iron-chromium, iron-titanium, chromium-nickel, chromium-titanium, chromium-vanadium, copper-nickel solids, manganese-titanium | Open CALPHAD databases bundled with pycalphad (COST 507, MatCalc steel subset, published assessments) |
| Silver-copper | SGTE SSOL2 (open Ag-Cu file) |
| Copper-iron | Ansara and Jansson, in OpenCalphad's COST507R |
| Iron-nickel | Lee (1993) liquid; open steel database solids (magnetic part not modelled) |
| Iron-manganese | Huang (1989) |
| Iron-silicon | Lacaze and Sundman (1991), disordered part only |
| Silver-gold | Hassam et al. |
| Copper-arsenic | Fitted by hand to As solubility of 6.8 at% at 685 C and Cu3As melting at 827 C (no open assessment found) |
| Everything else | Miedema estimate plus size mismatch; treat as placeholder |

Diagram facts used in the checks: the himikatus.ru phase diagram collection (Cu-As, Cu-Fe, Ag-Au, Au-Fe),
NIST (Ag-Cu, Au-Cu).

## Hardness

| Material | Value | Source |
|---|---|---|
| Copper | 40 to 65 HV soft, 90 to 110+ HV hard | Aurubis Cu-ETP datasheets |
| Fine gold, fine silver | 20 and 22 HV | Grimwade, *Introduction to Precious Metals* |
| 18k yellow gold | 120 to 150 HV | Grimwade; Cooksongold datasheet |
| Sterling silver | 56 to 70 HV | Grimwade; Ganoksin |
| Cupronickel 70/30 | 80 to 125 HV | Matthey datasheet |
| Arsenical copper | 53 HV at 2% As, 62 at 3.5%, about 72 at 7% | Lechtman (1996) |
| Carbon steels (1020, 1045, 1080, 1095) | normalized, quenched and tempered values | Engineers Edge, voestalpine 1045 datasheet, compraco 1080/1095 (HRC/HB converted) |
| Grey cast iron | 125 to 280 HV across grades | SAE J431 |
| White cast iron | 440 to 475 HV | standard references |
| Wrought iron | 100 to 150 HV (phosphoric 150 to 200) | Historic England iron research report |
| Meteoric iron (kamacite) | 160 to 244 HV | Wikipedia, kamacite |

## Not found yet

- Hardness of electrum, shakudo, tumbaga and cold-worked arsenical copper (the model's numbers are predictions)
- Open phase assessments for gold-iron, copper-arsenic and silver-iron
- Larger databases (NIMS CPDDB) need a login

13 of 14 real alloys in range. 'Calibration' rows were used to set a constant, so only 'prediction' rows test the model.

| Alloy | Model HV | Real HV | Result | Type | Simulated structure |
|---|---|---|---|---|---|
| Copper, annealed | 45 | 40 to 50 | pass | prediction | FCC_A1 100% (CU 100.0) |
| Copper, cold-hammered | 113 | 100 to 125 | pass | calibration | FCC_A1 100% (CU 100.0) |
| Gold, annealed | 25 | 20 to 30 | pass | prediction | FCC_A1 100% (AU 100.0) |
| Silver, annealed | 26 | 22 to 30 | pass | prediction | FCC_A1 100% (AG 100.0) |
| Gold-copper 50 at% (disordered), annealed | 140 | 120 to 160 | pass | calibration | FCC_A1 100% (CU 50.0, AU 50.0) |
| 18k yellow gold (75 Au, 12.5 Ag, 12.5 Cu), annealed | 143 | 120 to 160 | pass | prediction | FCC_A1 100% (AU 54.9, CU 28.4, AG 16.7) |
| Electrum, 50 at% gold-silver, annealed | 26 | 25 to 40 | pass | prediction | FCC_A1 100% (AU 50.0, AG 50.0) |
| Sterling silver (92.5 Ag 7.5 Cu), annealed | 61 | 55 to 75 | pass | prediction | FCC_A1 91% (AG 96.1, CU 3.9) + FCC_A1 9% (CU 99.1, AG 0.9) |
| Cupronickel 70/30, annealed | 65 | 75 to 95 | FAIL | prediction | FCC_A1 100% (CU 68.3, NI 31.7) |
| Arsenical copper 2% As, annealed | 63 | 50 to 75 | pass | prediction | FCC_A1 100% (CU 98.3, AS 1.7) |
| Arsenical copper 2% As, cold-hammered | 138 | 130 to 180 | pass | prediction | FCC_A1 100% (CU 98.3, AS 1.7) |
| 1045 steel, water quenched | 666 | 580 to 700 | pass | prediction | BCC_A2 100% (FE 99.1, MN 0.8) |
| 1095 steel, quenched + tempered 200 C | 809 | 700 to 830 | pass | calibration | BCC_A2 100% (FE 99.5, MN 0.4, SI 0.1) |
| Grey cast iron | 200 | 160 to 260 | pass | prediction | BCC_A2 100% (FE 95.6, SI 4.4) |

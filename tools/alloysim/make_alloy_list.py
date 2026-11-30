"""Generate the wiki's alloy list from the simulator, so the table stays in sync with the model.
Writes ../../docs/wiki/Alloys.md.  Run: python3 make_alloy_list.py"""
import os, warnings
warnings.filterwarnings("ignore")
import alloy

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "..", "docs", "wiki", "Alloys.md")

# name, guidebook family, wt%, best treatment (kwargs), how to make it, notes
ALLOYS = [
    ("Pure gold", "Precious", {"AU": 100}, None, "Furnace-smelted gold.", "Soft. Decorative, inlays."),
    ("Pure silver", "Precious", {"AG": 100}, None, "Silver recovered by salt cementation.", "Soft. Anti-undead."),
    ("Electrum", "Precious", {"AU": 75, "AG": 25}, None, "Jagged peaks gold as dug.", "Pale gold. Soft, anti-undead in proportion to silver."),
    ("Pure copper", "Copper", {"CU": 100}, None, "Furnace-smelted copper.", "Vanilla copper tool level when hammered."),
    ("Sterling silver", "Precious", {"AG": 92.5, "CU": 7.5}, None, "Silver with a little copper.", "Harder silver; keeps most of silver's anti-undead."),
    ("Shibuichi", "Copper", {"CU": 75, "AG": 25}, None, "Copper with a quarter silver.", "Silver-grey patina, Japanese fittings."),
    ("Shakudo", "Copper", {"CU": 96, "AU": 4}, None, "Copper with a little gold.", "Blue-black patina, fittings and inlays."),
    ("Arsenical copper", "Copper", {"CU": 97.5, "AS": 2.5}, None, "Stony peaks copper as dug.", "The first bronze. Too much arsenic (over about 8%) turns brittle."),
    ("Rose gold", "Precious", {"AU": 75, "CU": 25}, None, "Gold with a quarter copper.", "Warm pink."),
    ("18k yellow gold", "Precious", {"AU": 75, "AG": 12.5, "CU": 12.5}, None, "Gold, silver and copper.", ""),
    ("Red gold (copper-rich native gold)", "Precious", {"AU": 92, "CU": 8}, None, "Wooded badlands gold as dug.", ""),
    ("Tumbaga", "Copper", {"CU": 70, "AU": 30}, None, "Copper with about a third gold.", "Castable, gilds on the surface."),
    ("Wrought iron", "Iron", {"FE": 99.9, "C": 0.05}, {}, "Iron with almost no carbon.", "Tough, forge-welds easily, cannot harden."),
    ("Phosphoric iron", "Iron", {"FE": 99.5, "C": 0.1, "P": 0.4}, {}, "Bog iron, unrefined.", "Brittle in the cold; bright layer in pattern welding."),
    ("Mild steel", "Steel", {"FE": 99.4, "C": 0.2, "MN": 0.4}, {"quench": "water", "temper_c": 200}, "Iron plus a little charcoal.", "Barely hardens."),
    ("Medium steel", "Steel", {"FE": 98.9, "C": 0.45, "MN": 0.6}, {"quench": "water", "temper_c": 300}, "Iron plus charcoal to about 0.45% C.", "General tools, axes."),
    ("Spring steel", "Steel", {"FE": 98.5, "C": 0.6, "SI": 0.4, "MN": 0.5}, {"quench": "oil", "temper_c": 300}, "About 0.6% C with a little sand.", "Swords and springs: tempered blue."),
    ("Silicon spring steel", "Steel", {"FE": 97.1, "C": 0.6, "SI": 1.8, "MN": 0.5}, {"quench": "oil", "temper_c": 300}, "Spring steel with more sand.", "Tougher springs; too much silicon goes brittle."),
    ("Tool steel", "Steel", {"FE": 98.8, "C": 0.9, "MN": 0.3}, {"quench": "brine", "temper_c": 220}, "Clean iron plus charcoal to about 0.9% C.", "Edge tools: quench, then temper to straw."),
    ("Nickel steel (meteoric-style)", "Steel", {"FE": 93.9, "NI": 5.5, "C": 0.6}, {"quench": "oil", "temper_c": 250}, "Nickel-rich iron plus charcoal.", "Deeper hardening, tougher."),
    ("Manganese steel", "Steel", {"FE": 97.6, "C": 0.8, "MN": 1.6}, {"quench": "oil", "temper_c": 220}, "Iron with a manganese-rich signature.", "Hardens in oil, even in thick pieces."),
    ("Crucible (wootz-type) steel", "Steel", {"FE": 98.4, "C": 1.5, "MN": 0.05, "V": 0.05}, {"quench": "water", "temper_c": 220}, "High-carbon steel from a sealed crucible.", "Very hard edge; brittle unless worked carefully."),
    ("Grey cast iron", "Cast iron", {"FE": 94.4, "C": 3.4, "SI": 2.2}, None, "Too much carbon, plenty of sand.", "Cannot be forged; cast cookware, anvils, weights."),
    ("White cast iron", "Cast iron", {"FE": 96.4, "C": 3.0, "SI": 0.6}, None, "Too much carbon, little sand.", "Very hard but shatters."),
]

VANILLA = """
## Vanilla tool materials, real hardness

Rough real-world values, for comparing against the list above. They show why the game tiers can't
simply be real hardness: diamond is ten times harder than any steel.

| Vanilla material | Real material | Real HV (approx.) | Vanilla mining level | Vanilla durability |
|---|---|---|---|---|
| Wood | Hardwood | 3 to 7 (Brinell) | wood | 59 |
| Gold | Pure gold, hammered | 25 to 85 | wood | 32 |
| Stone | Flint or chert edge (mostly quartz) | about 1,000 to 1,200 | stone | 131 |
| Iron | Wrought iron to hardened steel | 100 to 800 | iron | 250 |
| Diamond | Diamond | about 7,000 to 10,000 | diamond | 1561 |
| Netherite | Fictional | none | diamond | 2031 |

Stone is the odd one: real flint is far harder than steel, but it is brittle and can't be resharpened
or hammered, which is why metal replaced it. Its toughness, not its hardness, is the limit.
"""

def row(name, fam, wt, best, how, note):
    base = alloy.analyse(wt)
    if best is None and not any("cast iron" in f for f in base["flaws"]):  # non-ferrous: best = cold-hammered edge
        as_made, top, treat = base["hv_annealed"], base["hv_worked"], "cold-hammered"
        tough = base["toughness"]
        tier = alloy.tier(top) if tough >= 0.3 else "too brittle"
    elif best == {} or any("cast iron" in f for f in base["flaws"]):
        cast = any("cast iron" in f for f in base["flaws"])
        as_made = base["hv_annealed"]
        top, treat = (as_made, "as cast (cannot be forged)") if cast else (base["hv_worked"], "hammered")
        tough = base["toughness"]
        tier = alloy.tier(top) if tough >= 0.3 else "too brittle"
    else:
        r = alloy.analyse(wt, **best)
        as_made, top = base["hv_annealed"], r["edge_hv"]
        treat = f"{best['quench']} quench, temper {best['temper_c']} C ({r.get('temper_colour', '')})"
        tough, tier = r["toughness"], r["tier"]
    flaws = "; ".join(base["flaws"])
    comp = ", ".join(f"{k.capitalize() if len(k) > 1 else k} {v:g}%" for k, v in sorted(wt.items(), key=lambda kv: -kv[1]))
    return dict(name=name, fam=fam, comp=comp, as_made=as_made, top=top, treat=treat, tough=tough, tier=tier,
                how=how, note=(note + (" Flaw: " + flaws if flaws else "")).strip(), melt=base["melting"])

rows = [row(*a) for a in ALLOYS]
rows.sort(key=lambda r: r["top"])
with open(OUT, "w") as fh:
    fh.write("# Alloys by hardness\n\n")
    fh.write("Generated by `tools/alloysim/make_alloy_list.py` from the simulator, so the numbers follow the model. "
             "Hardness is Vickers (HV). \"As made\" is slow-cooled or annealed. \"Best\" is the best treatment for a tool edge: "
             "cold-hammering for non-ferrous metals, quench and temper for steel. Tiers use placeholder thresholds "
             "(stone 90, iron 170, diamond 550 HV) until the balance pass. Names are guidebook names only; in game a metal "
             "is just its mix.\n\n")
    fh.write("Sorted by best hardness, softest first.\n\n")
    fh.write("| Alloy | Mix (wt%) | As made | Best | Best treatment | Toughness | Tier (placeholder) | Melts (C) |\n|---|---|---|---|---|---|---|---|\n")
    for r in rows:
        m = f"{r['melt'][0]} to {r['melt'][1]}" if r["melt"][0] else "?"
        fh.write(f"| {r['name']} | {r['comp']} | {r['as_made']} | {r['top']} | {r['treat']} | {r['tough']:.2f} | {r['tier']} | {m} |\n")
    fh.write("\n## How to make each, and notes\n\n")
    for r in rows:
        fh.write(f"- **{r['name']}** ({r['fam']}): {r['how']} {r['note']}\n")
    fh.write("\nToughness: 1.0 is tough like copper, under 0.3 is too brittle for a tool.\n")
    fh.write(VANILLA)
print(OUT)
for r in rows:
    print(f"{r['top']:5} {r['as_made']:5} {r['tier']:12} {r['name']}")

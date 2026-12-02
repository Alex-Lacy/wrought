# Wrought reference

Personal reference for Wrought's metallurgy. The numbers come from the alloy simulator in
`tools/alloysim`, which is checked against real phase diagrams and handbook hardness. Design
decisions live in the design doc; this wiki is the "what does the metal actually do" companion.

## Pages

- [Alloys by hardness](Alloys.md): every useful alloy, softest to hardest, with how to make it
- [Working the metal](Working-the-metal.md): how quenching, tempering and hammering change hardness
- [Ore signatures](Ore-signatures.md): what raw iron, copper and gold carry in every biome
- [Handles and finishes](Handles.md): what each handle wood does, scorching, and oiling or waxing a handle
- [Made-up metals](Made-up-metals.md): netherite, mithril, hihiirokane and antarcticite
- [Sources](Sources.md): where the numbers come from, and what could not be checked

## Reading the numbers

- **HV (Vickers hardness).** It drives mining tier and speed. For scale: annealed copper is 45,
  mild steel is about 140, a hardened and tempered knife edge is about 600 to 660, and an untempered file is about 850 to 900.
- **Toughness (0 to 1).** How well it takes a hit without chipping or snapping. It drives durability,
  and anything under 0.3 is too brittle for a tool.
- **Tier.** A placeholder for now (stone 90 HV, iron 170 HV, diamond 700 HV, netherite 900 HV). The balance pass sets
  the real thresholds and may also weigh toughness.
- **Mix.** Weight percents. In game a metal is only its mix. Names like "tumbaga" or "tool steel"
  are guidebook labels for regions of the mix.

## Where the elements come from

| Element | Source | Notes |
|---|---|---|
| Iron | Raw iron (windswept hills, badlands, temperate bog iron) | Bog iron carries phosphorus |
| Carbon | Charcoal (clean) or coal (brings sulfur) | Only iron dissolves it; elsewhere it floats off as dross |
| Copper | Raw copper (stony peaks, windswept savanna, mangrove swamp) | Stony peaks copper carries arsenic |
| Gold | Raw gold (jagged peaks, wooded badlands) | Jagged peaks gold carries about 25% silver; badlands gold carries copper |
| Silver | Salt cementation of silver-rich gold | |
| Silicon | Sand | Small amounts help steel; a lot makes it brittle |
| Manganese, nickel, phosphorus, sulfur | Regional traces in ores and fuel | Manganese fixes sulfur; nickel toughens; phosphorus and sulfur are flaws |

The vanilla furnace always gives plain, pure metal, with no traces.

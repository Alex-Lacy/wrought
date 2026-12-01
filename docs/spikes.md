# Feasibility spikes

Prototypes of Wrought's most technically risky parts, on branch `claude/project-thread-jxdj4n`. Nothing here is
final design or final art. CI (`.github/workflows/build.yml`) builds them, runs unit and in-game tests, and starts a
real NeoForge 26.3 server that generates a world and reports what lies under the bedrock floor
(`/wrought floor`). The `wrought-spikes` artifact holds the jar, `look-preview.png` and the server log.

## 1. Generated, layered metal looks

`look/MetalLook.java` (no Minecraft code, unit-tested) works out how a part looks from what it is:

- **Alloy colour** from the composition, mixed in OKLab so mixes look halfway between their parts; copper, gold and
  hihiirokane are strong tints (10% copper shifts iron about a quarter of the way to copper).
- **Finish**: cast (sandy speckle), forged (hammer facets), quenched (dark scale).
- **Temper colours** from a smith's chart, 200 to 330 C (pale straw, straw, brown, purple, blue, grey).
- **Grain pattern** for additives: warped wootz-like bands, denser and higher in contrast as the additive fraction
  rises (none below 0.1%, full at 10%, where the toughness model hits its brittle floor).

`build/look-preview.png` (unit test output) shows 8 alloys by 9 treatments on two placeholder shapes.

**In game** (removed in the first-pour milestone, which tints items with the `wrought:metal` tint source instead; see `docs/first-pour.md`). The spike used `spike/LookSpike.java` and `assets/wrought/items/metal_sample.json`: the server writes the look into
vanilla's `custom_model_data` component (two floats, a flag, three colours), and a plain vanilla item model reads it:
finish picks a shading layer, grain level picks one of three grain overlays, the flag adds a temper film, and three
`custom_model_data` tints colour the layers. No client code at all. `/wrought look <alloy> <finish> <additive%> <temperC>`
gives a sample.

Trade-off: per-pixel OKLab composing (the preview) looks better than multiplying greyscale layers by tints (in game),
and grain shapes are limited to the prepared overlays. If that's not good enough, the next step is generating the
layer sprites at resource load (a custom atlas sprite source) from the same MetalLook code: still finite sprites,
still tinted for continuous colours.

To check by eye in a client: tint quality on the greyscale layers, and whether stacked layers z-fight in first person.

## 2. Lowering the overworld floor by 16 for hihiirokane

Plan: override `minecraft:overworld`'s dimension type to start 16 blocks lower (min y -80, height +16) while the
terrain's noise settings keep min y -64. Terrain, caves and the bedrock floor then generate exactly as before, and
the 16 blocks under the bedrock stay empty. Dominion's world preset uses the same dimension type, so it is covered.
`HihiiroOreFeature` (added to every overworld biome by a NeoForge biome modifier) hangs clumps of three from the
underside of the bedrock, one per quarter chunk at a jittered spot. In a normal-depth world it falls back to the
deepslate pockets inside the bedrock band.

The override (`data/minecraft/dimension_type/overworld.json`) is vanilla 26.3's file, copied from the inspect
workflow's output, with min y -80 and height 400: the build limit stays at y 319. 26.3 reworked worldgen features
(a feature is now a record implementing `Feature`, registered by codec under `FEATURE_TYPE`, its JSON in
`worldgen/feature`; configured features are gone), and the spike follows that.

Known risks: existing worlds can't simply change depth (new worlds only); any other mod that overrides the
overworld dimension type conflicts; and how players get through unbreakable bedrock is still a design question.

## 3. Antarcticite that melts outside the cold

`spike/Antarcticite.java`: once a second, a piece (in any inventory slot, or dropped on the ground) warms outside
cold biomes and cools in them. 10 warm seconds makes it slushy (dripping sprite via a `has_component` item model,
and the blade does no damage); about 4 cold seconds refreezes it. In the Nether it boils away. A frozen blade adds
5 damage and frosts its target. "Cold" is the biome tag `wrought:antarcticite_stays_frozen` (snowy and icy biomes)
or above y 160. Components change only when the state changes, so a piece at rest sends no updates.

Not covered yet: pieces in chests, on armour stands or in item frames (they don't tick); the inlay version.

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

**In game** (`client/MetalModels.java`, `assets/wrought/items/metal_sample.json`): a part carries a `wrought:metal`
component (composition, finish, additive, temper, seed), synced to clients. Wrought registers a numeric item model
property `wrought:metal` (field `finish`, `grain` or `tempered`) and a tint source `wrought:metal` (channel `alloy`,
`additive` or `temper`). The item model picks a shading layer by finish, a grain overlay by grain level, adds the
temper film when tempered, and tints the layers. `/wrought look <alloy> <finish> <additive%> <temperC>` gives a sample.
(The first version used vanilla's `custom_model_data` instead; dropped because other mods and datapacks use it too.)

### Will it hold up across shaders and other tools? (AL's question)

- **Shaders (Iris, Oculus and similar):** the result is ordinary baked item quads with per-vertex tint, built by
  vanilla's own item model system: the same path as leather armour, potions and spawn eggs. No custom renderer,
  no runtime textures, no render pipeline of our own. That is the most shader-safe way an item can be drawn; the
  risky routes (special model renderers, dynamic textures, custom render types) are deliberately avoided.
- **Where shaders can still differ:** PBR shader packs look for `_n` / `_s` companion textures per sprite. Our
  greyscale layers would need their own (generated alongside, from the same shapes), or they render flat but correct.
  Glowing metal (heat colour) must not rely on a custom emissive shader; use vanilla's emissive item layers or the
  PBR `_s` emission channel.
- **Layering:** the layers are one model's `layer0..2` (as leather armour does), not stacked separate models, so
  there is no z-fighting in first person.
- **Our other mods' tools (Dark Torch blades and the like):** any item can use the look by carrying `wrought:metal`
  and pointing its item model at the property and tint, so it works the same for every tool we make. Only the
  greyscale shape layers are per-tool art.
- **Tools from mods we don't control:** their item models are theirs. Giving them Wrought looks would need either a
  resource pack replacing their item definitions, or a model wrapper at load, which is fragile. Recommend: Wrought
  looks only on Wrought-made parts.
- **Sodium and other renderers:** items aren't chunk meshes, so Sodium leaves them to vanilla. Still worth one look
  in a client with Sodium and Iris installed before locking the approach.
- **Limits:** grain shapes come from the prepared overlays (three densities per part shape); colours are continuous.
  If per-pixel looks (as in the preview sheet) are wanted later, generate the layer sprites into the item atlas at
  resource load from the same `MetalLook` code: still baked sprites plus tints, so still shader-safe.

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

Pieces in chests and frames don't melt (AL: only players use tools). A blade wielded by a fake player (a Create
deployer) works only where the deployer stands in the cold, since its inventory doesn't tick. Not covered yet: the
inlay version.

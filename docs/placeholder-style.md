# Placeholder style

How anything in Wrought looks until Visual gives it its final design. A placeholder is allowed to be plain. It is not
allowed to be confusing, to lie about state, or to pass for something else. Follow this for every new screen, block and
item, and the final review has one consistent family to work from instead of a pile of one-offs.

`SortingBenchScreen`, `models/block/sorting_bench.json` and `tools/art/sprites.py` are the worked examples.

## Rules that always hold

1. **No silent stand-ins.** Never point an item at another item's texture (a sorted ore that looks exactly like raw ore
   is a lie). A new item gets its own sprite from `tools/art/sprites.py`, even a rough one.
2. **Nothing lies about state.** If the thing can be blocked, full, empty, lit or hot, the look says so without a tooltip.
3. **Readable at hotbar size.** One clear silhouette per item. Check it at 16 px, not zoomed in.
4. **At home in vanilla.** Vanilla panel greys, vanilla slot bevels, vanilla block textures for vanilla materials.
5. **No vanilla pixels in the repository.** Refer to vanilla textures by name from models; never copy them into ours.

## Screens

Drawn in code with `g.fill` and `g.text`. No texture sheets for placeholders.

| Use | Colour |
| --- | --- |
| Panel edge | `0xFF000000` |
| Panel highlight | `0xFFFFFFFF` |
| Panel shade | `0xFF555555` |
| Panel face | `0xFFC6C6C6` |
| Slot top and left | `0xFF373737` |
| Slot bottom and right | `0xFFFFFFFF` |
| Slot face, flow arrows | `0xFF8B8B8B` |
| Ghost icon in an empty slot | `0xFF767676` |
| Label text | `0xFF404040` |
| Blocked: ring and label | `0xFFA02A1E` |
| Gauge well (empty part) | `0xFF1E1A18` |
| Gauge ticks | `0xFFE0E0E0` |
| Wooden vessel frame | `0xFF6B4E2E` |
| Stone or clay vessel frame | `0xFF373737` |
| Water, and its top row | `0xFF3F76E4`, `0xFF7FA8F2` |
| Fuel or heat fill | `0xFFE0762A` |

Layout:

- The panel is 176 wide. The player inventory sits at `(8, 84)` with the standard helper. Slots are on the 18 px grid.
- **Work reads left to right.** What goes in is on the left, the action in the middle, what comes out on the right.
- **Arrows show the flow.** Two pixels thick in `0xFF8B8B8B`, a four pixel head, from each input to each output. Draw them
  before the slots so slots sit on top.
- **Every group of output slots has a label** 11 px above its first slot, left aligned to it. One word if possible.
- **An empty input slot shows a ghost** of what belongs in it: a 16 by 16 silhouette in the ghost colour, kept as rows of
  text in the screen class. Output slots have no ghost.
- **The action is a vanilla `Button`.** It is inactive when the action cannot happen, and its tooltip says why.
- **Whatever blocks the action is ringed.** A one pixel `0xFFA02A1E` outline two pixels outside the culprit, and that
  group's label turns the same red. One culprit at a time, the one the player must fix first. A missing input needs no
  ring: its ghost already says it.
- Text is drawn without shadow. All of it comes from the lang file.

Gauges:

- A gauge is a picture of the vessel it measures: a one pixel frame in the vessel's material, a dark well, the fill in
  the colour of the contents with a lighter top row or leading edge.
- Horizontal gauges fill from the left, vertical ones from the bottom.
- Ticks mark whole units the player thinks in (a bucket, an ingot, a charge), two pixels in from each long edge.
- The label sits directly under a horizontal gauge or beside a vertical one. The tooltip gives the exact numbers.
- A gauge never shows a state the block is not in. No animation that runs while nothing is happening.

## Blocks

- **Built from what the recipe uses.** Stone slabs over logs makes a stone top on log legs. Use vanilla block textures
  by name; do not draw new block textures for a placeholder.
- **A shape, not a cube.** A station gets a simple model of a few boxes that says what it is (table, trough, kiln). Any
  model that is not a full cube needs `noOcclusion()` on the block, and `particle` set to its main material.
- **Size matches weight.** Stay inside the one block unless the design calls for a multiblock.
- State that matters in the world (lit, full, open) gets its own model variant, even a crude one.

## Items

- 16 by 16, drawn by `tools/art/sprites.py` (standard library only; run it from the repository root and commit the PNGs).
- Four tones per material: outline, shade, body, light. Light comes from the top left. The outline is a dark version of
  the material, never pure black.
- The silhouette carries the meaning, the palette carries the metal. Stages of one material differ in shape (raw ore is
  one rough lump, sorted ore is a handful of small clean pieces), not only in colour.

| Metal | Outline | Shade | Body | Light |
| --- | --- | --- | --- | --- |
| Iron ore | `#4A3830` | `#8F6F5C` | `#C49E84` | `#EAD2BE` |
| Copper ore | `#5A2618` | `#9C452A` | `#D06C44` | `#F2A074` |
| Gold ore | `#6B3D0C` | `#B87814` | `#EBB824` | `#FCEE7A` |

Add a row here when a new material gets a palette, so the next item in that material matches.

## When a placeholder is not enough

If a design is locked in the spec, follow the spec. If something cannot be made clear inside these rules (it needs a
new mechanic to show, or a different slot layout), say so in the pull request and leave a note for Visual instead of
bending the rules.

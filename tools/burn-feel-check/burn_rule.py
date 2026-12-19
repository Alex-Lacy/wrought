"""Wrought, burn feel-check: the reference for the live burn (one ore type at a time). Draft 6.

The whole-charge smelting rule (first-iron/bloomery_rule.py) is not changed. It is sampled for one ore across the
charcoal range (hematite_table.json: per piece, at each charcoal-per-ore ratio c, the iron won, the carbon the fire
gives, the slag). This file adds time: pieces are fed while the furnace burns, the fire's richness c follows the
charcoal bed, and the bloom, its carbon and the slag pool follow c. Run it to write the fixtures and print the cases.

For the Java port: doubles throughout, the statement order of step() as written, time counted in whole steps (never
by adding DT), and rounding only where r2() and half_up() are called here (floor(x + 0.5), never round-half-even).
"""
import json, math, os, random

HERE = os.path.dirname(os.path.abspath(__file__))
TABLE = json.load(open(os.path.join(HERE, "hematite_table.json")))

# ---- numbers (Balance owns these) -------------------------------------------------------------------------------
DT = 0.25               # seconds per step (the game steps every 5 ticks)
BREATH_STEPS = 16       # the bellows breathe once in this many steps (4 s); each breath makes room for one piece
SHAFT_ROOM = 2          # pieces of room the shaft can have at most
LIGHT_CHARCOAL = 2      # charcoal the shaft must hold to light
CHARCOAL_SPREAD = 0.25  # a charcoal piece is worth 1 +/- this much (pieces are not all one size); 0 turns it off
RAMP_STEPS = 6          # a fed charcoal comes into the bed over this many steps (1.5 s)
BED_S = 30.0            # the blast burns the charcoal bed away with this time constant (seconds)
ORE_DRAW = 1.0          # charcoal an ore piece (or a piece of scrap) takes out of the bed
DRAW_STEPS = 24         # ... spread over this many steps (6 s) after it is fed
# the bed (pieces of charcoal) sets the fire's richness c (the whole-charge rule's charcoal per ore): straight lines
# between these knots. Bed under 1.5 starved, 1.5 to 3.5 makes iron, 3.5 to 5.5 makes steel, over 5.5 too rich.
BED_KNOTS = ((0.0, 1.0), (1.5, 1.8), (3.5, 2.75), (5.5, 3.30), (7.0, 4.5))
FIRE_S = 2.5            # the fire's richness follows the bed with this time constant (the flame shows the richness)
FLAME_STARVED, FLAME_STEEL, FLAME_RICH = 1.8, 2.75, 3.30   # flame looks by c: starved | iron | steel | too rich
SMELT_STEPS = 64        # an ore piece gives up its iron and slag over this many steps (16 s) after it is fed
CARBON_UP_S = 10.0      # the bloom takes up carbon toward the fire's with this time constant, in a drained hearth
SLAG_WARN_G = 17.5      # the slag warning shows from here under a steel-making flame: the bloom's carbon uptake is halved
SLAG_HALF_G = 35.0      # ... more slowly the more slag is pooled, and not at all from this much (the slag line's half mark)
CARBON_DOWN_S = 8.0     # and loses it toward the fire's with this one
SOLIDUS_C, LIQUIDUS_C = 1.50, 3.50   # carbon (%) where iron starts to melt at hearth heat, and where it is all liquid
DRAIN_S = 4.0           # liquid iron runs out of the bloom with this time constant
DRIP_UNITS_S = 0.5      # the drips show when the bloom is losing at least this many units a second
SPARK_MIN_UNITS = 24    # a bloom smaller than this (a quarter of the arch) throws no sparks
POOL_LOOKS_G = (5.0, 35.0, 55.0)   # the slag line shows none | low | half | brimming at these grams; at POOL_FULL_G it wells out
UNIT_G = 1.16           # grams of metal per bloom unit
BLOOM_CAP = 126         # the most the hearth holds: a bloom just short of the notch and the most one more ore can give. One bloom per burn.
BLOOM_FULL = 98         # the anvil's standard bloom: the arch looks full here
BLOOM_SLAG = 45         # slag units in a 98-unit bloom at slag factor 1.0
SLAG_UNIT_G = 1.4       # grams of slag a slag unit of scrap brings back into the pool
PICK_MARK = 85          # units that make a pick head with room for forging losses: the notch in the arch
PICK_LEAST = 64         # units a pick head holds: below this a bloom cannot make one
POOL_FULL_G = 70.0      # slag the hearth holds before it drowns the blast
TAP_MIN_G = 5.0         # slag that must have pooled before a tap runs
CHOKE_DEATH_STEPS = 80  # a drowned blast kills the fire after this many steps (20 s)
SLAG_TAPPED = 0.5       # slag factor of a bloom pulled from an empty pool (slag left in the pool adds up to 1.0)
DEAD_BED = 1.0          # the fire gutters when the bed is thinner than this and no charcoal is coming
GUTTER_STEPS = 40       # a guttering fire dies after this many steps (10 s: two breaths after the dying line)
LEAN_UNITS = 15         # a burn is called lean when this much iron went out with the slag for want of fire
SLAGGY = 0.75           # a bloom is called slaggy from this slag factor (a quarter of the slag made was still pooled at the pull)
GUTTER_WARN_STEPS = 8   # the dying-fire line shows once the fire has guttered this long (2 s)
# the shimmer: the bloom shimmers while its carbon is on new ground. A mark follows the carbon up; each time the carbon
# stands RISE_GAIN over the mark, the mark moves up to it and the shimmer shows for RISE_HOLD_STEPS more steps. A bloom
# that has fallen RISE_SLACK under its mark takes the mark down with it, so a bloom that lost carbon shimmers again
# once it has won that much back. A flame that only swings the carbon about a level does not move the mark. While
# pieces are still smelting the mark stays within RISE_GAIN of the carbon: a growing bloom is a new bloom.
RISE_GAIN = 0.02        # % carbon over the mark that counts as new ground
RISE_HOLD_STEPS = 12    # the shimmer stays this many steps (3 s) after the last new ground
RISE_SLACK = 0.08       # % carbon a bloom must fall under its mark before the mark follows it down
STALL_STEPS = 32        # a grown bloom that has seen white tips and then gone this many steps (8 s) without shimmering has stalled
NUGGET_UNITS = 7        # melted iron sets under the arch: one vanilla iron nugget for each this many units that ran
# worth: from makeup to hardness and toughness by the phase shares (ferrite, pearlite, cementite), then to the tool.
# These are the old mod's rule (metal/Steel.java normalizedHv, forge/ToolStats.java) for iron and carbon, as forged.
FERRITE_HV, PEARLITE_HV, CEMENTITE_HV = 100.0, 260.0, 800.0      # hardness (HV) of each phase
FERRITE_C, EUTECTOID_C, CEMENTITE_C = 0.02, 0.77, 6.67           # carbon (%) of each
TOUGH_FROM_HV, TOUGH_PER_HV = 200.0, 1000.0    # toughness 1 up to this hardness, then falling by 1 per this many HV
TOUGH_NETWORK = 2.0     # ... and by this per share of cementite past the eutectoid (a brittle network until heat treated)
# mining level by hardness. The old rule also had a copper level from 120 HV, but in this Minecraft version a copper
# pick mines exactly what a stone pick mines, so that step changed a word and nothing else: it is gone.
LEVEL_STONE_HV, LEVEL_IRON_HV, LEVEL_DIAMOND_HV = 90.0, 170.0, 700.0
USES_BASE, USES_K, USES_HV, USES_POW = 30.0, 1800.0, 600.0, 1.2     # uses of a Fine pick = base + k * toughness^2 * (HV / 600)^1.2
# Balance set the speed power at 0.26 (the old rule's was 0.35) so the curve meets vanilla at both ends: 170 HV gives 6.2
# (vanilla iron 6) and 700 HV, the diamond step, gives 8.0 (diamond's own)
SPEED_BASE, SPEED_K, SPEED_HV, SPEED_POW = 2.0, 4.0, 181.0, 0.26    # mining speed = (base + k * (HV / 181)^0.26) * (8.9 / density)^0.3
DENSITY_REF, DENSITY_IRON, DENSITY_POW = 8.9, 7.85, 0.3
# labels and sparks share one set of carbon edges. For plain iron and carbon the second is where the hardness crosses
# the iron mining step; the third is just under the eutectoid, where an unhardened pick is at its best.
LABEL_MILD_C, LABEL_STEEL_C, LABEL_HARD_C = 0.12, 0.35, 0.70   # soft iron | mild steel | steel | hard steel (labels only)
LABEL_BRITTLE = 0.05    # ... and brittle steel once the cementite network has cost this much toughness (0.92% carbon for plain iron and carbon)
SPARK_C = (0.12, 0.35, 0.70)   # sparks off the bloom: none | a few | steady | bursting
# the anvil's working table, by hardness: three anchors (the stage 1 tables' hardness), straight lines between them,
# flat outside them. A harder metal moves less under each blow.
ANVIL_ANCHORS_HV = (117.0, 202.0, 299.0)
ANVIL_BUDGET = {"red": (2, 1, 0), "orange": (4, 3, 2), "yellow": (6, 5, 4), "white": (8, 7, 4)}
# it burns in the fire a little under where it starts to melt, and throws warning sparks a little under that
SOLIDUS_PURE_C, SOLIDUS_EUTECTIC_C, SOLIDUS_CMAX = 1538.0, 1148.0, 2.11    # the solidus line of iron and carbon (deg C)
BURN_UNDER_SOLIDUS, SPARKS_UNDER_BURN = 50.0, 50.0
C_MIN, C_MAX = BED_KNOTS[0][1], BED_KNOTS[-1][1]


def half_up(x):
    return int(math.floor(x + 0.5))


def r2(x):
    return math.floor(x * 100.0 + 0.5) / 100.0


def _interp(c, key):
    c = max(TABLE[0]["c"], min(TABLE[-1]["c"], c))
    for a, b in zip(TABLE, TABLE[1:]):
        if a["c"] <= c <= b["c"]:
            t = (c - a["c"]) / (b["c"] - a["c"]) if b["c"] > a["c"] else 0.0
            return a[key] + t * (b[key] - a[key])
    return TABLE[-1][key]


def iron_g(c):
    """Grams of metal one ore piece gives at richness c (solid and liquid together: melting is handled in time)."""
    return _interp(c, "bloom_g") + _interp(c, "cast_g")


def carbon_target(c):
    return _interp(c, "carbon_in")


def slag_g(c):
    return _interp(c, "slag_g")


def bed_richness(bed):
    k = BED_KNOTS
    if bed <= k[0][0]: return k[0][1]
    for (b0, c0), (b1, c1) in zip(k, k[1:]):
        if bed <= b1:
            return c0 + (bed - b0) / (b1 - b0) * (c1 - c0)
    return k[-1][1]


def flame(c, burning):
    if not burning: return "out"
    if c < FLAME_STARVED: return "starved"
    if c < FLAME_STEEL: return "iron"
    if c < FLAME_RICH: return "steel"
    return "too_rich"


# ---- worth ------------------------------------------------------------------------------------------------------

def hardness(carbon):
    """HV of iron with this much carbon (%), as forged: its phases' hardness by their shares."""
    if carbon <= EUTECTOID_C:
        fp = max(0.0, (carbon - FERRITE_C) / (EUTECTOID_C - FERRITE_C))
        return (1.0 - fp) * FERRITE_HV + fp * PEARLITE_HV
    fc = (carbon - EUTECTOID_C) / (CEMENTITE_C - EUTECTOID_C)
    return (1.0 - fc) * PEARLITE_HV + fc * CEMENTITE_HV


def toughness(carbon):
    hv = hardness(carbon)
    fc = max(0.0, (carbon - EUTECTOID_C) / (CEMENTITE_C - EUTECTOID_C))
    return max(0.05, 1.0 - max(hv - TOUGH_FROM_HV, 0.0) / TOUGH_PER_HV - TOUGH_NETWORK * fc)


def mining_level(carbon):
    hv = hardness(carbon)
    return "diamond" if hv >= LEVEL_DIAMOND_HV else "iron" if hv >= LEVEL_IRON_HV else "stone" if hv >= LEVEL_STONE_HV else "wood"


def uses_fine(carbon):
    return half_up(USES_BASE + USES_K * toughness(carbon) ** 2 * (hardness(carbon) / USES_HV) ** USES_POW)


def mining_speed(carbon):
    """Mining speed in tenths, as a whole number (vanilla iron is 60, diamond 80)."""
    return half_up(10.0 * (SPEED_BASE + SPEED_K * (hardness(carbon) / SPEED_HV) ** SPEED_POW) * (DENSITY_REF / DENSITY_IRON) ** DENSITY_POW)


def label(carbon):
    if TOUGH_NETWORK * max(0.0, (carbon - EUTECTOID_C) / (CEMENTITE_C - EUTECTOID_C)) >= LABEL_BRITTLE: return "brittle steel"
    return "soft iron" if carbon < LABEL_MILD_C else "mild steel" if carbon < LABEL_STEEL_C else "steel" if carbon < LABEL_HARD_C else "hard steel"


def spark_level(carbon):
    """0 none, 1 a few, 2 steady, 3 bursting."""
    return sum(1 for e in SPARK_C if carbon >= e)


def _anchor(hv, ys):
    a = ANVIL_ANCHORS_HV
    if hv <= a[0]: return float(ys[0])
    if hv >= a[2]: return float(ys[2])
    i = 0 if hv < a[1] else 1
    return ys[i] + (hv - a[i]) / (a[i + 1] - a[i]) * (ys[i + 1] - ys[i])


def solidus_c(carbon):
    """Where iron with this much carbon starts to melt (deg C): the old mod's line (metal/Steel.java, critical().TS)."""
    return SOLIDUS_PURE_C - (SOLIDUS_PURE_C - SOLIDUS_EUTECTIC_C) * min(carbon, SOLIDUS_CMAX) / SOLIDUS_CMAX


def working_table(carbon):
    """What changes in the anvil's working table with the metal. Budgets are whole units, rounded half up from the line
    through the hardness anchors. A heat at which nothing moves counts as cold."""
    hv = hardness(carbon)
    budget = {k: half_up(_anchor(hv, v)) for k, v in ANVIL_BUDGET.items()}
    budget["dark"] = 0
    burn = half_up(solidus_c(carbon) - BURN_UNDER_SOLIDUS)
    return {"budget": budget, "cold_states": ["dark"] + (["red"] if budget["red"] == 0 else []),
            "burn_c": burn, "sparks_c": half_up(burn - SPARKS_UNDER_BURN)}


def size_word(units):
    return "enough" if units >= PICK_MARK else "barely" if units >= PICK_LEAST else "too_little"


# ---- the burn ---------------------------------------------------------------------------------------------------

class Burn:
    def __init__(self):
        self.n = 0                      # steps taken
        self.cold = []                  # worths of the charcoal loaded before lighting
        self.coming = []                # [steps left, worth]: fed charcoal still coming into the bed
        self.drawing = []               # [steps left]: ore and scrap still drawing on the bed
        self.smelting = []              # [steps left, kind, grams, carbon, slag grams]: pieces giving up their iron
        self.room = 0                   # room in the shaft, in pieces
        self.lit = False; self.dead = False; self.lit_steps = 0
        self.bed = 0.0                  # charcoal in the hearth bed (pieces)
        self.c = C_MIN                  # the fire's richness
        self.metal_g = 0.0              # the bloom
        self.ran_g = 0.0                # iron that melted and ran
        self.over_g = 0.0               # iron that found no room in a full hearth
        self.best_g = 0.0               # what the ore fed so far would have given in a good fire
        self.won_g = 0.0                # what it gave
        self.carbon = 0.0               # bulk carbon of the bloom (%)
        self.pool_g = 0.0               # slag in the hearth
        self.slag_made_g = 0.0
        self.choked = False; self.choked_steps = 0
        self.low_steps = 0              # steps the fire has guttered
        self.mark = 0.0                 # the shimmer's mark: the carbon the bloom has to beat to be on new ground (%)
        self.rise_steps = 0             # steps of shimmer left
        self.tipped = False             # the flame has shown white tips (or roared) since the bloom stopped growing
        self.still_steps = 0            # steps since then that the bloom has gone without shimmering
        self.why_dead = None

    def t(self):
        return self.n * DT

    def units(self):
        return min(BLOOM_CAP, half_up(self.metal_g / UNIT_G))

    def units_coming(self):
        """The bloom as it will be if the fire stays as it is: what is there plus what the pieces in the fire still owe."""
        g = self.metal_g
        for p in self.smelting:
            g += (p[0] / SMELT_STEPS) * (iron_g(self.c) if p[1] == "O" else p[2])
        return g / UNIT_G

    def burning(self):
        return self.lit and not self.dead

    def guttering(self):
        return self.burning() and self.bed < DEAD_BED and not self.coming and self.lit_steps > RAMP_STEPS

    def drip_rate(self):
        """Units of iron the bloom is losing each second."""
        if self.metal_g <= 0 or self.carbon <= SOLIDUS_C or not self.burning(): return 0.0
        liquid = min(1.0, (self.carbon - SOLIDUS_C) / (LIQUIDUS_C - SOLIDUS_C))
        return liquid * self.metal_g / DRAIN_S / UNIT_G

    def dripping(self):
        return self.drip_rate() >= DRIP_UNITS_S

    # -- player actions: each returns True when the furnace takes it --
    def feed(self, kind):
        """kind: ('C', worth) charcoal, 'O' ore, or ('S', units, carbon, slag units) a cold piece of bloom or a head."""
        k = kind if isinstance(kind, str) else kind[0]
        if self.dead: return False
        if not self.lit:
            if k != "C" or len(self.cold) >= LIGHT_CHARCOAL: return False
            self.cold.append(kind[1]); return True
        if self.choked: return False                                    # a drowned blast takes nothing until it is tapped
        if k == "C":
            if self.room < 1 and not self.guttering(): return False     # a dying fire always takes charcoal
            self.room = max(0, self.room - 1)
            self.coming.append([RAMP_STEPS, kind[1]])
            return True
        if self.room < 1: return False
        if k == "O" and half_up(self.units_coming()) >= PICK_MARK and not self.dripping(): return False   # ore goes in while the bloom, with what is coming, is short of the notch; and always to save a melting bloom
        if k == "S" and self.units_coming() + kind[1] > BLOOM_CAP: return False
        self.room -= 1
        self.drawing.append([DRAW_STEPS])
        if k == "O": self.smelting.append([SMELT_STEPS, "O", 0.0, 0.0, 0.0])
        if k == "S": self.smelting.append([SMELT_STEPS, "S", kind[1] * UNIT_G, kind[2], kind[3] * SLAG_UNIT_G])
        return True

    def light(self):
        if self.lit or len(self.cold) < LIGHT_CHARCOAL: return False
        self.lit = True; self.room = 1
        self.coming = [[RAMP_STEPS, w] for w in self.cold]; self.cold = []
        return True

    def tap(self):
        if not self.burning() or self.pool_g < TAP_MIN_G: return False
        self.pool_g = 0.0; self.choked = False; self.choked_steps = 0; self.low_steps = 0
        return True

    def pull(self):
        """The door is opened: the burn ends as it stands. What has not smelted yet is lost."""
        if not self.lit or self.dead: return False
        self.dead = True; self.why_dead = "pulled"; return True

    def step(self):
        self.n += 1
        if not self.burning(): return
        if self.rise_steps > 0: self.rise_steps -= 1
        self.lit_steps += 1
        # 1. the breath: room for one more piece
        if self.lit_steps % BREATH_STEPS == 0 and self.room < SHAFT_ROOM: self.room += 1
        # 2. a drowned blast: nothing burns and nothing smelts, the fire sinks
        self.choked = self.pool_g >= POOL_FULL_G
        if self.choked:
            self.choked_steps += 1
            self.c += (C_MIN - self.c) * DT / FIRE_S
            if self.choked_steps >= CHOKE_DEATH_STEPS: self.dead = True; self.why_dead = "drowned"
            return
        # 3. the bed: fed charcoal comes in, fed ore and scrap draw on it, the blast burns it
        for p in self.coming:
            self.bed += p[1] / RAMP_STEPS
            p[0] -= 1
        self.coming = [p for p in self.coming if p[0] > 0]
        for p in self.drawing:
            self.bed -= ORE_DRAW / DRAW_STEPS
            p[0] -= 1
        self.drawing = [p for p in self.drawing if p[0] > 0]
        self.bed = max(0.0, self.bed - self.bed * DT / BED_S)
        # 4. guttering
        if self.bed < DEAD_BED and not self.coming and self.lit_steps > RAMP_STEPS:
            self.low_steps += 1
            if self.low_steps >= GUTTER_STEPS: self.dead = True; self.why_dead = "burnt out"; return
        else:
            self.low_steps = 0
        # 5. the fire follows the bed
        self.c += (bed_richness(self.bed) - self.c) * DT / FIRE_S
        c = self.c
        ct = carbon_target(c)
        # 6. pieces in the fire give up iron and slag
        for p in self.smelting:
            if p[1] == "O":
                g = iron_g(c) / SMELT_STEPS; gc = ct
                sl = slag_g(c) / SMELT_STEPS
                self.best_g += iron_g(FLAME_STEEL) / SMELT_STEPS; self.won_g += g
            else:
                g = p[2] / SMELT_STEPS; gc = p[3]
                sl = p[4] / SMELT_STEPS
            self.pool_g += sl; self.slag_made_g += sl
            p[0] -= 1
            space = BLOOM_CAP * UNIT_G - self.metal_g
            if g > space: self.over_g += g - space; g = max(0.0, space)
            if g > 0:
                self.carbon = (self.carbon * self.metal_g + gc * g) / (self.metal_g + g)
                self.metal_g += g
        self.smelting = [p for p in self.smelting if p[0] > 0]
        # 7. the bloom's carbon follows the fire's: up only as far as the slag bath lets it, down freely
        if self.metal_g > 0:
            if ct > self.carbon:
                self.carbon += (ct - self.carbon) * (1.0 - min(1.0, self.pool_g / SLAG_HALF_G)) * DT / CARBON_UP_S
            else:
                self.carbon += (ct - self.carbon) * DT / CARBON_DOWN_S
            # 8. over the solidus the bloom melts and iron runs out of it
            if self.carbon > SOLIDUS_C:
                liquid = min(1.0, (self.carbon - SOLIDUS_C) / (LIQUIDUS_C - SOLIDUS_C))
                out = min(self.metal_g, liquid * self.metal_g * DT / DRAIN_S)
                if self.metal_g - out > 1e-9:
                    self.carbon = max(SOLIDUS_C * 0.98, (self.carbon * self.metal_g - LIQUIDUS_C * out) / (self.metal_g - out))
                self.metal_g -= out; self.ran_g += out
        # 9. the shimmer and the stall
        cb = min(self.carbon, SOLIDUS_C)
        if cb >= self.mark + RISE_GAIN: self.mark = cb; self.rise_steps = RISE_HOLD_STEPS
        else: self.mark = min(self.mark, cb + (RISE_GAIN if self.smelting else RISE_SLACK))
        if self.smelting or self.units() < SPARK_MIN_UNITS: self.tipped = False
        elif self.c >= FLAME_STEEL: self.tipped = True
        if self.rise_steps > 0 or self.pool_g >= SLAG_HALF_G or not self.tipped: self.still_steps = 0
        else: self.still_steps += 1

    def rising(self):
        """The shimmer: the bloom is taking up carbon it has not held before."""
        return self.burning() and self.rise_steps > 0 and self.units() >= SPARK_MIN_UNITS

    def stalled(self):
        """A grown bloom whose flame has reached white tips and which has stopped shimmering: this flame has given all it
        can. The count starts again at any shimmer. Not said of a bloom at bursting sparks (the next step is the melt),
        nor while slag is what keeps the carbon out, nor before the flame has shown white tips (the full-grown hint
        is still the one to follow)."""
        return (self.burning() and not self.choked and self.still_steps >= STALL_STEPS
                and spark_level(min(self.carbon, SOLIDUS_C)) < 3 and not self.dripping())

    def read(self):
        return {"n": self.n, "c": r2(self.c), "bed": r2(self.bed), "flame": flame(self.c, self.burning()), "units": self.units(),
                "carbon": r2(min(self.carbon, SOLIDUS_C)), "sparks": spark_level(min(self.carbon, SOLIDUS_C)) if self.units() >= SPARK_MIN_UNITS else 0,
                "drips": self.dripping(), "ran_units": int(self.ran_g / UNIT_G), "pool": r2(self.pool_g),
                "pool_look": sum(1 for g in POOL_LOOKS_G if self.pool_g >= g), "choked": self.choked, "guttering": self.guttering(), "dying": self.burning() and self.low_steps >= GUTTER_WARN_STEPS,
                "rising": self.rising(), "stalled": self.stalled(), "room": self.room}

    def result(self):
        units = self.units()
        ch = half_up(min(self.carbon, SOLIDUS_C) * 100.0)       # carbon in whole hundredths of a percent: stored on the bloom
        carbon = ch / 100.0
        untapped = self.pool_g / self.slag_made_g if self.slag_made_g > 0 else 0.0
        factor = SLAG_TAPPED + untapped
        lean = int(max(0.0, self.best_g - self.won_g) / UNIT_G)
        return {"units": units, "carbon_hundredths": ch, "label": label(carbon), "hardness": half_up(hardness(carbon)), "mining_level": mining_level(carbon),
                "uses_fine": uses_fine(carbon), "mining_speed": mining_speed(carbon), "size": size_word(units),
                "ran_units": int(self.ran_g / UNIT_G), "nuggets": int(self.ran_g / UNIT_G) // NUGGET_UNITS, "over_units": int(self.over_g / UNIT_G), "lean_units": lean, "lean": lean >= LEAN_UNITS,
                "slag_units": half_up(BLOOM_SLAG * factor * units / BLOOM_FULL), "slaggy": factor >= SLAGGY, "ended": self.why_dead}


# ---- scripts and fixtures ---------------------------------------------------------------------------------------

def play(script, until_s=300.0, every=4, rng=None):
    """script: list of (seconds, action). Actions: 'C' (worth 1, or drawn from rng), ('C', worth), 'O',
    ('S', units, carbon, slag units), 'light', 'tap', 'pull'. A feed the furnace will not take yet is tried again every
    step. Returns the burn, a sample every `every` steps, and the events as the furnace took them: [step, action],
    where the action went in before step number step + 1 was taken."""
    b = Burn(); todo = sorted(script, key=lambda x: x[0]); waiting = []; rows = []; events = []
    while b.n * DT < until_s:
        while todo and todo[0][0] <= b.n * DT + 1e-9:
            a = todo.pop(0)[1]
            if a == "C": a = ("C", 1.0 if rng is None else round(1.0 + CHARCOAL_SPREAD * (2.0 * rng.random() - 1.0), 3))
            waiting.append(a)
        rest = []
        for a in waiting:
            ok = b.light() if a == "light" else b.tap() if a == "tap" else b.pull() if a == "pull" else b.feed(a)
            if ok: events.append([b.n, a if isinstance(a, str) else list(a)])
            elif a != "tap": rest.append(a)
        waiting = rest
        b.step()
        if b.n % every == 0: rows.append(b.read())
        if b.dead: break
    return b, rows, events


def seq(pieces, gap=4.0, start=0.0):
    """Two charcoal and a light at the start, then these pieces one per gap seconds."""
    p = pieces.replace(" ", "")
    assert p[:2] == "CC"
    s = [(start, "C"), (start, "C"), (start, "light")]
    t = start
    for k in p[2:]:
        s.append((t, k)); t += gap
    return s


def show(name, script, every=8, rng=None):
    b, rows, ev = play(script, every=every, rng=rng)
    print("==", name)
    for r in rows:
        print("  %5.1fs bed %.2f c %.2f %-8s units %3d C %.2f sp%d%s ran %2d pool %5.1f room %d%s%s" % (r["n"] * DT, r["bed"], r["c"], r["flame"], r["units"], r["carbon"], r["sparks"],
              " DRIPS" if r["drips"] else "      ", r["ran_units"], r["pool"], r["room"], " CHOKED" if r["choked"] else "", " GUTTER" if r["guttering"] else ""))
    print("  ", b.result())
    return b


SOUND = "CC C O CC O CC O CC"      # bring it up, then two charcoal to each ore


def cases():
    out = []
    def add(name, script, seed=None): out.append((name, script, seed))
    end = lambda p: 4.0 * (len(p.replace(" ", "")) - 3)        # when the last piece of a pattern goes in
    # counted patterns, even charcoal: n charcoal before each ore
    for n in (1, 2, 3, 4, 5):
        p = "CC C " + " ".join("O" + "C" * n for _ in range(3))
        add("per_ore_%d" % n, seq(p) + [(end(p) * 0.5, "tap"), (end(p) + 16.0, "tap"), (end(p) + 18.0, "pull")])
    # the sound burn, then a finishing hold: tap, then k charcoal one every other breath, then pull
    t0 = end(SOUND) + 14.0
    for k in (0, 1, 2, 3, 4, 5, 6, 8):
        add("finish_%d" % k, seq(SOUND) + [(24.0, "tap"), (t0, "tap")] + [(t0 + 2.0 + 8.0 * i, "C") for i in range(k)] + [(t0 + 4.0 + 8.0 * k, "pull")])
    # the same finish, never tapped before it: the slag bath holds the carbon down
    add("finish_4_untapped", seq(SOUND) + [(24.0, "tap")] + [(t0 + 2.0 + 8.0 * i, "C") for i in range(4)] + [(t0 + 4.0 + 32.0, "pull")])
    # charcoal every breath after the bloom is full: to the drips and past them
    for hold in (12, 20, 28, 36, 48):
        add("rich_hold_%d" % hold, seq(SOUND) + [(24.0, "tap"), (t0, "tap")] + [(t0 + 2.0 + 4.0 * i, "C") for i in range(hold // 4)] + [(t0 + 2.0 + hold, "pull")])
    add("sound_never_tapped", seq(SOUND))
    add("sound_tapped_once", seq(SOUND) + [(24.0, "tap"), (end(SOUND) + 18.0, "pull")])
    add("sound_left_to_die", seq(SOUND) + [(24.0, "tap"), (t0, "tap")])
    add("sound_pull_early", seq(SOUND) + [(24.0, "tap"), (30.0, "pull")])
    add("sound_half_pace", seq(SOUND, gap=8.0) + [(40.0, "tap"), (end(SOUND) * 2 + 16.0, "tap"), (end(SOUND) * 2 + 18.0, "pull")])
    add("ore_dumped", seq("CC CC OOOO") + [(24.0, "tap"), (26.0, "C"), (27.0, "C"), (30.0, "C"), (34.0, "C"), (38.0, "C"), (50.0, "tap"), (60.0, "pull")])
    add("ore_first", seq("CC O") + [(12.0, "C"), (13.0, "C"), (16.0, "C"), (20.0, "O"), (24.0, "C"), (28.0, "C"), (40.0, "tap"), (44.0, "pull")])
    add("charcoal_only", seq("CC" + "C" * 12))
    # a melting bloom, cooled with ore (the ore's own iron mostly finds no room: pulling is the cheaper rescue)
    add("melting_cooled_with_ore", seq(SOUND) + [(24.0, "tap"), (t0, "tap")] + [(t0 + 2.0 + 4.0 * i, "C") for i in range(11)] + [(t0 + 46.0, "O"), (t0 + 46.0, "O"), (t0 + 66.0, "tap"), (t0 + 68.0, "pull")])
    # ore at every opening, then tapped and nursed back with charcoal
    add("ore_dumped_nursed", seq("CC CC OOOO") + [(t, "tap") for t in (14.0, 20.0, 26.0, 32.0, 38.0, 46.0, 58.0)] + [(t, "C") for t in (26.0, 27.0, 30.0, 34.0, 38.0, 42.0, 46.0)] + [(60.0, "pull")])
    # a drowned fire takes nothing until it is tapped: the charcoal offered at 30 s goes in at the tap
    add("drowned_takes_nothing", seq(SOUND) + [(30.0, "C"), (38.0, "tap"), (70.0, "tap"), (72.0, "pull")])
    # a held flame gives all it can and no more: charcoal every other breath after the bloom is grown. The shimmer
    # runs while the carbon climbs, then stops, and the stall flag comes up 8 s later
    add("held_flame_stalls", seq(SOUND) + [(24.0, "tap"), (t0, "tap")] + [(t0 + 2.0 + 8.0 * i, "C") for i in range(10)] + [(t0 + 84.0, "pull")])
    # the same, then fed every breath once it has stalled: the shimmer comes back and the bloom reaches steady sparks
    add("stall_then_fed_harder", seq(SOUND) + [(24.0, "tap"), (t0, "tap")] + [(t0 + 2.0 + 8.0 * i, "C") for i in range(11)] + [(t0 + 92.0 + 4.0 * i, "C") for i in range(5)] + [(t0 + 112.0, "pull")])
    # a lean burn that stops short of the notch (76 units) always takes another ore: ore from the start, then a fourth ore
    p1 = "CC O C O C O C C C C C"
    add("short_takes_fourth_ore", seq(p1) + [(t, "tap") for t in (10.0, 16.0, 22.0, 28.0, 34.0)] + [(44.0, "O"), (48.0, "C"), (52.0, "C"), (56.0, "C"), (60.0, "C"), (46.0, "tap"), (52.0, "tap"), (62.0, "tap"), (64.0, "pull")])
    add("fourth_ore_refused", seq(SOUND + " O C C") + [(24.0, "tap"), (end(SOUND) + 22.0, "tap"), (end(SOUND) + 24.0, "pull")])
    add("scrap_and_two_ore", seq("CC C") + [(4.0, ("S", 55, 0.05, 30)), (8.0, "C"), (12.0, "O"), (16.0, "C"), (20.0, "C"), (24.0, "O"), (28.0, "C"), (32.0, "C"), (22.0, "tap"), (44.0, "tap"), (46.0, "pull")])
    add("scrap_too_big_refused", seq(SOUND) + [(24.0, "tap"), (44.0, ("S", 60, 0.05, 20)), (56.0, "tap"), (58.0, "pull")])
    add("bellows_never_fed", seq("CC"))
    # uneven charcoal: the same counted pattern with three different draws
    for seed in (1, 2, 3):
        add("uneven_sound_%d" % seed, seq(SOUND) + [(24.0, "tap"), (end(SOUND) + 16.0, "tap"), (end(SOUND) + 18.0, "pull")], seed)
    return out


def fixtures():
    data = {"numbers": {k: v for k, v in globals().items() if k.isupper() and isinstance(v, (int, float))},
            "bed_knots": [list(k) for k in BED_KNOTS], "table": TABLE,
            "worth": [{"carbon": c, "label": label(c), "spark_level": spark_level(c), "hardness": half_up(hardness(c)), "mining_level": mining_level(c),
                       "uses_fine": uses_fine(c), "mining_speed": mining_speed(c), "working_table": working_table(c)}
                      for c in (0.0, 0.03, 0.05, 0.09, 0.11, 0.12, 0.15, 0.19, 0.25, 0.30, 0.31, 0.34, 0.35, 0.40, 0.50, 0.60, 0.62, 0.69, 0.70, 0.77, 0.80, 0.86, 0.90, 1.0, 1.09, 1.2, 1.35, 1.5)],
            "cases": []}
    for name, script, seed in cases():
        b, rows, events = play(script, rng=None if seed is None else random.Random(seed))
        data["cases"].append({"name": name, "events": events, "samples": rows, "result": b.result()})
    return data


if __name__ == "__main__":
    d = fixtures()
    json.dump(d, open(os.path.join(HERE, "burn_rule_fixtures.json"), "w"), indent=1)
    for c in d["cases"]:
        r = c["result"]; fl = [x["flame"] for x in c["samples"]]
        mix = " ".join("%s %d" % (k[:4], fl.count(k)) for k in ("starved", "iron", "steel", "too_rich") if fl.count(k))
        print("%-24s %3d u C %.2f %-10s %-6s pick %3d %-10s ran %2d over %2d lean %2d slag %2d %-9s %3.0fs | %s" % (
            c["name"], r["units"], r["carbon_hundredths"] / 100, r["label"], r["mining_level"], r["uses_fine"], r["size"],
            r["ran_units"], r["over_units"], r["lean_units"], r["slag_units"], r["ended"], c["samples"][-1]["n"] * DT if c["samples"] else 0, mix))
    # a scrap bloom alone, for every size: what comes back
    same = 0
    for u in range(1, BLOOM_CAP + 1):
        b, rows, ev = play(seq("CC C") + [(4.0, ("S", u, 0.05, 20)), (8.0, "C"), (12.0, "C"), (16.0, "C"), (20.0, "C"), (22.0, "tap"), (24.0, "pull")])
        same += b.result()["units"] == u
    print("a scrap bloom alone comes back its own size for %d of %d sizes" % (same, BLOOM_CAP))
    print("shimmer and stall: first sample showing each, per case")
    for c in d["cases"]:
        ri = next((x["n"] * DT for x in c["samples"] if x["rising"]), None); stl = next((x["n"] * DT for x in c["samples"] if x["stalled"]), None)
        if stl is not None: print("  %-24s shimmer from %s s, stalled from %s s" % (c["name"], ri, stl))

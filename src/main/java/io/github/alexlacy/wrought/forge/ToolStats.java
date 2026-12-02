package io.github.alexlacy.wrought.forge;

import java.util.List;
import java.util.Map;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DamageResistant;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.Tool;
import net.minecraft.world.level.block.Block;

/**
 * A tool's stats from its head's metal and its handle. Each stat leans on a different property, so mining level and
 * durability don't move together (design doc, "Tool stats from the metal"):
 * <ul>
 *   <li>mining level from the edge's hardness, with a toughness floor per level;</li>
 *   <li>durability from toughness, plus a wear bonus from hardness, times the handle's factor;</li>
 *   <li>speed from hardness and weight (density).</li>
 * </ul>
 * All numbers are placeholders until the balance pass (design step 11).
 */
public record ToolStats(Level level, double edgeHv, double toughness, double density, int durability, float miningSpeed,
                        float attackBonus, float attackSpeedBonus, boolean brittle) {

    /**
     * Mining levels 1 to 7: the vanilla tier a level matches (level 7 is above every vanilla tier and mines as netherite
     * does), its hardness threshold (HV) and toughness floor. Only level 7 opens anything new: a bedrock charm works
     * from it (see {@link Bedrock}).
     */
    public enum Level {
        WOOD("wood", BlockTags.INCORRECT_FOR_WOODEN_TOOL, 0, 0),
        STONE("stone", BlockTags.INCORRECT_FOR_STONE_TOOL, 90, 0.3),
        COPPER("copper", BlockTags.INCORRECT_FOR_COPPER_TOOL, 120, 0.3),
        IRON("iron", BlockTags.INCORRECT_FOR_IRON_TOOL, 170, 0.35),
        DIAMOND("diamond", BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 700, 0.35),
        NETHERITE("netherite", BlockTags.INCORRECT_FOR_NETHERITE_TOOL, 900, 0.35),
        /** Above netherite: a hard edge that is also tough. The best netherite (about 1,050 HV) never gets here. */
        ABOVE_NETHERITE(null, BlockTags.INCORRECT_FOR_NETHERITE_TOOL, 1100, 0.7);

        /** The vanilla tier it matches, or null above them all. */
        public final String vanilla;
        public final TagKey<Block> incorrect;
        public final double hv, toughness;

        Level(String vanilla, TagKey<Block> incorrect, double hv, double toughness) {
            this.vanilla = vanilla;
            this.incorrect = incorrect;
            this.hv = hv;
            this.toughness = toughness;
        }

        /** 1 for wood up to 7. */
        public int number() {
            return ordinal() + 1;
        }

        /** "Mining level 6". */
        public String label() {
            return "Mining level " + number();
        }

        /** The Shift view's line: "Matches vanilla netherite", or "Above vanilla netherite" at level 7. */
        public String match() {
            return vanilla == null ? "Above vanilla netherite" : "Matches vanilla " + vanilla;
        }
    }

    /** What an obsidian-inlaid tool shrugs off as an item: fire, lava and explosions. */
    public static final TagKey<net.minecraft.world.damagesource.DamageType> FIRE_NOT_LAVA = TagKey.create(net.minecraft.core.registries.Registries.DAMAGE_TYPE,
            net.minecraft.resources.Identifier.fromNamespaceAndPath("wrought", "fire_not_lava"));
    public static final TagKey<net.minecraft.world.damagesource.DamageType> FIRE_AND_EXPLOSIONS = TagKey.create(net.minecraft.core.registries.Registries.DAMAGE_TYPE,
            net.minecraft.resources.Identifier.fromNamespaceAndPath("wrought", "fire_and_explosions"));

    /** Degrees to each side a greatshield covers (a vanilla shield: 90). */
    public static final float GREATSHIELD_ARC = 120;

    /** Below this toughness the metal chips and shatters: still a tool, but a poor one. */
    public static final double BRITTLE = 0.3;

    /** Handle woods: durability factor (the handle multiplies the head's durability) and attack speed bonus. Perks come later. */
    public static final Map<String, double[]> WOODS = new java.util.LinkedHashMap<>();

    static {
        wood("oak", 1.0, 0);
        wood("spruce", 1.0, 0);
        wood("birch", 1.0, 0);
        wood("jungle", 1.0, 0);
        wood("acacia", 1.0, 0);
        wood("dark_oak", 1.15, -0.05);
        wood("mangrove", 1.0, 0);
        wood("cherry", 1.0, 0);
        wood("pale_oak", 1.0, 0);
        wood("bamboo", 0.9, 0.1);
        wood("crimson", 1.0, 0);
        wood("warped", 1.0, 0);
        wood("poplar", 1.0, 0);
    }

    private static void wood(String name, double durability, double speed) {
        WOODS.put(name, new double[]{durability, speed});
    }

    /**
     * How badly a head at {@code celsius} chars the handle it is fitted to (0 to 1): wood starts to char around 150 C
     * and is badly burnt by 600 C. Nether woods don't burn. Each point of scorch costs durability.
     */
    public static float scorch(String wood, double celsius) {
        if (wood.equals("crimson") || wood.equals("warped")) return 0;
        return (float) clamp((celsius - 150) / 450, 0, 1);
    }

    public static ToolStats of(Metal metal, String wood) {
        return of(metal, wood, 0);
    }

    public static ToolStats of(Metal metal, String wood, float scorch) {
        var p = metal.properties();
        double hv = metal.edgeHv(), tough = metal.toughness(), dens = p.density();
        double warp = metal.flaw().equals(Metal.WARPED) ? 0.75 : 1; // a bent blade wastes the swing
        Level level = Level.WOOD;
        for (Level l : Level.values()) if (hv >= l.hv && tough >= l.toughness) level = l;
        boolean brittle = tough < BRITTLE;
        double[] w = WOODS.getOrDefault(wood, WOODS.get("oak"));
        // durability leans on toughness (chipping), with wear resistance from hardness: a blue temper outlasts a straw one
        double dur = (30 + 1800 * Math.pow(Math.max(tough, 0), 2) * Math.pow(Math.max(hv, 0) / 600, 1.2)) * w[0] * (brittle ? 0.25 : 1) * (1 - 0.6 * scorch);
        // anchors: cast copper digs about like stone (4), hammered copper like vanilla copper (5), 0.4% carbon iron like
        // vanilla iron (6), tempered steel about like diamond (8) but at iron level and with half diamond's life
        double speed = (2 + 4 * Math.pow(Math.max(hv, 0) / 181, 0.35)) * Math.pow(8.9 / dens, 0.3) * warp;
        // vanilla's material bonuses run copper 1, iron 2, diamond 3; a heavy head hits harder (and swings slower)
        // netherite (vanilla bonus 4), mithril and hihiirokane carry an edge of their own on top
        double attack = (2 * Math.pow(Math.max(hv, 0) / 400, 0.4) + clamp(0.15 * (dens - 8.9), -0.5, 1) + Fantasy.edge(metal.composition())) * warp;
        double attackSpeed = -0.04 * (dens - 8.9) + w[1];
        // mithril's own effects, by its share of the metal: quicker to dig and swing, and longer-lived
        double mithril = Fantasy.strength(metal, Fantasy.MITHRIL);
        speed *= 1 + Fantasy.MITHRIL_SPEED * mithril;
        dur *= 1 + Fantasy.MITHRIL_DURABILITY * mithril;
        attackSpeed += Fantasy.MITHRIL_ATTACK_SPEED * mithril;
        return new ToolStats(level, hv, tough, dens, (int) Math.max(8, Math.round(dur)), (float) speed, (float) attack, (float) attackSpeed, brittle);
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** These stats with the piece's inlays counted in: a diamond lifts the mining level a step and adds a flat
     * 250 uses; flint adds 2 damage and takes a fifth of the life. */
    public ToolStats withInlays(ItemStack piece) {
        int diamonds = Inlays.count(piece, Inlays.Inlay.DIAMOND);
        boolean flint = Inlays.count(piece, Inlays.Inlay.FLINT) > 0;
        if (diamonds == 0 && !flint) return this;
        Level up = Level.values()[Math.min(Level.values().length - 1, level.ordinal() + diamonds)];
        int life = (int) Math.max(8, Math.round(durability * (flint ? 0.8 : 1))) + 250 * diamonds; // flint chips: it wears the tool a fifth faster
        return new ToolStats(up, edgeHv, toughness, density, life, miningSpeed, attackBonus, attackSpeedBonus, brittle);
    }

    /** Blocking as a shield does: seconds to raise, degrees covered to each side, and the share of a blocked blow it stops. */
    private static net.minecraft.world.item.component.BlocksAttacks guard(net.minecraft.core.HolderLookup.Provider registries, float delay, float arc, float stops) {
        java.util.Optional<net.minecraft.core.HolderSet<net.minecraft.world.damagesource.DamageType>> bypass = registries == null ? java.util.Optional.empty()
                : java.util.Optional.of(registries.lookupOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE).getOrThrow(DamageTypeTags.BYPASSES_SHIELD));
        return new net.minecraft.world.item.component.BlocksAttacks(delay, 1f,
                List.of(new net.minecraft.world.item.component.BlocksAttacks.DamageReduction(arc, java.util.Optional.empty(), 0f, stops)),
                new net.minecraft.world.item.component.BlocksAttacks.ItemDamageFunction(3f, 1f, 1f), bypass,
                java.util.Optional.of(net.minecraft.sounds.SoundEvents.SHIELD_BLOCK), java.util.Optional.of(net.minecraft.sounds.SoundEvents.SHIELD_BREAK));
    }

    /** Writes the stats onto a tool stack (keeps its damage). */
    public void apply(ItemStack stack, ToolType type, String wood, net.minecraft.core.HolderLookup.Provider registries) {
        stack.set(DataComponents.MAX_DAMAGE, durability);
        // weight: a head of twice the metal digs and swings slower and hits harder, whatever it is shaped like
        double mass = type.ingots / 3.0;
        float dig = (float) (miningSpeed * Math.pow(mass, -0.25));
        if (type.mines != null) {
            var blocks = BuiltInRegistries.BLOCK;
            List<Tool.Rule> rules = new java.util.ArrayList<>();
            rules.add(Tool.Rule.deniesDrops(blocks.getOrThrow(level.incorrect)));
            rules.add(Tool.Rule.minesAndDrops(blocks.getOrThrow(type.mines), dig));
            if (type.alsoMines != null) rules.add(Tool.Rule.minesAndDrops(blocks.getOrThrow(type.alsoMines), dig));
            stack.set(DataComponents.TOOL, new Tool(rules, 1f, 1, true));
        }
        float baseSpeed = type == ToolType.SPEAR ? (float) (1 / 0.95 - 4) : type.speed;
        float baseAttack = type == ToolType.SPEAR ? 0 : type.attack;
        float hit = (float) (baseAttack + attackBonus * Math.sqrt(mass)) + Inlays.count(stack, Inlays.Inlay.NETHER_QUARTZ) + 2 * Inlays.count(stack, Inlays.Inlay.FLINT)
                + (float) (Fantasy.HIHIIRO_DAMAGE * Fantasy.strength(stack.get(Forge.METAL.get()), Fantasy.HIHIIROKANE))
                + (type.axe() ? (float) Abilities.cleave(density, type) : 0);
        float swing = (float) (baseSpeed + attackSpeedBonus - 0.15 * (mass - 1));
        var modifiers = ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, hit, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, swing, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
        if (type.reach > 0) {
            var id = net.minecraft.resources.Identifier.fromNamespaceAndPath("wrought", "reach");
            modifiers.add(Attributes.ENTITY_INTERACTION_RANGE, new AttributeModifier(id, type.reach, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
        }
        if (type.blade()) modifiers.add(Attributes.SWEEPING_DAMAGE_RATIO, new AttributeModifier(net.minecraft.resources.Identifier.fromNamespaceAndPath("wrought", "sweep"),
                Abilities.sweep(edgeHv), AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
        if (type.axe()) stack.set(DataComponents.WEAPON, new net.minecraft.world.item.component.Weapon(2, Abilities.shieldBreak(density, type)));
        if (type == ToolType.ULTRA_GREATSWORD) // raised across the body it guards as a shield does, at the cost of its own edge
            stack.set(DataComponents.BLOCKS_ATTACKS, guard(registries, 0.35f, 90, brittle ? 0.6f : 1f));
        if (type == ToolType.GREATSHIELD) {
            // a wall of metal: it covers more than a shield does, comes up slower and weighs on whoever carries it;
            // brittle metal lets part of every blow through
            stack.set(DataComponents.BLOCKS_ATTACKS, guard(registries, 0.4f, GREATSHIELD_ARC, brittle ? 0.6f : 1f));
            modifiers.add(Attributes.MOVEMENT_SPEED, new AttributeModifier(net.minecraft.resources.Identifier.fromNamespaceAndPath("wrought", "greatshield"),
                    -Math.min(0.3, 0.12 * density / 8.9), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL), EquipmentSlotGroup.HAND);
        }
        if (Inlays.count(stack, Inlays.Inlay.ECHO_SHARD) > 0) modifiers.add(Attributes.SNEAKING_SPEED,
                new AttributeModifier(net.minecraft.resources.Identifier.fromNamespaceAndPath("wrought", "inlay_echo_shard"), 0.45, AttributeModifier.Operation.ADD_VALUE),
                EquipmentSlotGroup.MAINHAND);
        if (Inlays.count(stack, Inlays.Inlay.PRISMARINE_CRYSTALS) > 0) modifiers.add(Attributes.SUBMERGED_MINING_SPEED,
                new AttributeModifier(net.minecraft.resources.Identifier.fromNamespaceAndPath("wrought", "inlay_prismarine_crystals"), 4, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL),
                EquipmentSlotGroup.MAINHAND);
        // additives that are plain bonuses: heavier, harder blows; a quicker step
        Metal metal = stack.get(Forge.METAL.get());
        if (metal != null) {
            var id = net.minecraft.resources.Identifier.fromNamespaceAndPath("wrought", "additives");
            double quartz = Additives.level(metal, Additives.Additive.QUARTZ), flintIn = Additives.level(metal, Additives.Additive.FLINT),
                    obsidian = Additives.level(metal, Additives.Additive.OBSIDIAN), crying = Additives.level(metal, Additives.Additive.CRYING_OBSIDIAN),
                    nautilus = Additives.level(metal, Additives.Additive.NAUTILUS), prismarine = Additives.level(metal, Additives.Additive.PRISMARINE);
            double damage = Additives.QUARTZ * quartz + Additives.FLINT * flintIn + Additives.OBSIDIAN * obsidian + Additives.CRYING * crying;
            double slow = Math.min(0.8, Additives.OBSIDIAN_SLOW * obsidian + Additives.CRYING_SLOW * crying);
            if (damage > 0) modifiers.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(id, damage, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
            if (slow > 0) modifiers.add(Attributes.ATTACK_SPEED, new AttributeModifier(id, -slow, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL), EquipmentSlotGroup.MAINHAND);
            if (obsidian + crying > 0) modifiers.add(Attributes.ATTACK_KNOCKBACK, new AttributeModifier(id, Additives.KNOCKBACK * (obsidian + crying), AttributeModifier.Operation.ADD_VALUE),
                    EquipmentSlotGroup.MAINHAND);
            if (nautilus > 0) {
                modifiers.add(Attributes.MOVEMENT_SPEED, new AttributeModifier(id, Additives.MOVE * nautilus, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL), EquipmentSlotGroup.MAINHAND);
                modifiers.add(Attributes.WATER_MOVEMENT_EFFICIENCY, new AttributeModifier(id, Math.min(1, Additives.SWIM * nautilus), AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
            }
            if (prismarine > 0) modifiers.add(Attributes.SUBMERGED_MINING_SPEED, new AttributeModifier(id, Additives.SUBMERGED * prismarine, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL),
                    EquipmentSlotGroup.MAINHAND);
        }
        if (wood.equals("acacia")) {
            var id = net.minecraft.resources.Identifier.fromNamespaceAndPath("wrought", "handle");
            modifiers.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(id, Handles.ACACIA_DAMAGE, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
            modifiers.add(Attributes.ATTACK_KNOCKBACK, new AttributeModifier(id, Handles.ACACIA_KNOCKBACK, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
        }
        if (wood.equals("poplar")) modifiers.add(Attributes.KNOCKBACK_RESISTANCE, new AttributeModifier(net.minecraft.resources.Identifier.fromNamespaceAndPath("wrought", "handle"),
                Handles.POPLAR_KNOCKBACK, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.HAND);
        if (wood.equals("mangrove")) modifiers.add(Attributes.SUBMERGED_MINING_SPEED, new AttributeModifier(net.minecraft.resources.Identifier.fromNamespaceAndPath("wrought", "handle"),
                Handles.MANGROVE_SUBMERGED, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
        // the Pleiades that are plain bonuses: Maia's quickness, Taygeta's luck, Atlas standing fast
        if (Inlays.count(stack, Inlays.Inlay.MAIA) > 0) {
            modifiers.add(Attributes.MOVEMENT_SPEED, new AttributeModifier(net.minecraft.resources.Identifier.fromNamespaceAndPath("wrought", "inlay_maia"),
                    Inlays.MAIA_SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL), EquipmentSlotGroup.MAINHAND);
            modifiers.add(Attributes.ATTACK_SPEED, new AttributeModifier(net.minecraft.resources.Identifier.fromNamespaceAndPath("wrought", "inlay_maia"),
                    Inlays.MAIA_SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL), EquipmentSlotGroup.MAINHAND);
        }
        if (Inlays.count(stack, Inlays.Inlay.TAYGETA) > 0) modifiers.add(Attributes.LUCK,
                new AttributeModifier(net.minecraft.resources.Identifier.fromNamespaceAndPath("wrought", "inlay_taygeta"), 1, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
        if (Inlays.count(stack, Inlays.Inlay.ATLAS) > 0) modifiers.add(Attributes.KNOCKBACK_RESISTANCE,
                new AttributeModifier(net.minecraft.resources.Identifier.fromNamespaceAndPath("wrought", "inlay_atlas"), 1, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
        stack.set(DataComponents.ATTRIBUTE_MODIFIERS, modifiers.build());
        if (registries == null || metal == null) return;
        var damage = registries.lookupOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE);
        // what the tool itself survives: an obsidian inlay, fire, lava and explosions; a nether wood handle or enough
        // netherite scrap in the metal, fire and lava; any netherite scrap at all, fire
        double scrap = Additives.share(metal, Additives.Additive.NETHERITE_SCRAP);
        if (Inlays.count(stack, Inlays.Inlay.OBSIDIAN) > 0) stack.set(DataComponents.DAMAGE_RESISTANT, new DamageResistant(damage.getOrThrow(FIRE_AND_EXPLOSIONS)));
        else if (wood.equals("crimson") || wood.equals("warped") || scrap >= Additives.LAVAPROOF || Fantasy.warm(metal)) stack.set(DataComponents.DAMAGE_RESISTANT, new DamageResistant(damage.getOrThrow(DamageTypeTags.IS_FIRE)));
        else if (scrap > 0) stack.set(DataComponents.DAMAGE_RESISTANT, new DamageResistant(damage.getOrThrow(FIRE_NOT_LAVA)));
        else stack.remove(DataComponents.DAMAGE_RESISTANT);
    }
}

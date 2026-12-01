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

    /** Mining levels: the vanilla tiers a level maps to, its hardness threshold (HV) and toughness floor. */
    public enum Level {
        WOOD("wood", BlockTags.INCORRECT_FOR_WOODEN_TOOL, 0, 0),
        STONE("stone", BlockTags.INCORRECT_FOR_STONE_TOOL, 90, 0.3),
        COPPER("copper", BlockTags.INCORRECT_FOR_COPPER_TOOL, 120, 0.3),
        IRON("iron", BlockTags.INCORRECT_FOR_IRON_TOOL, 170, 0.35),
        DIAMOND("diamond", BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 550, 0.4);

        public final String label;
        public final TagKey<Block> incorrect;
        public final double hv, toughness;

        Level(String label, TagKey<Block> incorrect, double hv, double toughness) {
            this.label = label;
            this.incorrect = incorrect;
            this.hv = hv;
            this.toughness = toughness;
        }
    }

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
        double hv = metal.edgeHv(), tough = p.toughness(), dens = p.density();
        Level level = Level.WOOD;
        for (Level l : Level.values()) if (hv >= l.hv && tough >= l.toughness) level = l;
        boolean brittle = tough < BRITTLE;
        double[] w = WOODS.getOrDefault(wood, WOODS.get("oak"));
        double dur = (30 + 1500 * Math.pow(Math.max(tough, 0), 1.5) * Math.pow(Math.max(hv, 0) / 600, 1.4)) * w[0] * (brittle ? 0.25 : 1) * (1 - 0.6 * scorch);
        double speed = (2 + 6 * Math.pow(clamp((hv - 20) / 530, 0, 1.2), 0.7)) * Math.pow(8.9 / dens, 0.3);
        double attack = 3 * Math.pow(clamp(hv / 550, 0, 1.3), 0.7) + Math.max(-0.5, 0.15 * (dens - 8.9));
        double attackSpeed = -0.04 * (dens - 8.9) + w[1];
        return new ToolStats(level, hv, tough, dens, (int) Math.max(8, Math.round(dur)), (float) speed, (float) attack, (float) attackSpeed, brittle);
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** Writes the stats onto a tool stack (keeps its damage). */
    public void apply(ItemStack stack, ToolType type, String wood, net.minecraft.core.HolderLookup.Provider registries) {
        stack.set(DataComponents.MAX_DAMAGE, durability);
        if (type.mines != null) {
            var blocks = BuiltInRegistries.BLOCK;
            stack.set(DataComponents.TOOL, new Tool(List.of(
                    Tool.Rule.deniesDrops(blocks.getOrThrow(level.incorrect)),
                    Tool.Rule.minesAndDrops(blocks.getOrThrow(type.mines), miningSpeed)), 1f, 1, true));
        }
        float baseSpeed = type == ToolType.SPEAR ? (float) (1 / 0.95 - 4) : type.speed;
        float baseAttack = type == ToolType.SPEAR ? 0 : type.attack;
        stack.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, baseAttack + attackBonus, AttributeModifier.Operation.ADD_VALUE),
                        EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, baseSpeed + attackSpeedBonus, AttributeModifier.Operation.ADD_VALUE),
                        EquipmentSlotGroup.MAINHAND)
                .build());
        if (wood.equals("crimson") || wood.equals("warped"))
            stack.set(DataComponents.DAMAGE_RESISTANT, new DamageResistant(
                    registries.lookupOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE).getOrThrow(DamageTypeTags.IS_FIRE)));
    }
}

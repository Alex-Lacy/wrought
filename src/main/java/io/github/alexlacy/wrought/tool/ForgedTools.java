package io.github.alexlacy.wrought.tool;

import com.mojang.serialization.Codec;
import io.github.alexlacy.wrought.Wrought;
import io.github.alexlacy.wrought.look.MetalLook;
import io.github.alexlacy.wrought.spike.LookSpike;
import io.github.alexlacy.wrought.spike.Spikes;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.Tool;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The first playable slice: forged tools and their heads, shown in a creative tab (and JEI) in a spread of metals,
 * finishes, tempers, grain and handle woods, so their looks can be checked in game. There is no forging yet; the
 * stats are placeholders until the balance pass.
 *
 * <p>Each stack carries what it is made of (the {@code wrought:metal} component, plus {@code wrought:handle} for a
 * tool) and the look derived from it in vanilla's custom_model_data, which the item models read: floats [grain
 * level, finish], flag [tempered], colours [alloy, additive, temper film, handle wood].
 */
public final class ForgedTools {
    private ForgedTools() {}

    public static final DeferredRegister.Items ITEMS = Spikes.ITEMS;
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Wrought.MODID);

    /** The handle's wood, by vanilla wood name (oak, spruce, ..., crimson, warped). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> HANDLE = Spikes.COMPONENTS.register("handle",
            () -> new DataComponentType.Builder<String>().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());

    /** A tool type: its item, its head part, and what it mines. */
    public enum Type {
        PICKAXE("pickaxe", "pickaxe_head", BlockTags.MINEABLE_WITH_PICKAXE, 1f, -2.8f),
        AXE("axe", "axe_head", BlockTags.MINEABLE_WITH_AXE, 5f, -3.1f),
        SHOVEL("shovel", "shovel_head", BlockTags.MINEABLE_WITH_SHOVEL, 1.5f, -3f),
        HOE("hoe", "hoe_head", BlockTags.MINEABLE_WITH_HOE, -1f, -1f),
        SWORD("sword", "sword_blade", null, 3f, -2.4f);

        public final String name, part;
        public final TagKey<Block> mines;
        /** Attack damage before the metal's bonus, and attack speed, as vanilla's tools of the same kind. */
        public final float attack, speed;
        DeferredItem<Item> tool, head;

        Type(String name, String part, TagKey<Block> mines, float attack, float speed) {
            this.name = name;
            this.part = part;
            this.mines = mines;
            this.attack = attack;
            this.speed = speed;
        }

        public Item tool() {
            return tool.get();
        }

        public Item head() {
            return head.get();
        }
    }

    /** The vanilla tier a metal mines at, for now (mining level will come from computed hardness). */
    public enum Tier {
        STONE(BlockTags.INCORRECT_FOR_STONE_TOOL, 1, "stone"),
        IRON(BlockTags.INCORRECT_FOR_IRON_TOOL, 2, "iron"),
        DIAMOND(BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 3, "diamond"),
        NETHERITE(BlockTags.INCORRECT_FOR_NETHERITE_TOOL, 4, "netherite");

        final TagKey<Block> incorrect;
        final float attackBonus;
        final String label;

        Tier(TagKey<Block> incorrect, float attackBonus, String label) {
            this.incorrect = incorrect;
            this.attackBonus = attackBonus;
            this.label = label;
        }
    }

    /** A worked metal to show, with placeholder stats: what it mines, durability and mining speed. */
    public record Preset(String id, String name, LookSpike.Metal metal, Tier tier, int durability, float speed, String wood, String note) {}

    public static final Map<String, Preset> PRESETS = new LinkedHashMap<>();

    private static void preset(String id, String name, Map<String, Double> comp, MetalLook.Finish finish, int additiveRgb, float additive, int temperC,
                               Tier tier, int durability, float speed, String wood, String note) {
        PRESETS.put(id, new Preset(id, name, new LookSpike.Metal(comp, finish, additiveRgb, additive, temperC, id.hashCode()), tier, durability, speed, wood, note));
    }

    static {
        preset("copper", "Cast copper", Map.of("cu", 1.0), MetalLook.Finish.CAST, 0xF2F2F2, 0, 0, Tier.STONE, 180, 5f, "oak",
                "Poured straight from the mould");
        preset("arsenical_copper", "Arsenical copper", Map.of("cu", 0.97, "as", 0.03), MetalLook.Finish.FORGED, 0xF2F2F2, 0, 0, Tier.STONE, 240, 5.5f, "birch",
                "Stony peaks copper, cold-hammered");
        preset("tumbaga", "Tumbaga", Map.of("cu", 0.7, "au", 0.3), MetalLook.Finish.CAST, 0xF2F2F2, 0, 0, Tier.IRON, 200, 5.5f, "acacia",
                "Copper and gold");
        preset("red_gold", "Red gold", Map.of("au", 0.75, "cu", 0.25), MetalLook.Finish.FORGED, 0xF2F2F2, 0, 0, Tier.STONE, 110, 9f, "cherry",
                "Wooded badlands gold: soft, fast");
        preset("wrought_iron", "Wrought iron", Map.of("fe", 0.997, "c", 0.001, "p", 0.002), MetalLook.Finish.FORGED, 0xD8D2C0, 0.004f, 0, Tier.IRON, 320, 6f, "spruce",
                "Bog iron, a little slag left in");
        preset("steel_straw", "Steel (straw temper)", Map.of("fe", 0.992, "c", 0.008), MetalLook.Finish.FORGED, 0xF2F2F2, 0, 230, Tier.IRON, 450, 7f, "dark_oak",
                "Quenched in water, tempered at 230 C");
        preset("steel_blue", "Spring steel (blue temper)", Map.of("fe", 0.994, "c", 0.006), MetalLook.Finish.FORGED, 0xF2F2F2, 0, 295, Tier.IRON, 650, 6f, "jungle",
                "Quenched in tallow, tempered at 295 C");
        preset("steel_quenched", "Steel (as quenched)", Map.of("fe", 0.992, "c", 0.008), MetalLook.Finish.QUENCHED, 0xF2F2F2, 0, 0, Tier.IRON, 160, 7.5f, "mangrove",
                "Hard and brittle: never tempered");
        preset("wootz", "Crucible steel", Map.of("fe", 0.983, "c", 0.015, "v", 0.002), MetalLook.Finish.FORGED, 0xE9EEF2, 0.03f, 0, Tier.DIAMOND, 900, 8f, "pale_oak",
                "Banded by 3% inclusions");
        preset("hihiirokane", "Hihiirokane", Map.of("hihiirokane", 1.0), MetalLook.Finish.FORGED, 0xF2F2F2, 0, 0, Tier.NETHERITE, 1900, 10f, "warped",
                "From under the bedrock");
    }

    /** Handle woods, with the colour their handle is tinted. */
    public static final Map<String, Integer> WOODS = new LinkedHashMap<>();

    static {
        WOODS.put("oak", 0xB8945F);
        WOODS.put("spruce", 0x7A5A34);
        WOODS.put("birch", 0xD7CB8D);
        WOODS.put("jungle", 0xB88764);
        WOODS.put("acacia", 0xBA6337);
        WOODS.put("dark_oak", 0x4F3220);
        WOODS.put("mangrove", 0x773934);
        WOODS.put("cherry", 0xE3B3AD);
        WOODS.put("pale_oak", 0xE8DCD5);
        WOODS.put("bamboo", 0xD9C56A);
        WOODS.put("crimson", 0x7E3A56);
        WOODS.put("warped", 0x3A8E8C);
    }

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("wrought", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.wrought"))
            .icon(() -> tool(Type.PICKAXE, PRESETS.get("steel_straw"), "dark_oak"))
            .displayItems((params, out) -> out.acceptAll(showcase()))
            .build());

    public static void register(IEventBus modBus) {
        for (Type t : Type.values()) {
            t.tool = ITEMS.registerItem("forged_" + t.name, Item::new, p -> switch (t) {
                case PICKAXE -> p.pickaxe(ToolMaterial.IRON, t.attack, t.speed);
                case AXE -> p.axe(ToolMaterial.IRON, t.attack, t.speed);
                case SHOVEL -> p.shovel(ToolMaterial.IRON, t.attack, t.speed);
                case HOE -> p.hoe(ToolMaterial.IRON, t.attack, t.speed);
                case SWORD -> p.sword(ToolMaterial.IRON, t.attack, t.speed);
            });
            t.head = ITEMS.registerItem(t.part, Item::new, p -> p.stacksTo(16));
        }
        TABS.register(modBus);
    }

    /** Everything in the creative tab, in rows: each metal's five tools and five heads, then every handle wood, then every temper. */
    public static List<ItemStack> showcase() {
        List<ItemStack> out = new ArrayList<>();
        for (Preset p : PRESETS.values()) {
            for (Type t : Type.values()) out.add(tool(t, p, p.wood()));
            for (Type t : Type.values()) out.add(head(t, p));
        }
        Preset steel = PRESETS.get("steel_straw");
        for (String wood : WOODS.keySet()) if (!wood.equals(steel.wood())) out.add(tool(Type.PICKAXE, steel, wood));
        for (int c : new int[]{200, 220, 240, 255, 265, 275, 285, 295, 310}) {
            var m = steel.metal();
            Preset tempered = new Preset("steel_" + c, "Steel (tempered at " + c + " C)",
                    new LookSpike.Metal(m.composition(), m.finish(), m.additiveRgb(), m.additiveFraction(), c, m.seed()), Tier.IRON, 450, 7f, "oak", "");
            out.add(tool(Type.SWORD, tempered, "oak"));
        }
        for (float f : new float[]{0.002f, 0.01f, 0.03f, 0.1f}) {
            var m = PRESETS.get("wootz").metal();
            Preset grained = new Preset("wootz", String.format(Locale.ROOT, "Crucible steel (%.1f%% inclusions)", f * 100),
                    new LookSpike.Metal(m.composition(), m.finish(), m.additiveRgb(), f, 0, m.seed()), Tier.DIAMOND, 900, 8f, "oak", "");
            out.add(tool(Type.SWORD, grained, "oak"));
        }
        // The other prototypes: hihiirokane and antarcticite.
        out.add(new ItemStack(Spikes.HIHIIRO_ORE_ITEM.get()));
        out.add(new ItemStack(Spikes.RAW_HIHIIROKANE.get()));
        out.add(new ItemStack(Spikes.ANTARCTICITE_BLADE.get()));
        return out;
    }

    /** The look as custom_model_data: floats [grain level, finish], flag [tempered], colours [alloy, additive, temper, wood]. */
    public static CustomModelData modelData(LookSpike.Metal m, String wood) {
        int temper = MetalLook.temperColour(m.temperC());
        boolean tempered = temper >= 0 && m.finish() != MetalLook.Finish.QUENCHED;
        return new CustomModelData(
                List.of((float) MetalLook.patternLevel(m.additiveFraction()), (float) m.finish().ordinal()),
                List.of(tempered), List.of(),
                List.of(MetalLook.alloyColour(m.composition()), m.additiveRgb(), tempered ? temper : 0xFFFFFF, WOODS.getOrDefault(wood, 0xB8945F)));
    }

    /** A head (part) of this metal. */
    public static ItemStack head(Type type, Preset p) {
        ItemStack s = new ItemStack(type.head());
        s.set(Spikes.METAL.get(), p.metal());
        s.set(DataComponents.CUSTOM_MODEL_DATA, modelData(p.metal(), "oak"));
        s.set(DataComponents.ITEM_NAME, Component.literal(p.name() + " " + type.part.replace('_', ' ')));
        s.set(DataComponents.LORE, lore(p, null));
        return s;
    }

    /** A finished tool of this metal with a handle of this wood, mining and hitting by the preset's placeholder stats. */
    public static ItemStack tool(Type type, Preset p, String wood) {
        ItemStack s = new ItemStack(type.tool());
        s.set(Spikes.METAL.get(), p.metal());
        s.set(HANDLE.get(), wood);
        s.set(DataComponents.CUSTOM_MODEL_DATA, modelData(p.metal(), wood));
        s.set(DataComponents.ITEM_NAME, Component.literal(p.name() + " " + type.name));
        s.set(DataComponents.LORE, lore(p, wood));
        s.set(DataComponents.MAX_DAMAGE, p.durability());
        if (type.mines != null) {
            var blocks = BuiltInRegistries.acquireBootstrapRegistrationLookup(BuiltInRegistries.BLOCK);
            s.set(DataComponents.TOOL, new Tool(List.of(
                    Tool.Rule.deniesDrops(blocks.getOrThrow(p.tier().incorrect)),
                    Tool.Rule.minesAndDrops(blocks.getOrThrow(type.mines), p.speed())), 1f, 1, true));
        }
        s.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, type.attack + p.tier().attackBonus, AttributeModifier.Operation.ADD_VALUE),
                        EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, type.speed, AttributeModifier.Operation.ADD_VALUE),
                        EquipmentSlotGroup.MAINHAND)
                .build());
        return s;
    }

    static ItemLore lore(Preset p, String wood) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(composition(p.metal().composition())).withStyle(ChatFormatting.GRAY));
        var m = p.metal();
        String how = m.finish().name().toLowerCase(Locale.ROOT) + (m.temperC() >= 200 && m.finish() != MetalLook.Finish.QUENCHED ? ", tempered at " + m.temperC() + " C" : "")
                + (m.additiveFraction() > 0 ? String.format(Locale.ROOT, ", %.1f%% inclusions", m.additiveFraction() * 100) : "");
        lines.add(Component.literal(how.substring(0, 1).toUpperCase(Locale.ROOT) + how.substring(1)).withStyle(ChatFormatting.GRAY));
        if (!p.note().isEmpty()) lines.add(Component.literal(p.note()).withStyle(ChatFormatting.DARK_GRAY));
        if (wood != null) lines.add(Component.literal("Handle: " + wood.replace('_', ' ')).withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("Mines like " + p.tier().label + " (placeholder stats)").withStyle(ChatFormatting.DARK_GRAY));
        return new ItemLore(lines);
    }

    static final Map<String, String> ELEMENT_NAMES = Map.ofEntries(Map.entry("fe", "iron"), Map.entry("c", "carbon"), Map.entry("cu", "copper"),
            Map.entry("au", "gold"), Map.entry("ag", "silver"), Map.entry("as", "arsenic"), Map.entry("p", "phosphorus"), Map.entry("v", "vanadium"),
            Map.entry("sn", "tin"), Map.entry("ni", "nickel"), Map.entry("ti", "titanium"), Map.entry("hihiirokane", "hihiirokane"));

    /** "98.3% iron, 1.5% carbon, 0.2% vanadium", largest first. */
    static String composition(Map<String, Double> comp) {
        double total = comp.values().stream().mapToDouble(Double::doubleValue).sum();
        return comp.entrySet().stream().sorted((a, b) -> Double.compare(b.getValue(), a.getValue()))
                .map(e -> {
                    double pct = 100 * e.getValue() / total;
                    return (pct >= 10 ? String.format(Locale.ROOT, "%.0f", pct) : String.format(Locale.ROOT, "%.1f", pct)) + "% "
                            + ELEMENT_NAMES.getOrDefault(e.getKey(), e.getKey());
                })
                .reduce((a, b) -> a + ", " + b).orElse("");
    }
}

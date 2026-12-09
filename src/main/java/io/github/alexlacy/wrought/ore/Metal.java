package io.github.alexlacy.wrought.ore;

import io.github.alexlacy.wrought.Wrought;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** The metals Wrought's ore types and grades are for. Mithril and hihiirokane join here later. */
public enum Metal implements StringRepresentable {
    IRON("iron", "Fe"),
    COPPER("copper", "Cu"),
    GOLD("gold", "Au");

    public static final StringRepresentable.EnumCodec<Metal> CODEC = StringRepresentable.fromEnum(Metal::values);

    private final String name;
    private final String symbol;
    private final TagKey<Item> oreTag;

    Metal(String name, String symbol) {
        this.name = name;
        this.symbol = symbol;
        this.oreTag = TagKey.create(Registries.ITEM, Wrought.id("ore/" + name));
    }

    /** Element symbol, such as "Fe". */
    public String symbol() {
        return symbol;
    }

    /** The vanilla raw ore item, such as raw iron. */
    public Item rawItem() {
        return switch (this) {
            case IRON -> Items.RAW_IRON;
            case COPPER -> Items.RAW_COPPER;
            case GOLD -> Items.RAW_GOLD;
        };
    }

    /** The vanilla ingot, which is always trade grade. */
    public Item ingot() {
        return switch (this) {
            case IRON -> Items.IRON_INGOT;
            case COPPER -> Items.COPPER_INGOT;
            case GOLD -> Items.GOLD_INGOT;
        };
    }

    /** Raw item, raw block, stone ore and deepslate ore of this metal: {@code #wrought:ore/<metal>}. */
    public TagKey<Item> oreTag() {
        return oreTag;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}

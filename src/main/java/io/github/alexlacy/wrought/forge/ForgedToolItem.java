package io.github.alexlacy.wrought.forge;

import net.minecraft.world.item.Item;

/** A forged tool or weapon: head plus handle. Its stats live on the stack, worked out from the head's metal at assembly. */
public class ForgedToolItem extends Item {
    private final ToolType type;

    public ForgedToolItem(ToolType type, Item.Properties properties) {
        super(properties);
        this.type = type;
    }

    public ToolType type() {
        return type;
    }
}

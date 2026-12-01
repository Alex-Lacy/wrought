package io.github.alexlacy.wrought.forge;

import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

/**
 * The tier 1 tool and weapon types (3-ingot heads). Hafted tools take one handle; tanged blades (swords, katanas,
 * daggers) take two, the scales. Guard and pommel come out of the mould with the blade.
 */
public enum ToolType {
    PICKAXE("pickaxe", "pickaxe_head", false, BlockTags.MINEABLE_WITH_PICKAXE, 1f, -2.8f, 0.18f, 0.2),
    AXE("axe", "axe_head", false, BlockTags.MINEABLE_WITH_AXE, 5f, -3.1f, 0.20f, 0.2),
    SHOVEL("shovel", "shovel_head", false, BlockTags.MINEABLE_WITH_SHOVEL, 1.5f, -3f, 0.10f, 0.4),
    HOE("hoe", "hoe_head", false, BlockTags.MINEABLE_WITH_HOE, -1f, -1f, 0.10f, 0.3),
    SPEAR("spear", "spear_head", false, null, 1f, -2.9f, 0.12f, 0.5),
    SWORD("sword", "sword_blade", true, null, 3f, -2.4f, 0.14f, 1.0),
    KATANA("katana", "katana_blade", true, null, 2.5f, -2.2f, 0.14f, 1.2),
    DAGGER("dagger", "dagger_blade", true, null, 1.5f, -1.6f, 0.10f, 0.5);

    public final String name, part;
    /** Two handles (scales) instead of one haft. */
    public final boolean tanged;
    public final TagKey<Block> mines;
    /** Attack damage before the metal's bonus, and attack speed, as vanilla's tools of the same kind. */
    public final float attack, speed;
    /** Ingots in the head (tier 1). */
    public final int ingots = 3;

    /** Thickness of the working edge or point (inches): thicker ones harden less deeply and crack more in a quench. */
    public final float section;
    /** How prone the shape is to warp in a quench (long thin blades most). */
    public final double warpiness;

    ToolType(String name, String part, boolean tanged, TagKey<Block> mines, float attack, float speed, float section, double warpiness) {
        this.section = section;
        this.warpiness = warpiness;
        this.name = name;
        this.part = part;
        this.tanged = tanged;
        this.mines = mines;
        this.attack = attack;
        this.speed = speed;
    }

    public int nuggets() {
        return ingots * 9;
    }

    public boolean isWeapon() {
        return mines == null;
    }
}

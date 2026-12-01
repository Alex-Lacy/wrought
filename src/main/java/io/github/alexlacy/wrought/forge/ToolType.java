package io.github.alexlacy.wrought.forge;

import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

/**
 * The tool and weapon types. Tier 1 heads take 3 ingots, tier 2 take 6 (the combination tools and the battleaxe) and
 * the scythe; tier 3 take 9 (sledgehammer, greatsword, naginata); tier 4 take 18 (ultra greatsword, oodachi,
 * greatshield) and are cast in a mould of two halves. Hafted tools take one handle; tanged blades (swords, katanas,
 * daggers, the great blades) take two, the scales. Guard and pommel come out of the mould with the blade.
 *
 * <p>A type gives only a shape: what it digs, its base swing, its reach. How well it does any of it comes from the
 * metal, and a heavier head swings slower and hits harder by its weight alone (see {@link ToolStats}).
 */
public enum ToolType {
    PICKAXE("pickaxe", "pickaxe_head", false, BlockTags.MINEABLE_WITH_PICKAXE, null, 3, 1f, -2.8f, 0, 0.18f, 0.2),
    AXE("axe", "axe_head", false, BlockTags.MINEABLE_WITH_AXE, null, 3, 5f, -3.1f, 0, 0.20f, 0.2),
    SHOVEL("shovel", "shovel_head", false, BlockTags.MINEABLE_WITH_SHOVEL, null, 3, 1.5f, -3f, 0, 0.10f, 0.4),
    HOE("hoe", "hoe_head", false, BlockTags.MINEABLE_WITH_HOE, null, 3, -1f, -1f, 0, 0.10f, 0.3),
    SPEAR("spear", "spear_head", false, null, null, 3, 1f, -2.9f, 0, 0.12f, 0.5),
    SWORD("sword", "sword_blade", true, null, null, 3, 3f, -2.4f, 0, 0.14f, 1.0),
    KATANA("katana", "katana_blade", true, null, null, 3, 2.5f, -2.2f, 0, 0.14f, 1.2),
    DAGGER("dagger", "dagger_blade", true, null, null, 3, 1.5f, -1.6f, 0, 0.10f, 0.5),
    // tier 2: two tools on one haft dig both kinds of block (and use the first one's right-click), or one big axe
    SHOVEL_PICKAXE("shovel_pickaxe", "shovel_pickaxe_head", false, BlockTags.MINEABLE_WITH_SHOVEL, BlockTags.MINEABLE_WITH_PICKAXE, 6, 1.5f, -3f, 0, 0.18f, 0.3),
    PICKAXE_AXE("pickaxe_axe", "pickaxe_axe_head", false, BlockTags.MINEABLE_WITH_AXE, BlockTags.MINEABLE_WITH_PICKAXE, 6, 5f, -3.1f, 0, 0.20f, 0.3),
    SHOVEL_AXE("shovel_axe", "shovel_axe_head", false, BlockTags.MINEABLE_WITH_AXE, BlockTags.MINEABLE_WITH_SHOVEL, 6, 5f, -3.1f, 0, 0.20f, 0.3),
    SHOVEL_HOE("shovel_hoe", "shovel_hoe_head", false, BlockTags.MINEABLE_WITH_HOE, BlockTags.MINEABLE_WITH_SHOVEL, 6, 1.5f, -3f, 0, 0.10f, 0.4),
    BATTLEAXE("battleaxe", "battleaxe_head", false, null, null, 6, 6f, -3.1f, 0, 0.20f, 0.3),
    /** Reaps ripe crops three blocks square and leaves them replanted (see {@link AreaTools}). */
    SCYTHE("scythe", "scythe_blade", false, BlockTags.MINEABLE_WITH_HOE, null, 6, 3f, -2.6f, 0.5, 0.10f, 0.8),
    // tier 3: the sledgehammer breaks three blocks square (see {@link AreaTools})
    SLEDGEHAMMER("sledgehammer", "sledgehammer_head", false, BlockTags.MINEABLE_WITH_PICKAXE, null, 9, 6f, -3.2f, 0, 0.50f, 0.05),
    GREATSWORD("greatsword", "greatsword_blade", true, null, null, 9, 5f, -2.7f, 1.0, 0.18f, 1.4),
    NAGINATA("naginata", "naginata_blade", false, null, null, 9, 3.5f, -2.6f, 1.5, 0.14f, 1.3),
    // tier 4: cast across a two-block mould
    ULTRA_GREATSWORD("ultra_greatsword", "ultra_greatsword_blade", true, null, null, 18, 7f, -2.65f, 1.5, 0.22f, 1.6),
    OODACHI("oodachi", "oodachi_blade", true, null, null, 18, 5.5f, -2.5f, 2.0, 0.16f, 1.8),
    /** Blocks like a shield, over a wider arc, and slows whoever carries it (see {@link ToolStats}). */
    GREATSHIELD("greatshield", "greatshield_plate", false, null, null, 18, 2f, -2.6f, 0, 0.30f, 0.6);

    public final String name, part;
    /** Two handles (scales) instead of one haft. */
    public final boolean tanged;
    /** The blocks it digs; the second is only set for a combination tool. */
    public final TagKey<Block> mines, alsoMines;
    /** Extra reach over a bare hand, in blocks. */
    public final double reach;
    /** Attack damage before the metal's bonus, and attack speed, as vanilla's tools of the same kind. */
    public final float attack, speed;
    /** Ingots in the head: 3, 6, 9 or 18 by tier. */
    public final int ingots;

    /** Thickness of the working edge or point (inches): thicker ones harden less deeply and crack more in a quench. */
    public final float section;
    /** How prone the shape is to warp in a quench (long thin blades most). */
    public final double warpiness;

    ToolType(String name, String part, boolean tanged, TagKey<Block> mines, TagKey<Block> alsoMines, int ingots, float attack, float speed, double reach,
             float section, double warpiness) {
        this.alsoMines = alsoMines;
        this.ingots = ingots;
        this.reach = reach;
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

    /** A long cutting blade: it sweeps. */
    public boolean blade() {
        return this == SWORD || this == KATANA || this == GREATSWORD || this == ULTRA_GREATSWORD || this == OODACHI;
    }

    /** An axe head: it cleaves. */
    public boolean axe() {
        return this == AXE || this == PICKAXE_AXE || this == SHOVEL_AXE || this == BATTLEAXE;
    }

    /** Takes both hands: nothing in the off hand can be used while it is held. */
    public boolean twoHanded() {
        return this == ULTRA_GREATSWORD || this == OODACHI;
    }

    public boolean isWeapon() {
        return mines == null;
    }
}

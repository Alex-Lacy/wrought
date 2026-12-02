package io.github.alexlacy.wrought.forge;

import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.GameEventTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * The handle's side of a tool: the finish rubbed into the wood, and what each wood is good for.
 *
 * <p>A finish (tallow or honeycomb wax, crafted onto the tool) lets the handle soak up some of the shock: while it
 * lasts, a share of the wear never reaches the tool. It wears off with use and is renewed the same way.
 *
 * <p>Woods: oak is the plain default; dark oak lasts longest and is heavy; bamboo is the lightest and quickest; birch
 * takes a finish best; cherry holds one longest; jungle doesn't lose its finish in rain or water; spruce never lets
 * the cold into the hand (no freezing while it is held); mangrove works better under water; acacia hits a little
 * harder and knocks back further; pale oak is silent to sculk and the warden; crimson and warped don't burn.
 */
public final class Handles {
    private Handles() {}

    /** Uses a fresh finish lasts, and the share of wear it spares the tool. */
    public static final int FINISH_USES = 300;
    public static final double FINISH_SPARES = 0.2, BIRCH_SPARES = 0.35, CHERRY_LASTS = 2;
    /** Acacia: extra damage and knockback. Mangrove: added to the submerged mining speed (0.2 without aqua affinity). */
    public static final double ACACIA_DAMAGE = 0.5, ACACIA_KNOCKBACK = 0.5, MANGROVE_SUBMERGED = 0.3;

    /** Poplar soaks up shock: knockback its holder resists, the share of a block's wear it saves, and the share of what gets past a block it takes off. */
    public static final double POPLAR_KNOCKBACK = 0.35, POPLAR_BLOCK_WEAR = 0.4, POPLAR_BLOCK_THROUGH = 0.25;

    public static final Map<String, String> PERKS = Map.ofEntries(
            Map.entry("poplar", "Soaks up shock: less knockback, and blocking costs less"),
            Map.entry("oak", "Plain and dependable"),
            Map.entry("dark_oak", "Lasts longest; heavy in the hand"),
            Map.entry("bamboo", "Lightest and quickest; wears sooner"),
            Map.entry("birch", "Takes a finish best"),
            Map.entry("cherry", "Holds a finish twice as long"),
            Map.entry("jungle", "Its finish doesn't wear in rain or water"),
            Map.entry("spruce", "Keeps the cold out: no freezing while held"),
            Map.entry("mangrove", "Works better under water"),
            Map.entry("acacia", "Hits a little harder and knocks back further"),
            Map.entry("pale_oak", "Silent to sculk and the warden"),
            Map.entry("crimson", "Doesn't burn"),
            Map.entry("warped", "Doesn't burn"));

    public static boolean finishes(ItemStack s) {
        return s.is(Forge.TALLOW.get()) || s.is(Items.HONEYCOMB);
    }

    /** How many uses a fresh finish lasts on this wood. */
    public static int fresh(String wood) {
        return (int) Math.round(FINISH_USES * ("cherry".equals(wood) ? CHERRY_LASTS : 1));
    }

    /** The tool freshly finished. */
    public static ItemStack finished(ItemStack tool) {
        ItemStack out = tool.copy();
        out.set(Forge.FINISH.get(), fresh(tool.getOrDefault(Forge.HANDLE.get(), "oak")));
        return out;
    }

    /**
     * Wear about to reach a tool: a finished handle spares it some, and each point wears the finish. Returns the wear
     * that gets through.
     */
    public static int wear(ItemStack tool, int amount, LivingEntity user) {
        int finish = tool.getOrDefault(Forge.FINISH.get(), 0);
        if (finish <= 0 || amount <= 0) return amount;
        String wood = tool.getOrDefault(Forge.HANDLE.get(), "oak");
        double spares = wood.equals("birch") ? BIRCH_SPARES : FINISH_SPARES;
        var random = user != null ? user.getRandom() : net.minecraft.util.RandomSource.create();
        int through = 0;
        for (int i = 0; i < amount; i++) if (random.nextDouble() >= spares) through++;
        if (!(wood.equals("jungle") && user != null && user.isInWaterOrRain())) {
            if (finish - amount > 0) tool.set(Forge.FINISH.get(), finish - amount);
            else tool.remove(Forge.FINISH.get());
        }
        return through;
    }

    private static String held(LivingEntity entity) {
        ItemStack s = entity.getMainHandItem();
        return s.getItem() instanceof ForgedToolItem ? s.getOrDefault(Forge.HANDLE.get(), "oak") : "";
    }

    /** Poplar: a block with it wears the tool less, and less of the blow gets past. Runs after the weapon's own say on the block. */
    public static void onShieldBlock(net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent event) {
        LivingEntity entity = event.getEntity();
        ItemStack with = entity.getUseItem();
        if (!event.getBlocked() || !(with.getItem() instanceof ForgedToolItem) || !"poplar".equals(with.get(Forge.HANDLE.get()))) return;
        float blow = event.getDamageContainer().getNewDamage(), blocked = event.getBlockedDamage();
        blocked += (float) ((blow - blocked) * POPLAR_BLOCK_THROUGH);
        event.setBlockedDamage(blocked);
        var blocks = with.get(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS);
        int wear = event.shieldDamage() >= 0 ? event.shieldDamage() : blocks == null ? 0 : blocks.itemDamage().apply(blocked);
        event.setShieldDamage((int) Math.round(wear * (1 - POPLAR_BLOCK_WEAR)));
    }

    /** Spruce keeps the cold out. */
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.getTicksFrozen() > 0 && held(player).equals("spruce")) player.setTicksFrozen(0);
    }

    /** Pale oak: nothing its holder does makes a vibration. */
    public static void onGameEvent(VanillaGameEvent event) {
        if (event.getCause() instanceof LivingEntity cause && event.getVanillaEvent().is(GameEventTags.VIBRATIONS) && held(cause).equals("pale_oak")) event.setCanceled(true);
    }
}

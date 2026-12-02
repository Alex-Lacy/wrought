package io.github.alexlacy.wrought.forge;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * The spark test: sneak-use a piece of metal on a vanilla grindstone and read its sparks. Iron throws long plain
 * streaks; the more carbon, the more the streaks burst into forks and stars, until cast iron gives only short dull red
 * ones. Metals other than iron throw none. It costs nothing and gives a band, not a number. A tap is the spark test;
 * holding it there polishes the piece (see {@link Polish}).
 */
public final class SparkTest {
    private SparkTest() {}

    /** Carbon as the iron in the piece sees it (percent), and how much of the piece is iron: together they are the sparks. */
    static double[] sparks(Metal m) {
        var iron = Thermal.iron(m);
        return iron == null ? new double[]{0, 0} : new double[]{iron.wt().getOrDefault("C", 0.0), iron.share()};
    }

    /**
     * What the sparks of this metal look like. Only iron sparks: how many there are goes with how much of the piece is
     * iron, how they burst with the carbon in that iron, and a few other metals in it change the pattern.
     */
    public static String read(Metal m) {
        double[] k = sparks(m);
        double c = k[0], iron = k[1];
        if (iron < 0.02) return "No sparks";
        String sparks = c < 0.1 ? "Long straw-yellow streaks that hardly fork"
                : c < 0.3 ? "Long streaks with a few forks: low in carbon"
                : c < 0.6 ? "Streaks that fork and burst here and there: a middling share of carbon"
                : c < 1.0 ? "Many bright bursts along every streak: high in carbon"
                : c < 2.1 ? "A dense bush of bursting stars close to the wheel: very high in carbon"
                : "Short, dull red sparks that die at once: too much carbon to forge";
        if (iron < 0.35) sparks = "Only a few sparks. " + sparks;
        else if (iron < 0.75) sparks = "A thin stream of sparks. " + sparks;
        var wt = Thermal.iron(m).wt();
        if (wt.getOrDefault("NI", 0.0) > 2 || wt.getOrDefault("SI", 0.0) > 1) sparks += ". The bursts are stifled";
        if (wt.getOrDefault("CR", 0.0) > 1) sparks += ". The streaks are dim";
        if (wt.getOrDefault("MN", 0.0) > 1) sparks += ". Bright, with bursts that fan out";
        if (m.share("s") > 0.0005) sparks += ". A whiff of brimstone: there is sulfur in it";
        return sparks;
    }

    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (!player.isShiftKeyDown() || event.getHand() != InteractionHand.MAIN_HAND) return;
        if (!event.getLevel().getBlockState(event.getPos()).is(Blocks.GRINDSTONE)) return;
        ItemStack held = player.getMainHandItem();
        Metal m = held.get(Forge.METAL.get());
        if (m == null || !(held.getItem() instanceof PartItem || held.getItem() instanceof ForgedToolItem)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        BlockPos pos = event.getPos();
        if (Polish.grind(player, held, pos, level.getGameTime()) != Polish.Step.TAP) return; // held there: grinding, not testing
        spark(level, pos, player, m);
    }

    /** Throws this metal's sparks off the wheel at {@code pos}, and says what they look like. */
    static void spark(ServerLevel level, BlockPos pos, Player player, Metal m) {
        level.playSound(null, pos, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.7f, 1.3f);
        double[] k = sparks(m);
        if (k[1] >= 0.02) {
            double c = k[0];
            int n = Math.max(1, (int) Math.round(k[1] * (c >= 2.1 ? 4 : 8 + (int) Math.min(16, c * 16))));
            level.sendParticles(c >= 2.1 ? ParticleTypes.SMALL_FLAME : ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.9, pos.getZ() + 0.5, n, 0.15, 0.1, 0.15,
                    c >= 2.1 ? 0.01 : 0.15);
            if (c >= 0.3 && c < 2.1) level.sendParticles(ParticleTypes.FIREWORK, pos.getX() + 0.5, pos.getY() + 0.9, pos.getZ() + 0.5, (int) (c * 6 * k[1]), 0.1, 0.1, 0.1, 0.04);
        }
        Forge.say(player, Component.literal(read(m)), false);
    }
}

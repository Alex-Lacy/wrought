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
 * ones. Metals other than iron throw none. It costs nothing and gives a band, not a number.
 */
public final class SparkTest {
    private SparkTest() {}

    /** What the sparks of this metal look like, and what that says. */
    public static String read(Metal m) {
        if (m.share("fe") < 0.5) return "No sparks: this isn't iron";
        double c = m.carbonPct();
        String sparks = c < 0.1 ? "Long straw-yellow streaks that hardly fork: nearly pure iron, too soft to harden"
                : c < 0.3 ? "Long streaks with a few forks: mild steel, low in carbon"
                : c < 0.6 ? "Streaks that fork and burst here and there: medium steel"
                : c < 1.0 ? "Many bright bursts along every streak: high-carbon steel, good for an edge"
                : c < 2.1 ? "A dense bush of bursting stars close to the wheel: very high carbon, hard and brittle"
                : "Short, dull red sparks that die at once: cast iron";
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
        level.playSound(null, pos, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.7f, 1.3f);
        if (m.share("fe") >= 0.5) {
            double c = m.carbonPct();
            int n = c >= 2.1 ? 4 : 8 + (int) Math.min(16, c * 16);
            level.sendParticles(c >= 2.1 ? ParticleTypes.SMALL_FLAME : ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.9, pos.getZ() + 0.5, n, 0.15, 0.1, 0.15,
                    c >= 2.1 ? 0.01 : 0.15);
            if (c >= 0.3 && c < 2.1) level.sendParticles(ParticleTypes.FIREWORK, pos.getX() + 0.5, pos.getY() + 0.9, pos.getZ() + 0.5, (int) (c * 6), 0.1, 0.1, 0.1, 0.04);
        }
        Forge.say(player, Component.literal(read(m)), false);
    }
}

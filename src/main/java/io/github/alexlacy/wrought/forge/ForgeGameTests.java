package io.github.alexlacy.wrought.forge;

import static io.github.alexlacy.wrought.spike.SpikeGameTests.add;
import static io.github.alexlacy.wrought.spike.SpikeGameTests.check;

import io.github.alexlacy.wrought.Wrought;
import io.github.alexlacy.wrought.look.MetalLook;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/** In-game checks for the first-pour loop: melt, pour, take out, assemble, hammer. */
public final class ForgeGameTests {
    private ForgeGameTests() {}

    public static void register(RegisterGameTestsEvent event, Holder<TestEnvironmentDefinition<?>> env) {
        add(event, env, "copper_melts_pours_and_assembles", ForgeGameTests::firstPour);
        add(event, env, "cold_hammering_hardens_copper", ForgeGameTests::hammering);
        add(event, env, "raw_ore_carries_its_biome", ForgeGameTests::signatures);
    }

    /** Three copper ingots in a crucible, melted, poured into a pickaxe mould, lifted out hot, cooled and hafted. */
    static void firstPour(GameTestHelper helper) {
        BlockPos crucibleAt = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos mouldAt = crucibleAt.relative(Direction.NORTH);
        var level = helper.getLevel();
        level.setBlock(crucibleAt, Forge.CRUCIBLE.get().defaultBlockState().setValue(CrucibleBlock.FACING, Direction.NORTH), 3);
        level.setBlock(mouldAt, Forge.MOULDS.get(MouldShape.PICKAXE).get().defaultBlockState(), 3);
        var crucible = (CrucibleBlockEntity) level.getBlockEntity(crucibleAt);
        var mould = (MouldBlockEntity) level.getBlockEntity(mouldAt);
        check(helper, crucible != null && mould != null, "crucible and mould have block entities");

        for (int i = 0; i < 3; i++) {
            var charge = MetalSources.of(new ItemStack(Items.COPPER_INGOT));
            check(helper, charge.isPresent() && charge.get().nuggets() == 9, "a copper ingot is 9 nuggets of metal");
            check(helper, crucible.accept(charge.get()), "the crucible takes ingot " + (i + 1));
        }
        crucible.temperature = 1150; // as if it had sat on lava a while
        for (int i = 0; i < 5; i++) CrucibleBlockEntity.serverTick(level, crucibleAt, level.getBlockState(crucibleAt), crucible);
        check(helper, crucible.poolNuggets() == 27 && crucible.poolState() == CrucibleBlockEntity.PoolState.MOLTEN,
                "the copper has melted into a 27-nugget pool, got " + crucible.poolNuggets() + " " + crucible.poolState());
        check(helper, level.getBlockState(crucibleAt).getValue(CrucibleBlock.CONTENT) == CrucibleBlock.Content.MOLTEN, "the block shows a molten pool");

        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockState state = level.getBlockState(crucibleAt);
        CrucibleBlock.pour(level, crucibleAt, state, crucible, player);
        check(helper, crucible.poolNuggets() == 0 && mould.space() == 0, "the whole pool went into the mould");
        check(helper, mould.molten(), "the mould holds molten copper right after the pour");

        mould.temperature = 700; // set, but still hot
        ItemStack head = mould.takeCasting();
        check(helper, head.is(Forge.HEADS.get(ToolType.PICKAXE).get()), "a full mould gives a pickaxe head, got " + head);
        Metal m = head.get(Forge.METAL.get());
        check(helper, m != null && m.share("cu") > 0.99, "the head is copper");
        Heat heat = head.get(Forge.HEAT.get());
        check(helper, heat != null && heat.at(level.getGameTime()) > 600, "the casting comes out hot");
        check(helper, mould.pours == 1, "the mould has used one of its pours");
        check(helper, level.getBlockState(mouldAt).getValue(MouldBlock.CONTENT) == MouldBlock.Content.EMPTY, "the mould shows empty once the casting is out");

        // a second pour onto metal that has set is allowed, but leaves a weak seam (a cold shut)
        mould.receive(java.util.Map.of("cu", 1.0), 9, 1150, 0);
        mould.temperature = 500;
        mould.receive(java.util.Map.of("cu", 1.0), 9, 1150, 0);
        check(helper, mould.inclusions > 0.05f, "a pour onto set metal leaves a cold shut, got " + mould.inclusions);
        mould.takeCasting();

        @SuppressWarnings("unchecked")
        var recipe = (RecipeHolder<AssemblyRecipe>) level.getServer().getRecipeManager()
                .byKey(ResourceKey.create(Registries.RECIPE, Wrought.id("assemble_pickaxe"))).orElse(null);
        check(helper, recipe != null, "the pickaxe assembly recipe is loaded");
        var input = new SmithingRecipeInput(ItemStack.EMPTY, head, Forge.handle("dark_oak"));
        check(helper, recipe.value().matches(input, level), "a hot head can be hafted");
        ItemStack hotTool = recipe.value().assemble(input);
        float scorch = hotTool.getOrDefault(Forge.SCORCH.get(), 0f);
        check(helper, scorch > 0.5f, "a 700 C head chars a dark oak handle, got " + scorch);
        check(helper, hotTool.has(Forge.HEAT.get()), "the tool keeps cooling from the head's heat");
        head.remove(Forge.HEAT.get());
        ItemStack tool = recipe.value().assemble(input);
        check(helper, !tool.has(Forge.SCORCH.get()) && tool.getMaxDamage() > hotTool.getMaxDamage(), "a cold head leaves the handle sound, and lasts longer");
        var crimson = new SmithingRecipeInput(ItemStack.EMPTY, head.copy(), Forge.handle("crimson"));
        crimson.base().set(Forge.HEAT.get(), heat);
        check(helper, !recipe.value().assemble(crimson).has(Forge.SCORCH.get()), "nether wood doesn't char");
        check(helper, tool.is(Forge.TOOLS.get(ToolType.PICKAXE).get()) && "dark_oak".equals(tool.get(Forge.HANDLE.get())), "a dark oak forged pickaxe");
        ToolStats stats = ToolStats.of(m, "dark_oak");
        check(helper, tool.getMaxDamage() == stats.durability(), "durability comes from the metal and wood: " + tool.getMaxDamage() + " vs " + stats.durability());

        var sword = (RecipeHolder<AssemblyRecipe>) level.getServer().getRecipeManager()
                .byKey(ResourceKey.create(Registries.RECIPE, Wrought.id("assemble_sword"))).orElse(null);
        ItemStack blade = new ItemStack(Forge.HEADS.get(ToolType.SWORD).get());
        blade.set(Forge.METAL.get(), m);
        check(helper, sword != null && !sword.value().matches(new SmithingRecipeInput(ItemStack.EMPTY, blade, Forge.handle("oak")), level),
                "a tanged blade needs two handles");
        check(helper, !sword.value().matches(new SmithingRecipeInput(Forge.handle("birch"), blade, Forge.handle("oak")), level),
                "the two scales must be the same wood");
        check(helper, sword.value().matches(new SmithingRecipeInput(Forge.handle("oak"), blade, Forge.handle("oak")), level),
                "a blade between two oak scales assembles");
        helper.succeed();
    }

    /** Cold blows harden copper up to stone level; a hot blow anneals it again. The anvil holds the piece. */
    static void hammering(GameTestHelper helper) {
        Metal copper = Metal.cast(java.util.Map.of("cu", 1.0), 0);
        check(helper, ToolStats.of(copper, "oak").level() == ToolStats.Level.WOOD, "cast copper mines like wood");
        Metal m = copper;
        double hv = m.edgeHv();
        for (int i = 0; i < 3 * AnvilWork.BLOWS_PER_INGOT; i++) {
            m = AnvilWork.blow(m, Heat.AIR, 3).metal();
            check(helper, m.edgeHv() >= hv, "each cold blow hardens it");
            hv = m.edgeHv();
        }
        check(helper, m.work() >= 1, "nine blows fully work a 3-ingot head, got " + m.work());
        check(helper, ToolStats.of(m, "oak").level().ordinal() >= ToolStats.Level.STONE.ordinal(),
                "fully hammered copper mines at least like stone, got " + ToolStats.of(m, "oak").level() + " at " + hv + " HV");
        Metal hot = AnvilWork.blow(m, 800, 3).metal();
        check(helper, hot.work() == 0 && hot.finish() == MetalLook.Finish.FORGED, "a blow at 800 C anneals it");
        Metal flawed = Metal.cast(java.util.Map.of("cu", 1.0), 0.1f);
        check(helper, AnvilWork.blow(flawed, 800, 3).metal().inclusions() < 0.1f, "hot forging closes up a casting's flaws");
        Metal warm = AnvilWork.blow(copper, 250, 3).metal();
        check(helper, warm.work() > 0 && warm.work() < 1f / 9, "a warm blow hardens a little, got " + warm.work());
        Metal iron = AnvilWork.blow(Metal.cast(java.util.Map.of("fe", 1.0), 0), Heat.AIR, 3).metal();
        check(helper, iron.work() > 0, "iron can be cold-hammered too");

        BlockPos anvil = helper.absolutePos(new BlockPos(1, 1, 1));
        helper.getLevel().setBlock(anvil, Blocks.ANVIL.defaultBlockState(), 3);
        ItemStack piece = new ItemStack(Forge.HEADS.get(ToolType.PICKAXE).get());
        piece.set(Forge.METAL.get(), copper);
        check(helper, AnvilWork.workable(piece), "a head can go on the anvil");
        AnvilWork.place(helper.getLevel(), anvil, piece);
        var display = AnvilWork.find(helper.getLevel(), anvil);
        check(helper, display != null && AnvilWork.slot(display).get().has(Forge.METAL.get()), "the piece lies on the anvil");
        helper.succeed();
    }

    static void signatures(GameTestHelper helper) {
        var stony = MetalSources.signature(Items.RAW_COPPER, Biomes.STONY_PEAKS);
        check(helper, stony.composition().getOrDefault("as", 0.0) > 0.01, "stony peaks copper carries arsenic");
        var badlands = MetalSources.signature(Items.RAW_GOLD, Biomes.WOODED_BADLANDS);
        check(helper, badlands.composition().getOrDefault("cu", 0.0) > 0.05, "wooded badlands gold carries copper");
        var plain = MetalSources.signature(Items.RAW_COPPER, Biomes.PLAINS);
        check(helper, plain == null, "plains copper has no signature (it melts as pure copper)");
        helper.succeed();
    }
}

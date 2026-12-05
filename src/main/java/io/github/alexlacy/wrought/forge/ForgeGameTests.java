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
        add(event, env, "iron_melts_with_carbon_into_steel", ForgeGameTests::steelMelt);
        add(event, env, "steel_quenches_and_tempers", ForgeGameTests::heatTreatment);
        add(event, env, "hearth_bellows_and_shelf", ForgeGameTests::forge);
        add(event, env, "hot_steel_tossed_in_water_is_quenched", ForgeGameTests::quenchInWorld);
        add(event, env, "no_free_metal", ForgeGameTests::exploits);
        add(event, env, "smelter_runs_ore_to_cast_iron", ForgeGameTests::smelter);
        add(event, env, "small_crucible_carries_its_melt", ForgeGameTests::smallCrucible);
        add(event, env, "bigger_heads_dig_more_and_hit_harder", ForgeGameTests::tiers);
        add(event, env, "two_half_moulds_cast_the_biggest_shapes", ForgeGameTests::halves);
        add(event, env, "blades_sweep_spears_lunge_axes_cleave", ForgeGameTests::abilities);
        add(event, env, "inlays_act_on_a_hit", ForgeGameTests::inlayEffects);
        add(event, env, "additives_dissolve_and_act", ForgeGameTests::additives);
        add(event, env, "a_dragon_egg_makes_mithril", ForgeGameTests::fantasy);
        add(event, env, "level_seven_and_the_bedrock_charm", ForgeGameTests::bedrock);
        add(event, env, "mithril_and_hihiirokane_by_their_share", ForgeGameTests::metalEffects);
        add(event, env, "raking_the_smelter_and_polishing", ForgeGameTests::rakeAndPolish);
        add(event, env, "crucible_clicks_one_tuyere_and_coal_smoke", ForgeGameTests::playtestFixes);
        add(event, env, "melt_display_light_and_sync", ForgeGameTests::meltDisplay);
        add(event, env, "heat_ladder_and_cooling", ForgeGameTests::heatLadder);
        add(event, env, "quench_liquids_finishes_and_woods", ForgeGameTests::liquidsAndHandles);
        add(event, env, "antarcticite_heads_and_the_white_sword", ForgeGameTests::secrets);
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

    private static CrucibleBlockEntity crucibleAt(GameTestHelper helper, BlockPos rel) {
        BlockPos at = helper.absolutePos(rel);
        helper.getLevel().setBlock(at, Forge.CRUCIBLE.get().defaultBlockState(), 3);
        return (CrucibleBlockEntity) helper.getLevel().getBlockEntity(at);
    }

    /** Holds a crucible at a temperature for some seconds of its own ticking. */
    private static void hold(GameTestHelper helper, CrucibleBlockEntity be, double celsius, int seconds) {
        var level = helper.getLevel();
        for (int i = 0; i < seconds * 20; i++) {
            be.temperature = celsius;
            CrucibleBlockEntity.serverTick(level, be.getBlockPos(), level.getBlockState(be.getBlockPos()), be);
        }
        be.temperature = celsius;
    }

    /** Iron alone won't melt at forge heat; with a little charcoal it takes up carbon, melts as steel, and the carbon then slowly burns out. */
    static void steelMelt(GameTestHelper helper) {
        CrucibleBlockEntity be = crucibleAt(helper, new BlockPos(1, 1, 1));
        for (int i = 0; i < 3; i++) be.accept(MetalSources.of(new ItemStack(Items.IRON_INGOT)).orElseThrow());
        hold(helper, be, 1500, 20);
        check(helper, be.poolNuggets() == 0, "pure iron doesn't melt at 1500 C");
        String why = be.stalled("crucible", 1500);
        check(helper, why != null && why.startsWith("Not melting: needs about 1,5") && why.endsWith("the crucible is at 1,500 C"), "and the read-out says why, as a fact: " + why);
        check(helper, be.stalled("crucible", 1600) == null, "no hint while the fire can still get it there");
        Metal plain = Metal.cast(java.util.Map.of("fe", 0.993, "c", 0.007), 0);
        check(helper, Forge.quality(plain, ToolStats.of(plain, "oak")).equals("Unhardened"), "a head that could harden and wasn't says so");
        check(helper, Thermal.quench(plain, 500, "water", 0.5f, 0.1, 1, 1).message().startsWith("Too cool to harden: it was at 500 C. Heat it past "), "a cold quench names the fix");
        for (int i = 0; i < 2; i++) check(helper, be.accept(MetalSources.of(new ItemStack(Forge.CHARCOAL_PIECE.get())).orElseThrow()), "takes a charcoal piece");
        hold(helper, be, 1500, 30);
        double carbon = be.poolMetal().carbonPct();
        check(helper, be.poolNuggets() == 27 && be.poolState() == CrucibleBlockEntity.PoolState.MOLTEN,
                "iron with carbon melts at 1500 C: " + be.poolNuggets() + " nuggets, " + be.poolState() + ", " + be.status().getString());
        check(helper, carbon > 0.5 && carbon < 0.9, "two charcoal pieces in three ingots give about 0.8% carbon, got " + carbon);
        java.util.Map<String, Double> listed = new java.util.LinkedHashMap<>();
        listed.put("fe", 0.70);
        listed.put("au", 0.2499);
        listed.put("c", 0.05);
        listed.put("s", 0.0001);
        check(helper, SmelterMenu.describe(listed).equals("70% iron, 25% gold, 5.0% carbon, additional minor inclusions"), "the smelter lists its melt: " + SmelterMenu.describe(listed));
        check(helper, SmelterMenu.describe(java.util.Map.of("cu", 1.0)).equals("100% copper"), "and names no trace where there is none");
        check(helper, be.poolMetal().shortName().equals("iron"), "it is named for its metal, not as an alloy");
        hold(helper, be, 1550, 30);
        double later = be.poolMetal().carbonPct();
        check(helper, later < carbon && later > carbon - 0.3, "carbon burns out slowly while it is held molten: " + carbon + " to " + later);
        check(helper, be.poolNuggets() == 27, "the pool keeps its size as carbon comes and goes");
        for (int i = 0; i < 10; i++) {
            be.blow();
            hold(helper, be, 1550, 1);
        }
        check(helper, be.poolMetal().carbonPct() < later - 0.2, "air blown across the melt burns carbon out fast: " + later + " to " + be.poolMetal().carbonPct());

        // a whole charcoal in three ingots makes cast iron, which melts far lower
        CrucibleBlockEntity cast = crucibleAt(helper, new BlockPos(0, 1, 0));
        for (int i = 0; i < 3; i++) cast.accept(MetalSources.of(new ItemStack(Items.IRON_INGOT)).orElseThrow());
        cast.accept(MetalSources.of(new ItemStack(Items.CHARCOAL)).orElseThrow());
        hold(helper, cast, 1300, 60);
        check(helper, cast.poolState() == CrucibleBlockEntity.PoolState.MOLTEN && cast.poolMetal().carbonPct() > 2.1,
                "a whole charcoal makes cast iron, molten at 1300 C: " + cast.status().getString());
        // coal brings sulfur with its carbon
        CrucibleBlockEntity coal = crucibleAt(helper, new BlockPos(2, 1, 2));
        for (int i = 0; i < 3; i++) coal.accept(MetalSources.of(new ItemStack(Items.IRON_INGOT)).orElseThrow());
        coal.accept(MetalSources.of(new ItemStack(Items.COAL)).orElseThrow());
        hold(helper, coal, 1300, 60);
        check(helper, coal.poolMetal().share("s") > 0.0005, "coal leaves sulfur in the iron: " + coal.status().getString());
        double sulfur = coal.poolMetal().share("s");
        for (int i = 0; i < 15; i++) {
            coal.blow();
            hold(helper, coal, 1500, 1);
        }
        check(helper, coal.poolMetal().share("s") < sulfur / 2, "blowing air across it carries the sulfur off: " + sulfur + " to " + coal.poolMetal().share("s"));
        // copper doesn't take up carbon: it burns away
        CrucibleBlockEntity copper = crucibleAt(helper, new BlockPos(0, 1, 2));
        copper.accept(MetalSources.of(new ItemStack(Items.COPPER_INGOT)).orElseThrow());
        copper.accept(MetalSources.of(new ItemStack(Forge.CHARCOAL_PIECE.get())).orElseThrow());
        hold(helper, copper, 1150, 30);
        check(helper, copper.poolMetal().share("c") == 0 && copper.carbon == 0, "carbon doesn't dissolve in copper");
        helper.succeed();
    }

    /** Hardening, tempering, losing a quench, and the flaws a quench can leave. Also logs the steel balance table. */
    static void heatTreatment(GameTestHelper helper) {
        Metal steel = Metal.cast(java.util.Map.of("fe", 0.994, "c", 0.006), 0);
        double crit = Thermal.hardensAbove(steel);
        check(helper, crit > 700 && crit < 800, "0.6% carbon steel hardens from about 750 C, got " + crit);
        var cold = Thermal.quench(steel, crit - 50, "water", 0.15f, 1, 1, 1);
        check(helper, !cold.hardened() && !cold.metal().isQuenched(), "quenched from below critical it doesn't harden");
        var q = Thermal.quench(steel, crit + 50, "water", 0.15f, 1, 1, 1);
        check(helper, q.hardened() && q.metal().edgeHv() > 550, "quenched from above critical it hardens: " + q.metal().edgeHv());
        check(helper, q.metal().toughness() < ToolStats.BRITTLE, "untempered it is brittle: " + q.metal().toughness());
        Metal straw = Thermal.soak(q.metal(), 230, 1), blue = Thermal.soak(q.metal(), 300, 1);
        check(helper, straw.temperC() == 230 && straw.edgeHv() > blue.edgeHv() && blue.toughness() > straw.toughness(),
                "a straw temper is harder, a blue temper tougher");
        check(helper, Thermal.soak(blue, 230, 1).temperC() == 300, "a temper only moves up");
        check(helper, !Thermal.soak(blue, 800, 1).isQuenched(), "heating past critical loses the quench");
        var cracked = Thermal.quench(Metal.cast(java.util.Map.of("fe", 0.99, "c", 0.01), 0), 850, "water", 0.15f, 1, 0, 1);
        check(helper, cracked.metal().flaw().equals(Metal.CRACKED) && cracked.metal().toughness() < 0.1, "high-carbon steel can crack in water");
        var warped = Thermal.quench(steel, 850, "water", 0.15f, 1.2, 1, 0);
        check(helper, warped.metal().flaw().equals(Metal.WARPED), "a blade can warp");
        check(helper, AnvilWork.blow(Thermal.soak(warped.metal(), 900, 1), 900, 3).metal().flaw().isEmpty(), "a hot blow trues a warped blade");
        check(helper, Thermal.crackRisk(steel, "water", 0.15f) < Thermal.crackRisk(Metal.cast(java.util.Map.of("fe", 0.99, "c", 0.01), 0), "water", 0.15f),
                "more carbon, more risk");
        check(helper, AnvilWork.blow(q.metal(), Heat.AIR, 3, 0).cracked(), "glass-hard steel can crack under a cold hammer");
        Metal castIron = Metal.cast(java.util.Map.of("fe", 0.964, "c", 0.036), 0);
        check(helper, Double.isNaN(Thermal.hardensAbove(castIron)) && AnvilWork.blow(castIron, 900, 3, 0).cracked(), "cast iron doesn't harden and cracks when forged");
        // nothing is refused and nothing is looked up by name: the risk of tearing under a hot blow rises smoothly with carbon
        java.util.function.DoubleUnaryOperator tear = c -> io.github.alexlacy.wrought.metal.Steel.hotCrack(java.util.Map.of("FE", 100 - c, "C", c));
        check(helper, tear.applyAsDouble(0.8) == 0 && tear.applyAsDouble(2.0) > 0 && tear.applyAsDouble(2.0) < tear.applyAsDouble(2.2) && tear.applyAsDouble(3.5) == 0.5,
                "hot tearing rises with carbon: " + tear.applyAsDouble(2.0) + " " + tear.applyAsDouble(2.2));
        // iron in a mix: no switch at half, everything follows how much iron there is and the carbon that iron sees
        Metal plainSteel = Metal.cast(java.util.Map.of("fe", 0.992, "c", 0.008), 0);
        Metal half = Metal.cast(java.util.Map.of("fe", 0.498, "cu", 0.498, "c", 0.004), 0), third = Metal.cast(java.util.Map.of("fe", 0.298, "cu", 0.699, "c", 0.003), 0);
        Metal nickel = Metal.cast(java.util.Map.of("fe", 0.692, "ni", 0.30, "c", 0.008), 0), manganese = Metal.cast(java.util.Map.of("fe", 0.872, "mn", 0.12, "c", 0.008), 0);
        check(helper, Math.abs(Thermal.ironCarbon(plainSteel) - 0.8) < 1e-6 && Thermal.iron(plainSteel).share() > 0.999, "plain iron with carbon is read exactly as before");
        check(helper, Math.abs(Thermal.ironCarbon(half) - 2 * half.carbonPct()) < 0.15, "half iron sees twice the carbon: " + Thermal.ironCarbon(half));
        check(helper, !Double.isNaN(Thermal.hardensAbove(half)) && !Double.isNaN(Thermal.hardensAbove(third)), "a mix under half iron still hardens, as far as it has iron");
        double hvPlain = plainSteel.quenched("water", 0.5f).properties().edgeHv(), hvHalf = half.quenched("water", 0.5f).properties().edgeHv(), hvThird = third.quenched("water", 0.5f).properties().edgeHv();
        check(helper, hvPlain > hvHalf && hvHalf > hvThird && hvThird > Metal.pure("cu").properties().edgeHv(), "and its hardness fades smoothly with the iron: " + hvPlain + " " + hvHalf + " " + hvThird);
        check(helper, Double.isNaN(Thermal.hardensAbove(nickel)) && Double.isNaN(Thermal.hardensAbove(manganese)) && Thermal.quench(nickel, 900, "water", 0.5f, 0.1, 1, 1).message().startsWith("It stays soft"),
                "a lot of nickel or manganese holds iron soft however it is quenched");
        check(helper, half.meltingRange()[0] < 1150 && half.meltingRange()[1] > half.meltingRange()[0] + 100, "beside copper, the copper melts first: " + java.util.Arrays.toString(half.meltingRange()));
        check(helper, SparkTest.read(half).startsWith("A thin stream") && SparkTest.read(Metal.pure("cu")).equals("No sparks"), "sparks go with the iron: " + SparkTest.read(half));
        Metal broken = Metal.pure("cu").withFlaw(Metal.CRACKED);
        check(helper, AnvilWork.blow(broken, 20, 1, 1).metal().work() > 0 && AnvilWork.blow(broken, 20, 1, 1).metal().flaw().equals(Metal.CRACKED), "a cracked piece still takes the blow, and stays cracked");
        check(helper, Forge.cake(Metal.pure("cu"), 9, 20, 0).getHoverName().getString().equals("Cast cake"), "pieces are named for what they are, not their mix");
        check(helper, Thermal.quench(Metal.cast(java.util.Map.of("cu", 1.0), 0), 800, "water", 0.15f, 1, 0, 0).metal().flaw().isEmpty(), "copper just cools");

        StringBuilder table = new StringBuilder("[wrought] steel balance (pickaxe head, oak):");
        double[] carbons = {0, 0.002, 0.004, 0.006, 0.008, 0.010, 0.012, 0.036};
        int[] tempers = {-1, 0, 200, 230, 260, 300, 340};
        for (double c : carbons) for (int t : tempers) {
            Metal m = Metal.cast(c == 0 ? java.util.Map.of("fe", 1.0) : java.util.Map.of("fe", 1 - c, "c", c), 0);
            if (t >= 0) {
                if (Double.isNaN(Thermal.hardensAbove(m))) continue;
                m = m.quenched("water", ToolType.PICKAXE.section).withTemper(t);
            }
            ToolStats st = ToolStats.of(m, "oak");
            table.append(String.format(java.util.Locale.ROOT, "%n  C %.1f%% %s: %.0f HV, toughness %.2f, %s, %d uses, speed %.1f, attack +%.1f, crack risk %.0f%%",
                    c * 100, t < 0 ? "as cast" : t == 0 ? "quenched" : "tempered " + t, st.edgeHv(), st.toughness(), st.level().label(), st.durability(),
                    st.miningSpeed(), st.attackBonus(), 100 * Thermal.crackRisk(m, "water", ToolType.PICKAXE.section)));
        }
        java.util.Map<String, java.util.Map<String, Double>> mixes = new java.util.LinkedHashMap<>();
        mixes.put("Cu 100", java.util.Map.of("cu", 1.0));
        mixes.put("Cu 97.5 As 2.5", java.util.Map.of("cu", 0.975, "as", 0.025));
        mixes.put("Cu 70 Au 30", java.util.Map.of("cu", 0.7, "au", 0.3));
        mixes.put("Au 75 Cu 25", java.util.Map.of("au", 0.75, "cu", 0.25));
        mixes.put("Au 75 Ag 25", java.util.Map.of("au", 0.75, "ag", 0.25));
        mixes.put("Au 100", java.util.Map.of("au", 1.0));
        for (var e : mixes.entrySet()) {
            ToolStats st = ToolStats.of(Metal.cast(e.getValue(), 0).withWork(1), "oak");
            table.append(String.format(java.util.Locale.ROOT, "%n  %s hammered: %.0f HV, toughness %.2f, %s, %d uses, speed %.1f, attack +%.1f", e.getKey(), st.edgeHv(),
                    st.toughness(), st.level().label(), st.durability(), st.miningSpeed(), st.attackBonus()));
        }
        Wrought.LOGGER.info(table.toString());
        helper.succeed();
    }

    /** A lit hearth idles around 850 C; pumping the bellows drives it to steel heat; pieces on the shelf follow the fire. */
    static void forge(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos hearthAt = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos bellowsAt = hearthAt.relative(Direction.SOUTH), shelfAt = hearthAt.relative(Direction.NORTH);
        level.setBlock(hearthAt, Forge.HEARTH.get().defaultBlockState(), 3);
        level.setBlock(bellowsAt, Forge.BELLOWS.get().defaultBlockState().setValue(BellowsBlock.FACING, Direction.NORTH), 3);
        level.setBlock(shelfAt, Forge.SHELF.get().defaultBlockState().setValue(ShelfBlock.FACING, Direction.SOUTH), 3);
        var hearth = (HearthBlockEntity) level.getBlockEntity(hearthAt);
        var shelf = (ShelfBlockEntity) level.getBlockEntity(shelfAt);
        check(helper, !hearth.light(), "an empty hearth won't light");
        check(helper, hearth.addFuel(HearthBlockEntity.fuelSeconds(new ItemStack(Items.CHARCOAL))) && hearth.light(), "fuel, then light");
        for (int i = 0; i < 20 * 40; i++) HearthBlockEntity.serverTick(level, hearthAt, level.getBlockState(hearthAt), hearth);
        check(helper, hearth.temperature() > 800 && hearth.temperature() < 900, "it idles around 850 C: " + hearth.temperature());
        check(helper, level.getBlockState(hearthAt).getValue(HearthBlock.LIT), "the block shows lit");
        for (int i = 0; i < 4; i++) hearth.addFuel(80);
        double fuelBefore = hearth.fuel;
        for (int i = 0; i < 20 * 25; i++) {
            if (i % BellowsBlock.STROKE_TICKS == 0) hearth.pump();
            HearthBlockEntity.serverTick(level, hearthAt, level.getBlockState(hearthAt), hearth);
        }
        check(helper, hearth.temperature() > 1500, "steady pumping brings it to steel heat: " + hearth.temperature());
        check(helper, fuelBefore - hearth.fuel > 25 * 2, "and burns fuel faster");

        ItemStack head = new ItemStack(Forge.HEADS.get(ToolType.SWORD).get());
        head.set(Forge.METAL.get(), Metal.cast(java.util.Map.of("fe", 0.994, "c", 0.006), 0).quenched("water", 0.15f));
        head.set(Forge.POLISHED.get(), true);
        shelf.put(1, head.copy());
        ItemStack copper = new ItemStack(Forge.HEADS.get(ToolType.AXE).get());
        copper.set(Forge.METAL.get(), Metal.cast(java.util.Map.of("cu", 1.0), 0));
        shelf.put(0, copper);
        check(helper, level.getEntitiesOfClass(net.minecraft.world.entity.Display.ItemDisplay.class, new net.minecraft.world.phys.AABB(shelfAt)).size() == 2,
                "both pieces show on the shelf");
        for (int i = 0; i < 20 * 60; i++) {
            if (i % 10 == 0) hearth.pump();
            HearthBlockEntity.serverTick(level, hearthAt, level.getBlockState(hearthAt), hearth);
            ShelfBlockEntity.serverTick(level, shelfAt, level.getBlockState(shelfAt), shelf);
        }
        check(helper, !Polish.polished(shelf.items[1]), "heated past 200 C on the shelf, a polished head is dull again");
        Metal tempered = shelf.items[1].get(Forge.METAL.get());
        check(helper, tempered.isQuenched() && tempered.temperC() > 250 && tempered.temperC() < 400, "the ledge tempers hardened steel: " + tempered.temperC());
        check(helper, shelf.items[0].is(Forge.METAL_CAKE.get()), "copper left in a roaring fire slumps into a cake, got " + shelf.items[0]);
        ItemStack back = shelf.take(1);
        check(helper, back.has(Forge.HEAT.get()), "the tempered piece comes off warm");
        level.removeBlock(shelfAt, false);
        check(helper, level.getEntitiesOfClass(net.minecraft.world.entity.Display.ItemDisplay.class, new net.minecraft.world.phys.AABB(shelfAt)).isEmpty(),
                "breaking the shelf clears its displays");
        helper.succeed();
    }

    /** A hot steel blade dropped into a water cauldron is quenched by the world, not by a menu. */
    static void quenchInWorld(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(at, Blocks.WATER_CAULDRON.defaultBlockState().setValue(net.minecraft.world.level.block.LayeredCauldronBlock.LEVEL, 3), 3);
        ItemStack head = new ItemStack(Forge.HEADS.get(ToolType.DAGGER).get());
        head.set(Forge.METAL.get(), Metal.cast(java.util.Map.of("fe", 0.996, "c", 0.004), 0));
        head.set(Forge.HEAT.get(), new Heat(900, level.getGameTime()));
        var item = new net.minecraft.world.entity.item.ItemEntity(level, at.getX() + 0.5, at.getY() + 0.6, at.getZ() + 0.5, head);
        item.setDeltaMovement(0, 0, 0);
        level.addFreshEntity(item);
        helper.runAfterDelay(20, () -> {
            ItemStack now = item.getItem();
            Metal m = now.get(Forge.METAL.get());
            check(helper, !now.has(Forge.HEAT.get()), "the water cooled it");
            check(helper, m != null && m.isQuenched(), "and quenched it");
            check(helper, level.getBlockState(at).getValue(net.minecraft.world.level.block.LayeredCauldronBlock.LEVEL) == 2, "boiling a layer off the cauldron");
            item.discard();
            helper.succeed();
        });
    }

    /** Things that used to make metal from nothing. */
    /** Tier 2 and 3 heads: bigger moulds, combination tools that dig two kinds of block, weight in the swing, reach on the naginata. */
    static void tiers(GameTestHelper helper) {
        var level = helper.getLevel();
        check(helper, MouldShape.SHOVEL_PICKAXE.nuggets == 54 && MouldShape.SLEDGEHAMMER.nuggets == 81 && ToolType.GREATSWORD.tanged, "six and nine ingot heads");
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(at, Forge.MOULDS.get(MouldShape.SLEDGEHAMMER).get().defaultBlockState(), 3);
        var mould = (MouldBlockEntity) level.getBlockEntity(at);
        mould.receive(java.util.Map.of("cu", 1.0), 81, 1150, 0);
        mould.temperature = 500;
        check(helper, mould.takeCasting().is(Forge.HEADS.get(ToolType.SLEDGEHAMMER).get()), "a full crucible casts a sledgehammer head");

        Metal bronze = Metal.cast(java.util.Map.of("cu", 0.9, "sn", 0.1), 0).withWork(1);
        var registries = level.registryAccess();
        ItemStack combo = new ItemStack(Forge.TOOLS.get(ToolType.SHOVEL_PICKAXE).get());
        Forge.finishTool(combo, ToolType.SHOVEL_PICKAXE, bronze, "oak", registries);
        ItemStack pick = new ItemStack(Forge.TOOLS.get(ToolType.PICKAXE).get());
        Forge.finishTool(pick, ToolType.PICKAXE, bronze, "oak", registries);
        float comboStone = combo.getDestroySpeed(Blocks.STONE.defaultBlockState()), comboDirt = combo.getDestroySpeed(Blocks.DIRT.defaultBlockState());
        float pickStone = pick.getDestroySpeed(Blocks.STONE.defaultBlockState()), pickDirt = pick.getDestroySpeed(Blocks.DIRT.defaultBlockState());
        check(helper, comboStone > 1 && comboDirt > 1 && comboStone == comboDirt, "a shovel-pickaxe digs stone and dirt alike: " + comboStone + ", " + comboDirt);
        check(helper, pickDirt == 1 && comboStone < pickStone && comboStone > 0.75 * pickStone, "a little slower than a plain pickaxe, for its weight: " + comboStone + " against " + pickStone);

        ItemStack axe = new ItemStack(Forge.TOOLS.get(ToolType.AXE).get()), battleaxe = new ItemStack(Forge.TOOLS.get(ToolType.BATTLEAXE).get());
        Forge.finishTool(axe, ToolType.AXE, bronze, "oak", registries);
        Forge.finishTool(battleaxe, ToolType.BATTLEAXE, bronze, "oak", registries);
        check(helper, attribute(battleaxe, net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) > attribute(axe, net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE)
                && attribute(battleaxe, net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED) < attribute(axe, net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED),
                "a battleaxe hits harder and swings slower than an axe of the same metal");
        ItemStack naginata = new ItemStack(Forge.TOOLS.get(ToolType.NAGINATA).get());
        Forge.finishTool(naginata, ToolType.NAGINATA, bronze, "oak", registries);
        check(helper, attribute(naginata, net.minecraft.world.entity.ai.attributes.Attributes.ENTITY_INTERACTION_RANGE) == 1.5, "a naginata reaches a block and a half further");

        // inlays sit in the head, as many as it has slots, and go with it onto the tool
        ItemStack head = new ItemStack(Forge.HEADS.get(ToolType.PICKAXE).get());
        head.set(Forge.METAL.get(), bronze);
        check(helper, Inlays.fit(head, Inlays.Inlay.DIAMOND) && Inlays.fit(head, Inlays.Inlay.NETHER_QUARTZ) && !Inlays.fit(head, Inlays.Inlay.ECHO_SHARD),
                "a three-ingot head has two inlay slots");
        ItemStack twice = new ItemStack(Forge.HEADS.get(ToolType.SWORD).get());
        check(helper, Inlays.fit(twice, Inlays.Inlay.NETHER_QUARTZ) && !Inlays.fit(twice, Inlays.Inlay.NETHER_QUARTZ), "the same inlay doesn't go in twice");
        check(helper, Inlays.slots(ToolType.GREATSWORD) == 3 && Inlays.from(new ItemStack(Items.QUARTZ)) == Inlays.Inlay.NETHER_QUARTZ, "a nine-ingot head has three");
        ItemStack inlaid = new ItemStack(Forge.TOOLS.get(ToolType.PICKAXE).get());
        inlaid.set(Forge.INLAYS.get(), head.get(Forge.INLAYS.get()));
        Forge.finishTool(inlaid, ToolType.PICKAXE, bronze, "oak", registries);
        ToolStats plain = ToolStats.of(bronze, "oak"), gemmed = plain.withInlays(inlaid);
        check(helper, gemmed.level().ordinal() == plain.level().ordinal() + 1 && gemmed.durability() == plain.durability() + 250, "a diamond lifts the mining level and adds 250 uses");
        check(helper, inlaid.getMaxDamage() == gemmed.durability(), "and the tool has them: " + inlaid.getMaxDamage());
        check(helper, Math.abs(attribute(inlaid, net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE)
                - attribute(pick, net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) - 1) < 1e-4, "nether quartz adds a point of damage");

        // set at the setting bench, each in the slot the player picks; punched out one at a time
        Player smith = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos benchAt = helper.absolutePos(new BlockPos(0, 1, 0));
        level.setBlock(benchAt, Forge.SETTING_BENCH.get().defaultBlockState(), 3);
        smith.setPos(benchAt.getX() + 0.5, benchAt.getY() + 1, benchAt.getZ() + 0.5);
        var bench = new SettingMenu(1, smith.getInventory(), net.minecraft.world.inventory.ContainerLevelAccess.create(level, benchAt));
        var click = net.minecraft.world.inventory.ContainerInput.PICKUP;
        ItemStack great = new ItemStack(Forge.TOOLS.get(ToolType.GREATSWORD).get());
        Forge.finishTool(great, ToolType.GREATSWORD, bronze, "oak", registries);
        int plainLife = great.getMaxDamage();
        bench.setCarried(new ItemStack(Items.DIAMOND, 3));
        bench.clicked(SettingMenu.FIRST_INLAY, 0, click, smith);
        check(helper, bench.getCarried().getCount() == 3, "with no piece on the bench an inlay goes nowhere");
        bench.setCarried(great);
        bench.clicked(SettingMenu.TOOL, 0, click, smith);
        check(helper, bench.getCarried().isEmpty() && bench.piece().is(Forge.TOOLS.get(ToolType.GREATSWORD).get()), "the piece lies in the middle");
        great = bench.piece();
        ItemStack bare = new ItemStack(Forge.HEADS.get(ToolType.GREATSWORD).get());
        bare.set(Forge.METAL.get(), bronze);
        check(helper, !bench.getSlot(SettingMenu.TOOL).mayPlace(bare) && bench.getSlot(SettingMenu.TOOL).mayPlace(great), "the bench takes a finished tool, not a bare head");
        bench.setCarried(new ItemStack(Items.DIAMOND, 3));
        bench.clicked(SettingMenu.FIRST_INLAY + 3, 0, click, smith);
        check(helper, bench.getCarried().getCount() == 3 && Inlays.of(great).isEmpty(), "a nine-ingot head has no fourth slot");
        bench.clicked(SettingMenu.FIRST_INLAY + 2, 0, click, smith);
        check(helper, bench.getCarried().getCount() == 2 && bench.laid(2) && bench.pending() && Inlays.of(great).isEmpty() && great.getMaxDamage() == plainLife,
                "a diamond lies in the slot chosen, one from the stack, and the tool is not touched");
        bench.clicked(SettingMenu.FIRST_INLAY, 0, click, smith);
        check(helper, bench.getCarried().getCount() == 2 && !bench.laid(0), "the same inlay doesn't go in twice, laid or set");
        // until confirm it comes back out: a mistake costs nothing
        bench.setCarried(ItemStack.EMPTY);
        bench.clicked(SettingMenu.FIRST_INLAY + 2, 0, click, smith);
        check(helper, bench.getCarried().is(Items.DIAMOND) && !bench.laid(2) && !bench.pending() && Inlays.of(great).isEmpty(), "a laid inlay is picked up again");
        check(helper, !bench.clickMenuButton(smith, SettingMenu.CONFIRM), "with nothing laid there is nothing to confirm");
        bench.clicked(SettingMenu.FIRST_INLAY + 2, 0, click, smith);
        check(helper, bench.clickMenuButton(smith, SettingMenu.CONFIRM) && !bench.pending() && bench.getCarried().isEmpty()
                        && Inlays.positions(great)[2] == Inlays.Inlay.DIAMOND && great.getMaxDamage() == plainLife + 250, "confirm sets it, and it works at once");
        bench.clicked(SettingMenu.FIRST_INLAY + 2, 0, click, smith);
        bench.clicked(SettingMenu.FIRST_INLAY + 2, 0, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, smith);
        bench.clicked(SettingMenu.FIRST_INLAY + 2, 0, net.minecraft.world.inventory.ContainerInput.THROW, smith);
        bench.clicked(SettingMenu.FIRST_INLAY + 2, 0, net.minecraft.world.inventory.ContainerInput.SWAP, smith);
        check(helper, bench.getCarried().isEmpty() && !smith.getInventory().contains(new ItemStack(Items.DIAMOND)) && Inlays.count(great, Inlays.Inlay.DIAMOND) == 1,
                "once set it doesn't come out with an empty hand, a shift-click, a throw or a hotbar key");

        // Subaru: a star opens two floating slots under it; floating slots take no stars
        bench.setCarried(new ItemStack(Items.QUARTZ));
        bench.clicked(SettingMenu.FIRST_INLAY + Inlays.HEAD_SLOTS, 0, click, smith);
        check(helper, bench.getCarried().getCount() == 1, "no star, no floating slot");
        bench.setCarried(new ItemStack(Items.NETHER_STAR, 3));
        bench.clicked(SettingMenu.FIRST_INLAY, 0, click, smith);
        bench.clicked(SettingMenu.FIRST_INLAY + 1, 0, click, smith);
        check(helper, bench.getCarried().getCount() == 1 && Inlays.count(great, Inlays.Inlay.NETHER_STAR) == 0 && bench.open(Inlays.HEAD_SLOTS), "two stars laid: not in the tool yet, but their floating slots show");
        bench.clicked(SettingMenu.FIRST_INLAY + Inlays.HEAD_SLOTS, 0, click, smith);
        check(helper, bench.getCarried().getCount() == 1, "a floating slot takes no star");
        bench.setCarried(new ItemStack(Items.QUARTZ));
        bench.clicked(SettingMenu.FIRST_INLAY + Inlays.HEAD_SLOTS + 1, 0, click, smith);
        check(helper, bench.getCarried().isEmpty() && bench.laid(Inlays.HEAD_SLOTS + 1) && !bench.getSlot(SettingMenu.FIRST_INLAY).mayPickup(smith)
                && bench.getSlot(SettingMenu.FIRST_INLAY + 1).mayPickup(smith), "quartz lies under the first laid star, which then stays put; the other star can still be taken back");
        bench.clickMenuButton(smith, SettingMenu.CONFIRM);
        check(helper, Inlays.count(great, Inlays.Inlay.NETHER_STAR) == 2 && Inlays.free(great) == 3 && Inlays.positions(great)[Inlays.HEAD_SLOTS + 1] == Inlays.Inlay.NETHER_QUARTZ,
                "confirm sets the stars first and then what floats under them");

        // the punch: it marks, and confirm knocks out
        ItemStack punch = new ItemStack(Forge.PUNCH.get());
        bench.setCarried(punch);
        bench.clicked(SettingMenu.FIRST_INLAY + 2, 0, click, smith);
        check(helper, bench.marked(2) && Inlays.count(great, Inlays.Inlay.DIAMOND) == 1 && punch.getDamageValue() == 0, "a punch only marks the diamond");
        bench.clicked(SettingMenu.FIRST_INLAY + 2, 0, click, smith);
        check(helper, !bench.marked(2), "and a second click takes the mark off");
        bench.clicked(SettingMenu.FIRST_INLAY + 2, 0, click, smith);
        bench.clickMenuButton(smith, SettingMenu.CONFIRM);
        check(helper, Inlays.count(great, Inlays.Inlay.DIAMOND) == 0 && great.getMaxDamage() == plainLife && punch.getDamageValue() == 1 && !bench.getSlot(SettingMenu.FIRST_INLAY + 2).hasItem(),
                "confirm knocks the diamond out, and it is gone");
        bench.clicked(SettingMenu.FIRST_INLAY, 0, click, smith);
        bench.clickMenuButton(smith, SettingMenu.CONFIRM);
        check(helper, Inlays.count(great, Inlays.Inlay.NETHER_STAR) == 1 && Inlays.count(great, Inlays.Inlay.NETHER_QUARTZ) == 0, "punching a star out takes what floated under it");
        // closing with something laid gives it back
        bench.setCarried(new ItemStack(Items.NETHER_STAR));
        bench.clicked(SettingMenu.FIRST_INLAY, 0, click, smith);
        check(helper, bench.laid(0) && bench.getCarried().isEmpty(), "a star laid and not confirmed");
        bench.setCarried(ItemStack.EMPTY);
        bench.removed(smith);
        // (the piece goes back to a real player's inventory; the test's stand-in player can't be handed items)
        check(helper, bench.piece().isEmpty() && !bench.getSlot(SettingMenu.FIRST_INLAY + 1).hasItem()
                && level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(benchAt).inflate(3)).stream()
                        .noneMatch(e -> e.getItem().is(Items.NETHER_STAR) || e.getItem().is(Items.DIAMOND) || e.getItem().is(Items.QUARTZ)),
                "closing the bench empties it, and the inlays shown around the piece drop nothing");
        check(helper, smith.getInventory().contains(new ItemStack(Items.NETHER_STAR)) && Inlays.count(great, Inlays.Inlay.NETHER_STAR) == 1, "the unconfirmed star is back in the inventory, not in the tool and not lost");
        level.setBlock(benchAt, Blocks.AIR.defaultBlockState(), 3);

        // the sledgehammer's square: stone around stone, but not obsidian, not a furnace, not dirt
        ItemStack sledge = new ItemStack(Forge.TOOLS.get(ToolType.SLEDGEHAMMER).get());
        Forge.finishTool(sledge, ToolType.SLEDGEHAMMER, Metal.cast(java.util.Map.of("fe", 0.994, "c", 0.006), 0), "oak", registries);
        float stone = Blocks.STONE.defaultDestroyTime();
        check(helper, AreaTools.square(at, Direction.Axis.Y).size() == 8 && AreaTools.square(at, Direction.Axis.Y).stream().allMatch(p -> p.getY() == at.getY()), "eight blocks around, in the plane");
        check(helper, AreaTools.smashes(Blocks.STONE.defaultBlockState(), sledge, stone, false) && AreaTools.smashes(Blocks.IRON_ORE.defaultBlockState(), sledge, stone, false)
                && !AreaTools.smashes(Blocks.OBSIDIAN.defaultBlockState(), sledge, stone, false) && !AreaTools.smashes(Blocks.FURNACE.defaultBlockState(), sledge, stone, true)
                && !AreaTools.smashes(Blocks.DIRT.defaultBlockState(), sledge, stone, false), "a sledgehammer takes stone and ore with it, not obsidian, containers or dirt");

        // the scythe reaps ripe wheat and leaves it replanted
        level.setBlock(at, Blocks.FARMLAND.defaultBlockState(), 3);
        level.setBlock(at.east(), Blocks.FARMLAND.defaultBlockState(), 3);
        BlockState ripe = Blocks.WHEAT.defaultBlockState().setValue(net.minecraft.world.level.block.CropBlock.AGE, 7);
        level.setBlock(at.above(), ripe, 3);
        level.setBlock(at.above().east(), Blocks.WHEAT.defaultBlockState().setValue(net.minecraft.world.level.block.CropBlock.AGE, 3), 3);
        ItemStack scythe = new ItemStack(Forge.TOOLS.get(ToolType.SCYTHE).get());
        Forge.finishTool(scythe, ToolType.SCYTHE, bronze, "oak", registries);
        var reaper = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level);
        int reaped = AreaTools.reap(level, at.above(), reaper, scythe);
        check(helper, reaped == 1 && level.getBlockState(at.above()).getValue(net.minecraft.world.level.block.CropBlock.AGE) == 0
                && level.getBlockState(at.above().east()).getValue(net.minecraft.world.level.block.CropBlock.AGE) == 3 && scythe.getDamageValue() == 1,
                "the scythe reaps the ripe wheat, replants it, and leaves the unripe alone: " + reaped);
        check(helper, level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at.above()).inflate(1)).stream()
                .anyMatch(e -> e.getItem().is(Items.WHEAT)), "and the wheat is on the ground");
        helper.succeed();
    }

    private static double attribute(ItemStack stack, Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute) {
        var modifiers = stack.get(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS);
        double total = 0;
        if (modifiers != null) for (var e : modifiers.modifiers()) if (e.attribute().equals(attribute)) total += e.modifier().amount();
        return total;
    }

    /** The small crucible: three ingots, and what is in it goes with it when it is picked up, cooling on the way. */
    static void smallCrucible(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(at, Forge.SMALL_CRUCIBLE.get().defaultBlockState(), 3);
        var be = (CrucibleBlockEntity) level.getBlockEntity(at);
        check(helper, be.small() && be.capacity() == 27, "it holds three ingots");
        check(helper, be.collectComponents().get(Forge.CONTENTS.get()) == null, "empty, it is a plain item");
        check(helper, be.accept(MetalSources.of(new ItemStack(Items.COPPER_INGOT)).orElseThrow()) && be.accept(MetalSources.of(new ItemStack(Items.GOLD_INGOT)).orElseThrow())
                && be.accept(MetalSources.of(new ItemStack(Items.GOLD_INGOT)).orElseThrow())
                && !be.accept(MetalSources.of(new ItemStack(Items.COPPER_NUGGET)).orElseThrow()), "three ingots fill it");
        hold(helper, be, 1150, 5);
        check(helper, be.poolNuggets() == 27 && be.poolState() == MeltBlockEntity.PoolState.MOLTEN, "they melt together: " + be.status().getString());
        ItemStack carried = new ItemStack(Forge.SMALL_CRUCIBLE_ITEM.get());
        carried.applyComponents(be.collectComponents());
        MeltBlockEntity.Contents c = carried.get(Forge.CONTENTS.get());
        check(helper, c != null && c.nuggets() == 27 && c.celsius() > 1100, "picked up, the item holds the melt");
        level.removeBlock(at, false);
        check(helper, level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at).inflate(1)).stream()
                .noneMatch(e -> e.getItem().is(Forge.METAL_CAKE.get())), "and breaking it spills nothing, so the metal isn't doubled");

        BlockPos to = helper.absolutePos(new BlockPos(0, 1, 0));
        level.setBlock(to, Forge.SMALL_CRUCIBLE.get().defaultBlockState(), 3);
        var placed = (CrucibleBlockEntity) level.getBlockEntity(to);
        placed.applyComponentsFromItemStack(carried);
        check(helper, placed.poolNuggets() == 27 && placed.temperature() > 1100 && placed.poolMetal().share("au") > 0.45, "set down again at once, it is still molten: " + placed.temperature());
        check(helper, SparkTest.read(Metal.pure("cu")).startsWith("No sparks") && SparkTest.read(Metal.cast(java.util.Map.of("fe", 0.992, "c", 0.008), 0)).contains("high in carbon")
                && SparkTest.read(Metal.cast(java.util.Map.of("fe", 0.96, "c", 0.04), 0)).contains("too much carbon"), "the spark test tells copper, steel and cast iron apart");
        // three minutes in the hand and it has set
        ItemStack later = carried.copy();
        later.set(Forge.CONTENTS.get(), new MeltBlockEntity.Contents(c.pieces(), c.pool(), c.dross(), c.carbon(), c.carbonSulfur(), c.inclusions(), c.celsius(), c.since() - 20 * 180));
        placed.applyComponentsFromItemStack(later);
        check(helper, placed.poolNuggets() == 27 && placed.poolState() == MeltBlockEntity.PoolState.FROZEN, "carried for three minutes, it has set: " + placed.temperature());
        helper.succeed();
    }

    /** A two-layer smelter: charged with ore and charcoal, lit, pumped, slag tapped off, metal tapped into a crucible; then tapped onto the ground. */
    static void smelter(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos crucibleAt = at.relative(Direction.NORTH);
        level.setBlock(at, Forge.SMELTER.get().defaultBlockState().setValue(SmelterBlock.FACING, Direction.NORTH), 3);
        var be = (SmelterBlockEntity) level.getBlockEntity(at);
        be.survey();
        check(helper, be.height == 0 && !be.accept(MetalSources.smelted(new ItemStack(Items.CHARCOAL)).orElseThrow()) && !be.light(), "the base alone is no furnace");
        BlockState brick = Forge.FIRE_BRICKS.get().defaultBlockState();
        for (int y = 0; y <= 2; y++)
            for (BlockPos p : new BlockPos[]{at, at.south(), at.east(), at.south().east()})
                if (y > 0 || !p.equals(at)) level.setBlock(p.above(y), brick, 3);
        be.survey();
        check(helper, be.height == 2 && be.capacity() == 2 * SmelterBlockEntity.LAYER, "two layers of shaft found: " + be.height);
        // the finished shaft opens into a hollow stack; the base stays solid
        check(helper, level.getBlockState(at.above()).is(Forge.SMELTER_SHAFT.get()) && level.getBlockState(at.south().east().above(2)).is(Forge.SMELTER_SHAFT.get())
                && level.getBlockState(at.south()).is(Forge.FIRE_BRICKS.get()), "the shaft is hollowed out above the base");
        check(helper, level.getBlockState(at.above()).getCollisionShape(level, at.above()).max(Direction.Axis.Z) * 16 == SmelterShaftBlock.WALL
                || level.getBlockState(at.above()).getCollisionShape(level, at.above()).min(Direction.Axis.Z) == 0, "each quarter is two thin walls");
        level.destroyBlock(at.east().above(2), false);
        check(helper, level.getBlockState(at.above(2)).is(Forge.FIRE_BRICKS.get()) && level.getBlockState(at.south().above(2)).is(Forge.FIRE_BRICKS.get())
                && level.getBlockState(at.above()).is(Forge.SMELTER_SHAFT.get()), "a broken layer is plain bricks again, the one under it stands");
        be.survey();
        check(helper, be.height == 1, "and the shaft is a layer shorter");
        level.setBlock(at.east().above(2), brick, 3);
        be.survey();
        check(helper, be.height == 2 && level.getBlockState(at.east().above(2)).is(Forge.SMELTER_SHAFT.get()), "rebuilt, it is whole and hollow again");
        // what shows down the bore: the layer holding the top of the contents carries it, on all four corners
        var shaftOne = at.east().above(1);
        be.show();
        check(helper, level.getBlockState(shaftOne).getValue(SmelterShaftBlock.SURFACE) == SmelterShaftBlock.Surface.NONE && SmelterBlockEntity.under(level, at.east().above(2)) == be,
                "an empty, cold shaft shows nothing, and a shaft block finds its smelter");
        var seen = new SmelterBlockEntity(at, level.getBlockState(at)); // a stand-in with the same shaft, so the real one's contents stay as they were
        seen.setLevel(level);
        seen.survey();
        for (int i = 0; i < 20; i++) seen.accept(MetalSources.smelted(new ItemStack(Items.COPPER_INGOT)).orElseThrow()); // 180 nuggets: a layer and a quarter
        seen.show();
        var top = level.getBlockState(at.east().above(2));
        check(helper, top.getValue(SmelterShaftBlock.SURFACE) == SmelterShaftBlock.Surface.CHARGE && top.getValue(SmelterShaftBlock.LEVEL) == 1
                && level.getBlockState(at.above(2)).getValue(SmelterShaftBlock.SURFACE) == SmelterShaftBlock.Surface.CHARGE
                && level.getBlockState(shaftOne).getValue(SmelterShaftBlock.SURFACE) == SmelterShaftBlock.Surface.NONE,
                "twenty ingots stand a quarter up the second layer, as unmelted charge: " + top);
        be.survey(); // the real smelter looks its shaft over once a second
        check(helper, level.getBlockState(at.east().above(2)).getValue(SmelterShaftBlock.SURFACE) == SmelterShaftBlock.Surface.NONE, "emptied, the shaft is bare again");
        var tossed = new net.minecraft.world.entity.item.ItemEntity(level, at.getX() + 1.0, at.getY() + 1.3, at.getZ() + 1.0, new ItemStack(Items.CHARCOAL));
        level.addFreshEntity(tossed);
        for (int i = 0; i < 25; i++) SmelterBlockEntity.serverTick(level, at, level.getBlockState(at), be);
        check(helper, tossed.isRemoved() && be.carbon == 1, "charcoal dropped down the bore reaches the fire bed: " + be.carbon);
        be.carbon = 0;
        // one bellows, at the tuyere (the corner's outer side, away from the shaft); a redstone pulse is a stroke
        BlockPos wrongAt = at.east().east();
        level.setBlock(wrongAt, Forge.BELLOWS.get().defaultBlockState().setValue(BellowsBlock.FACING, Direction.WEST), 3);
        level.setBlock(wrongAt.above(), net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        check(helper, be.blast == 0 && level.getBlockState(wrongAt).getValue(BellowsBlock.POWERED), "a bellows against another brick of the base does nothing: " + be.blast);
        level.removeBlock(wrongAt.above(), false);
        level.removeBlock(wrongAt, false);
        check(helper, be.tuyere() == Direction.WEST, "the shaft stands east, so the tuyere faces west: " + be.tuyere());
        BlockPos bellowsAt = at.west();
        level.setBlock(bellowsAt, Forge.BELLOWS.get().defaultBlockState().setValue(BellowsBlock.FACING, Direction.EAST), 3);
        level.setBlock(bellowsAt.above(), net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        check(helper, be.blast > 0 && level.getBlockState(bellowsAt).getValue(BellowsBlock.POWERED), "a redstone pulse pumps the bellows at the tuyere: " + be.blast);
        level.removeBlock(bellowsAt.above(), false);
        level.removeBlock(bellowsAt, false);
        be.blast = 0;

        ItemStack sulfury = new ItemStack(Items.RAW_COPPER);
        sulfury.set(Forge.METAL.get(), Metal.cast(java.util.Map.of("cu", 0.96, "fe", 0.02, "s", 0.02), 0));
        var ore = MetalSources.smelted(sulfury).orElseThrow();
        check(helper, ore.nuggets() == 9 && ore.metal().share("s") == 0 && ore.metal().share("fe") > 0.015, "a smelter gets all the ore's metal and vents its sulfur");
        check(helper, MetalSources.of(sulfury).orElseThrow().nuggets() == 3, "a crucible still gets a third");

        for (int i = 0; i < 30; i++) check(helper, be.accept(MetalSources.smelted(new ItemStack(Items.CHARCOAL)).orElseThrow()), "charcoal " + i);
        for (int i = 0; i < 9; i++) check(helper, be.accept(MetalSources.smelted(new ItemStack(Items.RAW_IRON)).orElseThrow()), "ore " + i);
        check(helper, be.metalNuggets() == 81 && be.dross == 18, "nine ores are nine ingots of iron and their rock");
        check(helper, be.light(), "it lights");
        for (int i = 0; i < 20 * 60; i++) SmelterBlockEntity.serverTick(level, at, level.getBlockState(at), be);
        check(helper, be.temperature() < 800 && be.poolNuggets() == 0, "without a bellows it only idles: " + be.temperature());
        for (int i = 0; i < 20 * 200 && be.solidNuggets() > 0; i++) {
            if (i % BellowsBlock.STROKE_TICKS == 0) be.pump();
            SmelterBlockEntity.serverTick(level, at, level.getBlockState(at), be);
        }
        check(helper, be.lit && be.temperature() > 1150 && be.temperature() < 1210, "pumped, two layers reach about 1,200 C: " + be.temperature());
        check(helper, be.poolState() == MeltBlockEntity.PoolState.MOLTEN && be.poolNuggets() == 81, "the iron soaked up carbon and ran: " + be.poolNuggets() + " " + be.poolState());
        check(helper, be.poolMetal().carbonPct() > 3, "as cast iron: " + be.poolMetal().carbonPct());
        check(helper, level.getBlockState(at).getValue(SmelterBlock.LIT), "the block shows lit");

        be.setSlagTap(true);
        for (int i = 0; i < 20 * 3; i++) SmelterBlockEntity.serverTick(level, at, level.getBlockState(at), be);
        check(helper, be.dross == 0 && !be.slagOpen && be.poolNuggets() == 79, "the slag tap runs the slag off, two nuggets with it, and plugs itself: " + be.poolNuggets());
        int rich = 0;
        for (var e : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(crucibleAt).inflate(1)))
            if (e.getItem().is(Forge.SLAG.get()) && e.getItem().has(Forge.METAL.get())) rich += e.getItem().getCount();
        check(helper, rich == 2, "and the slag that took them remembers it: " + rich);

        level.setBlock(crucibleAt, Forge.CRUCIBLE.get().defaultBlockState(), 3);
        var crucible = (CrucibleBlockEntity) level.getBlockEntity(crucibleAt);
        be.setTap(true);
        for (int i = 0; i < 20 * 10; i++) {
            if (i % BellowsBlock.STROKE_TICKS == 0) be.pump();
            SmelterBlockEntity.serverTick(level, at, level.getBlockState(at), be);
        }
        check(helper, be.poolNuggets() == 0 && crucible.poolNuggets() == 79, "the tap runs it all into the crucible: " + crucible.poolNuggets());
        check(helper, crucible.temperature() > 1000 && crucible.poolMetal().carbonPct() > 3, "hot, and still cast iron: " + crucible.temperature());

        level.removeBlock(crucibleAt, false);
        level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(crucibleAt).inflate(1)).forEach(net.minecraft.world.entity.Entity::discard);
        for (int i = 0; i < 2; i++) be.accept(MetalSources.smelted(new ItemStack(Items.COPPER_INGOT)).orElseThrow());
        for (int i = 0; i < 20 * 20; i++) {
            if (i % BellowsBlock.STROKE_TICKS == 0) be.pump();
            SmelterBlockEntity.serverTick(level, at, level.getBlockState(at), be);
        }
        int spilt = 0;
        for (var e : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(crucibleAt).inflate(1)))
            if (e.getItem().is(Forge.METAL_CAKE.get())) spilt += e.getItem().getOrDefault(Forge.AMOUNT.get(), 0) * e.getItem().getCount();
        check(helper, be.metalNuggets() == 0 && spilt == 18, "with the tap left open and nothing in front, the copper runs out on the ground: " + spilt);

        // running far hotter than the charge needs burns metal into the slag
        be.setTap(false);
        for (int i = 0; i < 2; i++) be.accept(MetalSources.smelted(new ItemStack(Items.COPPER_INGOT)).orElseThrow());
        for (int i = 0; i < 20 * 20; i++) SmelterBlockEntity.serverTick(level, at, level.getBlockState(at), be);
        check(helper, be.metalNuggets() == 18 && be.overheated() == 0, "copper at its own heat keeps: " + be.metalNuggets() + " at " + be.temperature());
        int drossBefore = be.dross;
        for (int i = 0; i < 20 * 60; i++) {
            be.temperature = 1550;
            SmelterBlockEntity.serverTick(level, at, level.getBlockState(at), be);
        }
        check(helper, be.poolNuggets() < 18 && be.poolNuggets() + (be.dross - drossBefore) == 18, "held at 1,550 C some of it burns into the slag: " + be.poolNuggets());
        be.setTap(true);
        for (int i = 0; i < 20 * 3; i++) SmelterBlockEntity.serverTick(level, at, level.getBlockState(at), be);
        be.setSlagTap(true);
        for (int i = 0; i < 20 * 3; i++) SmelterBlockEntity.serverTick(level, at, level.getBlockState(at), be);
        be.setTap(false);
        level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(crucibleAt).inflate(1)).forEach(net.minecraft.world.entity.Entity::discard);

        // a hopper over the top feeds it
        be.setTap(false);
        level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(crucibleAt).inflate(1)).forEach(net.minecraft.world.entity.Entity::discard);
        BlockPos hopperAt = at.above(3);
        level.setBlock(hopperAt, Blocks.HOPPER.defaultBlockState(), 3);
        ((net.minecraft.world.level.block.entity.HopperBlockEntity) level.getBlockEntity(hopperAt)).setItem(0, new ItemStack(Items.GOLD_INGOT, 2));
        for (int i = 0; i < 40; i++) SmelterBlockEntity.serverTick(level, at, level.getBlockState(at), be);
        check(helper, be.metalNuggets() == 18, "the hopper's gold went into the shaft: " + be.metalNuggets());
        level.removeBlock(hopperAt, false);
        for (int i = 0; i < 20 * 30; i++) {
            if (i % BellowsBlock.STROKE_TICKS == 0) be.pump();
            SmelterBlockEntity.serverTick(level, at, level.getBlockState(at), be);
        }
        check(helper, be.poolNuggets() == 18, "and melted");

        // a breached lining leaks; clay patches it
        be.wear = 1;
        for (int i = 0; i < 20 * 5; i++) SmelterBlockEntity.serverTick(level, at, level.getBlockState(at), be);
        check(helper, be.poolNuggets() < 18, "a breached lining leaks molten metal");
        check(helper, be.patch() && be.wear < 1, "clay patches it");
        int inside = be.poolNuggets(), leaked = 0;
        for (var e : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(crucibleAt).inflate(1)))
            if (e.getItem().is(Forge.METAL_CAKE.get())) leaked += e.getItem().getOrDefault(Forge.AMOUNT.get(), 0);
        for (int i = 0; i < 20 * 3; i++) SmelterBlockEntity.serverTick(level, at, level.getBlockState(at), be);
        check(helper, be.poolNuggets() == inside || inside + leaked == 18, "what leaked is on the ground, none lost: " + inside + " + " + leaked);

        // fumes: under the sky they get away; roofed over, they fill the room
        for (int i = 0; i < 20; i++) be.accept(MetalSources.smelted(new ItemStack(Items.CHARCOAL)).orElseThrow());
        be.light();
        for (int i = 0; i < 20 * 6; i++) SmelterBlockEntity.serverTick(level, at, level.getBlockState(at), be);
        check(helper, be.lit && be.vented && be.fumes == 0, "under the open sky the smoke gets away");
        BlockPos[] mouth = {at.above(3), at.above(3).south(), at.above(3).east(), at.above(3).south().east()};
        java.util.List<BlockPos> shell = new java.util.ArrayList<>();
        for (int dx = -1; dx <= 2; dx++)
            for (int dz = -1; dz <= 2; dz++) {
                boolean over = dx >= 0 && dx <= 1 && dz >= 0 && dz <= 1;
                shell.add(over ? at.above(4).offset(dx, 0, dz) : at.above(3).offset(dx, 0, dz));
            }
        for (BlockPos p : shell) level.setBlock(p, Blocks.STONE.defaultBlockState(), 3);
        for (int i = 0; i < 20 * 12; i++) SmelterBlockEntity.serverTick(level, at, level.getBlockState(at), be);
        check(helper, !be.vented && be.fumes > 1, "roofed over, the fumes gather: " + be.fumes);
        level.removeBlock(at.above(4), false);
        for (int i = 0; i < 20 * 20; i++) SmelterBlockEntity.serverTick(level, at, level.getBlockState(at), be);
        check(helper, be.vented && be.fumes == 0, "and clear once there is a way out: " + be.fumes);
        for (BlockPos p : shell) level.removeBlock(p, false);
        // with the smelter itself gone, every layer is plain bricks again, not only the one that stood on it
        if (level.getBlockEntity(at) instanceof SmelterBlockEntity standing && standing.height >= 2) {
            level.destroyBlock(at, false);
            boolean hollow = false;
            for (int up = 1; up <= 2; up++) for (BlockPos q : new BlockPos[]{at.above(up), at.east().above(up), at.south().above(up), at.south().east().above(up)})
                hollow |= level.getBlockState(q).is(Forge.SMELTER_SHAFT.get());
            check(helper, !hollow && level.getBlockState(at.east().above(2)).is(Forge.FIRE_BRICKS.get()), "breaking the smelter leaves no hollow shaft standing");
        } else check(helper, false, "the smelter should still be standing at the end of its test");
        helper.succeed();
    }

    static void exploits(GameTestHelper helper) {
        var level = helper.getLevel();
        CrucibleBlockEntity be = crucibleAt(helper, new BlockPos(1, 1, 1));
        be.accept(MetalSources.of(new ItemStack(Items.RAW_COPPER)).orElseThrow());
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        CrucibleBlock.skim(level, be.getBlockPos(), be, player, new ItemStack(Items.IRON_SHOVEL), net.minecraft.world.InteractionHand.MAIN_HAND);
        int rich = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (s.is(Forge.SLAG.get()) && MetalSources.of(s).isPresent()) rich += s.getCount();
        }
        check(helper, rich == 0 && be.solidNuggets() == 3, "raw ore gives a third of its metal, and skimming it unmelted gives only barren slag");
        for (int i = 0; i < 8; i++) be.accept(MetalSources.of(new ItemStack(Items.RAW_COPPER)).orElseThrow());
        check(helper, !be.accept(MetalSources.of(new ItemStack(Items.RAW_COPPER)).orElseThrow()), "nine raw ores of rock crowd the pot");
        check(helper, MetalSources.of(new ItemStack(Forge.SLAG.get())).isEmpty(), "barren slag melts down to nothing");

        BlockPos mouldAt = helper.absolutePos(new BlockPos(0, 1, 0));
        level.setBlock(mouldAt, Forge.MOULDS.get(MouldShape.INGOT).get().defaultBlockState(), 3);
        var mould = (MouldBlockEntity) level.getBlockEntity(mouldAt);
        mould.receive(java.util.Map.of("cu", 1.0), 9, 1150, 0);
        mould.takeCasting();
        check(helper, mould.collectComponents().getOrDefault(Forge.POURS.get(), 0) == 1, "a mould carries its wear when picked up");

        ItemStack tool = new ItemStack(Forge.TOOLS.get(ToolType.PICKAXE).get());
        check(helper, !tool.has(net.minecraft.core.component.DataComponents.REPAIRABLE) && !tool.has(net.minecraft.core.component.DataComponents.ENCHANTABLE),
                "forged tools aren't repaired with ingots or enchanted");

        // found by the code audit
        Metal cleanCopper = Metal.cast(java.util.Map.of("cu", 1.0), 0), dirtyCopper = Metal.cast(java.util.Map.of("cu", 1.0), 0.05f);
        check(helper, MouldShape.INGOT.casting(cleanCopper, 20, 0).is(Items.COPPER_INGOT) && MouldShape.INGOT.casting(dirtyCopper, 20, 0).is(Forge.ALLOY_INGOT.get()),
                "a clean pour of copper is a copper ingot; a dirty one keeps its dross and stays an alloy ingot");
        var enchantments = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        var fortune = enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.FORTUNE);
        ItemStack head = new ItemStack(Forge.HEADS.get(ToolType.PICKAXE).get());
        head.set(Forge.METAL.get(), Metal.cast(java.util.Map.of("cu", 1.0), 0));
        Inlays.force(head, 0, Inlays.Inlay.LAPIS_LAZULI);
        ItemStack set = new ItemStack(Forge.TOOLS.get(ToolType.PICKAXE).get());
        Forge.finishTool(set, ToolType.PICKAXE, Metal.cast(java.util.Map.of("cu", 1.0), 0), "oak", level.registryAccess());
        Inlays.force(set, 0, Inlays.Inlay.LAPIS_LAZULI);
        check(helper, head.getEnchantmentLevel(fortune) == 0 && set.getEnchantmentLevel(fortune) == Inlays.LAPIS_LEVELS, "an inlay works from a finished tool, not from a bare head in the hand");
        for (Inlays.Inlay i : Inlays.Inlay.values()) check(helper, Inlays.Inlay.byId(i.id()) == i, "every inlay is found again by the id it is stored under");
        // carbon in a mixed piece is shared between the iron and the advanced metal, not all counted into the iron
        var half = java.util.Map.of("fe", 0.4975, Fantasy.HIHIIROKANE, 0.4975, "c", 0.005);
        check(helper, Math.abs(Fantasy.forModel(half).get("c") - 0.0025) < 1e-9 && Fantasy.forModel(java.util.Map.of("fe", 0.99, "c", 0.01)).get("c") == 0.01
                && !Fantasy.forModel(java.util.Map.of(Fantasy.HIHIIROKANE, 0.99, "c", 0.01)).containsKey("c"), "iron gets only its share of a mixed piece's carbon");
        // mithril takes none, so in iron and mithril the iron holds it all
        check(helper, Fantasy.forModel(java.util.Map.of("fe", 0.4975, Fantasy.MITHRIL, 0.4975, "c", 0.005)).get("c") == 0.005
                && !Fantasy.forModel(java.util.Map.of(Fantasy.MITHRIL, 0.99, "c", 0.01)).containsKey("c"), "mithril holds no carbon");
        helper.succeed();
    }

    static void signatures(GameTestHelper helper) {
        java.util.function.Supplier<net.minecraft.server.level.ServerLevel> lv = helper::getLevel;
        var stony = MetalSources.signature(Items.RAW_COPPER, Biomes.STONY_PEAKS);
        check(helper, stony.composition().getOrDefault("as", 0.0) > 0.01, "stony peaks copper carries arsenic");
        var badlands = MetalSources.signature(Items.RAW_GOLD, Biomes.WOODED_BADLANDS);
        check(helper, badlands.composition().getOrDefault("cu", 0.0) > 0.05, "wooded badlands gold carries copper");
        var hills = MetalSources.signature(Items.RAW_IRON, Biomes.WINDSWEPT_HILLS);
        check(helper, hills.composition().getOrDefault("mn", 0.0) > 0, "windswept hills iron carries manganese");
        var plain = MetalSources.signature(Items.RAW_COPPER, Biomes.PLAINS);
        check(helper, plain != null && plain.composition().getOrDefault("as", 0.0) > 0 && "temperate".equals(MetalSources.origin(Items.RAW_COPPER, Biomes.PLAINS))
                && "temperate".equals(MetalSources.origin(Items.RAW_COPPER, Biomes.FOREST)), "plains and forest copper are the same temperate ore, so they stack");
        check(helper, "stony_peaks".equals(MetalSources.origin(Items.RAW_COPPER, Biomes.STONY_PEAKS)) && MetalSources.origin(Items.RAW_IRON, Biomes.STONY_PEAKS) != null && !"stony_peaks".equals(MetalSources.origin(Items.RAW_IRON, Biomes.STONY_PEAKS)),
                "a biome with one ore of its own takes the rest from its band");
        // every vanilla overworld biome has all three ores, each a whole composition the alloy model can work with
        var biomes = lv.get().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BIOME);
        int signed = 0;
        java.util.Set<String> unlisted = new java.util.TreeSet<>();
        for (var key : biomes.listElementIds().toList()) {
            if (!key.identifier().getNamespace().equals("minecraft")) continue;
            var holder = biomes.getOrThrow(key);
            if (holder.is(net.minecraft.tags.BiomeTags.IS_NETHER) || holder.is(net.minecraft.tags.BiomeTags.IS_END) || key == Biomes.THE_VOID) continue;
            for (var raw : new net.minecraft.world.item.Item[]{Items.RAW_IRON, Items.RAW_COPPER, Items.RAW_GOLD}) {
                String origin = MetalSources.origin(raw, holder); // by name where the table lists the biome, by climate where it doesn't
                check(helper, origin != null, key.identifier().getPath() + " has no " + raw);
                if (MetalSources.origin(raw, key) == null) {
                    unlisted.add(key.identifier().getPath());
                    continue;
                }
                var sig = MetalSources.signature(raw, key);
                double sum = sig.composition().values().stream().mapToDouble(Double::doubleValue).sum();
                Metal m = Metal.cast(sig.composition(), 0);
                check(helper, Math.abs(sum - 1) < 1e-9 && sig.dross() >= 2 && sig.dross() <= 4 && !sig.note().isEmpty() && m.properties().hvAnnealed() > 10 && m.meltingRange()[1] > 800,
                        key.identifier().getPath() + " " + raw + " is not a sound signature: " + sig);
                check(helper, origin.equals(MetalSources.origin(raw, key)), "the holder lookup agrees");
                signed++;
            }
        }
        if (!unlisted.isEmpty()) Wrought.LOGGER.info("[wrought] biomes placed by climate, not in the ore table: {}", unlisted);
        check(helper, signed >= 55 * 3, "all overworld biomes covered: " + signed);
        ItemStack tin = new ItemStack(Items.RAW_COPPER);
        tin.set(Forge.METAL.get(), Metal.cast(MetalSources.signature(Items.RAW_COPPER, Biomes.DRIPSTONE_CAVES).composition(), 0));
        tin.set(Forge.ORIGIN.get(), "dripstone_caves");
        ItemStack temperate = new ItemStack(Items.RAW_IRON);
        temperate.set(Forge.ORIGIN.get(), "temperate");
        check(helper, MetalSources.note(tin).startsWith("Mined in dripstone caves: carries tin") && MetalSources.note(temperate).startsWith("From temperate country: carries phosphorus")
                && MetalSources.of(tin).orElseThrow().metal().share("sn") > 0.02, "tooltips name the place or the country: " + MetalSources.note(temperate));
        // raw ore blocks keep the ore's signature, both ways; ore that isn't all alike can't be packed together
        var packLevel = helper.getLevel();
        ItemStack signedOre = new ItemStack(Items.RAW_COPPER);
        signedOre.set(Forge.METAL.get(), Metal.cast(stony.composition(), 0));
        signedOre.set(Forge.ORIGIN.get(), "stony_peaks");
        java.util.function.Function<java.util.List<ItemStack>, ItemStack> craft = in -> {
            var grid = in.size() == 9 ? net.minecraft.world.item.crafting.CraftingInput.of(3, 3, in) : net.minecraft.world.item.crafting.CraftingInput.of(1, 1, in);
            return packLevel.recipeAccess().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, grid, packLevel).map(r -> r.value().assemble(grid)).orElse(ItemStack.EMPTY);
        };
        ItemStack plainBlock = craft.apply(java.util.Collections.nCopies(9, new ItemStack(Items.RAW_COPPER)));
        check(helper, plainBlock.is(Items.RAW_COPPER_BLOCK) && !plainBlock.has(Forge.ORIGIN.get()), "nine plain raw copper make a plain block");
        ItemStack signedBlock = craft.apply(java.util.Collections.nCopies(9, signedOre));
        check(helper, signedBlock.is(Items.RAW_COPPER_BLOCK) && "stony_peaks".equals(signedBlock.get(Forge.ORIGIN.get()))
                && MetalSources.of(signedBlock).orElseThrow().metal().share("as") > 0.01, "nine signed raw copper make a block that keeps the arsenic: " + signedBlock);
        ItemStack back = craft.apply(java.util.List.of(signedBlock));
        check(helper, back.is(Items.RAW_COPPER) && back.getCount() == 9 && "stony_peaks".equals(back.get(Forge.ORIGIN.get()))
                && ItemStack.isSameItemSameComponents(back, signedOre), "and the block gives the same ore back, so it stacks with the rest: " + back);
        java.util.List<ItemStack> mixed = new java.util.ArrayList<>(java.util.Collections.nCopies(8, new ItemStack(Items.RAW_COPPER)));
        mixed.add(signedOre);
        check(helper, craft.apply(mixed).isEmpty(), "ore that isn't all from one place doesn't pack into a block");
        helper.succeed();
    }

    /** Tier 4: a mould of two halves is one cavity; a half alone gives a cake; metal poured onto set metal leaves a cold shut. */
    static void halves(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos leftAt = helper.absolutePos(new BlockPos(1, 1, 1)), rightAt = leftAt.relative(Direction.NORTH.getClockWise());
        var leftBlock = Forge.MOULDS.get(MouldShape.ULTRA_GREATSWORD).get();
        var rightBlock = Forge.MOULD_RIGHTS.get(MouldShape.ULTRA_GREATSWORD).get();
        level.setBlock(rightAt, rightBlock.defaultBlockState(), 3);
        var right = (MouldBlockEntity) level.getBlockEntity(rightAt);
        check(helper, right.partner() == null && right.capacity() == 81 && right.master() == right, "a half on its own holds half");
        right.receive(java.util.Map.of("cu", 1.0), 40, 1150, 0);
        level.setBlock(leftAt, leftBlock.defaultBlockState(), 3);
        var left = (MouldBlockEntity) level.getBlockEntity(leftAt);
        check(helper, left.partner() == right && right.master() == left && left.capacity() == 162, "side by side the halves are one mould");
        for (int i = 0; i < 5; i++) MouldBlockEntity.serverTick(level, rightAt, level.getBlockState(rightAt), right);
        check(helper, right.nuggets == 0 && left.nuggets == 40, "what one half held runs into the shared cavity: " + left.nuggets);
        check(helper, right.space() == 122, "either half answers for the whole");
        right.receive(java.util.Map.of("cu", 1.0), 122, 1150, 0);
        check(helper, left.nuggets == 162 && left.inclusions < 0.01, "poured while still molten, the metal fuses clean: " + left.inclusions);
        for (int i = 0; i < 5; i++) MouldBlockEntity.serverTick(level, leftAt, level.getBlockState(leftAt), left);
        check(helper, level.getBlockState(rightAt).getValue(MouldBlock.CONTENT) == MouldBlock.Content.MOLTEN, "both halves show the metal");
        check(helper, MouldBlockEntity.coolingTicks(162) > 3 * MouldBlockEntity.coolingTicks(27), "a big casting holds its heat longer");
        left.temperature = 500;
        ItemStack blade = right.master().takeCasting();
        check(helper, blade.is(Forge.HEADS.get(ToolType.ULTRA_GREATSWORD).get()), "eighteen ingots cast an ultra greatsword blade");
        check(helper, left.pours == 1 && right.pours == 1 && level.getBlockState(rightAt).getValue(MouldBlock.CONTENT) == MouldBlock.Content.EMPTY, "and both halves wear");

        // a cold shut: half now, half after the first has set
        left.receive(java.util.Map.of("cu", 1.0), 81, 1150, 0);
        left.temperature = 600;
        left.receive(java.util.Map.of("cu", 1.0), 81, 1150, 0);
        check(helper, left.inclusions > 0.05, "metal poured onto set metal leaves a seam: " + left.inclusions);
        left.temperature = 500;
        Metal seamed = left.takeCasting().get(Forge.METAL.get());
        check(helper, seamed != null && seamed.toughness() < Metal.cast(java.util.Map.of("cu", 1.0), 0).toughness(), "and a weaker blade");

        // the left half taken away with metal in the cavity: no shape, and no metal from nowhere
        right.receive(java.util.Map.of("cu", 1.0), 100, 1150, 0);
        level.removeBlock(rightAt, false);
        check(helper, left.nuggets == 100 && left.space() == 0, "without its other half the mould takes no more");
        left.temperature = 500;
        ItemStack cake = left.takeCasting();
        check(helper, cake.is(Forge.METAL_CAKE.get()), "and gives a cake, not a blade");

        var registries = level.registryAccess();
        Metal steel = Metal.cast(java.util.Map.of("fe", 0.992, "c", 0.008), 0).quenched("water", ToolType.OODACHI.section).withTemper(230);
        ItemStack ultra = new ItemStack(Forge.TOOLS.get(ToolType.ULTRA_GREATSWORD).get()), great = new ItemStack(Forge.TOOLS.get(ToolType.GREATSWORD).get());
        Forge.finishTool(ultra, ToolType.ULTRA_GREATSWORD, steel, "oak", registries);
        Forge.finishTool(great, ToolType.GREATSWORD, steel, "oak", registries);
        var attack = net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE;
        var speed = net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED;
        check(helper, attribute(ultra, attack) > attribute(great, attack) && attribute(ultra, speed) < attribute(great, speed)
                && 4 + attribute(ultra, speed) > 0.4, "an ultra greatsword hits harder and swings slower, but still swings: " + attribute(ultra, attack) + ", " + (4 + attribute(ultra, speed)));
        ItemStack oodachi = new ItemStack(Forge.TOOLS.get(ToolType.OODACHI).get());
        Forge.finishTool(oodachi, ToolType.OODACHI, steel, "oak", registries);
        check(helper, attribute(oodachi, net.minecraft.world.entity.ai.attributes.Attributes.ENTITY_INTERACTION_RANGE) == 2.0 && Inlays.slots(ToolType.OODACHI) == 4,
                "an oodachi reaches two blocks further and takes four inlays");
        ItemStack shield = new ItemStack(Forge.TOOLS.get(ToolType.GREATSHIELD).get());
        Forge.finishTool(shield, ToolType.GREATSHIELD, steel, "oak", registries);
        var blocks = shield.get(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS);
        check(helper, blocks != null && blocks.damageReductions().get(0).horizontalBlockingAngle() == ToolStats.GREATSHIELD_ARC
                && attribute(shield, net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) < 0, "a greatshield blocks a wide arc and slows its bearer");
        helper.succeed();
    }

    /** Innate abilities: every blade sweeps (more with a harder edge), a spear's jab lunges (further when light), an axe cleaves (more when heavy). */
    static void abilities(GameTestHelper helper) {
        var level = helper.getLevel();
        var registries = level.registryAccess();
        Metal copper = Metal.cast(java.util.Map.of("cu", 1.0), 0);
        Metal gold = Metal.cast(java.util.Map.of("au", 1.0), 0);
        Metal steel = Metal.cast(java.util.Map.of("fe", 0.992, "c", 0.008), 0).quenched("water", ToolType.SWORD.section).withTemper(230);
        var sweep = net.minecraft.world.entity.ai.attributes.Attributes.SWEEPING_DAMAGE_RATIO;
        ItemStack soft = new ItemStack(Forge.TOOLS.get(ToolType.SWORD).get()), hard = new ItemStack(Forge.TOOLS.get(ToolType.SWORD).get());
        Forge.finishTool(soft, ToolType.SWORD, copper, "oak", registries);
        Forge.finishTool(hard, ToolType.SWORD, steel, "oak", registries);
        check(helper, soft.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SWORD_SWEEP), "a forged sword sweeps");
        check(helper, attribute(soft, sweep) >= 0.2 && attribute(hard, sweep) > attribute(soft, sweep) && attribute(hard, sweep) <= 0.75,
                "and a harder edge carries more of the blow round: " + attribute(soft, sweep) + ", " + attribute(hard, sweep));
        ItemStack pick = new ItemStack(Forge.TOOLS.get(ToolType.PICKAXE).get());
        Forge.finishTool(pick, ToolType.PICKAXE, steel, "oak", registries);
        check(helper, !pick.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SWORD_SWEEP) && attribute(pick, sweep) == 0, "a pickaxe doesn't");

        ItemStack axe = new ItemStack(Forge.TOOLS.get(ToolType.AXE).get()), heavy = new ItemStack(Forge.TOOLS.get(ToolType.BATTLEAXE).get());
        Forge.finishTool(axe, ToolType.AXE, copper, "oak", registries);
        Forge.finishTool(heavy, ToolType.BATTLEAXE, gold, "oak", registries);
        var light = axe.get(net.minecraft.core.component.DataComponents.WEAPON);
        var big = heavy.get(net.minecraft.core.component.DataComponents.WEAPON);
        check(helper, light != null && big != null && Math.abs(light.disableBlockingForSeconds() - 5) < 0.3 && big.disableBlockingForSeconds() > 8,
                "a copper axe downs a shield as vanilla's does, a gold battleaxe for longer");
        var attackDamage = net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE;
        ToolStats copperStats = ToolStats.of(copper, "oak");
        double withoutCleave = ToolType.AXE.attack + copperStats.attackBonus();
        check(helper, Math.abs(attribute(axe, attackDamage) - withoutCleave - 1) < 0.05, "and adds a little damage: one for a copper axe, " + (attribute(axe, attackDamage) - withoutCleave));
        var attacker = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.ZOMBIE, new BlockPos(1, 1, 2));
        var dummy = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.ZOMBIE, new BlockPos(1, 1, 0));

        // two-handed: an ultra greatsword in the main hand, and the off hand can't be used
        ItemStack ultra = new ItemStack(Forge.TOOLS.get(ToolType.ULTRA_GREATSWORD).get());
        Forge.finishTool(ultra, ToolType.ULTRA_GREATSWORD, steel, "oak", registries);
        check(helper, ultra.has(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS), "an ultra greatsword guards like a shield");
        Player knight = helper.makeMockPlayer(GameType.SURVIVAL);
        knight.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ultra);
        knight.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
        var offhand = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickItem(knight, net.minecraft.world.InteractionHand.OFF_HAND);
        Abilities.onUseItem(offhand);
        var mainhand = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickItem(knight, net.minecraft.world.InteractionHand.MAIN_HAND);
        Abilities.onUseItem(mainhand);
        check(helper, offhand.isCanceled() && !mainhand.isCanceled(), "with it in hand the off hand does nothing");
        knight.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, hard);
        var free = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickItem(knight, net.minecraft.world.InteractionHand.OFF_HAND);
        Abilities.onUseItem(free);
        check(helper, !free.isCanceled(), "a sword leaves it free");

        // the heavy blow: sneak and hold, let go when charged
        knight.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ultra);
        attacker.setPos(attacker.getX() - 1, attacker.getY(), attacker.getZ()); // out of the way
        knight.setPos(dummy.getX(), dummy.getY(), dummy.getZ() + 2);
        knight.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, dummy.getEyePosition());
        knight.setShiftKeyDown(false);
        Abilities.startUse(knight, Abilities.HEAVY_BLOW);
        knight.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
        check(helper, !Abilities.charging(knight), "standing, right-click is the guard");
        knight.stopUsingItem();
        knight.setShiftKeyDown(true);
        Abilities.startUse(knight, Abilities.HEAVY_BLOW);
        knight.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
        check(helper, Abilities.charging(knight), "sneaking, it winds up");
        Abilities.useTick(knight, ToolType.ULTRA_GREATSWORD, Abilities.CHARGE);
        check(helper, knight.hasEffect(net.minecraft.world.effect.MobEffects.GLOWING), "fully charged, the wielder flashes");
        dummy.setHealth(dummy.getMaxHealth());
        Abilities.release(ultra, knight, Abilities.CHARGE - 5);
        check(helper, dummy.getHealth() == dummy.getMaxHealth(), "let go early, nothing happens");
        Abilities.startUse(knight, Abilities.HEAVY_BLOW);
        Abilities.release(ultra, knight, Abilities.CHARGE + 5);
        check(helper, dummy.getHealth() < dummy.getMaxHealth() && Abilities.resting(knight, Abilities.HEAVY_BLOW) && !knight.getCooldowns().isOnCooldown(ultra) && !Abilities.charging(knight),
                "a full charge lands a heavy blow, and only the heavy blow rests: " + (dummy.getMaxHealth() - dummy.getHealth()));
        Abilities.startUse(knight, Abilities.HEAVY_BLOW);
        check(helper, !Abilities.charging(knight), "while it rests, sneaking is only the guard");
        // crouching part way through a guard winds up from that moment
        Abilities.rest(knight, Abilities.HEAVY_BLOW, 0);
        knight.stopUsingItem();
        knight.setShiftKeyDown(false);
        Abilities.startUse(knight, Abilities.HEAVY_BLOW);
        knight.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
        Abilities.useTick(knight, ToolType.ULTRA_GREATSWORD, 10);
        check(helper, !Abilities.charging(knight), "guarding");
        knight.setShiftKeyDown(true);
        Abilities.useTick(knight, ToolType.ULTRA_GREATSWORD, 11);
        check(helper, Abilities.charging(knight), "crouching in the guard starts the wind-up");
        dummy.setHealth(dummy.getMaxHealth());
        Abilities.release(ultra, knight, 11 + Abilities.CHARGE - 2);
        check(helper, dummy.getHealth() == dummy.getMaxHealth(), "the charge counts from the crouch, not from the guard");
        Abilities.startUse(knight, Abilities.HEAVY_BLOW);
        knight.setShiftKeyDown(false);
        Abilities.useTick(knight, ToolType.ULTRA_GREATSWORD, 5);
        knight.setShiftKeyDown(true);
        Abilities.useTick(knight, ToolType.ULTRA_GREATSWORD, 6);
        var fresh = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.ZOMBIE, new BlockPos(1, 1, 0)); // the first is still reeling from the last blow
        fresh.setPos(dummy.getX(), dummy.getY(), dummy.getZ());
        var stood = dummy.position();
        dummy.setPos(stood.x, stood.y + 30, stood.z);
        Abilities.release(ultra, knight, 6 + Abilities.CHARGE);
        check(helper, fresh.getHealth() < fresh.getMaxHealth(), "held long enough from the crouch, the heavy blow lands");
        // the attack button is what looses it: block and crouch held, then strike
        Abilities.rest(knight, Abilities.HEAVY_BLOW, 0);
        knight.stopUsingItem();
        fresh.discard();
        fresh = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.ZOMBIE, new BlockPos(1, 1, 0));
        fresh.setPos(stood.x, stood.y, stood.z);
        check(helper, !Abilities.strike(knight), "with nothing held up, the attack button is a plain swing");
        knight.setShiftKeyDown(false);
        Abilities.startUse(knight, Abilities.HEAVY_BLOW);
        knight.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
        check(helper, !Abilities.strike(knight), "standing in the guard, it does nothing");
        knight.setShiftKeyDown(true);
        check(helper, Abilities.strike(knight) && fresh.getHealth() == fresh.getMaxHealth() && knight.isUsingItem(), "struck before the wind-up is done, the blow waits");
        Abilities.useTick(knight, ToolType.ULTRA_GREATSWORD, Abilities.CHARGE - 1);
        check(helper, fresh.getHealth() == fresh.getMaxHealth(), "and still waits a tick short");
        Abilities.useTick(knight, ToolType.ULTRA_GREATSWORD, Abilities.CHARGE);
        check(helper, fresh.getHealth() < fresh.getMaxHealth() && !knight.isUsingItem() && Abilities.resting(knight, Abilities.HEAVY_BLOW),
                "and goes the moment it is ready, ending the guard");
        Abilities.rest(knight, Abilities.HEAVY_BLOW, 0);
        fresh.discard();
        fresh = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.ZOMBIE, new BlockPos(1, 1, 0));
        fresh.setPos(stood.x, stood.y, stood.z);
        Abilities.startUse(knight, Abilities.HEAVY_BLOW);
        knight.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
        Abilities.strike(knight);
        Abilities.letGo(knight);
        knight.stopUsingItem();
        knight.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
        Abilities.useTick(knight, ToolType.ULTRA_GREATSWORD, Abilities.CHARGE);
        check(helper, fresh.getHealth() == fresh.getMaxHealth(), "letting go of the block calls a waiting blow off");
        Abilities.rest(knight, Abilities.HEAVY_BLOW, 0);
        knight.stopUsingItem();
        fresh.discard();
        dummy.setPos(stood.x, stood.y, stood.z);
        Abilities.rest(knight, Abilities.HEAVY_BLOW, 0);
        knight.stopUsingItem();
        knight.removeAllEffects();

        // the oodachi: a parry turns a blow, and the next swing is a sure critical with more reach
        ItemStack oodachi = new ItemStack(Forge.TOOLS.get(ToolType.OODACHI).get());
        Forge.finishTool(oodachi, ToolType.OODACHI, steel, "oak", registries);
        knight.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, oodachi);
        knight.setShiftKeyDown(false);
        var reach = knight.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ENTITY_INTERACTION_RANGE);
        double reachBefore = reach.getValue();
        float healthy = knight.getHealth();
        Abilities.parry(knight, oodachi);
        check(helper, Abilities.parrying(knight) && Abilities.parryLocked(knight) && !knight.getCooldowns().isOnCooldown(oodachi),
                "a parry is up for a moment, and only the parry waits if it misses");
        knight.hurtServer(level, level.damageSources().mobAttack(attacker), 6);
        check(helper, knight.getHealth() == healthy && !Abilities.parrying(knight) && Abilities.riposting(knight) && !Abilities.parryLocked(knight),
                "a blow that meets it is turned aside, and there is no wait: " + knight.getHealth());
        check(helper, attacker.getHealth() < attacker.getMaxHealth(), "and it is answered: the attacker takes the counter");
        attacker.setHealth(attacker.getMaxHealth());
        check(helper, Math.abs(reach.getValue() - reachBefore - Abilities.RIPOSTE_REACH) < 1e-6, "the riposte reaches further");
        var crit = new net.neoforged.neoforge.event.entity.player.CriticalHitEvent(knight, dummy, 1f, false);
        Abilities.onCritical(crit);
        check(helper, crit.isCriticalHit() && crit.getDamageMultiplier() >= 1.5f && !Abilities.riposting(knight) && Math.abs(reach.getValue() - reachBefore) < 1e-6,
                "and is a sure critical, once");
        knight.hurtServer(level, level.damageSources().mobAttack(attacker), 6);
        check(helper, knight.getHealth() < healthy, "with no parry up the blow lands");
        knight.setHealth(healthy);
        // an arrow flying in from ahead is cut down
        var arrow = new net.minecraft.world.entity.projectile.arrow.Arrow(level, attacker, new ItemStack(Items.ARROW), null);
        arrow.setPos(knight.getEyePosition().add(knight.getLookAngle().scale(2)));
        arrow.setDeltaMovement(knight.getLookAngle().scale(-1.5));
        level.addFreshEntity(arrow);
        Abilities.parry(knight, oodachi);
        Abilities.onPlayerTick(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(knight));
        check(helper, !arrow.isRemoved() && arrow.getOwner() == knight && arrow.getDeltaMovement().dot(attacker.getBoundingBox().getCenter().subtract(arrow.position())) > 0
                && Abilities.riposting(knight), "a parry sends an arrow back at the one who shot it");
        arrow.discard();
        // the naginata parries too
        ItemStack naginata = new ItemStack(Forge.TOOLS.get(ToolType.NAGINATA).get());
        Forge.finishTool(naginata, ToolType.NAGINATA, steel, "oak", registries);
        knight.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, naginata);
        Abilities.onCritical(new net.neoforged.neoforge.event.entity.player.CriticalHitEvent(knight, dummy, 1f, false));
        Abilities.parry(knight, naginata);
        attacker.setHealth(attacker.getMaxHealth());
        knight.hurtServer(level, level.damageSources().mobAttack(attacker), 6);
        check(helper, knight.getHealth() == healthy && Abilities.riposting(knight), "a naginata parries as the oodachi does");
        attacker.setHealth(attacker.getMaxHealth());
        knight.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, oodachi);
        crit = new net.neoforged.neoforge.event.entity.player.CriticalHitEvent(knight, dummy, 1f, false);
        Abilities.onCritical(crit);

        // the draw cut: settle, let go, and everything in the line is cut. A missed parry doesn't hold it back
        Abilities.parry(knight, oodachi);
        Abilities.onPlayerTick(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(knight));
        check(helper, Abilities.parryLocked(knight) && !Abilities.riposting(knight) && !knight.getCooldowns().isOnCooldown(oodachi),
                "a parry that meets nothing locks out the parry alone");
        dummy.setHealth(dummy.getMaxHealth());
        knight.setShiftKeyDown(true);
        Abilities.startUse(knight, Abilities.DRAW_CUT);
        knight.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
        check(helper, knight.isUsingItem(), "sneaking, the oodachi is held at the draw");
        Abilities.drawCut(oodachi, knight, Abilities.DRAW - 1);
        check(helper, dummy.getHealth() == dummy.getMaxHealth(), "let go before it settles, nothing");
        Abilities.startUse(knight, Abilities.DRAW_CUT);
        Abilities.drawCut(oodachi, knight, Abilities.DRAW);
        check(helper, dummy.getHealth() < dummy.getMaxHealth() && Abilities.resting(knight, Abilities.DRAW_CUT) && !knight.getCooldowns().isOnCooldown(oodachi) && knight.getDeltaMovement().horizontalDistance() > 1,
                "the draw cut dashes and cuts what is in the line: " + (dummy.getMaxHealth() - dummy.getHealth()));
        knight.stopUsingItem();
        knight.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        Abilities.rest(knight, Abilities.DRAW_CUT, 0);
        var inLine = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.ZOMBIE, new BlockPos(1, 1, 0)); // the first is still reeling
        inLine.setPos(dummy.getX(), dummy.getY(), dummy.getZ());
        Abilities.startUse(knight, Abilities.DRAW_CUT);
        knight.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
        check(helper, Abilities.strike(knight) && inLine.getHealth() == inLine.getMaxHealth(), "struck before the draw settles, the cut waits");
        Abilities.useTick(knight, ToolType.OODACHI, Abilities.DRAW);
        check(helper, inLine.getHealth() < inLine.getMaxHealth() && !knight.isUsingItem() && Abilities.resting(knight, Abilities.DRAW_CUT),
                "and goes when it has: " + inLine.getHealth() + " " + knight.isUsingItem() + " " + Abilities.resting(knight, Abilities.DRAW_CUT));
        inLine.discard();
        Abilities.rest(knight, Abilities.DRAW_CUT, 0);
        knight.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);

        // the greatshield planted: rooted, and it stops a blow from behind
        ItemStack wall = new ItemStack(Forge.TOOLS.get(ToolType.GREATSHIELD).get());
        Forge.finishTool(wall, ToolType.GREATSHIELD, steel, "oak", registries);
        knight.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, wall);
        var behind = level.damageSources().mobAttack(attacker);
        knight.setShiftKeyDown(false);
        Abilities.startUse(knight, null);
        knight.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
        Abilities.useTick(knight, ToolType.GREATSHIELD, 1);
        var loose = new net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent(knight, new net.neoforged.neoforge.common.damagesource.DamageContainer(behind, 6), 0f, true);
        Abilities.onShieldBlock(loose);
        check(helper, !Abilities.planted(knight) && loose.getBlockedDamage() == 0 && knight.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) > 0,
                "held up standing, a greatshield is a shield: it moves, and a blow outside its arc gets through");
        knight.stopUsingItem();
        knight.setShiftKeyDown(true);
        Abilities.startUse(knight, null);
        knight.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
        Abilities.useTick(knight, ToolType.GREATSHIELD, 1);
        var firm = new net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent(knight, new net.neoforged.neoforge.common.damagesource.DamageContainer(behind, 6), 0f, true);
        Abilities.onShieldBlock(firm);
        check(helper, Abilities.planted(knight) && firm.getBlocked() && firm.getBlockedDamage() == 6 && knight.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) == 0,
                "planted, it stops a blow from any side and its bearer can't move");
        knight.stopUsingItem();
        Abilities.onPlayerTick(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(knight));
        check(helper, knight.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) > 0, "lifted, they move again");
        // a poplar handle soaks up shock: less knockback, and a block wears less and lets less through
        ItemStack springy = new ItemStack(Forge.TOOLS.get(ToolType.GREATSHIELD).get());
        Forge.finishTool(springy, ToolType.GREATSHIELD, steel, "poplar", registries);
        double firmBefore = knight.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE);
        knight.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, springy);
        knight.setShiftKeyDown(false);
        knight.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
        var softBlock = new net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent(knight, new net.neoforged.neoforge.common.damagesource.DamageContainer(behind, 10), 6f, true);
        Handles.onShieldBlock(softBlock);
        var hardBlock = new net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent(knight, new net.neoforged.neoforge.common.damagesource.DamageContainer(behind, 10), 6f, true);
        hardBlock.setShieldDamage(10);
        Handles.onShieldBlock(hardBlock);
        check(helper, Math.abs(softBlock.getBlockedDamage() - 7) < 1e-4 && hardBlock.shieldDamage() == 6, "poplar: a quarter less gets past the block, and the block wears 40% less: " + softBlock.getBlockedDamage() + " " + hardBlock.shieldDamage());
        knight.stopUsingItem();
        check(helper, springy.get(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS).modifiers().stream().anyMatch(m -> m.attribute().is(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE)
                && Math.abs(m.modifier().amount() - Handles.POPLAR_KNOCKBACK) < 1e-9) && firmBefore < 1, "and its holder is knocked back about a third less");
        knight.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, wall);

        // the lunge runs after a jab, through the mixin
        ItemStack spear = new ItemStack(Forge.TOOLS.get(ToolType.SPEAR).get()), goldSpear = new ItemStack(Forge.TOOLS.get(ToolType.SPEAR).get());
        Forge.finishTool(spear, ToolType.SPEAR, steel, "oak", registries);
        Forge.finishTool(goldSpear, ToolType.SPEAR, gold, "oak", registries);
        attacker.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        attacker.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, spear);
        attacker.postPiercingAttack();
        double far = attacker.getDeltaMovement().horizontalDistance();
        attacker.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        attacker.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, goldSpear);
        attacker.postPiercingAttack();
        double near = attacker.getDeltaMovement().horizontalDistance();
        attacker.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        attacker.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, hard);
        attacker.postPiercingAttack();
        check(helper, far > 0.4 && near > 0.1 && near < far, "a steel spear's jab carries further than a gold one's: " + far + ", " + near);
        check(helper, attacker.getDeltaMovement().horizontalDistance() == 0, "a sword doesn't lunge");
        dummy.discard();
        attacker.discard();
        helper.succeed();
    }

    /** The on-hit inlays from the ideas sheet, struck with a tool in the main hand. */
    static void inlayEffects(GameTestHelper helper) {
        var level = helper.getLevel();
        var registries = level.registryAccess();
        Metal steel = Metal.cast(java.util.Map.of("fe", 0.992, "c", 0.008), 0).quenched("water", ToolType.GREATSWORD.section).withTemper(230);
        java.util.function.Function<Inlays.Inlay[], ItemStack> sword = inlays -> {
            ItemStack s = new ItemStack(Forge.TOOLS.get(ToolType.GREATSWORD).get());
            Forge.finishTool(s, ToolType.GREATSWORD, steel, "oak", registries);
            for (Inlays.Inlay i : inlays) check(helper, Inlays.fit(s, i), i.label + " fits");
            return s;
        };
        ItemStack plain = sword.apply(new Inlays.Inlay[0]);
        check(helper, Inlays.from(new ItemStack(Items.FERMENTED_SPIDER_EYE)) == Inlays.Inlay.SPIDER_EYE, "a fermented eye is a spider eye inlay");

        ItemStack flint = sword.apply(new Inlays.Inlay[]{Inlays.Inlay.FLINT});
        var attack = net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE;
        check(helper, Math.abs(attribute(flint, attack) - attribute(plain, attack) - 2) < 0.01 && flint.getMaxDamage() < 0.85 * plain.getMaxDamage()
                && flint.getMaxDamage() > 0.75 * plain.getMaxDamage(), "flint: two more damage for a fifth of the life");
        ItemStack obsidian = sword.apply(new Inlays.Inlay[]{Inlays.Inlay.OBSIDIAN});
        var resistant = obsidian.get(net.minecraft.core.component.DataComponents.DAMAGE_RESISTANT);
        check(helper, resistant != null && resistant.isResistantTo(level.damageSources().lava()) && resistant.isResistantTo(level.damageSources().explosion(null, null))
                && !plain.has(net.minecraft.core.component.DataComponents.DAMAGE_RESISTANT), "obsidian: the tool survives lava and explosions");

        var attacker = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.HUSK, new BlockPos(1, 1, 2));
        java.util.function.Supplier<net.minecraft.world.entity.LivingEntity> victim = () -> {
            var pig = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.PIG, new BlockPos(1, 1, 1));
            return pig;
        };
        // poison, fire, and the blink
        attacker.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, sword.apply(new Inlays.Inlay[]{Inlays.Inlay.SPIDER_EYE, Inlays.Inlay.BLAZE_ROD, Inlays.Inlay.SCULK_CATALYST}));
        attacker.setHealth(5);
        var pig = victim.get();
        pig.hurtServer(level, level.damageSources().mobAttack(attacker), 4);
        check(helper, pig.hasEffect(net.minecraft.world.effect.MobEffects.POISON) && pig.isOnFire(), "a spider eye poisons and a blaze rod sets alight");
        check(helper, attacker.getHealth() > 5 && attacker.getHealth() < 6, "a sculk catalyst gives a little of the blow back: " + attacker.getHealth());
        float before = attacker.getHealth();
        pig.hurtServer(level, level.damageSources().mobAttack(attacker), 1000);
        check(helper, pig.isDeadOrDying() && attacker.getHealth() >= before + Inlays.KILL_HEAL, "and a burst on the kill: " + attacker.getHealth());
        // an arrow shot by the holder is not a blow with the tool
        var shot = victim.get();
        var arrow = new net.minecraft.world.entity.projectile.arrow.Arrow(level, attacker, new ItemStack(Items.ARROW), null);
        shot.hurtServer(level, level.damageSources().arrow(arrow, attacker), 2);
        check(helper, !shot.hasEffect(net.minecraft.world.effect.MobEffects.POISON), "an arrow carries none of it");
        shot.discard();
        arrow.discard();

        attacker.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, sword.apply(new Inlays.Inlay[]{Inlays.Inlay.ENDER_PEARL}));
        var blinker = victim.get();
        var from = blinker.position();
        blinker.hurtServer(level, level.damageSources().mobAttack(attacker), 1);
        check(helper, blinker.position().distanceTo(from) > 0.5, "an ender pearl throws what it hits away: " + blinker.position().distanceTo(from));
        blinker.discard();

        // a slime ball's hits knock nothing back
        double[] thrown = new double[2];
        for (int i = 0; i < 2; i++) {
            var struck = victim.get();
            struck.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            attacker.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, i == 0 ? plain : sword.apply(new Inlays.Inlay[]{Inlays.Inlay.SLIME_BALL}));
            struck.hurtServer(level, level.damageSources().mobAttack(attacker), 2);
            thrown[i] = struck.getDeltaMovement().horizontalDistance();
            struck.discard();
        }
        check(helper, thrown[0] > 0.1 && thrown[1] == 0, "a slime ball's hits hold the target where it is: " + thrown[0] + ", " + thrown[1]);

        // dripstone bites through armour
        float[] taken = new float[2];
        for (int i = 0; i < 2; i++) {
            var armoured = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.ZOMBIE, new BlockPos(1, 1, 0));
            armoured.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
            armoured.setItemSlot(net.minecraft.world.entity.EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
            armoured.setHealth(armoured.getMaxHealth());
            attacker.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, i == 0 ? plain : sword.apply(new Inlays.Inlay[]{Inlays.Inlay.POINTED_DRIPSTONE}));
            armoured.hurtServer(level, level.damageSources().mobAttack(attacker), 8);
            taken[i] = armoured.getMaxHealth() - armoured.getHealth();
            armoured.discard();
        }
        check(helper, taken[0] > 0 && taken[1] > taken[0], "pointed dripstone gets more through armour: " + taken[0] + ", " + taken[1]);

        // a totem inlay turns one death aside and cracks
        ItemStack totem = sword.apply(new Inlays.Inlay[]{Inlays.Inlay.TOTEM_OF_UNDYING});
        attacker.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, totem);
        attacker.hurtServer(level, level.damageSources().generic(), 1000);
        check(helper, attacker.isAlive() && attacker.getHealth() == 1 && Inlays.of(totem).equals(java.util.List.of(Inlays.Inlay.CRACKED_TOTEM)),
                "a totem inlay saves its holder and cracks: " + Inlays.of(totem));
        check(helper, Inlays.from(new ItemStack(Items.TOTEM_OF_UNDYING)) == Inlays.Inlay.TOTEM_OF_UNDYING && Inlays.free(totem) == Inlays.slots(ToolType.GREATSWORD) - 1,
                "a cracked totem holds its slot, and a fresh totem is never a cracked one");
        attacker.removeAllEffects();
        attacker.setHealth(attacker.getMaxHealth());

        // lapis: two levels of fortune and looting
        ItemStack lapis = sword.apply(new Inlays.Inlay[]{Inlays.Inlay.LAPIS_LAZULI});
        var enchantments = registries.lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        var fortune = enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.FORTUNE);
        var looting = enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.LOOTING);
        var sharpness = enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS);
        check(helper, lapis.getEnchantmentLevel(fortune) == 2 && lapis.getEnchantmentLevel(looting) == 2 && lapis.getEnchantmentLevel(sharpness) == 0
                && plain.getEnchantmentLevel(fortune) == 0, "lapis adds fortune and looting, and nothing else");

        // nacre lifts what it hits, some of the time
        attacker.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, sword.apply(new Inlays.Inlay[]{Inlays.Inlay.SHULKER_SHELL}));
        boolean lifted = false;
        for (int i = 0; i < 60 && !lifted; i++) {
            var struck = victim.get();
            struck.hurtServer(level, level.damageSources().mobAttack(attacker), 1);
            lifted = struck.hasEffect(net.minecraft.world.effect.MobEffects.LEVITATION);
            struck.discard();
        }
        check(helper, lifted, "nacre levitates what it hits now and then");

        // crying obsidian: the tool stays with a dead player and passes to the new one
        Player mourner = helper.makeMockPlayer(GameType.SURVIVAL), reborn = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack crying = sword.apply(new Inlays.Inlay[]{Inlays.Inlay.CRYING_OBSIDIAN});
        var drops = new java.util.ArrayList<net.minecraft.world.entity.item.ItemEntity>();
        drops.add(new net.minecraft.world.entity.item.ItemEntity(level, 0, 0, 0, crying));
        drops.add(new net.minecraft.world.entity.item.ItemEntity(level, 0, 0, 0, plain.copy()));
        Inlays.onPlayerDrops(new net.neoforged.neoforge.event.entity.living.LivingDropsEvent(mourner, level.damageSources().generic(), drops, false));
        check(helper, drops.size() == 1 && Inlays.count(mourner.getInventory().getItem(0), Inlays.Inlay.CRYING_OBSIDIAN) == 1, "a crying obsidian tool doesn't drop on death");
        Inlays.onRespawn(new net.neoforged.neoforge.event.entity.player.PlayerEvent.Clone(reborn, mourner, true));
        check(helper, Inlays.count(reborn.getInventory().getItem(0), Inlays.Inlay.CRYING_OBSIDIAN) == 1 && mourner.getInventory().getItem(0).isEmpty(),
                "and comes back with its owner");

        // redstone: now and then the hit delay is gone
        attacker.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, sword.apply(new Inlays.Inlay[]{Inlays.Inlay.REDSTONE}));
        boolean opened = false, kept = false;
        for (int i = 0; i < 80 && !(opened && kept); i++) {
            var struck = victim.get();
            struck.hurtServer(level, level.damageSources().mobAttack(attacker), 1);
            boolean again = struck.hurtServer(level, level.damageSources().generic(), 1); // a second blow at once only lands if the delay is gone
            opened |= again;
            kept |= !again;
            struck.discard();
        }
        check(helper, opened && kept, "redstone sometimes leaves the target open at once, and sometimes not");

        // the feather charm is silk touch
        ItemStack feather = sword.apply(new Inlays.Inlay[]{Inlays.Inlay.FEATHER_CHARM});
        var silk = enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH);
        check(helper, feather.getEnchantmentLevel(silk) == 1 && plain.getEnchantmentLevel(silk) == 0 && Inlays.from(new ItemStack(Forge.FEATHER_CHARM.get())) == Inlays.Inlay.FEATHER_CHARM,
                "a feather charm gives silk touch");

        // the gunpowder injector: a hit spends up to five gunpowder and the target bursts for each
        check(helper, Gadgets.rollInjector(0) == Gadgets.INJECTOR_MIN && Gadgets.rollInjector(1) == Gadgets.INJECTOR_MAX && Gadgets.rollInjector(0.25) > 25,
                "an injector lasts 5 to 50 hits, leaning high");
        Player sapper = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack injector = sword.apply(new Inlays.Inlay[]{Inlays.Inlay.GUNPOWDER_INJECTOR});
        check(helper, injector.has(Forge.INJECTOR_USES.get()), "its life is rolled when it is set");
        injector.set(Forge.INJECTOR_USES.get(), 2);
        sapper.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, injector);
        sapper.getInventory().setItem(5, new ItemStack(Items.GUNPOWDER, 7));
        int pending = Gadgets.charges();
        var doomed = victim.get();
        Gadgets.inject(sapper, doomed);
        check(helper, Gadgets.charges() == pending + Gadgets.DOSE && sapper.getInventory().getItem(5).getCount() == 2 && injector.get(Forge.INJECTOR_USES.get()) == 1,
                "a hit injects five gunpowder and costs a use");
        Gadgets.inject(sapper, doomed);
        check(helper, Gadgets.charges() == pending + Gadgets.DOSE + 2 && Inlays.of(injector).isEmpty() && !injector.has(Forge.INJECTOR_USES.get()),
                "the last use breaks the injector and frees its slot");
        Gadgets.inject(sapper, doomed);
        check(helper, Gadgets.charges() == pending + Gadgets.DOSE + 2, "no gunpowder, no charge");

        // the fertilizer charm replants from the crop's own drops
        BlockPos field = helper.absolutePos(new BlockPos(2, 1, 2));
        level.setBlock(field.below(), Blocks.FARMLAND.defaultBlockState(), 3);
        level.setBlock(field, Blocks.AIR.defaultBlockState(), 3);
        var ripe = Blocks.WHEAT.defaultBlockState().setValue(net.minecraft.world.level.block.CropBlock.AGE, 7);
        var harvest = new java.util.ArrayList<net.minecraft.world.entity.item.ItemEntity>();
        harvest.add(new net.minecraft.world.entity.item.ItemEntity(level, 0, 0, 0, new ItemStack(Items.WHEAT)));
        harvest.add(new net.minecraft.world.entity.item.ItemEntity(level, 0, 0, 0, new ItemStack(Items.WHEAT_SEEDS, 2)));
        Gadgets.onBlockDrops(new net.neoforged.neoforge.event.level.BlockDropsEvent(level, field, ripe, null, harvest, sapper, sword.apply(new Inlays.Inlay[]{Inlays.Inlay.FERTILIZER_CHARM})));
        check(helper, level.getBlockState(field).is(Blocks.WHEAT) && level.getBlockState(field).getValue(net.minecraft.world.level.block.CropBlock.AGE) == 0
                && harvest.get(1).getItem().getCount() == 1, "a fertilizer charm replants with one of the seeds");
        level.setBlock(field, Blocks.AIR.defaultBlockState(), 3);
        Gadgets.onBlockDrops(new net.neoforged.neoforge.event.level.BlockDropsEvent(level, field, ripe, null, harvest, sapper, plain));
        check(helper, level.getBlockState(field).isAir(), "a plain tool replants nothing");
        level.setBlock(field.below(), Blocks.AIR.defaultBlockState(), 3);

        // the ominous bottle frightens illagers
        var pillager = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.PILLAGER, new BlockPos(1, 1, 0));
        Gadgets.frighten(pillager, sapper);
        var targeting = new net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent(pillager, sapper,
                net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent.LivingTargetType.MOB_TARGET);
        Gadgets.onTarget(targeting);
        check(helper, Gadgets.afraid(pillager) && targeting.isCanceled(), "a frightened illager picks no target");
        pillager.discard();
        doomed.discard();
        check(helper, Inlays.Inlay.RED_GLOW_GEM.glows() && !Inlays.Inlay.REDSTONE.glows() && Inlays.from(new ItemStack(Forge.GLOW_GEMS.get(net.minecraft.world.item.DyeColor.RED).get())) == Inlays.Inlay.RED_GLOW_GEM,
                "a glow gem of each colour is its own inlay");

        // Dark Torch's materials are inlays only beside Dark Torch; their effects are checked by forcing them in
        boolean darkTorch = net.neoforged.fml.ModList.get().isLoaded("darktorch");
        check(helper, Inlays.Inlay.DARKNESS_MATTER.present() == darkTorch && Inlays.fit(plain.copy(), Inlays.Inlay.MICRO_SUN) == darkTorch && Inlays.Inlay.PHOSPHOPHYLLITE.present(),
                "another mod's inlay can only be set when its item exists");
        ItemStack dark = plain.copy();
        Inlays.force(dark, 0, Inlays.Inlay.DARKNESS_MATTER);
        Inlays.force(dark, 1, Inlays.Inlay.MICRO_SUN);
        attacker.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, dark);
        var blinded = victim.get();
        blinded.hurtServer(level, level.damageSources().mobAttack(attacker), 1);
        check(helper, blinded.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS) && blinded.isOnFire()
                && Math.abs(blinded.getMaxHealth() - blinded.getHealth() - 1 - Inlays.SUN_DAMAGE) < 0.01, "darkness matter blinds; a micro sun burns and adds fire damage");
        blinded.discard();
        ItemStack void_ = plain.copy();
        Inlays.force(void_, 0, Inlays.Inlay.CORRUPT_SINGULARITY);
        attacker.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, void_);
        var benighted = victim.get();
        benighted.hurtServer(level, level.damageSources().mobAttack(attacker), 1);
        check(helper, benighted.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS) && benighted.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS), "a corrupt singularity brings darkness");
        benighted.discard();

        // phosphophyllite mends; antarcticite does nothing melted, and this isn't the cold
        var mending = enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.MENDING);
        check(helper, sword.apply(new Inlays.Inlay[]{Inlays.Inlay.PHOSPHOPHYLLITE}).getEnchantmentLevel(mending) == 1 && plain.getEnchantmentLevel(mending) == 0, "phosphophyllite is mending");
        ItemStack icy = sword.apply(new Inlays.Inlay[]{Inlays.Inlay.ANTARCTICITE});
        attacker.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, icy);
        var warm = victim.get();
        warm.hurtServer(level, level.damageSources().mobAttack(attacker), 1);
        check(helper, !Inlays.cold(attacker) && Math.abs(warm.getMaxHealth() - warm.getHealth() - 1) < 0.01 && warm.getTicksFrozen() == 0, "melted antarcticite adds nothing");
        warm.discard();
        check(helper, !Inlays.boilOut(icy, attacker) && Inlays.count(icy, Inlays.Inlay.ANTARCTICITE) == 1, "and it only boils out in the Nether");

        // the ability key: one active inlay per tool; the eye reveals, Celaeno binds, each on its own wait
        ItemStack keyed = sword.apply(new Inlays.Inlay[]{Inlays.Inlay.EYE_OF_ENDER});
        check(helper, !Inlays.fit(keyed, Inlays.Inlay.NAUTILUS_SHELL) && !Inlays.fit(keyed, Inlays.Inlay.CELAENO) && Inlays.fit(keyed, Inlays.Inlay.MAIA),
                "a tool takes one inlay for the ability key, and passive ones beside it");
        check(helper, !Inlays.canSet(sword.apply(new Inlays.Inlay[]{Inlays.Inlay.NETHER_STAR}), Inlays.HEAD_SLOTS, Inlays.Inlay.ATLAS), "a worked star takes a head slot, never a floating one");
        Player seer = helper.makeMockPlayer(GameType.SURVIVAL);
        for (Player other : java.util.List.of(sapper, mourner, reborn)) other.snapTo(other.position().add(0, 30, 0)); // out of the line of sight
        seer.snapTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 1, 1.5))); // beside the pig, clear of the husk
        seer.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, keyed);
        var seen = victim.get();
        check(helper, ToolKey.active(seer) == Inlays.Inlay.EYE_OF_ENDER && ToolKey.reveal(seer) && seen.hasEffect(net.minecraft.world.effect.MobEffects.GLOWING) && !ToolKey.reveal(seer),
                "the eye of ender shows what lives nearby, then rests");
        ItemStack binder = sword.apply(new Inlays.Inlay[]{Inlays.Inlay.CELAENO});
        seer.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, binder);
        seer.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, seen.getEyePosition());
        var speed = seen.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        boolean boundIt = ToolKey.bind(seer);
        check(helper, boundIt && Gadgets.bound(seen) && speed.getValue() == 0 && !ToolKey.bind(seer),
                "Celaeno holds what its holder looks at, then rests: " + boundIt + " " + Gadgets.bound(seen) + " " + speed.getValue() + " look " + seer.getLookAngle());
        check(helper, !ToolKey.riptide(seer), "riptide needs water or rain");
        seen.discard();

        // the passive stars
        ItemStack stars = sword.apply(new Inlays.Inlay[]{Inlays.Inlay.MAIA, Inlays.Inlay.TAYGETA, Inlays.Inlay.ATLAS});
        check(helper, attribute(stars, net.minecraft.world.entity.ai.attributes.Attributes.LUCK) == 1 && stars.getEnchantmentLevel(fortune) == Inlays.TAYGETA_FORTUNE,
                "Taygeta is luck and a level of fortune");
        attacker.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, stars);
        attacker.setHealth(attacker.getMaxHealth());
        attacker.hurtServer(level, level.damageSources().explosion(null, null), 10);
        check(helper, attacker.getHealth() == attacker.getMaxHealth(), "Atlas turns explosions aside");
        int dodged = 0;
        var bully = victim.get();
        for (int i = 0; i < 200; i++) { // a fresh holder each time: one just struck shrugs off the next blow anyway
            var lucky = victim.get();
            lucky.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, stars);
            lucky.hurtServer(level, level.damageSources().mobAttack(bully), 2);
            if (lucky.getHealth() == lucky.getMaxHealth()) dodged++;
            lucky.discard();
        }
        check(helper, dodged > 10 && dodged < 70, "Taygeta dodges about one blow in seven: " + dodged);
        bully.discard();
        attacker.setHealth(attacker.getMaxHealth());
        attacker.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, sword.apply(new Inlays.Inlay[]{Inlays.Inlay.ELECTRA}));
        var shocked = victim.get();
        shocked.hurtServer(level, level.damageSources().mobAttack(attacker), 1);
        check(helper, Math.abs(shocked.getMaxHealth() - shocked.getHealth() - 1 - Gadgets.BOLT_DAMAGE) < 0.01, "Electra's bolt adds its damage: " + (shocked.getMaxHealth() - shocked.getHealth()));
        shocked.discard();
        attacker.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, sword.apply(new Inlays.Inlay[]{Inlays.Inlay.STEROPE}));
        var blasted = victim.get();
        var bystander = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.PIG, new BlockPos(1, 1, 1));
        attacker.setHealth(attacker.getMaxHealth());
        blasted.hurtServer(level, level.damageSources().mobAttack(attacker), 1);
        check(helper, bystander.getHealth() < bystander.getMaxHealth() && attacker.getHealth() == attacker.getMaxHealth(), "Sterope's blast catches what stands near, never its holder");
        blasted.discard();
        bystander.discard();
        seer.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, sword.apply(new Inlays.Inlay[]{Inlays.Inlay.MEROPE}));
        seer.setShiftKeyDown(true);
        seer.setOnGround(true);
        check(helper, Inlays.hidden(seer), "Merope hides a holder crouched on the ground");
        seer.setShiftKeyDown(false);
        check(helper, !Inlays.hidden(seer), "and only then");
        // from other players too: while hidden they are told the holder wears and holds nothing, and it ends the tick the holder stands up
        @SuppressWarnings("removal") var sneak = helper.makeMockServerPlayerInLevel(); // a player with a connection: hiding sends packets
        sneak.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 1, 1.5)));
        sneak.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, sword.apply(new Inlays.Inlay[]{Inlays.Inlay.MEROPE}));
        sneak.setShiftKeyDown(true);
        sneak.setOnGround(true);
        Inlays.onHide(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(sneak));
        check(helper, Inlays.concealed(sneak) && sneak.hasEffect(net.minecraft.world.effect.MobEffects.INVISIBILITY), "Merope's holder is concealed from players while crouched");
        sneak.setOnGround(false);
        Inlays.onHide(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(sneak));
        check(helper, !Inlays.concealed(sneak) && !sneak.hasEffect(net.minecraft.world.effect.MobEffects.INVISIBILITY), "and shown again the moment they leave the ground");
        // a heart of the sea lights the water its holder's head is in, and gives the water back
        BlockPos pool = helper.absolutePos(new BlockPos(1, 2, 1));
        var wasThere = level.getBlockState(pool);
        level.setBlock(pool, Blocks.WATER.defaultBlockState(), 3);
        sneak.setShiftKeyDown(false);
        sneak.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, sword.apply(new Inlays.Inlay[]{Inlays.Inlay.HEART_OF_THE_SEA}));
        sneak.setPos(pool.getX() + 0.5, pool.getY() + 0.5 - sneak.getEyeHeight(), pool.getZ() + 0.5);
        sneak.baseTick();
        Gadgets.carryLight(sneak);
        check(helper, level.getBlockState(pool).is(Blocks.LIGHT) && level.getBlockState(pool).getValue(net.minecraft.world.level.block.LightBlock.WATERLOGGED)
                && level.getBlockState(pool).getValue(net.minecraft.world.level.block.LightBlock.LEVEL) == Gadgets.SEA_GLOW, "a heart of the sea glows under water: " + level.getBlockState(pool));
        sneak.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        Gadgets.carryLight(sneak);
        check(helper, level.getBlockState(pool).is(Blocks.WATER), "and the water is water again when the light moves on");
        level.setBlock(pool, wasThere, 3);
        level.getServer().getPlayerList().remove(sneak);

        // amethyst hears ore, but not coal or stone
        BlockPos centre = helper.absolutePos(new BlockPos(1, 2, 1));
        check(helper, !Inlays.chimesAt(Blocks.COAL_ORE.defaultBlockState()) && !Inlays.chimesAt(Blocks.REDSTONE_ORE.defaultBlockState()) && !Inlays.chimesAt(Blocks.STONE.defaultBlockState())
                && Inlays.chimesAt(Blocks.IRON_ORE.defaultBlockState()) && Inlays.chimesAt(Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState())
                && Inlays.chimesAt(Blocks.AMETHYST_CLUSTER.defaultBlockState()), "amethyst answers ore and crystal, not coal, redstone or stone");
        check(helper, !Inlays.hearsOre(level, centre), "nothing near, no chime");
        level.setBlock(centre.above(), Blocks.COPPER_ORE.defaultBlockState(), 3);
        check(helper, Inlays.hearsOre(level, centre), "ore within three blocks, a chime");
        level.setBlock(centre.above(), Blocks.AIR.defaultBlockState(), 3);
        attacker.discard();
        helper.succeed();
    }

    /** Additives go into molten metal, stay in the mix through a re-melt, cost toughness and give their effects by amount. */
    static void additives(GameTestHelper helper) {
        var level = helper.getLevel();
        var registries = level.registryAccess();
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(at, Forge.CRUCIBLE.get().defaultBlockState(), 3);
        var crucible = (CrucibleBlockEntity) level.getBlockEntity(at);
        var lapis = MetalSources.of(new ItemStack(Items.LAPIS_LAZULI));
        check(helper, lapis.isPresent() && lapis.get().nuggets() == 1 && Additives.only(lapis.get().metal()) && Additives.from(new ItemStack(Items.LAPIS_LAZULI)) == Additives.Additive.LAPIS,
                "a piece of lapis is a nugget of additive");
        check(helper, crucible.accept(lapis.get()), "it goes in the pot");
        crucible.temperature = 1150;
        for (int i = 0; i < 5; i++) CrucibleBlockEntity.serverTick(level, at, level.getBlockState(at), crucible);
        check(helper, crucible.poolNuggets() == 0 && crucible.solidNuggets() == 1, "with no molten metal it just sits there");
        for (int i = 0; i < 3; i++) crucible.accept(MetalSources.of(new ItemStack(Items.COPPER_INGOT)).get());
        crucible.temperature = 1150;
        for (int i = 0; i < 15; i++) CrucibleBlockEntity.serverTick(level, at, level.getBlockState(at), crucible); // the pot works every fifth tick: the copper melts, then takes the lapis
        Metal mixed = crucible.poolMetal();
        check(helper, crucible.poolNuggets() == 28 && crucible.solidNuggets() == 0 && Math.abs(Additives.share(mixed, Additives.Additive.LAPIS) - 1 / 28.0) < 0.001,
                "it dissolves into molten copper: " + mixed.describe() + " pool " + crucible.poolNuggets() + " solid " + crucible.solidNuggets() + " " + crucible.poolState() + " " + crucible.temperature);
        Metal copper = Metal.pure("cu");
        check(helper, mixed.toughness() < 0.8 * copper.toughness() && mixed.toughness() > 0.5 * copper.toughness() && mixed.main().equals("cu") && mixed.shortName().equals("copper")
                && mixed.colour() == copper.colour() && mixed.describe().contains("lapis lazuli"), "it costs toughness and is still copper: " + mixed.toughness() + " " + mixed.shortName());
        check(helper, Math.abs(mixed.meltingRange()[1] - copper.meltingRange()[1]) < 1, "and melts as copper does");
        // remelting a casting keeps it
        level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
        ItemStack ingot = new ItemStack(Forge.ALLOY_INGOT.get());
        ingot.set(Forge.METAL.get(), mixed);
        check(helper, Additives.from(ingot) == null && Additives.share(MetalSources.of(ingot).get().metal(), Additives.Additive.LAPIS) > 0.03, "a remelted ingot keeps its additive");

        // amounts: one percent is level 1, and the levels grow a little slower than the share
        check(helper, Math.abs(Additives.level(0.01) - 1) < 1e-9 && Additives.level(0.05) > 3 && Additives.level(0.05) < 3.2 && Additives.level(0) == 0, "levels: " + Additives.level(0.05));
        java.util.function.BiFunction<String, Double, Metal> with = (key, share) -> {
            java.util.Map<String, Double> mix = new java.util.LinkedHashMap<>(java.util.Map.of("fe", 0.992 * (1 - share), "c", 0.008 * (1 - share)));
            if (share > 0) mix.put(key, share);
            return Metal.cast(mix, 0).quenched("water", ToolType.SWORD.section).withTemper(230);
        };
        Metal plainSteel = with.apply("fe", 0.0);
        java.util.function.Function<Metal, ItemStack> blade = metal -> {
            ItemStack s = new ItemStack(Forge.TOOLS.get(ToolType.SWORD).get());
            Forge.finishTool(s, ToolType.SWORD, metal, "oak", registries);
            return s;
        };
        ItemStack plain = blade.apply(plainSteel);
        var enchantments = registries.lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        var fortune = enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.FORTUNE);
        var unbreaking = enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.UNBREAKING);
        check(helper, blade.apply(with.apply(Additives.Additive.LAPIS.key, 0.01)).getEnchantmentLevel(fortune) == 0 && blade.apply(with.apply(Additives.Additive.LAPIS.key, 0.03)).getEnchantmentLevel(fortune) == 1
                && blade.apply(with.apply(Additives.Additive.LAPIS.key, 0.5)).getEnchantmentLevel(fortune) == Additives.FORTUNE_MAX, "lapis: fortune by amount, capped");
        check(helper, blade.apply(with.apply(Additives.Additive.DIAMOND.key, 0.02)).getEnchantmentLevel(unbreaking) == 2 && plain.getEnchantmentLevel(unbreaking) == 0, "diamond: unbreaking");
        var attack = net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE;
        ItemStack heavy = blade.apply(with.apply(Additives.Additive.CRYING_OBSIDIAN.key, 0.02));
        check(helper, attribute(heavy, attack) > attribute(plain, attack) + 1 && attribute(heavy, net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED)
                < attribute(plain, net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED), "crying obsidian: harder, slower blows");
        var resist = net.minecraft.core.component.DataComponents.DAMAGE_RESISTANT;
        ItemStack scrap = blade.apply(with.apply(Additives.Additive.NETHERITE_SCRAP.key, 0.02)), moreScrap = blade.apply(with.apply(Additives.Additive.NETHERITE_SCRAP.key, 0.12));
        check(helper, scrap.get(resist).isResistantTo(level.damageSources().inFire()) && !scrap.get(resist).isResistantTo(level.damageSources().lava())
                && moreScrap.get(resist).isResistantTo(level.damageSources().lava()) && !plain.has(resist), "netherite scrap: fireproof, and with enough lavaproof");
        check(helper, Additives.inclusions(java.util.Map.of("fe", 0.9, Additives.Additive.GUNPOWDER.key, 0.05)) == 0.1
                && Additives.inclusions(java.util.Map.of("fe", 0.9, Additives.Additive.LAPIS.key, 0.05, Additives.Additive.WORLD_ESSENCE.key, 0.01)) < 0.05,
                "gunpowder costs double; world essence is a flux");
        check(helper, Additives.glow(with.apply(Additives.Additive.GLOWSTONE.key, 0.02)) >= 4 && Additives.glow(plainSteel) == 0, "glowstone glows by amount");
        check(helper, Additives.smite(Metal.pure("ag")) == Additives.SMITE && Additives.smite(plainSteel) == 0 && Additives.mendPerMinute(Metal.pure("au")) == Additives.GOLD_MEND_PER_MINUTE,
                "silver smites and gold mends, by their share of the metal");

        // salt cementation: half the silver into the cement each run, inside the temperature window
        Metal electrum = Metal.cast(java.util.Map.of("au", 0.75, "ag", 0.25), 0);
        ItemStack pot = Cementation.pack(electrum, 9);
        check(helper, !Cementation.bake(pot, 600) && !Cementation.done(pot), "too cool, nothing happens");
        for (int i = 0; i < 2 * Cementation.seconds(9); i++) Cementation.bake(pot, 850);
        check(helper, Cementation.done(pot) && !Cementation.stalled(pot), "baked long enough at 850 C, it is done");
        var parted = Cementation.open(pot, 0);
        Metal purer = parted.get(1).get(Forge.METAL.get());
        check(helper, parted.size() == 3 && parted.get(0).is(Forge.CEMENTATION_POT.get()) && Math.abs(purer.share("ag") - 0.143) < 0.01 && parted.get(1).get(Forge.AMOUNT.get()) == 8
                && parted.get(2).is(Forge.SPENT_CEMENT.get()) && parted.get(2).get(Forge.AMOUNT.get()) == 1, "a quarter silver goes to about an eighth: " + purer.describe());
        var silverBack = MetalSources.of(parted.get(2));
        check(helper, silverBack.isPresent() && silverBack.get().nuggets() == 1 && silverBack.get().metal().share("ag") == 1, "the spent cement melts down to silver");
        check(helper, Cementation.seconds(1) < Cementation.seconds(9), "a nugget is quicker than an ingot");
        ItemStack ruined = Cementation.pack(electrum, 9);
        Cementation.bake(ruined, 1100);
        for (int i = 0; i < 400; i++) Cementation.bake(ruined, 850);
        var wasted = Cementation.open(ruined, 0);
        check(helper, Cementation.stalled(ruined) && wasted.size() == 2 && wasted.get(1).get(Forge.METAL.get()).share("ag") == 0.25, "overheated, the metal melts and keeps its silver");
        check(helper, Cementation.chargeable(new ItemStack(Items.GOLD_INGOT)) != null && Cementation.chargeable(new ItemStack(Items.RAW_GOLD)) == null
                && Cementation.chargeable(new ItemStack(Items.LAPIS_LAZULI)) == null, "a pot takes clean metal, not ore or additives");
        // the touchstone gives bands, not numbers
        check(helper, Cementation.streak(Metal.pure("au")).contains("fine gold") && Cementation.streak(electrum).contains("quarter") && Cementation.streak(Metal.pure("ag")).contains("fine silver")
                && Cementation.streak(Metal.pure("fe")).contains("neither") && Cementation.streak(Metal.cast(java.util.Map.of("au", 0.9, "cu", 0.1), 0)).contains("copper"), "touchstone streaks");

        // on a hit
        var attacker = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.HUSK, new BlockPos(1, 1, 2));
        java.util.function.Function<ItemStack, Float> hitSpider = tool -> {
            attacker.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, tool);
            var spider = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.SPIDER, new BlockPos(1, 1, 0));
            spider.hurtServer(level, level.damageSources().mobAttack(attacker), 2);
            float hurt = spider.getMaxHealth() - spider.getHealth();
            spider.discard();
            return hurt;
        };
        float base = hitSpider.apply(plain), baned = hitSpider.apply(blade.apply(with.apply(Additives.Additive.SPIDER_EYE.key, 0.01)));
        check(helper, Math.abs(baned - base - Additives.ARTHROPOD) < 0.01, "spider eye: bane of arthropods, " + base + " to " + baned);
        ItemStack silver = blade.apply(Metal.cast(java.util.Map.of("ag", 1.0), 0));
        attacker.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, silver);
        var zombie = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.ZOMBIE, new BlockPos(1, 1, 0));
        zombie.hurtServer(level, level.damageSources().mobAttack(attacker), 2);
        check(helper, zombie.getMaxHealth() - zombie.getHealth() > 2 + 0.5 * Additives.SMITE, "a silver blade smites the undead: " + (zombie.getMaxHealth() - zombie.getHealth()));
        zombie.discard();
        attacker.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, blade.apply(with.apply(Additives.Additive.SLIME.key, 0.02)));
        var pig = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.PIG, new BlockPos(1, 1, 0));
        pig.hurtServer(level, level.damageSources().mobAttack(attacker), 1);
        check(helper, pig.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS), "slime in the metal slows what it hits");
        pig.discard();
        // a worn golden tool mends in the pack
        ItemStack golden = blade.apply(Metal.pure("au"));
        golden.setDamageValue(golden.getMaxDamage() - 1);
        int worn = golden.getDamageValue();
        for (int i = 0; i < 600; i++) Additives.mend(golden, level);
        check(helper, golden.getDamageValue() < worn - 5 && golden.getDamageValue() > worn - 60, "gold mends itself slowly: " + (worn - golden.getDamageValue()) + " in ten minutes");
        attacker.discard();
        helper.succeed();
    }

    /**
     * Mining level 7: well-made mithril and hihiirokane picks reach it and the best netherite doesn't. The bedrock
     * charm: crafted with an ingot with mithril in it, set only in a tool with mithril in it at level 7, and it mines
     * the overworld's bedrock floor in about 30 seconds with a pickaxe (ages with anything else), for no drop, through
     * the ordinary break (so whatever guards a block guards bedrock too).
     */
    static void bedrock(GameTestHelper helper) {
        var level = helper.getLevel();
        var registries = level.registryAccess();
        // well made: best carbon, hardened, tempered just enough to get the toughness back, an oak handle
        java.util.function.BiFunction<String, double[], Metal> made = (kind, c) -> Thermal.soak(Thermal.quench(
                Metal.cast(java.util.Map.of(kind, 1 - c[0], "c", c[0]), 0), c[1], "oil", ToolType.PICKAXE.section, 1, 1, 1).metal(), c[2], 10);
        Metal mithril = Metal.pure(Fantasy.MITHRIL).withWork(1), hihii = made.apply(Fantasy.HIHIIROKANE, new double[]{0.012, 1100, 530}); // mithril is cold-hammered, as copper is
        ToolStats light = ToolStats.of(mithril, "oak"), heavy = ToolStats.of(hihii, "oak");
        check(helper, light.level() == ToolStats.Level.ABOVE_NETHERITE && light.edgeHv() > 1100 && light.edgeHv() < 1150, "well-made mithril reaches level 7: " + light);
        check(helper, heavy.level() == ToolStats.Level.ABOVE_NETHERITE, "well-made hihiirokane reaches level 7: " + heavy);
        // netherite, every carbon and temper a smith might try, quenched or only hammered: never level 7
        double bestNether = 0;
        for (double c = 0.002; c <= 0.021; c += 0.001)
            for (int temper = 0; temper <= 800; temper += 10) {
                Metal raw = Metal.cast(java.util.Map.of(Fantasy.NETHERITE, 1 - c, "c", c), 0);
                Metal hard = Thermal.quench(raw, 950, "oil", ToolType.PICKAXE.section, 1, 1, 1).metal();
                if (temper >= 100) hard = Thermal.soak(hard, temper, 10);
                for (Metal m : new Metal[]{hard, raw.withWork(1)}) {
                    ToolStats st = ToolStats.of(m, "oak");
                    if (st.toughness() >= ToolStats.Level.ABOVE_NETHERITE.toughness) bestNether = Math.max(bestNether, st.edgeHv()); // a harder edge comes only brittle
                    if (st.level() == ToolStats.Level.ABOVE_NETHERITE) {
                        helper.fail("netherite reached level 7: " + m.describe() + " " + st);
                        return;
                    }
                }
            }
        check(helper, bestNether < ToolStats.Level.ABOVE_NETHERITE.hv, "the best tough netherite edge stays under level 7: " + bestNether);
        check(helper, ToolStats.Level.NETHERITE.number() == 6 && ToolStats.Level.ABOVE_NETHERITE.label().equals("Mining level 7")
                && ToolStats.Level.NETHERITE.match().equals("Matches vanilla netherite"), "levels are numbered, with the vanilla match beside");

        // worthy of the charm: any mithril at all, and level 7 with inlays counted (a diamond may lift netherite there)
        ItemStack netherPick = new ItemStack(Forge.TOOLS.get(ToolType.PICKAXE).get()), tracePick = new ItemStack(Forge.TOOLS.get(ToolType.PICKAXE).get());
        Forge.finishTool(netherPick, ToolType.PICKAXE, made.apply(Fantasy.NETHERITE, new double[]{0.006, 950, 470}), "oak", registries);
        Metal trace = Thermal.soak(Thermal.quench(Metal.cast(java.util.Map.of(Fantasy.NETHERITE, 0.984, Fantasy.MITHRIL, 0.01, "c", 0.006), 0),
                950, "oil", ToolType.PICKAXE.section, 1, 1, 1).metal(), 470, 10);
        Forge.finishTool(tracePick, ToolType.PICKAXE, trace, "oak", registries);
        check(helper, !Bedrock.worthy(tracePick) && ToolStats.of(trace, "oak").level() == ToolStats.Level.NETHERITE, "a trace of mithril alone isn't enough: " + ToolStats.of(trace, "oak"));
        ItemStack netherDiamond = netherPick.copy(), traceDiamond = tracePick.copy();
        Inlays.force(netherDiamond, 0, Inlays.Inlay.DIAMOND);
        Inlays.force(traceDiamond, 0, Inlays.Inlay.DIAMOND);
        check(helper, ToolStats.of(netherDiamond.get(Forge.METAL.get()), "oak").withInlays(netherDiamond).level() == ToolStats.Level.ABOVE_NETHERITE,
                "a diamond lifts netherite to level 7");
        check(helper, !Bedrock.worthy(netherDiamond) && Bedrock.worthy(traceDiamond), "but with no mithril it isn't worthy; a trace of mithril is");

        // at the setting bench: an unworthy tool turns the charm away on confirm, a worthy one takes it (a diamond laid with it counts)
        Player smith = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos benchAt = helper.absolutePos(new BlockPos(0, 1, 0));
        level.setBlock(benchAt, Forge.SETTING_BENCH.get().defaultBlockState(), 3);
        smith.setPos(benchAt.getX() + 0.5, benchAt.getY() + 1, benchAt.getZ() + 0.5);
        var click = net.minecraft.world.inventory.ContainerInput.PICKUP;
        java.util.function.BiFunction<ItemStack, Boolean, ItemStack> bench = (tool, diamond) -> {
            var menu = new SettingMenu(1, smith.getInventory(), net.minecraft.world.inventory.ContainerLevelAccess.create(level, benchAt));
            menu.setCarried(tool);
            menu.clicked(SettingMenu.TOOL, 0, click, smith);
            if (diamond) {
                menu.setCarried(new ItemStack(Items.DIAMOND));
                menu.clicked(SettingMenu.FIRST_INLAY, 0, click, smith);
            }
            menu.setCarried(new ItemStack(Forge.BEDROCK_CHARM.get()));
            menu.clicked(SettingMenu.FIRST_INLAY + 1, 0, click, smith);
            check(helper, menu.laid(1) && menu.clickMenuButton(smith, SettingMenu.CONFIRM), "the charm lies in the slot and confirm runs");
            return menu.piece();
        };
        smith.getInventory().clearContent();
        ItemStack refused = bench.apply(netherPick.copy(), true);
        check(helper, Inlays.count(refused, Inlays.Inlay.BEDROCK_CHARM) == 0 && Inlays.count(refused, Inlays.Inlay.DIAMOND) == 1
                && smith.getInventory().countItem(Forge.BEDROCK_CHARM.get()) == 1, "unworthy: the diamond sets, the charm comes back");
        smith.getInventory().clearContent();
        ItemStack taken = bench.apply(tracePick.copy(), true);
        check(helper, Inlays.count(taken, Inlays.Inlay.BEDROCK_CHARM) == 1 && Bedrock.tool(taken) && smith.getInventory().countItem(Forge.BEDROCK_CHARM.get()) == 0,
                "worthy once the diamond laid with it is counted: the charm sets");

        // the recipe: N P N / N M N, and M must be a mithril ingot
        ItemStack mithrilIngot = new ItemStack(Forge.ALLOY_INGOT.get()), steelIngot = new ItemStack(Forge.ALLOY_INGOT.get());
        mithrilIngot.set(Forge.METAL.get(), Metal.cast(java.util.Map.of(Fantasy.MITHRIL, 0.99, "c", 0.01), 0));
        steelIngot.set(Forge.METAL.get(), Metal.cast(java.util.Map.of("fe", 0.99, "c", 0.01), 0));
        var recipe = level.getServer().getRecipeManager().byKey(ResourceKey.create(Registries.RECIPE, Wrought.id("bedrock_charm")));
        check(helper, recipe.isPresent(), "the charm has a recipe");
        java.util.function.Function<ItemStack, ItemStack> craft = m -> {
            ItemStack n = new ItemStack(Items.NETHERITE_INGOT);
            var input = net.minecraft.world.item.crafting.CraftingInput.of(3, 2, java.util.List.of(n, new ItemStack(Items.PISTON), n, n, m, n));
            @SuppressWarnings("unchecked") var r = (net.minecraft.world.item.crafting.Recipe<net.minecraft.world.item.crafting.CraftingInput>) recipe.get().value();
            return r.matches(input, level) ? r.assemble(input) : ItemStack.EMPTY;
        };
        ItemStack traceIngot = new ItemStack(Forge.ALLOY_INGOT.get());
        traceIngot.set(Forge.METAL.get(), Metal.cast(java.util.Map.of("fe", 0.98, Fantasy.MITHRIL, 0.01, "c", 0.01), 0));
        check(helper, craft.apply(mithrilIngot).is(Forge.BEDROCK_CHARM.get()) && craft.apply(traceIngot).is(Forge.BEDROCK_CHARM.get()) && craft.apply(steelIngot).isEmpty(),
                "any ingot with mithril in it makes the charm, and no other");
        check(helper, Inlays.from(new ItemStack(Forge.BEDROCK_CHARM.get())) == Inlays.Inlay.BEDROCK_CHARM, "the charm is an inlay");

        // mining: a charmed level 7 pick mines the floor band in about 30 seconds; nothing else changes
        ItemStack pick = new ItemStack(Forge.TOOLS.get(ToolType.PICKAXE).get()), plainPick = new ItemStack(Forge.TOOLS.get(ToolType.PICKAXE).get());
        Forge.finishTool(pick, ToolType.PICKAXE, mithril, "oak", registries);
        Forge.finishTool(plainPick, ToolType.PICKAXE, mithril, "oak", registries);
        check(helper, Inlays.set(pick, 0, Inlays.Inlay.BEDROCK_CHARM) && Bedrock.tool(pick) && !Bedrock.tool(plainPick), "only the charmed pick");
        ItemStack sword = new ItemStack(Forge.TOOLS.get(ToolType.SWORD).get());
        Forge.finishTool(sword, ToolType.SWORD, mithril, "oak", registries);
        Inlays.force(sword, 0, Inlays.Inlay.BEDROCK_CHARM);
        check(helper, Bedrock.tool(sword) && !Bedrock.pickaxe(sword) && Bedrock.pickaxe(pick), "any tool type takes the charm");

        BlockPos floor = new BlockPos(helper.absolutePos(BlockPos.ZERO).getX(), Bedrock.FLOOR_BOTTOM + 2, helper.absolutePos(BlockPos.ZERO).getZ());
        BlockPos high = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockState bedrock = Blocks.BEDROCK.defaultBlockState();
        level.setBlock(floor, bedrock, 3);
        level.setBlock(high, bedrock, 3);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, plainPick);
        check(helper, bedrock.getDestroyProgress(player, level, floor) == 0, "without the charm bedrock doesn't budge");
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, pick);
        float per = bedrock.getDestroyProgress(player, level, floor);
        check(helper, Math.abs(1 / per / 20 - 30) < 0.5, "with it, about 30 seconds: " + 1 / per / 20);
        check(helper, bedrock.getDestroyProgress(player, level, high) == 0, "bedrock above the floor band stays put");
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, sword);
        float slow = bedrock.getDestroyProgress(player, level, floor);
        check(helper, slow > 0 && 1 / slow / 20 > 200, "with the wrong tool type it takes ages, as obsidian does: " + 1 / slow / 20 + " s");
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, pick);
        check(helper, !Bedrock.floor(level, bedrock, floor.atY(Bedrock.FLOOR_TOP + 1)) && Bedrock.floor(level, bedrock, floor.atY(Bedrock.FLOOR_TOP))
                && !Bedrock.floor(level, Blocks.STONE.defaultBlockState(), floor), "only bedrock, only Y -64 to -60");
        check(helper, level.dimension() == net.minecraft.world.level.Level.OVERWORLD, "the tests run in the overworld");

        // the break goes through the ordinary break: a cancelled break event leaves it, an allowed one drops nothing
        @SuppressWarnings("removal") var server = helper.makeMockServerPlayerInLevel();
        server.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, pick.copy());
        java.util.function.Consumer<net.neoforged.neoforge.event.level.block.BreakBlockEvent> guard = e -> {
            if (e.getPos().equals(floor)) e.setCanceled(true);
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.NORMAL, false, net.neoforged.neoforge.event.level.block.BreakBlockEvent.class, guard);
        try {
            server.gameMode.destroyBlock(floor);
        } finally {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(guard);
        }
        check(helper, level.getBlockState(floor).is(Blocks.BEDROCK), "a claim (any cancelled break) keeps the bedrock");
        check(helper, net.minecraft.world.level.block.Block.getDrops(bedrock, level, floor, null, server, pick).isEmpty(), "bedrock drops nothing");
        check(helper, server.gameMode.destroyBlock(floor) && level.getBlockState(floor).isAir(), "unguarded, it breaks");
        level.setBlock(floor, Blocks.BEDROCK.defaultBlockState(), 3); // put the floor back
        helper.succeed();
    }

    /**
     * A shovel on the smelter's top rakes out an unmelted piece as it went in. Holding a piece to the grindstone
     * polishes it, a tap still spark-tests, a hot piece can't be polished, polish goes with a head into its tool, and a
     * quench from scorching heat takes it off.
     */
    /** Playtest fixes: what a click on a crucible does with each hand and sneaking, tossed metal that won't fit, and coal's yellow smoke. */
    static void playtestFixes(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(at, Forge.CRUCIBLE.get().defaultBlockState().setValue(CrucibleBlock.FACING, Direction.NORTH), 3);
        var pot = (CrucibleBlockEntity) level.getBlockEntity(at);
        @SuppressWarnings("removal") var player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(at).add(0, 0.4, 0), Direction.UP, at, false);
        var main = net.minecraft.world.InteractionHand.MAIN_HAND;
        var off = net.minecraft.world.InteractionHand.OFF_HAND;
        // a right-click as the client sends it: the main hand, then the off hand only if the main hand did nothing
        Runnable click = () -> {
            var r = player.gameMode.useItemOn(player, level, player.getMainHandItem(), main, hit);
            if (!r.consumesAction()) player.gameMode.useItemOn(player, level, player.getOffhandItem(), off, hit);
        };
        player.setItemInHand(main, ItemStack.EMPTY);
        player.setItemInHand(off, new ItemStack(Items.IRON_INGOT, 4));
        click.run();
        check(helper, pot.metalNuggets() == 0 && player.getOffhandItem().getCount() == 4, "an empty main hand only reads, whatever the off hand holds");
        player.gameMode.useItemOn(player, level, player.getOffhandItem(), off, hit);
        check(helper, pot.metalNuggets() == 0 && player.getOffhandItem().getCount() == 4, "the off hand never puts metal in");
        player.setShiftKeyDown(true);
        click.run();
        check(helper, pot.metalNuggets() == 0 && player.getOffhandItem().getCount() == 4, "sneaking with an empty main hand pours (here nothing), and adds nothing");
        player.setItemInHand(off, ItemStack.EMPTY);
        player.setItemInHand(main, new ItemStack(Items.IRON_INGOT, 4));
        click.run();
        check(helper, pot.metalNuggets() == 0 && player.getMainHandItem().getCount() == 4 && level.getBlockState(at.above()).isAir(), "sneaking with metal reads, and adds nothing");
        player.setShiftKeyDown(false);
        click.run();
        check(helper, pot.metalNuggets() == 9 && player.getMainHandItem().getCount() == 3, "using metal on it puts one in");

        // tossed metal the pot won't take is tipped back out, so it can't slip in later
        while (pot.accept(MetalSources.of(new ItemStack(Items.IRON_INGOT)).orElseThrow())) {
        }
        var tossed = new net.minecraft.world.entity.item.ItemEntity(level, at.getX() + 0.5, at.getY() + 0.3, at.getZ() + 0.5, new ItemStack(Items.IRON_INGOT));
        tossed.setNoGravity(true);
        level.addFreshEntity(tossed);
        pot.absorbTossed(level);
        check(helper, !tossed.isRemoved() && !new net.minecraft.world.phys.AABB(at).deflate(0.15, 0, 0.15).contains(tossed.position())
                && tossed.getZ() > at.getZ() + 1, "a full pot tips the ingot out behind it: " + tossed.position());
        tossed.discard();

        // coal smokes yellow, charcoal doesn't
        BlockPos hearthAt = helper.absolutePos(new BlockPos(0, 1, 0));
        level.setBlock(hearthAt, Forge.HEARTH.get().defaultBlockState(), 3);
        var hearth = (HearthBlockEntity) level.getBlockEntity(hearthAt);
        check(helper, HearthBlockEntity.isCoal(new ItemStack(Items.COAL)) && !HearthBlockEntity.isCoal(new ItemStack(Items.CHARCOAL)), "coal is coal, charcoal isn't");
        hearth.addFuel(80, false);
        check(helper, hearth.coalShare() == 0, "a charcoal fire has no coal in it");
        hearth.addFuel(80, true);
        check(helper, Math.abs(hearth.coalShare() - 0.5) < 1e-9 && hearth.light(), "half coal");
        for (int i = 0; i < 20 * 20; i++) HearthBlockEntity.serverTick(level, hearthAt, level.getBlockState(hearthAt), hearth);
        check(helper, Math.abs(hearth.coalShare() - 0.5) < 1e-6 && hearth.fuel < 160, "they burn down together: " + hearth.coalShare());
        var coal = MetalSources.of(new ItemStack(Items.COAL)).orElseThrow();
        var smelted = MetalSources.smelted(new ItemStack(Items.COAL)).orElseThrow();
        check(helper, CoalSmoke.share(coal.carbon(), coal.sulfur()) == 1 && Math.abs(CoalSmoke.share(smelted.carbon(), smelted.sulfur() / MetalSources.SMELTER_SULFUR) - 1) < 1e-9 && CoalSmoke.share(1, 0) == 0 && CoalSmoke.share(2, MetalSources.COAL_SULFUR) == 0.5,
                "the share of coal in a fuel bed is read from its sulfur");
        helper.succeed();
    }

    /** What the melt display needs from the server: light rising with heat, the smelter's mouth glowing, and the contents sent to clients. */
    static void meltDisplay(GameTestHelper helper) {
        var level = helper.getLevel();
        check(helper, Heat.light(0) == 0 && Heat.light(1) == 3 && Heat.light(7) == 15, "light rises with the glow to 15 white-hot");
        BlockPos potAt = helper.absolutePos(new BlockPos(0, 1, 0));
        level.setBlock(potAt, Forge.CRUCIBLE.get().defaultBlockState(), 3);
        check(helper, level.getBlockState(potAt).setValue(CrucibleBlock.HEAT, 7).getLightEmission() == 15
                && level.getBlockState(potAt).getLightEmission() == 0, "a white-hot crucible gives light 15, a cold one none");

        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(at, Forge.SMELTER.get().defaultBlockState().setValue(SmelterBlock.FACING, Direction.NORTH), 3);
        var be = (SmelterBlockEntity) level.getBlockEntity(at);
        BlockState brick = Forge.FIRE_BRICKS.get().defaultBlockState();
        for (int y = 0; y <= 2; y++)
            for (BlockPos p : new BlockPos[]{at, at.south(), at.east(), at.south().east()})
                if (y > 0 || !p.equals(at)) level.setBlock(p.above(y), brick, 3);
        be.survey();
        for (int i = 0; i < 12; i++) be.accept(MetalSources.smelted(new ItemStack(Items.RAW_IRON)).orElseThrow(), new ItemStack(Items.RAW_IRON));
        be.accept(MetalSources.smelted(new ItemStack(Items.CHARCOAL)).orElseThrow());
        be.temperature = 1250;
        be.show();
        var mouth = level.getBlockState(at.above(2));
        check(helper, mouth.getValue(SmelterShaftBlock.HEAT) == Heat.level(1250) && mouth.getLightEmission() == Heat.light(Heat.level(1250))
                && level.getBlockState(at.above(1)).getValue(SmelterShaftBlock.HEAT) == 0, "the top layer glows with the shaft's heat, the one below doesn't: " + mouth);
        var tag = be.getUpdateTag(level.registryAccess());
        var seen = new SmelterBlockEntity(at, level.getBlockState(at));
        seen.setLevel(level); // a stand-in, read as a client would read the update
        seen.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess(), tag));
        check(helper, seen.pieces().size() == SmelterBlockEntity.SHOWN_PIECES && seen.pieces().getLast().source().is(Items.RAW_IRON) && seen.carbon() == 1
                && seen.height() == 2 && Math.abs(seen.temperature() - 1250) < 1e-9, "the update carries the top nine pieces as their items, the fuel, the height and the heat");
        helper.succeed();
    }

    /**
     * The heat balance: a torch clock with 4, 6, 8 or 10 repeaters holds the hearth at its own rung, the fire slot follows
     * the fire down as well as up, a glowing piece cools slowly and a dark one faster, and a crucible keeps its heat longer.
     */
    static void heatLadder(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos hearthAt = helper.absolutePos(new BlockPos(1, 1, 1)), shelfAt = hearthAt.north();
        level.setBlock(hearthAt, Forge.HEARTH.get().defaultBlockState(), 3);
        level.setBlock(shelfAt, Forge.SHELF.get().defaultBlockState().setValue(ShelfBlock.FACING, Direction.SOUTH), 3);
        var hearth = (HearthBlockEntity) level.getBlockEntity(hearthAt);
        var shelf = (ShelfBlockEntity) level.getBlockEntity(shelfAt);
        hearth.addFuel(HearthBlockEntity.MAX_FUEL);
        hearth.light();
        // a torch loop with N repeaters at full delay pulses every 0.2 * (4N + 1) s; each pulse is a stroke
        int[] repeaters = {4, 6, 8, 10};
        double[] expect = {1413, 1244, 1157, 1104};
        for (int n = 0; n < 4; n++) {
            int period = 4 * (4 * repeaters[n] + 1);
            for (int t = 0; t < 20 * 150; t++) {
                if (t % period == 0) hearth.pump();
                HearthBlockEntity.serverTick(level, hearthAt, level.getBlockState(hearthAt), hearth);
                hearth.fuel = HearthBlockEntity.MAX_FUEL;
            }
            check(helper, Math.abs(hearth.temperature() - expect[n]) < 25, repeaters[n] + " repeaters hold the fire near " + expect[n] + " C: " + hearth.temperature());
        }
        // the fire slot comes down with the fire
        ItemStack copper = new ItemStack(Forge.HEADS.get(ToolType.AXE).get());
        copper.set(Forge.METAL.get(), Metal.cast(java.util.Map.of("cu", 1.0), 0));
        copper.set(Forge.HEAT.get(), new Heat(1000, level.getGameTime()));
        shelf.put(0, copper);
        for (int t = 0; t < 20 * 20; t++) {
            HearthBlockEntity.serverTick(level, hearthAt, level.getBlockState(hearthAt), hearth); // no pumping: back towards 850
            ShelfBlockEntity.serverTick(level, shelfAt, level.getBlockState(shelfAt), shelf);
        }
        double slot = shelf.items[0].get(Forge.HEAT.get()).at(level.getGameTime());
        check(helper, Math.abs(slot - 0.85 * hearth.temperature()) < 40, "the piece in the fire eases down with it: " + slot + " by a fire at " + hearth.temperature());

        // a loose piece: a minute's time constant while it glows, 25 s once dark, continuous where they meet
        check(helper, Math.abs(Heat.coolPiece(1100, 600) - (Heat.AIR + 1080 * Math.exp(-0.5))) < 1e-6, "glowing, it cools on a minute's time constant");
        double toDark = Heat.TAU_TICKS * Math.log((1100 - Heat.AIR) / (Heat.GLOWING - Heat.AIR));
        check(helper, Math.abs(Heat.coolPiece(1100, toDark) - Heat.GLOWING) < 1e-6 && Math.abs(Heat.coolPiece(1100, toDark + 500) - (Heat.AIR + (Heat.GLOWING - Heat.AIR) * Math.exp(-1))) < 1e-6,
                "and below a glow 25 s");
        check(helper, Heat.coolPiece(1100, 20 * 150) < 100, "a pour still goes cold in a couple of minutes: " + Heat.coolPiece(1100, 20 * 150));
        check(helper, MeltBlockEntity.coolingSeconds(81) == 402 && MeltBlockEntity.coolingSeconds(27) == 294, "crucibles cool slower: 402 s full, 294 s for the small one");
        helper.succeed();
    }

    static void rakeAndPolish(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(at, Forge.SMELTER.get().defaultBlockState().setValue(SmelterBlock.FACING, Direction.NORTH), 3);
        var be = (SmelterBlockEntity) level.getBlockEntity(at);
        BlockState brick = Forge.FIRE_BRICKS.get().defaultBlockState();
        for (int y = 0; y <= 1; y++)
            for (BlockPos p : new BlockPos[]{at, at.south(), at.east(), at.south().east()})
                if (y > 0 || !p.equals(at)) level.setBlock(p.above(y), brick, 3);
        be.survey();
        check(helper, be.height == 1, "a one-layer smelter");
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos top = at.east().above();
        var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(top), Direction.UP, top, false);
        java.util.function.Supplier<net.minecraft.world.InteractionResult> rake = () -> {
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SHOVEL));
            return level.getBlockState(top).useItemOn(player.getMainHandItem(), level, player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
        };
        player.getInventory().clearContent();
        check(helper, rake.get().consumesAction() && player.getInventory().countItem(Items.RAW_COPPER) == 0, "with nothing in it, there is nothing to rake (the shovel still answers)");
        ItemStack ore = new ItemStack(Items.RAW_COPPER), ingot = new ItemStack(Items.COPPER_INGOT);
        int drossBefore = be.dross;
        check(helper, be.accept(MetalSources.smelted(ingot).orElseThrow(), ingot) && be.accept(MetalSources.smelted(ore).orElseThrow(), ore) && be.dross > drossBefore,
                "an ingot and a raw ore go in, the ore with its dross");
        rake.get();
        check(helper, player.getInventory().countItem(Items.RAW_COPPER) == 1 && be.dross == drossBefore && be.pieces.size() == 1, "the shovel rakes out the last piece, as it went in, and its dross");
        rake.get();
        check(helper, player.getInventory().countItem(Items.COPPER_INGOT) == 1 && be.pieces.isEmpty() && be.metalNuggets() == 0, "then the one before it");

        // polishing: a tap spark-tests, holding grinds it bright
        BlockPos wheel = helper.absolutePos(new BlockPos(0, 1, 0));
        level.setBlock(wheel, Blocks.GRINDSTONE.defaultBlockState(), 3);
        ItemStack head = new ItemStack(Forge.HEADS.get(ToolType.PICKAXE).get());
        Metal steel = Metal.cast(java.util.Map.of("fe", 0.994, "c", 0.006), 0);
        head.set(Forge.METAL.get(), steel);
        check(helper, !Polish.polished(head), "a head comes out dull");
        long t = 1000;
        check(helper, Polish.grind(player, head, wheel, t) == Polish.Step.TAP && !Polish.polished(head), "a tap is the spark test");
        check(helper, Polish.grind(player, head, wheel, t + 100) == Polish.Step.TAP, "a tap a while later is a tap again");
        t += 100;
        Polish.Step step = null;
        for (long now = t + 4; now <= t + Polish.HOLD_TICKS + 4 && step != Polish.Step.POLISHED; now += 4) {
            step = Polish.grind(player, head, wheel, now);
            if (now < t + Polish.HOLD_TICKS) check(helper, step == Polish.Step.GRINDING && !Polish.polished(head), "still grinding at " + (now - t));
        }
        check(helper, step == Polish.Step.POLISHED && Polish.polished(head), "held about a second and a half, it is polished");
        ItemStack hot = head.copy();
        hot.remove(Forge.POLISHED.get());
        hot.set(Forge.HEAT.get(), new Heat(300, 5000));
        Polish.grind(player, hot, wheel, 5000);
        check(helper, Polish.grind(player, hot, wheel, 5004) == Polish.Step.TOO_HOT && !Polish.polished(hot), "a hot piece can't be polished");

        // the polish goes with the head into the tool
        @SuppressWarnings("unchecked")
        var recipe = (RecipeHolder<AssemblyRecipe>) level.getServer().getRecipeManager()
                .byKey(ResourceKey.create(Registries.RECIPE, Wrought.id("assemble_pickaxe"))).orElse(null);
        ItemStack tool = recipe.value().assemble(new SmithingRecipeInput(ItemStack.EMPTY, head, Forge.handle("oak")));
        ItemStack dullTool = recipe.value().assemble(new SmithingRecipeInput(ItemStack.EMPTY, hot.copy(), Forge.handle("oak")));
        check(helper, Polish.polished(tool) && !Polish.polished(dullTool), "polish carries into the tool");
        check(helper, Polish.grind(player, dullTool, wheel, 9000) == Polish.Step.TAP, "a finished tool can be held to the wheel too");
        for (long now = 9004; now <= 9000 + Polish.HOLD_TICKS + 4; now += 4) Polish.grind(player, dullTool, wheel, now);
        check(helper, Polish.polished(dullTool), "and polished");
        Polish.heated(tool, 150);
        check(helper, Polish.polished(tool), "warm is fine");
        Polish.heated(tool, 250);
        check(helper, !Polish.polished(tool), "past 200 C it is dull again");
        helper.succeed();
    }

    /**
     * Mithril and hihiirokane give their own effects by their share of the metal, as gold's mending does (full strength
     * times share^0.7); both are fireproof and lavaproof; and a glow colours the tool without lighting anything.
     */
    static void metalEffects(GameTestHelper helper) {
        var level = helper.getLevel();
        var registries = level.registryAccess();
        Metal pureMithril = Metal.pure(Fantasy.MITHRIL), pureHihii = Metal.pure(Fantasy.HIHIIROKANE);
        Metal halfMix = Metal.cast(java.util.Map.of(Fantasy.MITHRIL, 0.5, Fantasy.HIHIIROKANE, 0.5), 0);
        Metal tenth = Metal.cast(java.util.Map.of("cu", 0.9, Fantasy.MITHRIL, 0.1), 0);
        check(helper, Fantasy.strength(pureMithril, Fantasy.MITHRIL) == 1 && Fantasy.strength(pureMithril, Fantasy.HIHIIROKANE) == 0, "pure mithril: full strength, no hihiirokane");
        check(helper, Math.abs(Fantasy.strength(halfMix, Fantasy.MITHRIL) - Math.pow(0.5, 0.7)) < 1e-6 && Math.abs(Fantasy.strength(halfMix, Fantasy.HIHIIROKANE) - Math.pow(0.5, 0.7)) < 1e-6,
                "half and half: each at share^0.7");
        check(helper, Math.abs(Fantasy.strength(tenth, Fantasy.MITHRIL) - Math.pow(0.1, 0.7)) < 1e-6, "no floor: a tenth still counts, " + Fantasy.strength(tenth, Fantasy.MITHRIL));
        Metal carbonMix = Metal.cast(java.util.Map.of(Fantasy.MITHRIL, 0.99, "c", 0.01), 0);
        check(helper, Math.abs(Fantasy.strength(carbonMix, Fantasy.MITHRIL) - 1) < 1e-9, "carbon and additives aren't counted in the share");

        // mithril: faster to dig and swing, longer-lived, by its share
        ToolStats bare = ToolStats.of(Metal.cast(java.util.Map.of("cu", 1.0), 0).withWork(1), "oak");
        Metal mostlyCopper = Metal.cast(java.util.Map.of("cu", 0.9, Fantasy.MITHRIL, 0.1), 0).withWork(1);
        check(helper, ToolStats.of(mostlyCopper, "oak").attackSpeedBonus() - ToolStats.of(Metal.cast(java.util.Map.of("cu", 0.9, "sn", 0.1), 0).withWork(1), "oak").attackSpeedBonus() > 0.05,
                "a tenth of mithril already quickens the swing: " + ToolStats.of(mostlyCopper, "oak") + " " + bare);
        ItemStack mithrilPick = new ItemStack(Forge.TOOLS.get(ToolType.PICKAXE).get());
        Forge.finishTool(mithrilPick, ToolType.PICKAXE, pureMithril.withWork(1), "oak", registries);
        ToolStats light = ToolStats.of(pureMithril.withWork(1), "oak");
        check(helper, light.level() == ToolStats.Level.ABOVE_NETHERITE && light.durability() > 4000 && light.miningSpeed() > 12, "a pure mithril pick, cold-hammered: " + light);

        // hihiirokane: harder blows, and it sets things alight, whose burns hurt more
        ItemStack hihiiSword = new ItemStack(Forge.TOOLS.get(ToolType.SWORD).get()), mithrilSword = new ItemStack(Forge.TOOLS.get(ToolType.SWORD).get());
        Metal hardHihii = Thermal.soak(Thermal.quench(Metal.cast(java.util.Map.of(Fantasy.HIHIIROKANE, 0.988, "c", 0.012), 0), 1100, "oil", ToolType.SWORD.section, 1, 1, 1).metal(), 530, 10);
        Forge.finishTool(hihiiSword, ToolType.SWORD, hardHihii, "oak", registries);
        Forge.finishTool(mithrilSword, ToolType.SWORD, pureMithril.withWork(1), "oak", registries);
        ToolStats heavy = ToolStats.of(hardHihii, "oak");
        double flat = attribute(hihiiSword, net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) - (ToolType.SWORD.attack + heavy.attackBonus());
        check(helper, Math.abs(flat - Fantasy.HIHIIRO_DAMAGE) < 0.01, "pure hihiirokane adds +2 damage: " + flat);
        check(helper, heavy.level() == ToolStats.Level.ABOVE_NETHERITE && heavy.toughness() >= 0.7, "well-made hihiirokane reaches level 7 over the 0.7 floor: " + heavy);
        var smith = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.ZOMBIE, new BlockPos(1, 1, 0));
        smith.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, hihiiSword);
        int lit = 0;
        for (int i = 0; i < 200; i++) {
            var struck = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.PIG, new BlockPos(1, 1, 2));
            struck.hurtServer(level, level.damageSources().mobAttack(smith), 1);
            if (struck.isOnFire()) lit++;
            struck.discard();
        }
        check(helper, lit > 25 && lit < 80, "about a quarter of hits set it alight: " + lit + " of 200");
        var burning = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.PIG, new BlockPos(1, 1, 2));
        burning.igniteForSeconds(4); // as if this blow had lit it
        burning.hurtServer(level, level.damageSources().mobAttack(smith), 0.1f); // a light blow, so the hurt cooldown it leaves takes off little
        check(helper, Additives.kindled(burning) == 1, "a blow on something burning marks its burns: " + Additives.kindled(burning));
        burning.setHealth(burning.getMaxHealth());
        burning.hurtServer(level, level.damageSources().onFire(), 1);
        float burnt = burning.getMaxHealth() - burning.getHealth();
        check(helper, Math.abs(burnt - 1.9) < 0.01, "its burns hurt twice as much (2, less the 0.1 cooldown): " + burnt);
        burning.discard();
        smith.discard();

        // both shrug off fire and lava, alone or together with netherite
        for (ItemStack tool : new ItemStack[]{hihiiSword, mithrilSword})
            check(helper, tool.get(net.minecraft.core.component.DataComponents.DAMAGE_RESISTANT).isResistantTo(level.damageSources().lava()), "fireproof and lavaproof: " + tool.getHoverName().getString());
        check(helper, Fantasy.warm(Metal.cast(java.util.Map.of(Fantasy.MITHRIL, 0.3, "cu", 0.5, Fantasy.NETHERITE, 0.2), 0)) && !Fantasy.warm(tenth), "from half the three advanced metals together");

        // glows colour the tool and light nothing
        var mithrilGlow = Glow.of(mithrilSword);
        check(helper, mithrilGlow != null && mithrilGlow.rgb() == Fantasy.MITHRIL_SHINE && mithrilGlow.strength() == 1, "mithril shines silver");
        ItemStack both = new ItemStack(Forge.TOOLS.get(ToolType.SWORD).get());
        Forge.finishTool(both, ToolType.SWORD, halfMix, "oak", registries);
        var blend = Glow.of(both);
        check(helper, blend != null && (blend.rgb() >> 16 & 255) > (Fantasy.MITHRIL_SHINE >> 16 & 255) - 30 && (blend.rgb() & 255) < (Fantasy.MITHRIL_SHINE & 255)
                && (blend.rgb() & 255) > (Fantasy.HIHIIRO_GLOW & 255), "mixed, the colours blend: " + Integer.toHexString(blend.rgb()));
        ItemStack gemmed = mithrilSword.copy();
        Inlays.force(gemmed, 0, Inlays.Inlay.LIME_GLOW_GEM);
        check(helper, Glow.of(gemmed).rgb() == Inlays.Inlay.LIME_GLOW_GEM.colour, "a glow gem gives the tool its colour");
        var holder = helper.makeMockServerPlayerInLevel();
        holder.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, gemmed);
        BlockPos head = BlockPos.containing(holder.getEyePosition());
        Gadgets.carryLight(holder);
        check(helper, !level.getBlockState(head).is(Blocks.LIGHT), "a glow gem no longer sets a light block");
        holder.discard();
        helper.succeed();
    }

    /** Mithril from a dragon egg, hihiirokane from its ore, their heat treatment, and the egg chain that leads to the egg. */
    static void fantasy(GameTestHelper helper) {
        var level = helper.getLevel();
        var registries = level.registryAccess();
        CrucibleBlockEntity pot = crucibleAt(helper, new BlockPos(1, 1, 1));
        var egg = MetalSources.of(new ItemStack(Items.DRAGON_EGG)).get();
        check(helper, !pot.accept(egg), "an egg does nothing to an empty pot (and isn't used up)");
        for (int i = 0; i < 2; i++) pot.accept(MetalSources.of(new ItemStack(Items.COPPER_INGOT)).get());
        pot.accept(MetalSources.of(new ItemStack(Items.LAPIS_LAZULI)).get());
        hold(helper, pot, 1150, 2);
        pot.accept(MetalSources.of(new ItemStack(Items.GOLD_INGOT)).get()); // one more piece, still solid
        check(helper, pot.poolNuggets() == 19 && pot.solidNuggets() == 9, "copper and lapis molten, gold on top: " + pot.poolNuggets() + " " + pot.solidNuggets());
        check(helper, pot.accept(egg), "the egg goes in");
        Metal turned = pot.poolMetal();
        check(helper, turned.main().equals(Fantasy.MITHRIL) && turned.share("cu") == 0 && Additives.share(turned, Additives.Additive.LAPIS) > 0.04 && pot.poolNuggets() == 19,
                "the pool is mithril and keeps what was dissolved in it: " + turned.describe());
        check(helper, pot.pieces.getFirst().metal().main().equals(Fantasy.MITHRIL) && pot.metalNuggets() == 28, "the solid gold turned too, and no metal was made or lost");
        check(helper, pot.poolState() == MeltBlockEntity.PoolState.FROZEN, "at copper's heat mithril freezes: " + pot.poolState());
        hold(helper, pot, 1300, 2);
        check(helper, pot.poolState() == MeltBlockEntity.PoolState.MOLTEN && pot.solidNuggets() == 0, "hotter, it all melts");

        // mithril works like copper: no carbon, no quench, hardened under the cold hammer
        Metal soft = Metal.pure(Fantasy.MITHRIL), softHihii = Metal.pure(Fantasy.HIHIIROKANE);
        Metal hihii = Metal.cast(java.util.Map.of(Fantasy.HIHIIROKANE, 0.992, "c", 0.008), 0);
        Metal nether = Metal.cast(java.util.Map.of(Fantasy.NETHERITE, 0.992, "c", 0.008), 0);
        check(helper, soft.shortName().equals("mithril") && Double.isNaN(Thermal.hardensAbove(soft)) && !Thermal.quench(soft, 800, "water", 0.15f, 1, 0, 1).hardened()
                && !Thermal.quench(softHihii, 1100, "water", 0.15f, 1, 0, 1).hardened(), "with no carbon nothing hardens: " + Thermal.quench(soft, 800, "water", 0.15f, 1, 0, 1).message());
        check(helper, Thermal.hardensAbove(hihii) == 1000 && Thermal.hardensAbove(nether) == 850, "critical temperatures");
        check(helper, Math.abs(soft.edgeHv() - 500) < 1 && Math.abs(soft.withWork(1).edgeHv() - 1110) < 1 && Math.abs(soft.properties().density() - 6.0) < 0.01,
                "mithril cast is 500 HV, cold-hammered 1110: " + soft.withWork(1).edgeHv());
        Metal hammered = soft.withWork(1);
        ToolStats light = ToolStats.of(hammered, "oak");
        // hihiirokane is still steel-like: carbon and a quench harden it, a temper gives the toughness back
        check(helper, !Thermal.quench(hihii, 900, "water", 0.15f, 1, 0, 1).hardened(), "too cool: no hardening");
        var q = Thermal.quench(hihii, 1100, "water", 0.15f, 1, 1, 1);
        check(helper, q.hardened() && q.metal().flaw().isEmpty() && q.metal().edgeHv() == 1250 && q.metal().toughness() < 0.45, "quenched hard and brittle: " + q.message());
        Metal rich = Metal.cast(java.util.Map.of(Fantasy.HIHIIROKANE, 0.988, "c", 0.012), 0), richNether = Metal.cast(java.util.Map.of(Fantasy.NETHERITE, 0.988, "c", 0.012), 0);
        check(helper, Thermal.crackRisk(rich, "brine", 0.15f) == 0 && rich.toughness() == hihii.toughness() && Thermal.crackRisk(richNether, "water", 0.15f) > 0.1
                && richNether.toughness() < nether.toughness(), "hihiirokane forgives carbon that netherite doesn't: " + Thermal.crackRisk(richNether, "water", 0.15f));
        Metal high = Metal.cast(java.util.Map.of(Fantasy.HIHIIROKANE, 0.985, "c", 0.015), 0), castMetal = Metal.cast(java.util.Map.of(Fantasy.HIHIIROKANE, 0.97, "c", 0.03), 0);
        check(helper, Thermal.crackRisk(high, "water", 0.15f) > Thermal.crackRisk(hihii, "water", 0.15f) && Thermal.quench(high, 1100, "water", 0.15f, 1, 0, 1).metal().flaw().equals(Metal.CRACKED),
                "high carbon cracks in a hard quench");
        check(helper, high.toughness() < hihii.toughness() && castMetal.toughness() < 0.3, "past the cast limit it is brittle: " + castMetal.toughness());
        check(helper, Thermal.quench(hihii, 1100, "water", 0.15f, 1, 1, 0).metal().flaw().equals(Metal.WARPED), "it can still warp");
        check(helper, Thermal.soak(hihii, 1200, 600).carbonPct() < 0.8, "held hot in air it loses carbon like steel");
        // in a mix the carbon sits in the hihiirokane: half mithril with 0.4% carbon hardens as hihiirokane with 0.8% would
        Metal mixed = Metal.cast(java.util.Map.of(Fantasy.HIHIIROKANE, 0.498, Fantasy.MITHRIL, 0.498, "c", 0.004), 0);
        check(helper, Fantasy.response(mixed.composition(), mixed.carbonPct()) == 1, "carbon counts against the part that holds it");
        var egged = Fantasy.transmute(java.util.Map.of("fe", 0.99, "c", 0.01));
        check(helper, !egged.containsKey("c") && egged.get(Fantasy.MITHRIL) == 1.0, "the egg's mithril holds no carbon: " + egged);
        var block = MetalSources.of(new ItemStack(Items.NETHERITE_INGOT)).get();
        check(helper, block.nuggets() == 9 && block.metal().main().equals(Fantasy.NETHERITE), "a netherite ingot is nine nuggets of netherite");
        ToolStats ns = ToolStats.of(Thermal.soak(Thermal.quench(nether, 950, "oil", 0.15f, 1, 1, 1).metal(), 350, 10), "oak");
        check(helper, ns.level() == ToolStats.Level.NETHERITE, "netherite steel, hardened and tempered, mines as netherite: " + ns);
        // against a vanilla netherite tool: 2031 uses, mining speed 9, damage bonus 4
        ToolStats best = ToolStats.of(Thermal.soak(Thermal.quench(nether, 950, "oil", 0.15f, 1, 1, 1).metal(), 470, 10), "oak"), plain = ToolStats.of(Metal.pure(Fantasy.NETHERITE), "oak");
        check(helper, best.durability() > 2031 && best.durability() < 2031 * 1.5 && best.miningSpeed() >= 9 && best.miningSpeed() < 10 && best.attackBonus() >= 4 && best.attackBonus() < 4.5,
                "well made, forged netherite is a little better than vanilla: " + best);
        check(helper, plain.level() == ToolStats.Level.DIAMOND && plain.durability() > 2031 * 0.8 && plain.miningSpeed() > 8 && plain.attackBonus() > 3.5,
                "netherite cast and left alone is still close to vanilla: " + plain);

        Metal tempered = Thermal.soak(q.metal(), 530, 10);
        check(helper, tempered.temperC() == 530 && tempered.toughness() >= 0.8 && tempered.edgeHv() > 1150 && tempered.edgeHv() < 1250, "tempered: tough again, still hard: " + tempered.edgeHv());
        check(helper, !Thermal.soak(tempered, 1050, 5).isQuenched(), "past critical the quench is gone");
        ToolStats heavy = ToolStats.of(tempered, "oak");
        ToolStats steel = ToolStats.of(Metal.cast(java.util.Map.of("fe", 0.992, "c", 0.008), 0).quenched("water", 0.15f).withTemper(230), "oak");
        check(helper, light.level() == ToolStats.Level.ABOVE_NETHERITE && heavy.level() == ToolStats.Level.ABOVE_NETHERITE && steel.level().ordinal() < ToolStats.Level.NETHERITE.ordinal(),
                "levels: mithril " + light.level() + ", hihiirokane " + heavy.level() + ", steel " + steel.level());
        check(helper, light.toughness() > heavy.toughness() && heavy.edgeHv() > light.edgeHv() && light.durability() > heavy.durability() && light.miningSpeed() > heavy.miningSpeed()
                && light.attackSpeedBonus() > heavy.attackSpeedBonus(), "mithril is the tougher and quicker, hihiirokane the harder: " + light + " " + heavy);
        check(helper, light.durability() > best.durability() && heavy.durability() > best.durability() && light.miningSpeed() > best.miningSpeed() && heavy.miningSpeed() > best.miningSpeed(),
                "mithril and hihiirokane are a cut above netherite: " + light + " " + heavy + " " + best);
        Metal half = Metal.cast(java.util.Map.of(Fantasy.MITHRIL, 0.5, "cu", 0.5), 0);
        double cu = Metal.pure("cu").meltingRange()[1];
        check(helper, half.meltingRange()[1] > cu && half.meltingRange()[1] < 1230 && half.properties().density() > 6.0 && half.properties().density() < 8.9, "a mix sits between: " + half.meltingRange()[1]);
        ItemStack blade = new ItemStack(Forge.TOOLS.get(ToolType.SWORD).get());
        Forge.finishTool(blade, ToolType.SWORD, hihii, "oak", registries);
        check(helper, blade.get(net.minecraft.core.component.DataComponents.DAMAGE_RESISTANT).isResistantTo(level.damageSources().lava()), "hihiirokane shrugs off lava");
        var raw = new ItemStack(io.github.alexlacy.wrought.spike.Spikes.RAW_HIHIIROKANE.get());
        check(helper, MetalSources.of(raw).get().nuggets() == 3 && MetalSources.smelted(raw).get().nuggets() == 9 && MetalSources.smelted(raw).get().metal().main().equals(Fantasy.HIHIIROKANE),
                "raw hihiirokane: a third in a crucible, all of it in a smelter");

        // every recipe the data pack loaded must survive the trip to a client (mods like JEI ask for all of them on join)
        for (var holder : level.getServer().getRecipeManager().getRecipes()) {
            if (!holder.id().identifier().getNamespace().equals(io.github.alexlacy.wrought.Wrought.MODID)) continue;
            var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), registries);
            try {
                net.minecraft.world.item.crafting.RecipeHolder.STREAM_CODEC.encode(buf, holder);
                net.minecraft.world.item.crafting.RecipeHolder.STREAM_CODEC.decode(buf);
            } catch (RuntimeException e) {
                helper.fail("recipe " + holder.id().identifier() + " can't be sent to a client: " + e);
            }
        }

        // the egg chain
        var recipe = new EggChainRecipe();
        java.util.function.Function<ItemStack, ItemStack> nine = s -> {
            var input = net.minecraft.world.item.crafting.CraftingInput.of(3, 3, java.util.Collections.nCopies(9, s));
            return recipe.matches(input, level) ? recipe.assemble(input) : ItemStack.EMPTY;
        };
        check(helper, nine.apply(new ItemStack(Items.EGG)).isEmpty(), "plain eggs use the ordinary recipe");
        ItemStack tier = new ItemStack(Forge.DENSE_EGGS.getFirst().get());
        for (int i = 1; i < Forge.DENSE_EGGS.size(); i++) {
            tier = nine.apply(tier);
            check(helper, tier.is(Forge.DENSE_EGGS.get(i).get()), "tier " + (i + 1));
        }
        check(helper, nine.apply(tier).is(Items.DRAGON_EGG), "the fifth craft is a dragon egg");
        var eight = new java.util.ArrayList<>(java.util.Collections.nCopies(8, new ItemStack(Forge.DENSE_EGGS.getFirst().get())));
        eight.add(ItemStack.EMPTY);
        check(helper, !recipe.matches(net.minecraft.world.item.crafting.CraftingInput.of(3, 3, eight), level), "eight won't do");
        helper.succeed();
    }

    /** The other quench liquids, the handle finish and the wood perks. */
    static void liquidsAndHandles(GameTestHelper helper) {
        var level = helper.getLevel();
        var registries = level.registryAccess();
        Metal steel = Metal.cast(java.util.Map.of("fe", 0.992, "c", 0.008), 0);
        float section = ToolType.SWORD.section;
        double tallow = Thermal.crackRisk(steel, "tallow", section), honey = Thermal.crackRisk(steel, "honey", section), water = Thermal.crackRisk(steel, "water", section),
                brine = Thermal.crackRisk(steel, "brine", section), dark = Thermal.crackRisk(steel, "dark_water", section);
        check(helper, tallow < honey && honey < water && water < brine && brine < dark && dark == Thermal.crackRisk(steel, "brightwater", section),
                "harsher liquids crack more: " + tallow + " " + honey + " " + water + " " + brine + " " + dark);
        double soft = Thermal.quench(steel, 850, "tallow", section, 0, 1, 1).metal().edgeHv(), hard = Thermal.quench(steel, 850, "water", section, 0, 1, 1).metal().edgeHv();
        check(helper, soft < hard, "plain steel hardens less in tallow: " + soft + " against " + hard);
        Metal shadowed = steel.quenched("dark_water", section), lit = steel.quenched("brightwater", section);
        check(helper, Quenching.lightBonus(shadowed, 0) == Quenching.LIGHT_BONUS && Quenching.lightBonus(shadowed, 7) == 0 && Quenching.lightBonus(shadowed, 15) == 0
                && Quenching.lightBonus(lit, 15) == Quenching.LIGHT_BONUS && Quenching.lightBonus(lit, 8) == 0 && Quenching.lightBonus(steel.quenched("water", section), 0) == 0, "dark water and brightwater");

        // where a dropped piece lies decides the liquid
        BlockPos pot = helper.absolutePos(new BlockPos(0, 1, 0)), comb = helper.absolutePos(new BlockPos(2, 1, 2));
        level.setBlock(pot, Forge.TALLOW_CAULDRON.get().defaultBlockState(), 3);
        level.setBlock(comb, Blocks.HONEY_BLOCK.defaultBlockState(), 3);
        java.util.function.Function<BlockPos, net.minecraft.world.entity.item.ItemEntity> drop = at -> {
            ItemStack head = new ItemStack(Forge.HEADS.get(ToolType.DAGGER).get());
            head.set(Forge.METAL.get(), Metal.cast(java.util.Map.of("fe", 0.996, "c", 0.004), 0));
            head.set(Forge.HEAT.get(), new Heat(900, level.getGameTime()));
            var item = new net.minecraft.world.entity.item.ItemEntity(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, head);
            item.setDeltaMovement(0, 0, 0);
            level.addFreshEntity(item);
            return item;
        };
        var inTallow = drop.apply(pot.above().below()); // inside the cauldron
        inTallow.setPos(pot.getX() + 0.5, pot.getY() + 0.6, pot.getZ() + 0.5);
        var onHoney = drop.apply(comb.above());

        // the finish
        ItemStack sword = new ItemStack(Forge.TOOLS.get(ToolType.SWORD).get());
        Forge.finishTool(sword, ToolType.SWORD, steel, "oak", registries);
        sword.setDamageValue(7);
        var recipe = new FinishRecipe();
        var grid = net.minecraft.world.item.crafting.CraftingInput.of(2, 1, java.util.List.of(sword, new ItemStack(Items.HONEYCOMB)));
        check(helper, recipe.matches(grid, level) && !recipe.matches(net.minecraft.world.item.crafting.CraftingInput.of(2, 1, java.util.List.of(sword, new ItemStack(Items.STICK))), level)
                && !recipe.matches(net.minecraft.world.item.crafting.CraftingInput.of(2, 1, java.util.List.of(new ItemStack(Items.IRON_SWORD), new ItemStack(Forge.TALLOW.get()))), level),
                "a forged tool and wax or tallow, nothing else");
        ItemStack waxed = recipe.assemble(grid);
        check(helper, waxed.getOrDefault(Forge.FINISH.get(), 0) == Handles.FINISH_USES && waxed.getDamageValue() == 7 && waxed.get(Forge.METAL.get()).equals(sword.get(Forge.METAL.get())),
                "the tool comes back finished, with its wear and metal");
        int through = 0;
        for (int i = 0; i < 200; i++) through += Handles.wear(waxed, 1, null);
        check(helper, through < 190 && through > 120 && waxed.getOrDefault(Forge.FINISH.get(), 0) == Handles.FINISH_USES - 200, "a finish spares about a fifth of the wear: " + through + " of 200");
        for (int i = 0; i < 100; i++) Handles.wear(waxed, 1, null);
        check(helper, !waxed.has(Forge.FINISH.get()) && Handles.wear(waxed, 5, null) == 5, "and wears off");
        ItemStack cherry = sword.copy();
        cherry.set(Forge.HANDLE.get(), "cherry");
        check(helper, Handles.finished(cherry).get(Forge.FINISH.get()) == 2 * Handles.FINISH_USES, "cherry holds twice the finish");
        ItemStack birch = sword.copy();
        birch.set(Forge.HANDLE.get(), "birch");
        birch = Handles.finished(birch);
        int birchThrough = 0;
        for (int i = 0; i < 200; i++) birchThrough += Handles.wear(birch, 1, null);
        check(helper, birchThrough < through + 5 && birchThrough < 160, "birch spares more: " + birchThrough);

        // woods
        var attack = net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE;
        ItemStack acacia = new ItemStack(Forge.TOOLS.get(ToolType.SWORD).get()), mangrove = acacia.copy();
        Forge.finishTool(acacia, ToolType.SWORD, steel, "acacia", registries);
        Forge.finishTool(mangrove, ToolType.SWORD, steel, "mangrove", registries);
        check(helper, Math.abs(attribute(acacia, attack) - attribute(sword, attack) - Handles.ACACIA_DAMAGE) < 1e-6
                && attribute(acacia, net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_KNOCKBACK) == Handles.ACACIA_KNOCKBACK, "acacia hits harder and knocks back");
        check(helper, attribute(mangrove, net.minecraft.world.entity.ai.attributes.Attributes.SUBMERGED_MINING_SPEED) == Handles.MANGROVE_SUBMERGED, "mangrove digs better under water");
        var holder = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        ItemStack spruce = sword.copy();
        spruce.set(Forge.HANDLE.get(), "spruce");
        check(helper, Handles.PERKS.keySet().containsAll(java.util.List.of("spruce", "pale_oak", "jungle")), "every wood says what it is for");
        holder.discard();

        helper.runAfterDelay(20, () -> {
            Metal a = inTallow.getItem().get(Forge.METAL.get()), b = onHoney.getItem().get(Forge.METAL.get());
            check(helper, a != null && a.quench().equals("tallow") && !inTallow.getItem().has(Forge.HEAT.get()), "a cauldron of tallow quenches: " + (a == null ? null : a.quench()));
            check(helper, b != null && b.quench().equals("honey"), "so does a honey block: " + (b == null ? null : b.quench()));
            check(helper, level.getBlockState(pot).is(Forge.TALLOW_CAULDRON.get()), "and the tallow isn't used up");
            inTallow.discard();
            onHoney.discard();
            helper.succeed();
        });
    }

    /** Antarcticite cast as a head, and Return to Nothing. */
    static void secrets(GameTestHelper helper) {
        var level = helper.getLevel();
        var registries = level.registryAccess();
        var crystal = MetalSources.of(new ItemStack(Forge.ANTARCTICITE.get())).get();
        Metal ice = crystal.metal();
        check(helper, crystal.nuggets() == 9 && Frost.icy(ice.composition()) && ice.meltingRange()[1] == 30 && Double.isNaN(Thermal.hardensAbove(ice))
                && !Thermal.quench(ice, 800, "water", 0.15f, 1, 0, 0).hardened(), "a crystal is an ingot of antarcticite: melts at 30 C, never hardens");
        // a mould of it here (not a cold biome) never sets
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(at, Forge.MOULDS.get(MouldShape.SWORD).get().defaultBlockState(), 3);
        var mould = (MouldBlockEntity) level.getBlockEntity(at);
        mould.receive(ice.composition(), MouldShape.SWORD.nuggets, 60, 0);
        for (int i = 0; i < 2000; i++) MouldBlockEntity.serverTick(level, at, level.getBlockState(at), mould);
        check(helper, mould.molten() && Frost.climate(level, at) == io.github.alexlacy.wrought.spike.Antarcticite.Climate.WARM, "in warm air the mould stays liquid");
        check(helper, Frost.inMould(level, at, 20) == Frost.WARM_AIR, "held just above its melting point");
        level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);

        // found in the world: clusters stand on ice and snow, and melt where it is warm (as it is here)
        BlockPos bed = helper.absolutePos(new BlockPos(0, 1, 0));
        level.setBlock(bed, Blocks.PACKED_ICE.defaultBlockState(), 3);
        check(helper, AntarcticiteFeature.plant(level, bed.above().mutable()) && level.getBlockState(bed.above()).is(Forge.ANTARCTICITE_CRYSTAL.get()), "a cluster stands on packed ice");
        level.setBlock(bed.east(), Blocks.STONE.defaultBlockState(), 3);
        check(helper, !AntarcticiteFeature.plant(level, bed.east().above().mutable()), "not on stone");
        var cluster = level.getBlockState(bed.above());
        var loot = net.minecraft.world.level.block.Block.getDrops(cluster, level, bed.above(), null);
        check(helper, loot.size() == 1 && loot.getFirst().is(Forge.ANTARCTICITE.get()), "broken, it gives a crystal: " + loot);
        cluster.randomTick(level, bed.above(), level.getRandom());
        check(helper, level.getBlockState(bed.above()).isAir(), "in warm air it melts away");
        AntarcticiteFeature.plant(level, bed.above().mutable());
        level.setBlock(bed, Blocks.AIR.defaultBlockState(), 3);
        check(helper, level.getBlockState(bed.above()).isAir(), "and it goes with the ice under it");
        level.setBlock(bed.east(), Blocks.AIR.defaultBlockState(), 3);

        ItemStack blade = new ItemStack(Forge.TOOLS.get(ToolType.SWORD).get());
        Forge.finishTool(blade, ToolType.SWORD, ice, "spruce", registries);
        ToolStats stats = ToolStats.of(ice, "oak"), steel = ToolStats.of(Metal.cast(java.util.Map.of("fe", 0.992, "c", 0.008), 0).quenched("water", 0.15f).withTemper(230), "oak");
        check(helper, stats.miningSpeed() > steel.miningSpeed() && stats.attackSpeedBonus() > 0.2 && stats.durability() < steel.durability(), "light, quick and fragile: " + stats);
        var smith = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        smith.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(4.5, 1, 4.5)));
        smith.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, blade);
        var pig = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.PIG, new BlockPos(1, 1, 3));
        pig.hurtServer(level, level.damageSources().mobAttack(smith), 2);
        check(helper, Math.abs(pig.getMaxHealth() - pig.getHealth() - 2 - Frost.FROZEN_DAMAGE) < 0.01 && pig.getTicksFrozen() > 0, "frozen, it hits harder and frosts: " + (pig.getMaxHealth() - pig.getHealth()));
        for (int i = 0; i < io.github.alexlacy.wrought.spike.Antarcticite.MELT_SECONDS; i++) Frost.carried(blade, smith);
        check(helper, Frost.slushy(blade), "ten warm seconds and it is slush");
        pig.discard();
        var second = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.PIG, new BlockPos(1, 1, 3));
        second.hurtServer(level, level.damageSources().mobAttack(smith), 2);
        check(helper, second.getHealth() == second.getMaxHealth(), "slush hurts nothing");
        second.discard();
        ItemStack chested = blade.copy();
        check(helper, Frost.slushy(chested) && chested.get(Forge.METAL.get()).equals(blade.get(Forge.METAL.get())), "state rides on the item");
        pig.discard();

        // Return to Nothing
        Metal gold = Metal.cast(java.util.Map.of("au", 0.9, "ag", 0.1), 0);
        java.util.function.BiFunction<Metal, ToolType, ItemStack> tool = (metal, type) -> {
            ItemStack s = new ItemStack(Forge.TOOLS.get(type).get());
            Forge.finishTool(s, type, metal, "oak", registries);
            return s;
        };
        ItemStack four = tool.apply(gold, ToolType.GREATSHIELD); // four head slots: all four as inlays
        Inlays.force(four, 0, Inlays.Inlay.LAPIS_LAZULI);
        Inlays.force(four, 1, Inlays.Inlay.PHOSPHOPHYLLITE);
        Inlays.force(four, 2, Inlays.Inlay.ENDER_PEARL);
        check(helper, !Nothing.is(four), "three of the four is nothing yet");
        Inlays.force(four, 3, Inlays.Inlay.NAUTILUS_SHELL);
        check(helper, Nothing.is(four) && Nothing.become(four).is(Forge.RETURN_TO_NOTHING.get()), "all four as inlays, in any tool");
        java.util.Map<String, Double> mixed = new java.util.LinkedHashMap<>(java.util.Map.of("au", 0.96, Additives.Additive.LAPIS.key, 0.02, Additives.Additive.NAUTILUS.key, 0.02));
        ItemStack pick = tool.apply(Metal.cast(mixed, 0), ToolType.PICKAXE); // two slots: two inlaid, two dissolved
        Inlays.force(pick, 0, Inlays.Inlay.PHOSPHOPHYLLITE);
        Inlays.force(pick, 1, Inlays.Inlay.ENDER_PEARL);
        check(helper, Nothing.is(pick), "two inlaid and two in the metal");
        mixed.put(Additives.Additive.FLINT.key, 0.01);
        ItemStack spoiled = tool.apply(Metal.cast(mixed, 0), ToolType.PICKAXE);
        Inlays.force(spoiled, 0, Inlays.Inlay.PHOSPHOPHYLLITE);
        Inlays.force(spoiled, 1, Inlays.Inlay.ENDER_PEARL);
        check(helper, !Nothing.is(spoiled), "anything else in the metal spoils it");
        ItemStack copper = tool.apply(Metal.cast(java.util.Map.of("cu", 0.5, "au", 0.5), 0), ToolType.GREATSHIELD);
        for (int p = 0; p < 4; p++) Inlays.force(copper, p, new Inlays.Inlay[]{Inlays.Inlay.LAPIS_LAZULI, Inlays.Inlay.PHOSPHOPHYLLITE, Inlays.Inlay.ENDER_PEARL, Inlays.Inlay.NAUTILUS_SHELL}[p]);
        check(helper, !Nothing.is(copper), "the head must be gold");
        // the grindstone leaves inlays alone (only the punch takes one out), and two tools never merge in it
        var grind = net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.GrindstoneEvent.OnPlaceItem(pick, ItemStack.EMPTY, -1));
        check(helper, grind.getOutput().isEmpty() && pick.has(Forge.INLAYS.get()), "a grindstone doesn't touch a tool's inlays");
        check(helper, !pick.isCombineRepairable(), "two tools don't merge");
        ItemStack white = Nothing.sword();
        check(helper, MetalSources.of(white).isEmpty() && Inlays.typeOf(white) == null && !(white.getItem() instanceof ForgedToolItem), "it is its own item: no remelting, no bench");
        smith.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, white);
        var knight = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.ZOMBIE, new BlockPos(1, 1, 3));
        knight.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE));
        knight.setItemSlot(net.minecraft.world.entity.EquipmentSlot.LEGS, new ItemStack(Items.NETHERITE_LEGGINGS));
        knight.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.RESISTANCE, 200, 2));
        float full = knight.getHealth();
        knight.hurtServer(level, level.damageSources().mobAttack(smith), 20);
        check(helper, Math.abs(full - knight.getHealth() - Nothing.DAMAGE) < 0.01, "3.5, through armour and resistance, whatever the swing was: " + (full - knight.getHealth()));
        float after = knight.getHealth();
        knight.hurtServer(level, level.damageSources().mobAttack(smith), 20);
        check(helper, knight.getHealth() == after, "a second blow at once waits out the usual half second");
        knight.discard();
        smith.discard();
        helper.succeed();
    }
}

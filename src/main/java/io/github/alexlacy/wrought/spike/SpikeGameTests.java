package io.github.alexlacy.wrought.spike;

import com.mojang.serialization.MapCodec;
import io.github.alexlacy.wrought.Wrought;
import io.github.alexlacy.wrought.look.MetalLook;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInstance;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/** In-game checks for the spikes, run by `./gradlew runGameTestServer` in CI. */
public final class SpikeGameTests {
    private static final DeferredRegister<MapCodec<? extends GameTestInstance>> TYPES = DeferredRegister.create(Registries.TEST_INSTANCE_TYPE, Wrought.MODID);

    static {
        TYPES.register("function", () -> Instance.CODEC);
    }

    private SpikeGameTests() {}

    static void register(IEventBus modBus) {
        TYPES.register(modBus);
        modBus.addListener(SpikeGameTests::onRegister);
    }

    private static void onRegister(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> env = event.registerEnvironment(Wrought.id("default"));
        add(event, env, "metal_sample_carries_its_look", SpikeGameTests::sampleLook);
        add(event, env, "antarcticite_melts_and_refreezes", SpikeGameTests::antarcticite);
        add(event, env, "overworld_floor_is_lowered", SpikeGameTests::floor);
        add(event, env, "forged_tools_mine_by_their_metal", SpikeGameTests::forgedTools);
    }

    private static void add(RegisterGameTestsEvent event, Holder<TestEnvironmentDefinition<?>> env, String name, Consumer<GameTestHelper> body) {
        TestData<Holder<TestEnvironmentDefinition<?>>> data = new TestData<>(
                env, Level.OVERWORLD, Wrought.id("empty3x3x3"), 100, 0, true, Rotation.NONE, false, 1, 1, false, 0);
        event.registerTest(Wrought.id(name), new Instance(data, name, body));
    }

    static void sampleLook(GameTestHelper helper) {
        var metal = new LookSpike.Metal(Map.of("cu", 0.88, "sn", 0.12), MetalLook.Finish.FORGED, 0xF2F2F2, 0.03f, 0, 1L);
        ItemStack s = LookSpike.sample("bronze", metal);
        var cmd = s.get(DataComponents.CUSTOM_MODEL_DATA);
        check(helper, cmd != null, "the sample should carry custom model data");
        check(helper, cmd.colors().get(0) == MetalLook.alloyColour(metal.composition()), "colour 0 is the alloy colour");
        check(helper, cmd.floats().get(1) == MetalLook.Finish.FORGED.ordinal(), "float 1 is the finish");
        check(helper, cmd.floats().get(0) > 0.3f && cmd.floats().get(0) < 0.9f, "3% additive is a middling grain level, got " + cmd.floats().get(0));
        check(helper, s.get(Spikes.METAL.get()).equals(metal), "the metal component round-trips");
        helper.succeed();
    }

    static void antarcticite(GameTestHelper helper) {
        ItemStack blade = new ItemStack(Spikes.ANTARCTICITE_BLADE.get());
        for (int i = 0; i < Antarcticite.MELT_SECONDS - 1; i++) Antarcticite.step(blade, Antarcticite.Climate.WARM);
        check(helper, !Antarcticite.slushy(blade), "not slushy yet after " + (Antarcticite.MELT_SECONDS - 1) + " warm seconds");
        Antarcticite.step(blade, Antarcticite.Climate.WARM);
        check(helper, Antarcticite.slushy(blade), "slushy after " + Antarcticite.MELT_SECONDS + " warm seconds");
        int back = (Antarcticite.MELT_SECONDS + Antarcticite.REFREEZE_RATE - 1) / Antarcticite.REFREEZE_RATE;
        for (int i = 0; i < back - 1; i++) Antarcticite.step(blade, Antarcticite.Climate.COLD);
        check(helper, Antarcticite.slushy(blade), "still slushy until it has fully refrozen");
        Antarcticite.step(blade, Antarcticite.Climate.COLD);
        check(helper, !Antarcticite.slushy(blade) && !blade.has(Spikes.WARMTH.get()), "frozen solid again, with no leftover components");
        check(helper, !Antarcticite.step(blade, Antarcticite.Climate.BOILING), "the Nether boils it away");
        helper.succeed();
    }

    static void floor(GameTestHelper helper) {
        int minY = helper.getLevel().getMinY();
        Wrought.LOGGER.info("[wrought] game test level min y {}", minY);
        check(helper, minY == -80, "the overworld should reach down to y -80, got " + minY);
        helper.succeed();
    }

    static void forgedTools(GameTestHelper helper) {
        var P = io.github.alexlacy.wrought.tool.ForgedTools.PRESETS;
        var pick = io.github.alexlacy.wrought.tool.ForgedTools.Type.PICKAXE;
        ItemStack copper = io.github.alexlacy.wrought.tool.ForgedTools.tool(pick, P.get("copper"), "oak");
        ItemStack steel = io.github.alexlacy.wrought.tool.ForgedTools.tool(pick, P.get("steel_straw"), "spruce");
        ItemStack wootz = io.github.alexlacy.wrought.tool.ForgedTools.tool(pick, P.get("wootz"), "oak");
        var diamondOre = net.minecraft.world.level.block.Blocks.DIAMOND_ORE.defaultBlockState();
        var obsidian = net.minecraft.world.level.block.Blocks.OBSIDIAN.defaultBlockState();
        check(helper, copper.isCorrectToolForDrops(net.minecraft.world.level.block.Blocks.IRON_ORE.defaultBlockState()), "a copper pick mines iron ore");
        check(helper, !copper.isCorrectToolForDrops(diamondOre), "a copper pick can't mine diamond ore");
        check(helper, steel.isCorrectToolForDrops(diamondOre) && !steel.isCorrectToolForDrops(obsidian), "a steel pick mines diamond ore but not obsidian");
        check(helper, wootz.isCorrectToolForDrops(obsidian), "a crucible steel pick mines obsidian");
        check(helper, steel.getMaxDamage() == P.get("steel_straw").durability(), "durability comes from the metal");
        check(helper, steel.getDestroySpeed(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState()) == P.get("steel_straw").speed(), "mining speed comes from the metal");
        check(helper, steel.get(DataComponents.CUSTOM_MODEL_DATA).colors().size() == 4, "a tool's look has four colours (alloy, additive, temper, wood)");
        var all = io.github.alexlacy.wrought.tool.ForgedTools.showcase();
        check(helper, all.size() > 100, "the creative tab shows the whole spread, got " + all.size());
        long distinct = all.stream().map(st -> java.util.List.of(st.getItem(), String.valueOf(st.get(Spikes.METAL.get())), String.valueOf(st.get(io.github.alexlacy.wrought.tool.ForgedTools.HANDLE.get())))).distinct().count();
        check(helper, distinct == all.size(), "every showcase entry is a different tool (" + distinct + " of " + all.size() + ")");
        helper.succeed();
    }

    private static void check(GameTestHelper helper, boolean ok, String message) {
        if (!ok) throw helper.assertionException(Component.literal(message));
    }

    static final class Instance extends GameTestInstance {
        static final MapCodec<Instance> CODEC = MapCodec.unit(() -> {
            throw new UnsupportedOperationException("Wrought game tests are registered in code");
        });

        private final String name;
        private final Consumer<GameTestHelper> body;

        Instance(TestData<Holder<TestEnvironmentDefinition<?>>> data, String name, Consumer<GameTestHelper> body) {
            super(data);
            this.name = name;
            this.body = body;
        }

        @Override
        public void run(GameTestHelper helper) {
            body.accept(helper);
        }

        @Override
        public MapCodec<? extends GameTestInstance> codec() {
            return CODEC;
        }

        @Override
        protected MutableComponent typeDescription() {
            return Component.literal("Wrought: " + name);
        }
    }
}

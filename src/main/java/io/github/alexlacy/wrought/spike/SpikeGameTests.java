package io.github.alexlacy.wrought.spike;

import com.mojang.serialization.MapCodec;
import io.github.alexlacy.wrought.Wrought;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInstance;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.ItemStack;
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
        add(event, env, "antarcticite_melts_and_refreezes", SpikeGameTests::antarcticite);
        add(event, env, "overworld_floor_is_lowered", SpikeGameTests::floor);
        io.github.alexlacy.wrought.forge.ForgeGameTests.register(event, env);
    }

    public static void add(RegisterGameTestsEvent event, Holder<TestEnvironmentDefinition<?>> env, String name, Consumer<GameTestHelper> body) {
        TestData<Holder<TestEnvironmentDefinition<?>>> data = new TestData<>(
                env, Level.OVERWORLD, Wrought.id("empty3x3x3"), 100, 0, true, Rotation.NONE, false, 1, 1, false, 0);
        event.registerTest(Wrought.id(name), new Instance(data, name, body));
    }

    static void antarcticite(GameTestHelper helper) {
        ItemStack blade = new ItemStack(io.github.alexlacy.wrought.forge.Forge.ANTARCTICITE.get());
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

    public static void check(GameTestHelper helper, boolean ok, String message) {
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

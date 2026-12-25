package wrought.ore;

import com.mojang.serialization.MapCodec;
import wrought.Wrought;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/** In-game checks for ore types, run by {@code ./gradlew runGameTestServer} in CI. */
public final class OreGameTests {
    private static final DeferredRegister<MapCodec<? extends GameTestInstance>> TYPES = DeferredRegister.create(Registries.TEST_INSTANCE_TYPE, Wrought.MODID);

    static {
        TYPES.register("function", () -> Instance.CODEC);
    }

    private OreGameTests() {}

    static void register(IEventBus modBus) {
        TYPES.register(modBus);
        modBus.addListener(OreGameTests::onRegister);
    }

    private static void onRegister(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> env = event.registerEnvironment(Wrought.id("default"));
        add(event, env, "ore_types_and_grades_load", OreGameTests::registriesLoad);
        add(event, env, "every_overworld_biome_in_one_region", OreGameTests::regions);
        add(event, env, "biome_gives_ore_type", OreGameTests::biomeOre);
        add(event, env, "mined_ore_takes_biome_type", OreGameTests::mining);
        add(event, env, "same_type_stacks", OreGameTests::stacking);
        add(event, env, "raw_block_keeps_one_type_and_roast_count_and_cannot_be_placed", OreGameTests::rawBlocks);
        add(event, env, "furnace_gives_plain_ingot", OreGameTests::furnace);
        add(event, env, "gear_does_not_smelt", OreGameTests::noRecycling);
        add(event, env, "vanilla_metal_is_trade_grade", OreGameTests::tradeGrade);
        add(event, env, "orechest_contents", OreGameTests::oreChest);
        wrought.roast.RoastingGameTests.register(event, env);
        wrought.bloomery.BloomeryGameTests.register(event, env);
        wrought.smith.SmithGameTests.register(event, env);
        wrought.smith.AnvilGameTests.register(event, env);
    }

    public static void add(RegisterGameTestsEvent event, Holder<TestEnvironmentDefinition<?>> env, String name, Consumer<GameTestHelper> body) {
        add(event, env, name, 100, body);
    }

    /** A test that may run for {@code maxTicks} game ticks before it counts as timed out. */
    public static void add(RegisterGameTestsEvent event, Holder<TestEnvironmentDefinition<?>> env, String name, int maxTicks, Consumer<GameTestHelper> body) {
        TestData<Holder<TestEnvironmentDefinition<?>>> data = new TestData<>(
                env, Level.OVERWORLD, Wrought.id("empty3x3x3"), maxTicks, 0, true, Rotation.NONE, false, 1, 1, false, 0);
        event.registerTest(Wrought.id(name), new Instance(data, name, body));
    }

    static void check(GameTestHelper helper, boolean ok, String message) {
        if (!ok) throw helper.assertionException(Component.literal(message));
    }

    static ResourceKey<OreType> ore(String id) {
        return ResourceKey.create(OreType.REGISTRY, Wrought.id(id));
    }

    static ItemStack raw(Metal metal, String type, int count) {
        ItemStack s = new ItemStack(metal.rawItem(), count);
        s.set(OreComponents.ORE_TYPE.get(), ore(type));
        return s;
    }

    static void registriesLoad(GameTestHelper helper) {
        var access = helper.getLevel().registryAccess();
        var ores = access.lookupOrThrow(OreType.REGISTRY).listElements().toList();
        check(helper, ores.size() == 39, "expected 39 ore types, got " + ores.size());
        for (var o : ores) {
            double sum = o.value().elements().values().stream().mapToDouble(Double::doubleValue).sum();
            check(helper, Math.abs(sum - 1) < 0.001, o.key() + " elements sum to " + sum);
            Wrought.LOGGER.info("[wrought] ore type {}: {}", o.key().identifier().getPath(), OreSummary.line(o.value()));
            check(helper, o.value().metalShare() > 0.05, o.key() + " has almost no " + o.value().metal().getSerializedName());
        }
        var grades = access.lookupOrThrow(MetalGrade.REGISTRY).listElements().toList();
        check(helper, grades.size() == 3, "expected 3 metal grades, got " + grades.size());
        helper.succeed();
    }

    static void regions(GameTestHelper helper) {
        var biomes = helper.getLevel().registryAccess().lookupOrThrow(Registries.BIOME);
        List<TagKey<Biome>> regions = biomes.listTagIds().filter(t -> t.location().getNamespace().equals(Wrought.MODID)
                && t.location().getPath().startsWith("ore_region/")).toList();
        check(helper, regions.size() == 17, "expected 17 ore regions, got " + regions.size());
        List<String> problems = new ArrayList<>();
        biomes.getOrThrow(BiomeTags.IS_OVERWORLD).forEach(b -> {
            long in = regions.stream().filter(b::is).count();
            if (in != 1) problems.add(b.getRegisteredName() + " is in " + in + " regions");
            else if (b.getData(OreData.BIOME_ORES) == null) problems.add(b.getRegisteredName() + " has no ore types");
        });
        Collections.sort(problems);
        check(helper, problems.isEmpty(), String.join("; ", problems));
        helper.succeed();
    }

    static void biomeOre(GameTestHelper helper) {
        var access = helper.getLevel().registryAccess();
        var biomes = access.lookupOrThrow(Registries.BIOME);
        check(helper, ore("bog_iron").equals(OreTypes.forBiome(biomes.getOrThrow(Biomes.SWAMP), Metal.IRON, access)), "swamp iron should be bog iron");
        check(helper, ore("clean_hematite").equals(OreTypes.forBiome(biomes.getOrThrow(Biomes.DESERT), Metal.IRON, access)), "desert iron should be clean hematite");
        check(helper, ore("placer_gold").equals(OreTypes.forBiome(biomes.getOrThrow(Biomes.BEACH), Metal.GOLD, access)), "beach gold should be placer gold");
        check(helper, ore("limonite").equals(OreTypes.lowland(Metal.IRON, access)), "lowland iron should be limonite");
        // Untagged raw ore (loot, creative) reads as the lowland type.
        var loot = OreTypes.of(new ItemStack(Items.RAW_COPPER), access).orElseThrow();
        check(helper, loot.key().equals(ore("red_bed_copper")), "untagged raw copper should read as red-bed copper, got " + loot.key());
        check(helper, OreTypes.of(new ItemStack(Items.IRON_INGOT), access).isEmpty(), "an iron ingot is not ore");
        helper.succeed();
    }

    static void mining(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 1, 1);
        helper.setBlock(at, Blocks.IRON_ORE);
        BlockPos abs = helper.absolutePos(at);
        helper.getLevel().destroyBlock(abs, true);
        var expected = OreTypes.forBiome(helper.getLevel().getBiome(abs), Metal.IRON, helper.getLevel().registryAccess());
        helper.succeedWhen(() -> {
            var drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(abs).inflate(2), e -> e.getItem().is(Items.RAW_IRON));
            check(helper, !drops.isEmpty(), "no raw iron dropped");
            for (var d : drops) {
                var got = d.getItem().get(OreComponents.ORE_TYPE.get());
                check(helper, expected.equals(got), "mined raw iron should be " + expected + ", got " + got);
            }
        });
    }

    static void stacking(GameTestHelper helper) {
        check(helper, ItemStack.isSameItemSameComponents(raw(Metal.IRON, "bog_iron", 1), raw(Metal.IRON, "bog_iron", 5)), "bog iron should stack with bog iron");
        check(helper, !ItemStack.isSameItemSameComponents(raw(Metal.IRON, "bog_iron", 1), raw(Metal.IRON, "clean_hematite", 1)), "bog iron should not stack with clean hematite");
        helper.succeed();
    }

    static ItemStack craft(GameTestHelper helper, int w, int h, List<ItemStack> grid) {
        Level level = helper.getLevel();
        CraftingInput input = CraftingInput.of(w, h, grid);
        var recipe = helper.getLevel().getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level);
        check(helper, recipe.isPresent(), "no recipe for " + grid.getFirst());
        return recipe.get().value().assemble(input);
    }

    static void rawBlocks(GameTestHelper helper) {
        List<ItemStack> nine = new ArrayList<>();
        for (int i = 0; i < 9; i++) nine.add(raw(Metal.IRON, "bog_iron", 1));
        ItemStack block = craft(helper, 3, 3, nine);
        check(helper, block.is(Items.RAW_IRON_BLOCK), "nine raw iron should make a raw iron block, got " + block);
        check(helper, ore("bog_iron").equals(block.get(OreComponents.ORE_TYPE.get())), "the block should be bog iron");
        ItemStack back = craft(helper, 1, 1, List.of(block));
        check(helper, back.is(Items.RAW_IRON) && back.getCount() == 9, "a raw iron block should give nine raw iron, got " + back);
        check(helper, ore("bog_iron").equals(back.get(OreComponents.ORE_TYPE.get())), "the nine should be bog iron");
        // The block keeps the roast count too, and gives it back.
        List<ItemStack> roasted = new ArrayList<>();
        for (int i = 0; i < 9; i++) roasted.add(OrePieces.stack(ore("pyrite_iron"), 2, 1));
        ItemStack roastedBlock = craft(helper, 3, 3, roasted);
        check(helper, ore("pyrite_iron").equals(roastedBlock.get(OreComponents.ORE_TYPE.get())) && Integer.valueOf(2).equals(roastedBlock.get(OreComponents.ROASTS.get())),
                "a block of twice-roasted pyrite should carry its type and roast count, got " + roastedBlock);
        ItemStack roastedBack = craft(helper, 1, 1, List.of(roastedBlock));
        check(helper, roastedBack.getCount() == 9 && ItemStack.isSameItemSameComponents(roastedBack, roasted.getFirst()), "and give nine of the same back, got " + roastedBack);
        // A mixed grid crafts nothing: a block with no type would read as the default ore, and eight poor pieces
        // and one other would come back as nine of that.
        Level level = helper.getLevel();
        var recipes = level.getServer().getRecipeManager();
        nine.set(4, raw(Metal.IRON, "clean_hematite", 1));
        check(helper, recipes.getRecipeFor(RecipeType.CRAFTING, CraftingInput.of(3, 3, nine), level).isEmpty(), "nine raw iron of mixed types should craft nothing");
        roasted.set(4, OrePieces.stack(ore("pyrite_iron"), 1, 1));
        check(helper, recipes.getRecipeFor(RecipeType.CRAFTING, CraftingInput.of(3, 3, roasted), level).isEmpty(), "nine raw iron of mixed roast counts should craft nothing");
        nine.set(4, new ItemStack(Items.RAW_IRON));
        check(helper, recipes.getRecipeFor(RecipeType.CRAFTING, CraftingInput.of(3, 3, nine), level).isEmpty(), "typed and untyped raw iron do not mix either");
        // Raw iron with no type at all, from loot or another mod, is one type of its own and still crafts.
        List<ItemStack> plain = new ArrayList<>();
        for (int i = 0; i < 9; i++) plain.add(new ItemStack(Items.RAW_IRON));
        ItemStack plainBlock = craft(helper, 3, 3, plain);
        check(helper, plainBlock.is(Items.RAW_IRON_BLOCK) && !plainBlock.has(OreComponents.ORE_TYPE.get()), "untyped raw iron should still make a block");
        // A block that knows its ore cannot be placed: the world's block would forget it. Only the placing is refused:
        // the clicks below go the whole way a player's click goes, so a chest still opens with the block in hand.
        helper.setBlock(1, 0, 1, Blocks.STONE);
        helper.setBlock(2, 0, 1, Blocks.STONE);
        helper.setBlock(2, 1, 1, Blocks.CHEST);
        int[] opened = {0};
        var player = new net.neoforged.neoforge.common.util.FakePlayer(helper.getLevel(), new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "wrought-test")) {
            @Override
            public java.util.OptionalInt openMenu(net.minecraft.world.@org.jspecify.annotations.Nullable MenuProvider menu, @org.jspecify.annotations.Nullable Consumer<net.minecraft.network.RegistryFriendlyByteBuf> extra) {
                if (menu != null) opened[0]++;
                return java.util.OptionalInt.empty();
            }
        };
        var main = net.minecraft.world.InteractionHand.MAIN_HAND;
        var off = net.minecraft.world.InteractionHand.OFF_HAND;
        BlockPos ground = helper.absolutePos(new BlockPos(1, 0, 1)), chest = helper.absolutePos(new BlockPos(2, 1, 1));
        var onGround = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(ground).add(0, 0.5, 0), net.minecraft.core.Direction.UP, ground, false);
        var onChest = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(chest).add(0, 0.5, 0), net.minecraft.core.Direction.UP, chest, false);
        String refusal = "A block of known ore cannot be placed: it would forget its kind.";
        for (ItemStack known : List.of(block, roastedBlock)) {
            // On plain ground: not placed, and the line says why.
            player.setShiftKeyDown(false);
            player.setItemInHand(main, known.copy());
            wrought.smith.Handling.lastSaid(player);
            var result = player.gameMode.useItemOn(player, level, player.getMainHandItem(), main, onGround);
            check(helper, !result.consumesAction() && level.getBlockState(ground.above()).isAir() && player.getMainHandItem().getCount() == 1,
                    "a block of known ore should not be placed on plain ground");
            check(helper, wrought.smith.Handling.lastSaid(player).equals(refusal), "and the refusal says why");
            // On a chest: the chest opens, and nothing is said.
            int before = opened[0];
            result = player.gameMode.useItemOn(player, level, player.getMainHandItem(), main, onChest);
            String told = wrought.smith.Handling.lastSaid(player);
            check(helper, result.consumesAction() && opened[0] == before + 1 && told.isEmpty(), "a chest should open with a block of known ore in hand, and say nothing: said \"" + told + "\"");
            // Sneaking on a chest is how a block is placed against it: not placed, the chest stays shut, and the line is said.
            player.setShiftKeyDown(true);
            result = player.gameMode.useItemOn(player, level, player.getMainHandItem(), main, onChest);
            check(helper, !result.consumesAction() && opened[0] == before + 1 && level.getBlockState(chest.above()).isAir() && player.getMainHandItem().getCount() == 1,
                    "a block of known ore should not be placed by sneak-clicking a chest");
            check(helper, wrought.smith.Handling.lastSaid(player).equals(refusal), "and that refusal says why too");
            // The off hand is no way round it.
            player.setShiftKeyDown(false);
            player.setItemInHand(main, ItemStack.EMPTY);
            player.setItemInHand(off, known.copy());
            result = player.gameMode.useItemOn(player, level, player.getOffhandItem(), off, onGround);
            check(helper, !result.consumesAction() && level.getBlockState(ground.above()).isAir() && player.getOffhandItem().getCount() == 1
                    && wrought.smith.Handling.lastSaid(player).equals(refusal), "a block of known ore in the off hand should not be placed either");
            player.setItemInHand(off, ItemStack.EMPTY);
        }
        // A raw iron block with no type places as it always did.
        player.setItemInHand(main, plainBlock.copy());
        wrought.smith.Handling.lastSaid(player);
        var placed = player.gameMode.useItemOn(player, level, player.getMainHandItem(), main, onGround);
        check(helper, placed.consumesAction() && level.getBlockState(ground.above()).is(Blocks.RAW_IRON_BLOCK) && wrought.smith.Handling.lastSaid(player).isEmpty(),
                "a raw iron block with no type places as it always did");
        player.discard();
        List<ItemStack> gold = new ArrayList<>();
        for (int i = 0; i < 9; i++) gold.add(new ItemStack(Items.RAW_GOLD));
        check(helper, craft(helper, 3, 3, gold).is(Items.RAW_GOLD_BLOCK), "untagged raw gold should still craft a block");
        helper.succeed();
    }

    static void furnace(GameTestHelper helper) {
        Level level = helper.getLevel();
        var input = new SingleRecipeInput(raw(Metal.IRON, "bog_iron", 1));
        var recipe = level.getServer().getRecipeManager().getRecipeFor(RecipeType.SMELTING, input, level);
        check(helper, recipe.isPresent(), "raw iron should smelt");
        ItemStack out = recipe.get().value().assemble(input);
        check(helper, ItemStack.isSameItemSameComponents(out, new ItemStack(Items.IRON_INGOT)), "smelting should give a plain iron ingot, got " + out);
        helper.succeed();
    }

    static void noRecycling(GameTestHelper helper) {
        Level level = helper.getLevel();
        var rm = level.getServer().getRecipeManager();
        for (var gear : List.of(Items.IRON_PICKAXE, Items.GOLDEN_SWORD, Items.COPPER_AXE, Items.CHAINMAIL_HELMET, Items.IRON_HORSE_ARMOR)) {
            var input = new SingleRecipeInput(new ItemStack(gear));
            check(helper, rm.getRecipeFor(RecipeType.SMELTING, input, level).isEmpty(), gear + " should not smelt");
            check(helper, rm.getRecipeFor(RecipeType.BLASTING, input, level).isEmpty(), gear + " should not blast");
        }
        helper.succeed();
    }

    static net.minecraft.world.item.Item item(String id) {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(id));
    }

    static void tradeGrade(GameTestHelper helper) {
        record Want(net.minecraft.world.item.Item item, String grade, int nuggets) {}
        for (Want w : List.of(new Want(Items.IRON_INGOT, "trade_iron", 9), new Want(Items.IRON_NUGGET, "trade_iron", 1), new Want(Items.IRON_BLOCK, "trade_iron", 81),
                new Want(Items.COPPER_INGOT, "trade_copper", 9), new Want(Items.COPPER_NUGGET, "trade_copper", 1), new Want(item("copper_block"), "trade_copper", 81),
                new Want(item("waxed_copper_block"), "trade_copper", 81),
                new Want(Items.GOLD_INGOT, "trade_gold", 9), new Want(Items.GOLD_NUGGET, "trade_gold", 1), new Want(Items.GOLD_BLOCK, "trade_gold", 81))) {
            var g = w.item.builtInRegistryHolder().getData(OreData.ITEM_GRADE);
            check(helper, g != null && g.grade().identifier().getPath().equals(w.grade) && g.nuggets() == w.nuggets, w.item + " should be " + w.grade + " x" + w.nuggets + ", got " + g);
            check(helper, helper.getLevel().registryAccess().lookupOrThrow(MetalGrade.REGISTRY).get(g.grade()).isPresent(), "grade " + g.grade() + " is missing");
        }
        helper.succeed();
    }

    static void oreChest(GameTestHelper helper) {
        var all = OreChestCommand.contents(helper.getLevel(), null);
        int kit = OreChestCommand.kit().size();
        check(helper, all.size() == 42 + kit && all.size() <= 54, "a full ore chest should hold 39 ore types, 3 ingots and the kit, got " + all.size());
        check(helper, all.getLast().is(Items.CHARCOAL) && all.stream().anyMatch(s -> s.is(wrought.bloomery.BloomeryContent.HEARTH_ITEM.get()))
                && all.stream().anyMatch(s -> s.is(wrought.bloomery.BloomeryContent.SHAFT_ITEM.get())) && all.stream().anyMatch(s -> s.is(wrought.smith.SmithContent.TONGS.get()))
                && all.stream().anyMatch(s -> s.is(Items.TORCH)), "the smelting kit should follow the ingots");
        for (Metal m : Metal.values())
            check(helper, OreChestCommand.contents(helper.getLevel(), m).size() <= 27, m + " chest should fit in a single chest");
        check(helper, OreTypes.metal(all.getFirst()) == Metal.IRON && OreTypes.metal(all.get(38)) == Metal.GOLD, "iron first, gold last");
        check(helper, all.get(39).is(Items.IRON_INGOT) && all.get(41).is(Items.GOLD_INGOT), "trade ingots after the ores");
        var gold = OreChestCommand.contents(helper.getLevel(), Metal.GOLD);
        check(helper, gold.size() == 12 + kit && gold.subList(0, 12).stream().allMatch(s -> s.is(Items.RAW_GOLD) && s.getCount() == 64), "a gold chest should hold 12 stacks of 64 raw gold and the kit");
        helper.succeed();
    }

    static final class Instance extends GameTestInstance {
        /**
         * Tests are registered in code, but the test registry is still sent to a client that joins a dev
         * world, so this has to decode. The client's copy keeps the test's settings and has no body; tests
         * always run from the server's own registry.
         */
        static final MapCodec<Instance> CODEC = TestData.CODEC.xmap(
                data -> new Instance(data, "client copy", helper -> {
                    throw new UnsupportedOperationException("Wrought game tests are registered in code and run on the server");
                }),
                instance -> instance.info());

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

package io.github.alexlacy.wrought.forge;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleSmithingRecipe;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.item.crafting.display.SmithingRecipeDisplay;
import net.minecraft.world.level.Level;

/**
 * Assembly at the smithing table: a head plus one wooden handle (hafted tools), or a blade between two handles, the
 * scales (tanged blades: one handle in the template slot and one in the addition slot, the same wood). The tool takes
 * the head's metal and the handle's wood, and its stats are worked out from them. A head that is still hot can be
 * hafted, but it chars the handle (see {@link ToolStats#scorch}).
 */
public class AssemblyRecipe extends SimpleSmithingRecipe {
    public static final MapCodec<AssemblyRecipe> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Recipe.CommonInfo.MAP_CODEC.forGetter(r -> r.commonInfo),
            Ingredient.CODEC.fieldOf("base").forGetter(r -> r.base),
            Item.CODEC.fieldOf("result").forGetter(r -> r.result),
            Codec.BOOL.optionalFieldOf("tanged", false).forGetter(r -> r.tanged)).apply(i, AssemblyRecipe::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, AssemblyRecipe> STREAM_CODEC = StreamCodec.composite(
            Recipe.CommonInfo.STREAM_CODEC, r -> r.commonInfo,
            Ingredient.CONTENTS_STREAM_CODEC, r -> r.base,
            ByteBufCodecs.holderRegistry(net.minecraft.core.registries.Registries.ITEM), r -> r.result,
            ByteBufCodecs.BOOL, r -> r.tanged,
            AssemblyRecipe::new);
    public static final RecipeSerializer<AssemblyRecipe> SERIALIZER = new RecipeSerializer<>(MAP_CODEC, STREAM_CODEC);

    final Ingredient base;
    final Holder<Item> result;
    final boolean tanged;

    public AssemblyRecipe(Recipe.CommonInfo info, Ingredient base, Holder<Item> result, boolean tanged) {
        super(info);
        this.base = base;
        this.result = result;
        this.tanged = tanged;
    }

    private static Ingredient handle() {
        return Ingredient.of(Forge.HANDLE_ITEM.get());
    }

    @Override
    public boolean matches(SmithingRecipeInput in, Level level) {
        if (!base.test(in.base()) || !in.addition().is(Forge.HANDLE_ITEM.get())) return false;
        if (tanged ? !in.template().is(Forge.HANDLE_ITEM.get()) : !in.template().isEmpty()) return false;
        if (tanged && !Objects.equals(in.template().get(Forge.HANDLE.get()), in.addition().get(Forge.HANDLE.get()))) return false;
        return in.base().has(Forge.METAL.get());
    }

    @Override
    public ItemStack assemble(SmithingRecipeInput in) {
        ItemStack tool = new ItemStack(result);
        Metal m = in.base().get(Forge.METAL.get());
        String wood = in.addition().getOrDefault(Forge.HANDLE.get(), "oak");
        if (m != null && tool.getItem() instanceof ForgedToolItem t) {
            Heat h = in.base().get(Forge.HEAT.get());
            List<String> inlays = in.base().get(Forge.INLAYS.get());
            if (inlays != null) tool.set(Forge.INLAYS.get(), inlays); // the inlays are in the head and go with it
            if (Polish.polished(in.base())) tool.set(Forge.POLISHED.get(), true); // so does its polish
            if (in.base().has(net.minecraft.core.component.DataComponents.ITEM_NAME)) // a hardened head's name is what remembers how it was made
                tool.set(net.minecraft.core.component.DataComponents.ITEM_NAME, in.base().get(net.minecraft.core.component.DataComponents.ITEM_NAME));
            Forge.finishTool(tool, t.type(), m, wood, null);
            if (h != null) {
                // a head still hot from the mould goes on, but chars the wood it touches; it keeps cooling on the tool
                double c = h.at(Forge.gameTime());
                float scorch = ToolStats.scorch(wood, c);
                if (scorch > 0) {
                    tool.set(Forge.SCORCH.get(), scorch);
                    Forge.finishTool(tool, t.type(), m, wood, null);
                }
                if (c >= Heat.COLD) tool.set(Forge.HEAT.get(), h);
            }
        }
        return Nothing.become(tool);
    }

    @Override
    public Optional<Ingredient> templateIngredient() {
        return tanged ? Optional.of(handle()) : Optional.empty();
    }

    @Override
    public Ingredient baseIngredient() {
        return base;
    }

    @Override
    public Optional<Ingredient> additionIngredient() {
        return Optional.of(handle());
    }

    @Override
    public RecipeSerializer<AssemblyRecipe> getSerializer() {
        return Forge.ASSEMBLY.get();
    }

    @Override
    protected PlacementInfo createPlacementInfo() {
        return PlacementInfo.createFromOptionals(List.of(templateIngredient(), Optional.of(base), additionIngredient()));
    }

    @Override
    public boolean isSpecial() {
        return false;
    }

    @Override
    public List<RecipeDisplay> display() {
        return List.of(new SmithingRecipeDisplay(
                tanged ? new SlotDisplay.ItemSlotDisplay(Forge.HANDLE_ITEM.get().builtInRegistryHolder()) : SlotDisplay.Empty.INSTANCE,
                base.display(),
                new SlotDisplay.ItemSlotDisplay(Forge.HANDLE_ITEM.get().builtInRegistryHolder()),
                new SlotDisplay.ItemStackSlotDisplay(new ItemStackTemplate(result)),
                new SlotDisplay.ItemSlotDisplay(Items.SMITHING_TABLE.builtInRegistryHolder())));
    }
}

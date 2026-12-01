package io.github.alexlacy.wrought.forge;

import java.util.List;
import java.util.Set;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * The secret: Return to Nothing. Any forged tool whose head is gold, and which holds lapis lazuli, phosphophyllite,
 * a nautilus shell (each as an inlay or dissolved in the metal), an ender pearl inlay and nothing else at all, turns into
 * a pure white sword the moment it is put together. It is its own item from then on: it can't be remelted, reworked
 * or have anything set in it or punched out.
 *
 * <p>It always does 3.5 damage that nothing reduces (armour, enchantments and effects are all passed over), swings
 * with no wait, though a target still has its usual half second between hits, and whatever it kills drops a
 * phosphophyllite crystal.
 */
public final class Nothing {
    private Nothing() {}

    public static final float DAMAGE = 3.5f;
    /** The head must be at least this much gold, with no made-up metal in it; the rest is the gold's own traces. */
    public static final double GOLD = 0.75;
    /** Slag in the metal above this spoils it. */
    public static final float CLEAN = 0.005f;

    private static final Set<Inlays.Inlay> INLAYS = Set.of(Inlays.Inlay.LAPIS_LAZULI, Inlays.Inlay.PHOSPHOPHYLLITE, Inlays.Inlay.ENDER_PEARL, Inlays.Inlay.NAUTILUS_SHELL);

    /** Whether this tool is the one. */
    public static boolean is(ItemStack tool) {
        if (!(tool.getItem() instanceof ForgedToolItem)) return false;
        Metal m = tool.get(Forge.METAL.get());
        if (m == null || m.inclusions() > CLEAN || Fantasy.share(m.composition()) > 0) return false;
        double metal = 0;
        for (var e : m.composition().entrySet()) if (!Additives.isKey(e.getKey())) metal += e.getValue();
        if (metal <= 0 || m.share("au") / metal < GOLD) return false;
        List<Inlays.Inlay> inlays = Inlays.of(tool);
        for (Inlays.Inlay i : inlays) if (!INLAYS.contains(i)) return false;
        boolean lapis = inlays.contains(Inlays.Inlay.LAPIS_LAZULI), phos = inlays.contains(Inlays.Inlay.PHOSPHOPHYLLITE),
                pearl = inlays.contains(Inlays.Inlay.ENDER_PEARL), shell = inlays.contains(Inlays.Inlay.NAUTILUS_SHELL);
        for (String key : m.composition().keySet()) {
            if (!Additives.isKey(key)) continue;
            Additives.Additive a = Additives.byKey(key);
            if (a == Additives.Additive.LAPIS) lapis = true;
            else if (a == Additives.Additive.PHOSPHOPHYLLITE) phos = true;
            else if (a == Additives.Additive.NAUTILUS) shell = true;
            else return false;
        }
        return lapis && phos && pearl && shell;
    }

    /** The sword itself. */
    public static ItemStack sword() {
        return new ItemStack(Forge.RETURN_TO_NOTHING.get());
    }

    /** What a tool just put together or just inlaid becomes: itself, or the sword. */
    public static ItemStack become(ItemStack tool) {
        return is(tool) ? sword() : tool;
    }

    public static ItemAttributeModifiers attributes() {
        return ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, DAMAGE - 1, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, 1020, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .build();
    }

    private static boolean struckWith(net.minecraft.world.damagesource.DamageSource source) {
        return source.getDirectEntity() instanceof LivingEntity attacker && attacker.getMainHandItem().is(Forge.RETURN_TO_NOTHING.get())
                && !source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION);
    }

    /** Runs last: whatever anything else made of the blow, it is 3.5, and nothing takes any of it away. */
    public static void onDamage(LivingIncomingDamageEvent event) {
        if (!struckWith(event.getSource())) return;
        event.setAmount(DAMAGE);
        for (DamageContainer.Reduction r : DamageContainer.Reduction.values()) event.addReductionModifier(r, (container, reduction) -> 0f);
    }

    public static void onDrops(LivingDropsEvent event) {
        if (!struckWith(event.getSource())) return;
        LivingEntity dead = event.getEntity();
        event.getDrops().add(new ItemEntity(dead.level(), dead.getX(), dead.getY(), dead.getZ(), new ItemStack(Forge.PHOSPHOPHYLLITE.get())));
    }
}

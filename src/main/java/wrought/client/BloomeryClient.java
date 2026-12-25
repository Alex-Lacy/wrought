package wrought.client;

import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterRangeSelectItemModelPropertyEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import org.jspecify.annotations.Nullable;
import wrought.Wrought;
import wrought.bloomery.BloomeryContent;
import wrought.bloomery.SmithsNotesItem;
import wrought.bloomery.rule.OrePiece;
import wrought.ore.OrePieces;
import wrought.roast.RoastComponents;
import wrought.smith.Handling;

/**
 * The furnace on the client: the hearth's renderer, the lines that name a metal when it is first set on the anvil, the
 * Smith's Notes and the look of roasted ore.
 */
public final class BloomeryClient {
    private BloomeryClient() {}

    /** A book page is this wide and holds this many lines. */
    public static final int PAGE_WIDTH = 114, PAGE_LINES = 14;

    /** The metal's lines still to show, and the game time the first began at. */
    private static List<String> metalLines = List.of();
    private static long metalLinesAt;

    public static void register(IEventBus modBus, IEventBus gameBus) {
        modBus.addListener(BloomeryClient::renderers);
        modBus.addListener(BloomeryClient::itemProperties);
        modBus.addListener(BloomeryClient::payloadHandlers);
        gameBus.addListener(BloomeryClient::onTooltip);
        modBus.addListener((net.neoforged.neoforge.client.event.AddClientReloadListenersEvent event) -> event.addListener(Wrought.id("sign_frames"),
                (net.minecraft.server.packs.resources.ResourceManagerReloadListener) resources -> SignFrames.clear()));
    }

    private static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(BloomeryContent.HEARTH_BE.get(), ctx -> new HearthRenderer());
    }

    /** 0 raw ore, 1 half-roasted, 2 roasted, 3 a piece in the last seconds of its roast on the fire. */
    public record RoastState() implements RangeSelectItemModelProperty {
        public static final MapCodec<RoastState> MAP_CODEC = MapCodec.unit(new RoastState());

        @Override
        public float get(ItemStack stack, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
            if (stack.has(RoastComponents.ROAST_ENDING.get())) return 3;
            if (OrePieces.roasts(stack) == 0) return 0;
            OrePiece piece = OrePieces.of(stack);
            return piece == null ? 0 : OrePieces.state(piece).ordinal();
        }

        @Override
        public MapCodec<RoastState> type() {
            return MAP_CODEC;
        }
    }

    private static void itemProperties(RegisterRangeSelectItemModelPropertyEvent event) {
        event.register(Wrought.id("roast_state"), RoastState.MAP_CODEC);
    }

    private static void payloadHandlers(RegisterClientPayloadHandlersEvent event) {
        // In single-player the client and the integrated server run in one JVM and share the one piece table, so
        // this sets the table the server already holds. The table must stay immutable once it is built.
        event.register(OrePieces.SyncPayload.TYPE, (payload, ctx) -> OrePieces.set(OrePieces.decode(payload.json())));
        event.register(SmithsNotesItem.OpenPayload.TYPE, (payload, ctx) -> openNotes());
        event.register(Handling.MetalLinesPayload.TYPE, (payload, ctx) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) return;
            metalLines = List.copyOf(payload.keys());
            metalLinesAt = mc.level.getGameTime();
        });
    }

    // ---- the action bar ----

    /** The metal's line showing now, or null. Each stays for four seconds, one after another. */
    static @Nullable Component metalLine(long now) {
        if (metalLines.isEmpty()) return null;
        long i = (now - metalLinesAt) / Handling.METAL_LINE_TICKS;
        if (i < 0 || i >= metalLines.size()) {
            metalLines = List.of();
            return null;
        }
        return Component.translatable(metalLines.get((int) i));
    }

    /** Anything else the server says takes the action bar from the metal's lines. */
    static void clearMetalLines() {
        metalLines = List.of();
    }

    // ---- the Smith's Notes ----

    /**
     * The book's pages: a bold title over the text. No colour is set, so the book's own dark ink shows. A text that
     * would run past the foot of its page carries on, sentence by sentence, on a page of its own: the book screen cuts
     * off what does not fit, and nothing may be cut off.
     */
    static List<Component> fixedPages(Font font) {
        List<Component> pages = new ArrayList<>();
        for (int i = 1; i <= SmithsNotesItem.FIXED_PAGES; i++) {
            MutableComponent page = Component.empty()
                    .append(Component.translatable("book.wrought.smiths_notes.page" + i + ".title").withStyle(ChatFormatting.BOLD))
                    .append("\n\n");
            boolean empty = true;
            for (String sentence : sentences(Component.translatable("book.wrought.smiths_notes.page" + i + ".text").getString())) {
                MutableComponent longer = page.copy().append(sentence);
                if (!empty && font.split(longer, PAGE_WIDTH).size() > PAGE_LINES) {
                    pages.add(page);
                    page = Component.empty();
                    longer = Component.literal(sentence.stripLeading());
                }
                page = longer;
                empty = false;
            }
            pages.add(page);
        }
        return pages;
    }

    /** The text cut after each full stop and each line break, every piece keeping what ends it. */
    static List<String> sentences(String text) {
        List<String> out = new ArrayList<>();
        int from = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n' || (c == '.' && i + 1 < text.length() && text.charAt(i + 1) == ' ')) {
                out.add(text.substring(from, i + 1));
                from = i + 1;
            }
        }
        if (from < text.length()) out.add(text.substring(from));
        return out;
    }

    private static void openNotes() {
        Minecraft mc = Minecraft.getInstance();
        mc.gui.setScreen(new BookViewScreen(new BookViewScreen.BookAccess(fixedPages(mc.font))));
    }

    // ---- tooltips ----

    private static void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        List<Component> add = new ArrayList<>();
        if (stack.is(BloomeryContent.HEARTH_ITEM.get())) {
            add.add(Component.translatable("tooltip.wrought.hearth").withStyle(ChatFormatting.GRAY));
        } else if (stack.is(BloomeryContent.SHAFT_ITEM.get())) {
            add.add(Component.translatable("tooltip.wrought.shaft").withStyle(ChatFormatting.GRAY));
        } else {
            return;
        }
        List<Component> tip = event.getToolTip();
        tip.addAll(Math.min(1, tip.size()), add);
    }
}

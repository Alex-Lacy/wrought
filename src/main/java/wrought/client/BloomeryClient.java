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
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterRangeSelectItemModelPropertyEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import org.jspecify.annotations.Nullable;
import wrought.Wrought;
import wrought.bloomery.BloomeryContent;
import wrought.bloomery.HearthBlock;
import wrought.bloomery.HearthBlockEntity;
import wrought.bloomery.LogEntry;
import wrought.bloomery.LogText;
import wrought.bloomery.ShaftBlock;
import wrought.bloomery.SlagBlock;
import wrought.bloomery.SmithsNotesItem;
import wrought.bloomery.rule.OrePiece;
import wrought.ore.OrePieces;
import wrought.roast.RoastComponents;
import wrought.smith.Handling;

/**
 * The furnace on the client: the hearth's renderer, the line read off a furnace that is looked at, the lines that name a
 * metal when it is first set on the anvil, the Smith's Notes, the look of roasted ore and the slag's tooltip.
 */
public final class BloomeryClient {
    private BloomeryClient() {}

    /** A book page is this wide and holds this many lines. */
    static final int PAGE_WIDTH = 114, PAGE_LINES = 14;

    /** The metal's lines still to show, and the game time the first began at. */
    private static List<String> metalLines = List.of();
    private static long metalLinesAt;

    public static void register(IEventBus modBus, IEventBus gameBus) {
        modBus.addListener(BloomeryClient::renderers);
        modBus.addListener(BloomeryClient::itemProperties);
        modBus.addListener(BloomeryClient::payloadHandlers);
        gameBus.addListener(BloomeryClient::onTooltip);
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
        event.register(SmithsNotesItem.OpenPayload.TYPE, (payload, ctx) -> openNotes(payload.smelts(), payload.atNewest()));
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

    /** The furnace the player is looking at, by its hearth or its shaft; null if none. */
    static @Nullable HearthBlockEntity lookedAt(Minecraft mc) {
        if (mc.level == null || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return null;
        BlockPos pos = hit.getBlockPos();
        Block block = mc.level.getBlockState(pos).getBlock();
        if (block instanceof ShaftBlock) pos = pos.below();
        else if (!(block instanceof HearthBlock)) return null;
        return mc.level.getBlockEntity(pos) instanceof HearthBlockEntity hearth ? hearth : null;
    }

    /** The one line a furnace shows while it is looked at; null when the player looks at none. */
    static @Nullable Component furnaceLine(Minecraft mc, long now) {
        HearthBlockEntity hearth = lookedAt(mc);
        return hearth == null ? null : hearth.reading(now);
    }

    // ---- the Smith's Notes ----

    /** The fixed pages: a bold title over the text. No colour is set, so the book's own dark ink shows. */
    static List<Component> fixedPages() {
        List<Component> pages = new ArrayList<>();
        for (int i = 1; i <= SmithsNotesItem.FIXED_PAGES; i++)
            pages.add(Component.empty()
                    .append(Component.translatable("book.wrought.smiths_notes.page" + i + ".title").withStyle(ChatFormatting.BOLD))
                    .append("\n\n")
                    .append(Component.translatable("book.wrought.smiths_notes.page" + i + ".text")));
        return pages;
    }

    /** One smelt's pages: its lines one under another, on one page, or on more when the text needs them. */
    static List<Component> entryPages(Font font, List<Component> lines) {
        List<Component> pages = new ArrayList<>();
        MutableComponent page = Component.empty();
        int used = 0;
        for (Component line : lines) {
            int needs = Math.max(1, font.split(line, PAGE_WIDTH).size());
            if (used > 0 && used + needs > PAGE_LINES) {
                pages.add(page);
                page = Component.empty();
                used = 0;
            }
            if (used > 0) page.append("\n");
            page.append(line);
            used += needs;
        }
        if (used > 0) pages.add(page);
        return pages;
    }

    static List<Component> notesPages(Font font, List<String> smelts) {
        List<Component> pages = fixedPages();
        boolean first = true;
        for (String json : smelts) {
            LogEntry entry;
            try {
                entry = LogEntry.fromJson(json);
            } catch (RuntimeException e) {
                continue;
            }
            List<Component> lines = new ArrayList<>(LogText.lines(entry));
            // The smelts begin under their heading.
            if (first) lines.addFirst(Component.translatable("log.wrought.title").withStyle(ChatFormatting.BOLD));
            first = false;
            pages.addAll(entryPages(font, lines));
        }
        return pages;
    }

    /** Opens the book: at the newest smelt, which is the first page after the fixed ones, when one is new to the reader. */
    private static void openNotes(List<String> smelts, boolean atNewest) {
        Minecraft mc = Minecraft.getInstance();
        List<Component> pages = notesPages(mc.font, smelts);
        BookViewScreen screen = new BookViewScreen(new BookViewScreen.BookAccess(pages));
        mc.gui.setScreen(screen);
        if (atNewest && pages.size() > SmithsNotesItem.FIXED_PAGES) screen.setPage(SmithsNotesItem.FIXED_PAGES);
    }

    // ---- tooltips ----

    private static void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        List<Component> add = new ArrayList<>();
        if (stack.is(BloomeryContent.SLAG_ITEM.get())) {
            var state = stack.get(DataComponents.BLOCK_STATE);
            var props = state == null ? java.util.Map.<String, String>of() : state.properties();
            String kind = props.getOrDefault(SlagBlock.KIND.getName(), SlagBlock.Kind.STONY.getSerializedName());
            add.add(Component.translatable("tooltip.wrought.slag." + kind).withStyle(ChatFormatting.GRAY));
            if ("true".equals(props.get(SlagBlock.BEADS.getName()))) add.add(Component.translatable("tooltip.wrought.slag.beads").withStyle(ChatFormatting.GRAY));
            if ("true".equals(props.get(SlagBlock.LUMPS.getName()))) add.add(Component.translatable("tooltip.wrought.slag.lumps").withStyle(ChatFormatting.GRAY));
        } else if (stack.is(BloomeryContent.HEARTH_ITEM.get())) {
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

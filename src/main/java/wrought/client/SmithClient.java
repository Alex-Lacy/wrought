package wrought.client;

import com.mojang.serialization.MapCodec;
import com.mojang.blaze3d.platform.InputConstants;
import wrought.Wrought;
import wrought.bloomery.rule.BurnNumbers;
import wrought.ore.OrePieces;
import wrought.smith.rule.MetalWorth;
import wrought.smith.AimPreview;
import wrought.smith.BlowFeedback;
import wrought.smith.ForgeBlock;
import wrought.smith.ForgeBlockEntity;
import wrought.smith.Geometry;
import wrought.smith.HammerItem;
import wrought.smith.PieceBlockEntity;
import wrought.smith.PieceHolderBlock;
import wrought.smith.PieceItem;
import wrought.smith.MetalRecord;
import wrought.smith.MetalText;
import wrought.smith.Pieces;
import wrought.smith.Piling;
import wrought.smith.Stocks;
import wrought.smith.rule.AnvilRule;
import wrought.smith.rule.Makeup;
import wrought.smith.rule.Pattern;
import wrought.smith.rule.WorthRule;
import wrought.smith.SmithContent;
import wrought.smith.StoneAnvilBlock;
import wrought.smith.Striking;
import wrought.smith.TongsItem;
import wrought.smith.Workpiece;
import wrought.smith.rule.Finish;
import wrought.smith.rule.ForgeRule;
import wrought.smith.rule.Grid;
import wrought.smith.rule.Heat;
import wrought.smith.rule.HeatState;
import wrought.smith.rule.Piece;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.event.RegisterRangeSelectItemModelPropertyEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import org.jspecify.annotations.Nullable;

/**
 * The smithy on the client: the hammer's clicks on the anvil, the aim, the look-at heat readout, the tooltips and the
 * item looks that follow heat.
 * <p>
 * <b>Clicks.</b> While a hammer is in the main hand and the crosshair is on a stone anvil, both mouse buttons belong to
 * the hammer: right is the face, left the peen. The game asks to act on a held button again and again (every tick for
 * attack, every fourth for use); each ask is cancelled, so the anvil is never mined or used, and only an ask that
 * follows a real press of the button strikes. One click, one blow.
 */
public final class SmithClient {
    private SmithClient() {}

    /** Presses of the attack and use buttons not yet turned into blows. Cleared at the end of every tick. */
    private static int attackPresses, usePresses;
    private static boolean useWasFresh;
    /** Game time at which the server last put a message on the action bar: it holds the bar for 3 seconds. */
    private static long serverMessageAt = Long.MIN_VALUE / 2;
    private static final int HOLD_TICKS = 60;
    /** Whether the action bar is showing the heat readout, so it can be cleared when there is nothing to read. */
    private static boolean readoutShown;

    public static void register(IEventBus modBus, IEventBus gameBus) {
        modBus.addListener(SmithClient::renderers);
        modBus.addListener(SmithClient::itemProperties);
        modBus.addListener(SmithClient::payloadHandlers);
        modBus.addListener(SmithClient::particles);
        gameBus.addListener(SmithClient::onMouse);
        gameBus.addListener(SmithClient::onKey);
        gameBus.addListener(SmithClient::onInteraction);
        gameBus.addListener(SmithClient::onTickEnd);
        gameBus.addListener(SmithClient::onSystemMessage);
        gameBus.addListener(SmithClient::onTooltip);
        gameBus.addListener(SmithClient::onTooltipWidth);
    }

    private static void particles(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(SmithContent.SLAG_DROPLET.get(), SlagDropletParticle.Provider::new);
    }

    private static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(SmithContent.PIECE_BE.get(), ctx -> new PieceRenderer());
        event.registerBlockEntityRenderer(SmithContent.FORGE_BE.get(), ctx -> new ForgeRenderer());
    }

    // ---- item looks ----

    /** 0 for empty tongs, then 1 to 5 for a held piece that is Dark, Red, Orange, Yellow or White now. */
    public record HeldHeat() implements RangeSelectItemModelProperty {
        public static final MapCodec<HeldHeat> MAP_CODEC = MapCodec.unit(new HeldHeat());

        @Override
        public float get(ItemStack stack, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
            ItemStack held = TongsItem.held(stack);
            if (held.isEmpty()) return 0;
            ClientLevel now = level != null ? level : Minecraft.getInstance().level;
            return now == null ? 1 : 1 + Pieces.state(held, now.getGameTime()).ordinal();
        }

        @Override
        public MapCodec<HeldHeat> type() {
            return MAP_CODEC;
        }
    }

    /** 0 bloom, 1 billet, 2 unfinished head. */
    public record WorkpieceStage() implements RangeSelectItemModelProperty {
        public static final MapCodec<WorkpieceStage> MAP_CODEC = MapCodec.unit(new WorkpieceStage());

        @Override
        public float get(ItemStack stack, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
            return PieceItem.stage(stack);
        }

        @Override
        public MapCodec<WorkpieceStage> type() {
            return MAP_CODEC;
        }
    }

    private static void itemProperties(RegisterRangeSelectItemModelPropertyEvent event) {
        event.register(Wrought.id("held_heat"), HeldHeat.MAP_CODEC);
        event.register(Wrought.id("workpiece_stage"), WorkpieceStage.MAP_CODEC);
    }

    // ---- aiming ----

    /** The stone anvil the player's hammer is over: hammer in the main hand, crosshair on the anvil. Null otherwise. */
    private static @Nullable BlockPos hammerTarget(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || !(player.getMainHandItem().getItem() instanceof HammerItem)) return null;
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return null;
        return mc.level.getBlockState(hit.getBlockPos()).getBlock() instanceof StoneAnvilBlock ? hit.getBlockPos() : null;
    }

    /**
     * The aimed cell: the first cell whose metal the ray from the eye enters, or else the cell where the ray meets the
     * anvil's top, which may be on the margin round the grid. {@link Striking#OFF} in both parts if the ray meets
     * neither.
     */
    static int[] aimedCell(BlockPos pos, Direction.Axis axis, @Nullable Piece piece, Vec3 eye, Vec3 look) {
        // Into grid space: x and y in cells, h in units of height above the anvil's top.
        double ox = Geometry.gridX(axis, eye.x - pos.getX(), eye.z - pos.getZ()), oy = Geometry.gridY(axis, eye.x - pos.getX(), eye.z - pos.getZ());
        double oh = (eye.y - pos.getY() - Geometry.ANVIL_TOP) / Geometry.UNIT;
        double dx = Geometry.gridDx(axis, look.x, look.z), dy = Geometry.gridDy(axis, look.x, look.z), dh = look.y / Geometry.UNIT;
        double best = Double.POSITIVE_INFINITY;
        int bx = Striking.OFF, by = Striking.OFF;
        if (piece != null) {
            for (int y = 0; y < Grid.H; y++) {
                for (int x = 0; x < Grid.W; x++) {
                    // What the smith sees is what the ray meets: the cell as drawn, slag and all.
                    int h = Geometry.drawnHeight(piece.g, x, y);
                    if (h <= 0) continue;
                    double t = enter(ox, oy, oh, dx, dy, dh, x, y, h);
                    if (t < best) {
                        best = t;
                        bx = x;
                        by = y;
                    }
                }
            }
        }
        if (bx != Striking.OFF) return new int[] {bx, by};
        if (dh >= 0) return new int[] {Striking.OFF, Striking.OFF};
        double t = -oh / dh;
        if (t < 0) return new int[] {Striking.OFF, Striking.OFF};
        int cx = (int) Math.floor(ox + dx * t), cy = (int) Math.floor(oy + dy * t);
        if (cx < -1 || cx > Grid.W || cy < -1 || cy > Grid.H) return new int[] {Striking.OFF, Striking.OFF};
        return new int[] {cx, cy};
    }

    /** Where along the ray it enters the box of cell (x, y) with height h; infinity if it misses. */
    private static double enter(double ox, double oy, double oh, double dx, double dy, double dh, int x, int y, int h) {
        double near = 0, far = Double.POSITIVE_INFINITY;
        // One slab at a time, x then y then height. Run every frame for every cell, so it keeps nothing.
        for (int i = 0; i < 3; i++) {
            double o = i == 0 ? ox : i == 1 ? oy : oh, d = i == 0 ? dx : i == 1 ? dy : dh;
            double lo = i == 0 ? x : i == 1 ? y : 0, hi = i == 0 ? x + 1 : i == 1 ? y + 1 : h;
            if (Math.abs(d) < 1e-9) {
                if (o < lo || o > hi) return Double.POSITIVE_INFINITY;
                continue;
            }
            double a = (lo - o) / d, b = (hi - o) / d;
            near = Math.max(near, Math.min(a, b));
            far = Math.min(far, Math.max(a, b));
            if (near > far) return Double.POSITIVE_INFINITY;
        }
        return near;
    }

    /** Everything a set of landing marks depends on. The marks are worked out again only when one of these changes. */
    private record AimKey(BlockPos pos, ItemStack stack, int cx, int cy, ForgeRule.Dir forward, HeatState heat, boolean punchHeld, boolean sneak) {
        boolean same(AimKey o) {
            // The piece by identity: the block entity holds a new stack after every change the server sends.
            return o != null && stack == o.stack && cx == o.cx && cy == o.cy && heat == o.heat && punchHeld == o.punchHeld && sneak == o.sneak
                    && forward.equals(o.forward) && pos.equals(o.pos);
        }
    }

    private static @Nullable AimKey aimKey;
    private static @Nullable AimPreview aimCached;
    /**
     * The anvil this player's blows have gone to, how many of them the server has not yet answered, and when the last
     * went. The marks are hidden until every one is answered: an answer to an earlier blow must not bring them back
     * while a later one is still on its way.
     */
    private static @Nullable BlockPos awaiting;
    private static int unanswered;
    private static long awaitingSince;
    /** If no answer comes in this long, the marks come back anyway. */
    private static final int ANSWER_WAIT_TICKS = 20;

    private static void clearAwaiting() {
        awaiting = null;
        unanswered = 0;
    }

    private static void payloadHandlers(RegisterClientPayloadHandlersEvent event) {
        event.register(Striking.StruckPayload.TYPE, (payload, ctx) -> {
            if (payload.pos().equals(awaiting) && --unanswered <= 0) clearAwaiting();
        });
    }

    /**
     * The landing marks to draw on this anvil's piece for the local player, or null if they are not aiming a hammer at
     * it, or a blow of theirs is still on its way to the server. {@code heat} is the heat state the piece is drawn in.
     */
    static @Nullable AimPreview aimMarker(PieceBlockEntity be, Piece piece, HeatState heat, float partialTicks) {
        Minecraft mc = Minecraft.getInstance();
        BlockPos target = hammerTarget(mc);
        if (target == null || !target.equals(be.getBlockPos())) return null;
        if (target.equals(awaiting)) {
            long waited = mc.level.getGameTime() - awaitingSince;
            if (waited >= 0 && waited < ANSWER_WAIT_TICKS) return null;
            clearAwaiting();
        }
        LocalPlayer player = mc.player;
        Direction.Axis axis = be.getBlockState().getValue(PieceHolderBlock.AXIS);
        int[] cell = aimedCell(target, axis, piece, player.getEyePosition(partialTicks), player.getViewVector(partialTicks));
        if (cell[0] == Striking.OFF) return null;
        AimKey key = new AimKey(target, be.piece(), cell[0], cell[1], Geometry.forward(axis, player.getDirection()), heat,
                player.getOffhandItem().is(SmithContent.PUNCH.get()), player.isShiftKeyDown());
        if (!key.same(aimKey)) {
            aimKey = key;
            aimCached = AimPreview.of(piece, key.cx, key.cy, key.forward, heat, key.punchHeld, key.sneak, Pieces.table(key.stack));
        }
        return aimCached;
    }

    // ---- clicks ----

    private static void onMouse(InputEvent.MouseButton.Pre event) {
        if (event.getAction() != InputConstants.PRESS) return;
        Minecraft mc = Minecraft.getInstance();
        InputConstants.Key button = InputConstants.Type.MOUSE.getOrCreate(event.getButton());
        if (mc.options.keyAttack.matches(button)) attackPresses++;
        if (mc.options.keyUse.matches(button)) usePresses++;
    }

    private static void onKey(InputEvent.Key event) {
        if (event.getAction() != InputConstants.PRESS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.keyAttack.matches(event.getKeyEvent())) attackPresses++;
        if (mc.options.keyUse.matches(event.getKeyEvent())) usePresses++;
    }

    private static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack() && !event.isUseItem()) return;
        Minecraft mc = Minecraft.getInstance();
        BlockPos pos = hammerTarget(mc);
        if (pos == null) {
            // Putting down and taking up is one act per press. Without this, holding the button a moment too long
            // repeats the use every 4 ticks and the piece goes straight back where it came from.
            if (event.isUseItem() && handlesPiece(mc)) {
                if (usePresses > 0) {
                    usePresses = 0;
                    useWasFresh = true;
                } else if (!useWasFresh) {
                    event.setCanceled(true);
                    event.setSwingHand(false);
                }
            }
            return;
        }
        // The hammer owns both buttons here: the anvil is never mined, used or placed against.
        event.setCanceled(true);
        event.setSwingHand(false);
        boolean fresh;
        if (event.isAttack()) {
            fresh = attackPresses > 0;
            if (fresh) attackPresses--;
        } else {
            fresh = usePresses > 0;
            if (fresh) usePresses--;
        }
        if (fresh) click(mc, pos, event.isAttack());
    }

    /**
     * Whether a use here would move a piece: tongs or a piece in the main hand, or a forge, anvil or resting piece under
     * the crosshair. Feeding the forge charcoal is left alone, so holding the button still stokes it.
     */
    private static boolean handlesPiece(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return false;
        ItemStack main = player.getMainHandItem();
        if (main.is(SmithContent.TONGS.get()) || Pieces.isPiece(main)) return true;
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return false;
        Block block = mc.level.getBlockState(hit.getBlockPos()).getBlock();
        return (block instanceof PieceHolderBlock || block instanceof ForgeBlock) && !main.is(Items.CHARCOAL);
    }

    /** One real click on the anvil: the arm swings at once, and unless the hammer is cooling down the blow goes to the server. */
    private static void click(Minecraft mc, BlockPos pos, boolean peen) {
        LocalPlayer player = mc.player;
        ItemStack hammer = player.getMainHandItem();
        player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        if (player.getCooldowns().isOnCooldown(hammer)) return;
        player.getCooldowns().addCooldown(hammer, Striking.COOLDOWN_TICKS);
        BlockState state = mc.level.getBlockState(pos);
        Direction.Axis axis = state.getValue(PieceHolderBlock.AXIS);
        Piece piece = mc.level.getBlockEntity(pos) instanceof PieceBlockEntity be && Pieces.isWorkpiece(be.piece()) ? Pieces.view(be.piece()) : null;
        int[] cell = aimedCell(pos, axis, piece, player.getEyePosition(1f), player.getViewVector(1f));
        ClientPacketDistributor.sendToServer(new Striking.StrikePayload(pos, cell[0], cell[1], peen, Geometry.forward(axis, player.getDirection()).index(),
                player.isShiftKeyDown()));
        // Until the server answers, this client's copy of the piece may be a blow behind: no marks rather than wrong ones.
        if (!pos.equals(awaiting)) {
            awaiting = pos.immutable();
            unanswered = 0;
        }
        unanswered++;
        awaitingSince = mc.level.getGameTime();
    }

    // ---- the heat readout ----

    private static void onSystemMessage(ClientChatReceivedEvent.System event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.isOverlay() && mc.level != null) {
            readoutShown = false;
            // An empty line only takes a hint off the bar. Nothing is being said, so nothing is held back for it:
            // the heat readout returns at once, and a metal's line that came with the same click stays.
            if (event.getMessage().getString().isEmpty()) {
                serverMessageAt = Long.MIN_VALUE / 2;
                return;
            }
            serverMessageAt = mc.level.getGameTime();
            BloomeryClient.clearMetalLines();
        }
    }

    /** "Orange heat", with the temperature when advanced tooltips are on. A dark piece reads as too hot to touch, or cold. */
    static Component heatText(double tempC) {
        HeatState state = HeatState.of(tempC);
        String key = state != HeatState.DARK ? "heat.wrought." + state.id() : tempC >= Heat.TOO_HOT_C ? "heat.wrought.dark_hot" : "heat.wrought.cold";
        Component name = Component.translatable(key);
        return Minecraft.getInstance().options.advancedItemTooltips ? Component.translatable("heat.wrought.exact", name, Math.round(tempC)) : name;
    }

    /** The standing hint while tongs in the main hand hold a finished head: how to take it out. Null otherwise. */
    private static @Nullable Component takeHint(Minecraft mc) {
        ItemStack main = mc.player.getMainHandItem();
        if (!main.is(SmithContent.TONGS.get())) return null;
        ItemStack held = TongsItem.held(main);
        if (!Pieces.isHead(held)) return null;
        return Component.translatable(held.is(SmithContent.ROUGH_PICK_HEAD.get()) ? "heat.wrought.take.rough_pick_head" : "heat.wrought.take.pick_head");
    }

    /** The widest a tooltip of this mod's items is drawn, in screen pixels at the interface's scale: longer lines wrap. */
    static final int TOOLTIP_WIDTH = 210;

    /**
     * Wraps the long lines of this mod's tooltips. Unwrapped, a record line is wider than half a small window, and the
     * tooltip of an item in the right-hand columns ran off the screen's edge (handoff cold play, 25 Dec).
     */
    private static void onTooltipWidth(net.neoforged.neoforge.client.event.RenderTooltipEvent.GatherComponents event) {
        ItemStack stack = event.getItemStack();
        if (stack.isEmpty() || !wrought.Wrought.MODID.equals(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace())) return;
        int max = event.getMaxWidth();
        event.setMaxWidth(max > 0 ? Math.min(max, TOOLTIP_WIDTH) : TOOLTIP_WIDTH);
    }

    /** Whether the piece last read lies in a lit forge: its readout then names its surface, sparks or burning. */
    private static boolean readInFire;

    /** The piece the player is looking at or carrying in tongs; empty if there is none. */
    private static ItemStack readPiece(Minecraft mc) {
        readInFire = false;
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            var be = mc.level.getBlockEntity(hit.getBlockPos());
            if (be instanceof PieceBlockEntity piece && piece.hasPiece()) return piece.piece();
            // The forge keeps its piece's heat itself, so the piece is read with the heat the fire has given it by now.
            if (be instanceof ForgeBlockEntity forge && forge.hasPiece()) {
                readInFire = forge.lit();
                ItemStack inFire = forge.piece().copy();
                Pieces.setTemp(inFire, forge.pieceTemp(mc.level.getGameTime()), mc.level.getGameTime());
                return inFire;
            }
        }
        ItemStack main = mc.player.getMainHandItem();
        return main.is(SmithContent.TONGS.get()) ? TongsItem.held(main) : ItemStack.EMPTY;
    }

    /**
     * The readout for a piece: its heat. Once a workpiece has a pattern it counts the heats, since each one costs a
     * little: "Orange heat, heat 3." Once it meets the pattern it says where it stands: "Orange heat, heat 3. Sound, 1
     * square empty." A piece that has had no heat yet has no count.
     */
    static Component readout(ItemStack stack, long now) {
        double temp = Pieces.temp(stack, now);
        Component heat = heatText(temp);
        // One piece in the fire names its surface after its heat (spec 20.5): a loss is never silent. A pile keeps its own line.
        if (readInFire && Pieces.isWorkpiece(stack) && !Stocks.isLoose(stack) && temp >= ForgeBlockEntity.sparksC(stack))
            return Component.translatable("heat.wrought.with", heat, Component.translatable(temp >= ForgeBlockEntity.burnC(stack) ? "smith.wrought.forge.surface.burning" : "smith.wrought.forge.surface.sparks"));
        if (Stocks.isLoose(stack)) {
            // A loose pile: cold, what it would be when welded; hot, how many of its pieces glisten.
            List<AnvilRule.Stock> pile = Stocks.pile(stack);
            return temp < Heat.TOO_HOT_C ? MetalText.pileLine(pile) : Component.translatable("heat.wrought.with", heat, Piling.surfaceLine(pile, temp));
        }
        Piece p = Pieces.isWorkpiece(stack) ? Pieces.view(stack) : null;
        // A bloom says how much slag is left (spec 19.3): "White heat. Slag: 12 left, rings true at 3."
        if (p != null && p.isBloom()) return Component.translatable("heat.wrought.with", heat, BlowFeedback.slagLine(p));
        if (p == null || p.pattern == null) return heat;
        // Bar stock: its heat and the bar line. "Orange heat. Bars: 1 full. Next: 13 of 16. Over: 66."
        if (p.pattern == Pattern.BARS) return p.isBloom() ? heat : Component.translatable("heat.wrought.with", heat, BlowFeedback.barLine(p));
        if (p.heats > 0) heat = Component.translatable("heat.wrought.counted", heat, p.heats);
        if (p.grade == null) return p.heats > 0 ? Component.translatable("heat.wrought.sentence", heat) : heat;
        return Component.translatable("heat.wrought.graded", heat, BlowFeedback.standing(p));
    }

    private static void onTickEnd(ClientTickEvent.Post event) {
        attackPresses = usePresses = 0;
        useWasFresh = false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        long now = mc.level.getGameTime();
        // A metal set on the anvil for the first time is named before anything else is read.
        Component metal = BloomeryClient.metalLine(now);
        if (metal != null) {
            mc.gui.hud.setOverlayMessage(metal, false);
            readoutShown = true;
            return;
        }
        if (now - serverMessageAt < HOLD_TICKS && now >= serverMessageAt) return;
        // A finished head in the tongs has no heat worth reading: the line says how to take it, for as long as it is there.
        Component hint = takeHint(mc);
        ItemStack read = hint != null ? ItemStack.EMPTY : readPiece(mc);
        if (hint != null || !read.isEmpty()) {
            mc.gui.hud.setOverlayMessage(hint != null ? hint : readout(read, now), false);
            readoutShown = true;
        } else if (readoutShown) {
            mc.gui.hud.setOverlayMessage(Component.empty(), false);
            readoutShown = false;
        }
    }

    // ---- tooltips ----

    /**
     * A piece's tooltip: what its metal is worth, its heat if it is warm, and for a head or a pick the record of its
     * forging, such as "Fine forging, bright finish: 2 heats, 25 blows, 92 of 98 metal kept", with "Cracked" if it was. A
     * piece still being worked shows its heats and blows so far. Carbon and hardness are behind Shift. Tongs name what
     * they hold.
     */
    private static void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        List<Component> add = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        // Each tool says in one line what it is for (spec 18.3); the hammer, its two blows.
        String tool = stack.is(SmithContent.TONGS.get()) ? "tongs" : stack.is(SmithContent.PUNCH.get()) ? "punch" : stack.is(SmithContent.PICK_HEAD_PATTERN.get()) ? "pick_head_pattern"
                : stack.is(SmithContent.BAR_PATTERN.get()) ? "bar_pattern" : stack.is(SmithContent.ROUGH_PICK_HEAD.get()) ? "rough_pick_head" : null;
        if (tool != null) add.add(Component.translatable("tooltip.wrought.tool." + tool).withStyle(ChatFormatting.GRAY));
        // The handling that exists is told (spec 21.5): how the tongs lay a piece down and stow it.
        if (stack.is(SmithContent.TONGS.get())) {
            add.add(Component.translatable("tooltip.wrought.tool.tongs.lay").withStyle(ChatFormatting.GRAY));
            add.add(Component.translatable("tooltip.wrought.tool.tongs.stow").withStyle(ChatFormatting.GRAY));
        }
        if (stack.getItem() instanceof wrought.smith.HammerItem) {
            add.add(Component.translatable("tooltip.wrought.tool.hammer.face").withStyle(ChatFormatting.GRAY));
            add.add(Component.translatable("tooltip.wrought.tool.hammer.peen").withStyle(ChatFormatting.GRAY));
        }
        if (stack.is(SmithContent.TONGS.get())) {
            ItemStack held = TongsItem.held(stack);
            if (held.isEmpty()) {
                event.getToolTip().addAll(Math.min(1, event.getToolTip().size()), add);
                return;
            }
            add.add(Component.translatable("tooltip.wrought.tongs.holding", held.getHoverName()).withStyle(ChatFormatting.GRAY));
            // A loose pile in the tongs says what it would be when welded, as it does on the anvil.
            if (Stocks.isLoose(held)) pileLines(add, Stocks.pile(held));
            if (mc.level != null) add.add(heatText(Pieces.temp(held, mc.level.getGameTime())).copy().withStyle(ChatFormatting.GOLD));
        } else {
            if (Stocks.isStock(stack)) {
                // A bar or an offcut: "Offcut: 58. A bar is 32.", the makeup, what a fine pick from it is worth, how it forges.
                Makeup m = Stocks.makeup(stack);
                if (Stocks.isOffcut(stack))
                    add.add(Component.translatable("tooltip.wrought.offcut", Stocks.read(stack).units(), AnvilRule.BAR_UNITS).withStyle(ChatFormatting.GRAY));
                add.add(Component.translatable("tooltip.wrought.sentence", MetalText.makeup(m)).withStyle(ChatFormatting.GRAY));
                add.add(MetalText.stockWorth(m).withStyle(ChatFormatting.GRAY));
                for (String key : MetalText.behaviourKeys(m)) add.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
                List<Component> tip = event.getToolTip();
                tip.addAll(Math.min(1, tip.size()), add);
                return;
            }
            if (Stocks.isLoose(stack)) {
                // A loose pile: what it would be when welded, and how hard the weld is.
                List<AnvilRule.Stock> pile = Stocks.pile(stack);
                pileLines(add, pile);
                double temp = mc.level == null ? Heat.AIR_C : Pieces.temp(stack, mc.level.getGameTime());
                if (temp >= Heat.TOO_HOT_C) add.add(heatText(temp).copy().withStyle(ChatFormatting.GOLD));
                List<Component> tip = event.getToolTip();
                tip.addAll(Math.min(1, tip.size()), add);
                return;
            }
            Piece piece = Pieces.isPiece(stack) || stack.is(SmithContent.FORGED_PICK.get()) ? Pieces.view(stack) : null;
            if (piece == null) {
                event.getToolTip().addAll(Math.min(1, event.getToolTip().size()), add);
                return;
            }
            MetalRecord metal = Pieces.metal(stack);
            Makeup m = metal.makeup();
            BurnNumbers k = OrePieces.burn();
            MetalWorth.Level level = WorthRule.level(m);
            boolean bloom = Pieces.isWorkpiece(stack) && piece.isBloom();
            // What it will make, before any effort is spent on it: "Mines like iron. A fine pick: about 433 uses, speed 6.2."
            // A bloom too small for a pick head is promised no pick: it shows only its mining level.
            if (bloom && piece.g.metal() < k.pickLeast)
                add.add(Component.translatable("tooltip.wrought.mines_like", MetalText.level(level)).withStyle(ChatFormatting.GRAY));
            else if (Pieces.isWorkpiece(stack))
                add.add(Component.translatable("tooltip.wrought.worth", MetalText.worth(m), MetalText.speed(WorthRule.speedTenths(m)))
                        .withStyle(ChatFormatting.GRAY));
            // An unfinished head says how far it is from one, under its worth (spec 18.5): "26 of 32. Rough from 28."
            if (Pieces.isWorkpiece(stack) && piece.pattern != null && piece.pattern != Pattern.BARS)
                add.add(wrought.smith.BlowFeedback.countStanding(piece).copy().withStyle(ChatFormatting.GRAY));
            if (bloom) {
                int units = piece.g.metal();
                // "Enough for 4 bars.": under the pick's worth, from two bars.
                int bars = AnvilRule.barsPromised(units);
                if (bars >= 2) add.add(Component.translatable("tooltip.wrought.bloom.bars", bars).withStyle(ChatFormatting.GRAY));
                add.add(Component.translatable(units >= k.pickMark ? "tooltip.wrought.bloom.enough" : units >= k.pickLeast ? "tooltip.wrought.bloom.barely"
                        : "tooltip.wrought.bloom.too_little").withStyle(ChatFormatting.GRAY));
                if (Pieces.slaggy(stack)) add.add(Component.translatable("tooltip.wrought.bloom.slaggy").withStyle(ChatFormatting.GRAY));
                if (WorthRule.carbonLabel(m) == MetalWorth.Label.BRITTLE_STEEL)
                    add.add(Component.translatable("tooltip.wrought.bloom.brittle").withStyle(ChatFormatting.GRAY));
            }
            // How it forges: where it crumbles and where it is too stiff to move.
            for (String key : MetalText.behaviourKeys(m)) add.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
            List<Component> behindShift = new ArrayList<>();
            if (event.getFlags().hasShiftDown()) {
                // "Carbon 0.36%, phosphorus 0.06%. Hardness 173 HV: mines like diamond from 700. Iron 96. Slag 22."
                int hv = WorthRule.halfUp(WorthRule.hardness(m));
                MutableComponent make;
                if (level == MetalWorth.Level.DIAMOND) make = Component.translatable("tooltip.wrought.makeup_hardness", MetalText.makeup(m), hv);
                else {
                    MetalWorth.Level next = MetalWorth.Level.values()[level.ordinal() + 1];
                    make = Component.translatable("tooltip.wrought.makeup_hardness.next", MetalText.makeup(m), hv, MetalText.level(next),
                            WorthRule.halfUp(WorthRule.hardnessFor(next)));
                }
                if (bloom) make.append(" ").append(Component.translatable("tooltip.wrought.iron_slag", piece.g.metal(), piece.g.slagTotal()));
                behindShift.add(make.withStyle(ChatFormatting.DARK_GRAY));
            }
            Component heats = count("tooltip.wrought.heats", piece.heats), blows = count("tooltip.wrought.blows", piece.blows);
            if (Pieces.isWorkpiece(stack)) {
                if (piece.blows > 0 || piece.heats > 0) add.add(Component.translatable("tooltip.wrought.so_far", heats, blows).withStyle(ChatFormatting.GRAY));
                // The skin's slope shown as it goes (spec 7.1): "3 heats. Each heat costs the tool about 2%."
                if (!Stocks.isLoose(stack)) add.add(wrought.smith.MetalText.heatCost(piece.heats).withStyle(ChatFormatting.GRAY));
            } else if (piece.grade != null) {
                Workpiece record = Pieces.record(stack);
                // "Fine forging, bright finish: ...". A plain finish adds no word.
                String key = switch (Finish.of(piece)) {
                    case BRIGHT -> "tooltip.wrought.record.bright";
                    case SCALED -> "tooltip.wrought.record.scaled";
                    case PLAIN -> "tooltip.wrought.record";
                };
                add.add(Component.translatable(key, Component.translatable("smith.wrought.grade." + piece.grade.id()), heats, blows,
                        record.kept(), Math.max(record.metal0(), record.kept())).withStyle(ChatFormatting.GRAY));
                // What it is worth: the pick's own durability, or what the tables say this head will make.
                int uses = Pieces.isHead(stack) ? Pieces.durability(stack) : stack.getMaxDamage();
                if (uses > 0) add.add(Component.translatable("tooltip.wrought.uses", uses).withStyle(ChatFormatting.GRAY));
                add.add(Component.translatable("tooltip.wrought.mines_like", MetalText.level(level)).withStyle(ChatFormatting.GRAY));
            }
            add.addAll(behindShift);
            if (piece.crack) add.add(Component.translatable("tooltip.wrought.cracked").withStyle(ChatFormatting.RED));
            double temp = mc.level == null ? Heat.AIR_C : Pieces.temp(stack, mc.level.getGameTime());
            if (temp >= Heat.TOO_HOT_C) add.add(heatText(temp).copy().withStyle(ChatFormatting.GOLD));
        }
        List<Component> tip = event.getToolTip();
        tip.addAll(Math.min(1, tip.size()), add);
    }

    /** A loose pile's lines: its pieces, what it would be when welded and what a fine pick from that is worth, its makeup, how it forges, and its weld line. */
    private static void pileLines(List<Component> add, List<AnvilRule.Stock> pile) {
        Makeup m = AnvilRule.pileMakeup(pile);
        add.add(Component.translatable("tooltip.wrought.pile", pile.size(), AnvilRule.pileUnits(pile)).withStyle(ChatFormatting.GRAY));
        add.add(Component.translatable("stock.wrought.line", MetalText.capital(MetalText.label(m)), MetalText.stockWorth(m)).withStyle(ChatFormatting.GRAY));
        add.add(Component.translatable("tooltip.wrought.sentence", MetalText.makeup(m)).withStyle(ChatFormatting.GRAY));
        for (String key : MetalText.behaviourKeys(m)) add.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        add.add(Component.translatable("smith.wrought.weld." + AnvilRule.weldLine(pile).id()).withStyle(ChatFormatting.GRAY));
    }

    /** "1 heat", "3 heats". */
    private static Component count(String key, int n) {
        return n == 1 ? Component.translatable(key + ".one") : Component.translatable(key + ".many", n);
    }
}

package wrought.client;

import com.mojang.math.Quadrant;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import wrought.Wrought;
import wrought.smith.ForgedShape;
import wrought.smith.SmithContent;
import wrought.smith.Workpiece;
import wrought.smith.rule.Finish;
import wrought.smith.rule.Grid;
import wrought.smith.rule.Pattern;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.item.CuboidItemModelWrapper;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemModels;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.ModelRenderProperties;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.cuboid.CuboidFace;
import net.minecraft.client.resources.model.cuboid.FaceBakery;
import net.minecraft.client.resources.model.cuboid.ItemTransforms;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.model.ExtraFaceData;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The item model {@code wrought:forged}: a head, or a pick with its handle, drawn from the stack's own kept grid, so
 * every one shows how it was forged. It is an ordinary flat item 1 pixel thick, like {@code item/generated}, so it
 * works wherever items are drawn: the inventory, both hands, item frames and on the ground. Each shape is built once
 * and kept; a stack with no grid, or with no metal in its grid, shows the {@code fallback} model.
 * <p>
 * Placeholder layout and colours, for Visual to decide: grid column c is picture column c + 2 and grid row r is
 * picture row r; the handle is as wide as the eyes and runs from them down to the picture's last row, behind the head.
 * In a hand the same picture is turned to lie where a vanilla tool lies, so the vanilla hand poses fit it.
 */
public class ForgedItemModel implements ItemModel {
    public static final Identifier ID = Identifier.fromNamespaceAndPath(Wrought.MODID, "forged");
    /** A plain white sprite on the item atlas; every pixel of the picture is this sprite in its own colour. */
    private static final Material BLANK = new Material(Identifier.fromNamespaceAndPath(Wrought.MODID, "item/forged_blank"));
    /** How many shapes are kept; the least recently drawn is dropped first. */
    static final int KEPT_SHAPES = 128;
    /** Shapes built since the game started, for checking that pictures are built once and kept. */
    public static final AtomicInteger BUILT = new AtomicInteger();

    static final int SIZE = 16, COLUMN_OFFSET = 2;
    /** Where a vanilla pickaxe's head crosses its handle, in pixels from the picture's left and from its bottom. */
    static final float VANILLA_HEAD_X = 11.5f, VANILLA_HEAD_Y = 11f;
    static final int METAL_BRIGHT = 0xB4B8C2, METAL_PLAIN = 0x8E8E96, METAL_SCALED = 0x706D73, HANDLE = 0x6E5230;
    /** The dark line round the head, so its outline, notches and holes show at the size of a slot. */
    static final int EDGE = 0xFF26222A;
    /** No part of a colour goes above this, so a bright head with a lump on it is still not a white blob. */
    static final int BRIGHTEST = 0xD4;
    static final float ROUGH_SHADE = 0.6f, THIN_SHADE = 0.72f, HEAVY_SHADE = 1.18f, FLECK_SHADE = 0.45f;

    private final Unbaked unbaked;
    private final ModelBaker.Interner interner;
    private final BakedQuad.MaterialInfo material;
    private final ModelRenderProperties properties;
    private final Matrix4fc transformation;
    private final ItemModel fallback;
    /** Rebuilt with the model on every resource reload, so nothing stale outlives one. */
    private final Map<Look, Built> shapes = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Look, Built> eldest) {
            return size() > KEPT_SHAPES;
        }
    };

    private ForgedItemModel(Unbaked unbaked, BakingContext context, Matrix4fc transformation) {
        this.unbaked = unbaked;
        this.transformation = transformation;
        ModelBaker baker = context.blockModelBaker();
        this.interner = baker.interner();
        Material.Baked blank = baker.materials().get(BLANK, () -> ID.toString());
        this.material = interner.materialInfo(BakedQuad.MaterialInfo.of(blank, com.mojang.blaze3d.platform.Transparency.NONE, -1, null, 0, true));
        ItemTransforms transforms = baker.getModel(unbaked.transforms).getTopTransforms();
        this.properties = new ModelRenderProperties(false, blank, transforms);
        this.fallback = unbaked.fallback.bake(context, transformation);
    }

    @Override
    public void update(ItemStackRenderState output, ItemStack stack, ItemModelResolver resolver, ItemDisplayContext displayContext, @Nullable ClientLevel level,
            @Nullable ItemOwner owner, int seed) {
        Workpiece record = stack.get(SmithContent.WORKPIECE.get());
        // No grid, or a grid with no metal in it: the plain sprite, never an item that cannot be seen.
        ForgedShape shape = record == null ? null : record.shape();
        if (shape == null || shape.empty()) {
            fallback.update(output, stack, resolver, displayContext, level, owner, seed);
            return;
        }
        Built built;
        Look look = new Look(shape, wrought.bloomery.rule.BurnNumbers.halfUp(wrought.smith.rule.MetalWorth.hardness(record.metal().carbon(), wrought.ore.OrePieces.burn())));
        synchronized (shapes) {
            built = shapes.get(look);
            if (built == null) shapes.put(look, built = build(shape, look.tint()));
        }
        ItemModel model = inHand(displayContext) ? built.held : built.flat;
        // The built model names itself as the picture's identity, so two shapes never share one cached icon.
        model.update(output, stack, resolver, displayContext, level, owner, seed);
    }

    private static int shade(int rgb, float f) {
        int r = Math.min(BRIGHTEST, (int) ((rgb >> 16 & 255) * f)), g = Math.min(BRIGHTEST, (int) ((rgb >> 8 & 255) * f)), b = Math.min(BRIGHTEST, (int) ((rgb & 255) * f));
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** What one picture is drawn from: the shape, and its metal's hardness in whole HV, which sets its tint. */
    private record Look(ForgedShape shape, int tint) {}

    /** The hardness at which the tint ramp starts, and the HV that make one step of it. */
    static final int TINT_FROM_HV = 100, TINT_STEP_HV = 100;

    /**
     * The metal's colour by its hardness, on a smooth ramp: a little darker and bluer the harder it is. The ramp's
     * colours are placeholders for Visual.
     */
    static int tinted(int rgb, int hv) {
        double steps = Math.max(0.0, (hv - TINT_FROM_HV) / (double) TINT_STEP_HV);
        int r = (int) Math.round((rgb >> 16 & 255) * Math.pow(0.86, steps)), g = (int) Math.round((rgb >> 8 & 255) * Math.pow(0.91, steps));
        int b = (int) Math.round((rgb & 255) * Math.pow(0.99, steps));
        return r << 16 | g << 8 | b;
    }

    static int[] picture(ForgedShape shape, boolean handle, boolean rough) {
        return picture(shape, handle, rough, TINT_FROM_HV);
    }

    /** The 16 by 16 picture, row 0 at the top: ARGB, 0 where nothing is drawn. */
    static int[] picture(ForgedShape shape, boolean handle, boolean rough, int tint) {
        int[] picture = new int[SIZE * SIZE];
        Pattern pattern = Pattern.byName(shape.pattern());
        if (handle && pattern != null)
            for (int y = 0; y < Grid.H; y++)
                for (int x = 0; x < Grid.W; x++)
                    if (pattern.mark(x, y) == 'E') for (int row = y; row < SIZE; row++) picture[row * SIZE + x + COLUMN_OFFSET] = 0xFF000000 | HANDLE;
        int metal = tinted(shape.finish() == Finish.BRIGHT ? METAL_BRIGHT : shape.finish() == Finish.SCALED ? METAL_SCALED : METAL_PLAIN, tint);
        for (int y = 0; y < Grid.H; y++)
            for (int x = 0; x < Grid.W; x++) {
                int look = shape.look(x, y);
                if (look == ForgedShape.NOTCH) continue;
                float f = look == ForgedShape.THIN ? THIN_SHADE : look == ForgedShape.HEAVY ? HEAVY_SHADE : 1f;
                if (rough) f *= ROUGH_SHADE;
                // Fire scale: dark flecks, always on the same squares.
                if (shape.finish() == Finish.SCALED && Math.floorMod(x * 7 + y * 13, 5) == 0) f *= FLECK_SHADE;
                picture[y * SIZE + x + COLUMN_OFFSET] = shade(metal, f);
            }
        // The dark line: every empty pixel next to a head pixel, the handle left as it is.
        int[] edged = picture.clone();
        for (int y = 0; y < Grid.H; y++)
            for (int x = 0; x < Grid.W; x++) {
                if (shape.look(x, y) == ForgedShape.NOTCH) continue;
                for (int[] d : NEIGHBOURS) {
                    int px = x + COLUMN_OFFSET + d[0], row = y + d[1];
                    if (px >= 0 && px < SIZE && row >= 0 && row < SIZE && picture[row * SIZE + px] == 0) edged[row * SIZE + px] = EDGE;
                }
            }
        return edged;
    }

    private static final int[][] NEIGHBOURS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private static int at(int[] picture, int x, int row) {
        return x < 0 || x >= SIZE || row < 0 || row >= SIZE ? 0 : picture[row * SIZE + x];
    }

    /**
     * One shape's picture, twice: as it lies flat (the inventory, an item frame, the ground) and as it is held. The two
     * share their quads and differ only in how they are placed.
     */
    private record Built(ItemModel flat, ItemModel held) {}

    private static boolean inHand(ItemDisplayContext context) {
        return context == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND || context == ItemDisplayContext.FIRST_PERSON_LEFT_HAND
                || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND || context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
    }

    /**
     * Where the held picture is put so that a hand holds the tool as it holds a vanilla one. The vanilla hand poses
     * are made for a tool drawn on the slant, handle to the bottom left and head to the top right, with the head crossing
     * the handle at pixel (11.5, 11). The forged picture stands upright, so in the hand it is turned an eighth of a
     * turn about its eyes, and its eyes are put on that pixel. Null if the pattern has no eyes to hold it by.
     */
    private @Nullable Matrix4fc heldPlace(@Nullable Pattern pattern) {
        if (pattern == null) return null;
        float x = 0, y = 0;
        int eyes = 0;
        for (int gy = 0; gy < Grid.H; gy++)
            for (int gx = 0; gx < Grid.W; gx++)
                if (pattern.mark(gx, gy) == 'E') {
                    x += gx + COLUMN_OFFSET + 0.5f;
                    y += SIZE - (gy + 0.5f);
                    eyes++;
                }
        if (eyes == 0) return null;
        return new Matrix4f(transformation).translate(VANILLA_HEAD_X / SIZE, VANILLA_HEAD_Y / SIZE, 0).rotateZ((float) Math.toRadians(-45))
                .translate(-x / eyes / SIZE, -y / eyes / SIZE, 0);
    }

    private Built build(ForgedShape shape, int tint) {
        BUILT.incrementAndGet();
        int[] picture = picture(shape, unbaked.handle, unbaked.rough, tint);
        QuadCollection.Builder quads = new QuadCollection.Builder();
        for (int row = 0; row < SIZE; row++) {
            // The picture's row 0 is the top of the item.
            float y0 = SIZE - 1 - row, y1 = SIZE - row;
            for (int x = 0; x < SIZE; x++) {
                int colour = at(picture, x, row);
                if (colour == 0) continue;
                // Front and back: one quad for each run of one colour.
                if (at(picture, x - 1, row) != colour) {
                    int end = x;
                    while (at(picture, end + 1, row) == colour) end++;
                    face(quads, x, y0, end + 1, y1, Direction.SOUTH, colour);
                    face(quads, x, y0, end + 1, y1, Direction.NORTH, colour);
                }
                // An edge wherever the picture ends.
                if (at(picture, x - 1, row) == 0) face(quads, x, y0, x + 1, y1, Direction.WEST, colour);
                if (at(picture, x + 1, row) == 0) face(quads, x, y0, x + 1, y1, Direction.EAST, colour);
                if (at(picture, x, row - 1) == 0) face(quads, x, y0, x + 1, y1, Direction.UP, colour);
                if (at(picture, x, row + 1) == 0) face(quads, x, y0, x + 1, y1, Direction.DOWN, colour);
            }
        }
        QuadCollection built = quads.build();
        ItemModel flat = new CuboidItemModelWrapper(List.of(), built, properties, transformation);
        Matrix4fc place = unbaked.handle ? heldPlace(Pattern.byName(shape.pattern())) : null;
        return new Built(flat, place == null ? flat : new CuboidItemModelWrapper(List.of(), built, properties, place));
    }

    /** One face of a box 1 pixel thick about the middle of the item, as {@code item/generated} has it. */
    private void face(QuadCollection.Builder quads, float x0, float y0, float x1, float y1, Direction facing, int colour) {
        quads.addUnculledFace(FaceBakery.bakeQuad(interner, new Vector3f(x0, y0, 7.5f), new Vector3f(x1, y1, 8.5f), new CuboidFace.UVs(0, 0, 16, 16), Quadrant.R0,
                material, facing, BlockModelRotation.IDENTITY, null, new ExtraFaceData(colour, 0, true)));
    }

    /**
     * @param handle     whether the handle is drawn (the pick) or not (a head)
     * @param rough      whether the head is still rough from the fire, drawn darker
     * @param transforms the model whose display transforms are used, such as {@code minecraft:item/handheld}
     * @param fallback   what a stack with no grid shows
     */
    public record Unbaked(boolean handle, boolean rough, Identifier transforms, ItemModel.Unbaked fallback) implements ItemModel.Unbaked {
        public static final MapCodec<Unbaked> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.BOOL.optionalFieldOf("handle", false).forGetter(Unbaked::handle),
                Codec.BOOL.optionalFieldOf("rough", false).forGetter(Unbaked::rough),
                Identifier.CODEC.optionalFieldOf("transforms", Identifier.withDefaultNamespace("item/generated")).forGetter(Unbaked::transforms),
                ItemModels.CODEC.fieldOf("fallback").forGetter(Unbaked::fallback)
        ).apply(i, Unbaked::new));

        @Override
        public MapCodec<Unbaked> type() {
            return MAP_CODEC;
        }

        @Override
        public ItemModel bake(BakingContext context, Matrix4fc transformation) {
            return new ForgedItemModel(this, context, transformation);
        }

        @Override
        public void resolveDependencies(Resolver resolver) {
            resolver.markDependency(transforms);
            fallback.resolveDependencies(resolver);
        }
    }
}

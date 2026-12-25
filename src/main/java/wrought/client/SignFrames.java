package wrought.client;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import wrought.Wrought;

/**
 * The drawn frames of the furnace's signs: {@code textures/sign/<name>_<n>.png}, n from 0, or one still
 * {@code textures/sign/<name>.png}. Frames are found by looking, so art can be added or taken away without touching
 * code; a sign with no frames is drawn the plain way by {@link HearthRenderer}. Forgotten on every resource reload.
 */
final class SignFrames {
    private SignFrames() {}

    /** No animation has more frames than this. */
    static final int MOST = 16;
    private static final RenderType[] NONE = {};
    private static final Map<String, RenderType[]> FOUND = new ConcurrentHashMap<>();

    static void clear() {
        FOUND.clear();
    }

    /** The frames of a sign, in order; empty when it has none. */
    static RenderType[] of(String name) {
        return FOUND.computeIfAbsent(name, SignFrames::find);
    }

    /** The frame to show at a time in ticks, each frame held for {@code ticksPerFrame}; null when the sign has no frames. */
    static RenderType at(String name, float time, float ticksPerFrame) {
        RenderType[] frames = of(name);
        if (frames.length == 0) return null;
        return frames[Math.floorMod((int) Math.floor(time / ticksPerFrame), frames.length)];
    }

    private static RenderType[] find(String name) {
        ResourceManager resources = Minecraft.getInstance().getResourceManager();
        int n = 0;
        while (n < MOST && resources.getResource(Wrought.id("textures/sign/" + name + "_" + n + ".png")).isPresent()) n++;
        if (n == 0) {
            Identifier still = Wrought.id("textures/sign/" + name + ".png");
            return resources.getResource(still).isPresent() ? new RenderType[] {RenderTypes.entityCutout(still)} : NONE;
        }
        RenderType[] frames = new RenderType[n];
        for (int i = 0; i < n; i++) frames[i] = RenderTypes.entityCutout(Wrought.id("textures/sign/" + name + "_" + i + ".png"));
        return frames;
    }
}

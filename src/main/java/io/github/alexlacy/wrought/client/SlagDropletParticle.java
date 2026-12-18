package io.github.alexlacy.wrought.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;

/**
 * A droplet of slag squeezed out under the hammer: fat and white-yellow, brighter than the piece. It arcs away at the
 * speed the server gave it, falls, and where it lands it dies to a black bead that lies for about 5 seconds. Nothing
 * like the thin white sparks that rise from burning iron. Placeholder look.
 */
public class SlagDropletParticle extends SingleQuadParticle {
    /** How long a bead lies where it fell, in ticks, give or take a second. */
    static final int BEAD_TICKS = 100;
    private boolean bead;
    private final float size;

    SlagDropletParticle(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, TextureAtlasSprite sprite) {
        super(level, x, y, z, sprite);
        this.xd = xd;
        this.yd = yd;
        this.zd = zd;
        gravity = 1.0f;
        friction = 0.99f;
        setSize(0.03f, 0.03f);
        // About a square of the grid across.
        size = 0.022f + random.nextFloat() * 0.008f;
        quadSize = size;
        // In flight for 3 seconds at most: one that never lands is not left hanging.
        lifetime = 60;
        setColor(1.0f, 0.93f, 0.55f);
    }

    @Override
    public void tick() {
        if (bead) {
            xo = x;
            yo = y;
            zo = z;
            if (age++ >= lifetime) remove();
            return;
        }
        super.tick();
        if (removed) return;
        if (onGround) {
            bead = true;
            xd = yd = zd = 0;
            quadSize = size * 0.6f;
            // The quad is centred on the particle: lift the bead so that it lies on what it hit, not half inside it.
            setPos(x, y + quadSize, z);
            xo = x;
            yo = y;
            zo = z;
            setColor(0.07f, 0.06f, 0.06f);
            lifetime = age + BEAD_TICKS + random.nextInt(21) - 10;
        } else {
            // It dulls a little as it flies: white-yellow to orange.
            float cool = Math.min(1f, age / 14f);
            setColor(1.0f, 0.93f - 0.33f * cool, 0.55f - 0.4f * cool);
        }
    }

    @Override
    public SingleQuadParticle.Layer getLayer() {
        return SingleQuadParticle.Layer.OPAQUE;
    }

    @Override
    public int getLightCoords(float a) {
        return bead ? super.getLightCoords(a) : LightCoordsUtil.FULL_BRIGHT;
    }

    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprite;

        public Provider(SpriteSet sprite) {
            this.sprite = sprite;
        }

        @Override
        public Particle createParticle(SimpleParticleType options, ClientLevel level, double x, double y, double z, double xAux, double yAux, double zAux, RandomSource random) {
            return new SlagDropletParticle(level, x, y, z, xAux, yAux, zAux, sprite.get(random));
        }
    }
}

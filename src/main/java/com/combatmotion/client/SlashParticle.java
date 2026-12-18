package com.combatmotion.client;

import com.combatmotion.CombatMotion;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;

/**
 * A crescent slash laid along the swing instead of vanilla's camera-facing sweep, so its direction
 * matches the motion from every viewpoint. Drawn as two back-to-back quads: the attacker side uses the
 * sprite as drawn, the far side uses the mirrored sprite, which is what a real thin arc looks like from behind.
 */
final class SlashParticle extends SingleQuadParticle {
    static final int FRAMES = 6;
    private static final int LIFETIME = 6;
    private final TextureAtlasSprite[] frames;
    private final Quaternionf orientation;

    private SlashParticle(ClientLevel level, Vec3 at, TextureAtlasSprite[] frames, Quaternionf orientation, float halfSize) {
        super(level, at.x, at.y, at.z, frames[0]);
        this.frames = frames;
        this.orientation = orientation;
        this.lifetime = LIFETIME;
        this.hasPhysics = false;
        this.quadSize = halfSize;
        this.rCol = this.gCol = this.bCol = 1;
    }

    /**
     * @param centre    middle of the crescent
     * @param right     direction the sprite's left-to-right should run along (normalised)
     * @param up        direction the crescent bulges towards (normalised, perpendicular to right)
     * @param halfSize  half the crescent width in blocks
     */
    static void spawn(Vec3 centre, Vec3 right, Vec3 up, float halfSize) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 normal = right.cross(up).normalize();
        // Front quad: faces the attacker. Back quad: turned around, mirrored sprite.
        Quaternionf front = basis(right, up, normal);
        Quaternionf back = basis(right.scale(-1), up, normal.scale(-1));
        mc.particleEngine.add(new SlashParticle(mc.level, centre.add(normal.scale(0.01)), sprites("r_"), front, halfSize));
        mc.particleEngine.add(new SlashParticle(mc.level, centre.add(normal.scale(-0.01)), sprites("l_"), back, halfSize));
    }

    /**
     * Lays the crescent on the circle the blade tip travels: centred on {@code pivot} (the shoulder),
     * starting in direction {@code from} and ending in direction {@code to} (both from the pivot).
     * The sprite's arc runs around a circle whose centre sits 18/32 of the half size below the sprite
     * centre, with a mid radius of about 0.77 half sizes; the arc spans about 144 degrees.
     */
    static void spawnArc(Vec3 pivot, Vec3 from, Vec3 to, double radius) {
        Vec3 a = from.normalize();
        Vec3 b = to.normalize();
        Vec3 mid = a.add(b).normalize();
        Vec3 chord = b.subtract(a);
        Vec3 travel = chord.subtract(mid.scale(chord.dot(mid))).normalize();
        float halfSize = (float) (radius / 0.77);
        Vec3 centre = pivot.add(mid.scale(halfSize * 18.0 / 32.0));
        spawn(centre, travel, mid, halfSize);
    }

    private static Quaternionf basis(Vec3 x, Vec3 y, Vec3 z) {
        Matrix3f m = new Matrix3f(
                (float) x.x, (float) x.y, (float) x.z,
                (float) y.x, (float) y.y, (float) y.z,
                (float) z.x, (float) z.y, (float) z.z);
        return new Quaternionf().setFromNormalized(m);
    }

    private static TextureAtlasSprite[] sprites(String prefix) {
        var atlas = Minecraft.getInstance().getAtlasManager();
        TextureAtlasSprite[] out = new TextureAtlasSprite[FRAMES];
        for (int i = 0; i < FRAMES; i++) {
            out[i] = atlas.get(new SpriteId(TextureAtlas.LOCATION_PARTICLES, CombatMotion.id("slash/" + prefix + i)));
        }
        return out;
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        if (++age >= lifetime) remove();
    }

    @Override
    protected Layer getLayer() {
        return Layer.TRANSLUCENT;
    }

    @Override
    protected int getLightCoords(float partial) {
        return 0xF000F0;
    }

    @Override
    public void extract(QuadParticleRenderState state, Camera camera, float partial) {
        int frame = Math.min(FRAMES - 1, (int) ((age + partial) * FRAMES / lifetime));
        setSprite(frames[frame]);
        extractRotatedQuad(state, camera, orientation, partial);
    }
}

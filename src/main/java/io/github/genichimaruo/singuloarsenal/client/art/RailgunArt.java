package io.github.genichimaruo.singuloarsenal.client.art;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singuloarsenal.core.Rules;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The gunner android's folding railgun, part for part as Singulo draws it: the receiver, grip, stock, two rails with a glowing core,
 * three square coils, the sight and the muzzle. Each part sits on the back, in flight wrapped in light, or in the hands.
 *
 * <p>Gun pixels: +X toward the muzzle, +Y down (toward the grip), +Z outward when carried on the back.
 */
public final class RailgunArt {
    /** A box of the gun, its color, how it is painted, and the tick of the assembly at which it leaves the back. */
    private record Part(float x0, float y0, float z0, float x1, float y1, float z1, int rgb, int tone, int delay) {}

    /** Soft light fixed to a part. coil is which coil's pulse it follows, or -1 for none. */
    private record Halo(int anchor, float x0, float y0, float z0, float x1, float y1, float z1, int alpha, int coil) {}

    /** The gunner android's own accent: pale aqua. */
    public static final int ACCENT = 0x6EF0D2;
    private static final int WHITE = 0xE6EAF0, DARK = 0x363C4C, LIGHT = 0xCDD3DE;
    private static final int SOLID = 0, ACCENT_TONE = 1, HOT = 2, BAND = 3;
    /** Where the back clamps sit along the gun. The clamps stay on the back while the gun is out. */
    private static final float[] CLAMPS = {-2.6F, 4.5F};
    /** Ticks a part takes to fly between the back and the hands. */
    private static final float FLIGHT = 6;
    /** How far from the body's axis a flying part swings, so it goes round the torso and arms rather than through them. */
    private static final float CLEARANCE = 0.55F;
    /** First person: glowing ghosts drawn behind each flying part. */
    private static final int TRAIL = 3;
    /** First person: ticks a part flashes after it locks into place. */
    private static final float LOCK_FLASH = 4;
    /** Tick of the assembly at which the last part (the muzzle) locks into place. */
    public static final float LAST_LOCK = 9 + FLIGHT;
    /** The muzzle's tip in gun pixels. */
    public static final float MUZZLE_X = 9.1F;
    /** The grip's centre in gun pixels, the point that sits in the fist. */
    public static final float GRIP_X = -2.95F, GRIP_Y = 1.7F;
    /** Gun pixels to a grip frame: the muzzle (+X) along the grip's +Y, down (+Y) along +Z, outward (+Z) along +X. */
    public static final Quaternionf TO_HAND = new Quaternionf().rotationAxis(Mth.TWO_PI / 3, 0.57735F, 0.57735F, 0.57735F);

    private static final Part[] PARTS;
    private static final Halo[] HALOS;
    private static final int CORE, LENS;

    /** What the gun is doing. */
    public static final int STOWED = 0, ASSEMBLE = 1, HELD = 2, CHARGE = 3, FIRE = 4, STOW = 5;

    static {
        List<Part> parts = new ArrayList<>();
        // Joined parts overlap slightly: faces that coincide exactly flicker.
        // Receiver: a dark core under white armor plates, lit seams and cooling slots.
        parts.add(new Part(-4.6F, -1.05F, -0.95F, 1.4F, 1.05F, 0.95F, DARK, SOLID, 0));
        parts.add(new Part(-4.3F, -1.4F, -1.3F, 1.0F, 0.45F, 1.3F, WHITE, SOLID, 0));
        parts.add(new Part(-3.9F, 0.4F, -1.1F, 0.6F, 1.25F, 1.1F, LIGHT, SOLID, 0));
        parts.add(new Part(-3.6F, 0.5F, 1.05F, 0.3F, 0.7F, 1.2F, 0, ACCENT_TONE, 0));
        parts.add(new Part(-3.6F, 0.5F, -1.2F, 0.3F, 0.7F, -1.05F, 0, ACCENT_TONE, 0));
        for (int i = 0; i < 3; i++) {
            float x = -3.4F + i * 0.9F;
            parts.add(new Part(x, -0.95F, 1.25F, x + 0.45F, 0.05F, 1.38F, DARK, SOLID, 0));
            parts.add(new Part(x, -0.95F, -1.38F, x + 0.45F, 0.05F, -1.25F, DARK, SOLID, 0));
        }
        parts.add(new Part(-3.4F, 1.0F, -0.4F, -2.5F, 2.4F, 0.4F, DARK, SOLID, 0));             // grip
        // Stock: upper and lower bars and a butt plate, open between them.
        parts.add(new Part(-7.9F, -1.0F, -0.5F, -4.4F, -0.45F, 0.5F, LIGHT, SOLID, 2));
        parts.add(new Part(-7.8F, 0.45F, -0.4F, -4.4F, 0.95F, 0.4F, DARK, SOLID, 2));
        parts.add(new Part(-8.5F, -1.3F, -0.7F, -7.7F, 1.3F, 0.7F, DARK, SOLID, 2));
        parts.add(new Part(-8.6F, -0.9F, -0.3F, -8.4F, 0.9F, 0.3F, 0, ACCENT_TONE, 2));
        // Upper and lower rails, and the glowing core between them.
        parts.add(new Part(1.2F, -1.0F, -0.6F, 8.2F, -0.5F, 0.6F, DARK, SOLID, 3));
        parts.add(new Part(1.2F, 0.5F, -0.6F, 8.2F, 1.0F, 0.6F, DARK, SOLID, 3));
        CORE = parts.size();
        parts.add(new Part(1.5F, -0.3F, -0.3F, 8.1F, 0.3F, 0.3F, 0, HOT, 4));
        // Sight.
        parts.add(new Part(-2.9F, -2.0F, -0.45F, -0.3F, -1.35F, 0.45F, DARK, SOLID, 5));
        LENS = parts.size();
        parts.add(new Part(-0.35F, -1.9F, -0.3F, -0.2F, -1.5F, 0.3F, 0, HOT, 5));
        // Square coils round the barrel.
        int[] coils = new int[3];
        for (int i = 0; i < 3; i++) {
            float x0 = 2.3F + i * 1.85F, x1 = x0 + 0.85F;
            int d = 6 + i;
            coils[i] = parts.size();
            parts.add(new Part(x0, -1.5F, -1.05F, x1, -0.95F, 1.05F, WHITE, SOLID, d));
            parts.add(new Part(x0, 0.95F, -1.05F, x1, 1.5F, 1.05F, WHITE, SOLID, d));
            parts.add(new Part(x0, -1.0F, 0.55F, x1, 1.0F, 1.0F, WHITE, SOLID, d));
            parts.add(new Part(x0, -1.0F, -1.0F, x1, 1.0F, -0.55F, WHITE, SOLID, d));
            parts.add(new Part(x0 + 0.2F, -0.75F, 0.95F, x1 - 0.2F, 0.75F, 1.1F, 0, BAND + i, d));
            parts.add(new Part(x0 + 0.2F, -0.75F, -1.1F, x1 - 0.2F, 0.75F, -0.95F, 0, BAND + i, d));
        }
        // Muzzle: a slotted brake and a glowing mouth.
        parts.add(new Part(8.0F, -1.3F, -0.9F, 9.0F, 1.3F, 0.9F, DARK, SOLID, 9));
        parts.add(new Part(8.3F, -1.45F, -1.0F, 8.6F, 1.45F, 1.0F, LIGHT, SOLID, 9));
        int tip = parts.size();
        parts.add(new Part(8.9F, -0.45F, -0.45F, 9.1F, 0.45F, 0.45F, 0, HOT, 9));
        PARTS = parts.toArray(Part[]::new);
        HALOS = new Halo[]{
                new Halo(CORE, 1.55F, -0.42F, -0.5F, 7.95F, 0.42F, 0.5F, 130, -1),
                new Halo(coils[0], 2.25F, -1.6F, -1.15F, 3.2F, 1.6F, 1.15F, 90, 0),
                new Halo(coils[1], 4.1F, -1.6F, -1.15F, 5.05F, 1.6F, 1.15F, 90, 1),
                new Halo(coils[2], 5.95F, -1.6F, -1.15F, 6.9F, 1.6F, 1.15F, 90, 2),
                new Halo(tip, 8.95F, -0.7F, -0.7F, 9.4F, 0.7F, 0.7F, 150, -1),
        };
    }

    private RailgunArt() {}

    /** How far a part has come from the back to the hands (0 on the back, 1 in the hands). */
    private static float progress(int phase, float t, int delay) {
        return switch (phase) {
            case ASSEMBLE -> Mth.clamp((t - delay) / FLIGHT, 0, 1);
            case HELD, CHARGE, FIRE -> 1;
            case STOW -> 1 - Mth.clamp((t - (9 - delay) * 0.35F) / 4F, 0, 1);   // muzzle first; all home after about 7 ticks
            default -> 0;
        };
    }

    /** Whether any part is still out of the back for this phase and time. */
    public static boolean needsHands(int phase, float t) {
        return phase == ASSEMBLE || phase == HELD || phase == CHARGE || phase == FIRE || phase == STOW && t < Rules.RAIL_STOW;
    }

    /**
     * Draws the gun.
     *
     * @param base   the frame whose vertical axis the flying parts swing round (the body), or null in first person, where parts
     *               sweep in from over the shoulder trailing light and flash as they lock
     * @param back   the gun's frame folded on the back, in gun pixels; also where flying parts start from or return to (unused
     *               in first person)
     * @param hand   the gun's frame in the hands, in gun pixels, or null when the hands are not drawn
     * @param onBack whether the folded gun and its clamps are shown on the back
     * @param glow   how strongly the lights burn (lower when out of energy)
     */
    public static void draw(PoseStack pose, MultiBufferSource buffers, int light, Matrix4f base, Matrix4f back, Matrix4f hand, boolean onBack,
                            int phase, float t, float age, float glow) {
        float[] done = new float[PARTS.length];
        Matrix4f[] at = new Matrix4f[PARTS.length];
        for (int i = 0; i < PARTS.length; i++) {
            done[i] = hand == null ? 0 : progress(phase, t, PARTS[i].delay);
            if (done[i] <= 0) at[i] = onBack ? back : null;
            else if (done[i] >= 1) at[i] = hand;
            else at[i] = base != null ? orbit(base, back, hand, PARTS[i], done[i]) : sweep(hand, PARTS[i], i, done[i]);
        }
        boolean firstPerson = base == null && hand != null;
        int accent = mix(mix(DARK, ACCENT, 0.35F + 0.65F * glow), 0xFFFFFF, 0.12F * glow);
        int hot = mix(accent, 0xFFFFFF, 0.35F * glow);
        // The charge lights the coils one by one from the stock; firing fades them. At rest, light runs stock to muzzle.
        float charge = phase == CHARGE ? Rules.railCharge(t) : phase == FIRE ? 1 - Mth.clamp(t / Rules.RAIL_FIRE, 0, 1) : 0;
        boolean charging = hand != null && (phase == CHARGE || phase == FIRE);
        float[] wave = new float[3], stage = new float[3];
        for (int i = 0; i < 3; i++) {
            wave[i] = 0.5F + 0.5F * Mth.sin(age * 0.2F - i * 1.3F);
            stage[i] = phase == CHARGE ? Mth.clamp((t - Rules.RAIL_STAGES[i]) / 2, 0, 1) : charge;
        }
        // In the last stretch of the charge the sight's lens blinks white.
        boolean locked = phase == CHARGE && t >= Rules.RAIL_CHARGE - Rules.RAIL_LOCK;
        boolean blink = locked && ((int) (age * 0.8F)) % 2 == 0;

        VertexConsumer body = buffers.getBuffer(RenderType.entityCutoutNoCull(Canvas.WHITE));
        if (onBack) {
            push(pose, back);
            for (float x : CLAMPS) box(pose, body, x - 0.6F, -0.8F, -1.6F, x + 0.6F, 0.8F, -0.9F, light, DARK);
            pose.popPose();
        }
        for (int i = 0; i < PARTS.length; i++) {
            Part p = PARTS[i];
            if (at[i] == null || p.tone != SOLID) continue;
            push(pose, at[i]);
            box(pose, body, p.x0, p.y0, p.z0, p.x1, p.y1, p.z1, light, p.rgb);
            pose.popPose();
        }
        VertexConsumer shine = buffers.getBuffer(ArsenalRenderTypes.SHINE);
        if (onBack) {
            push(pose, back);
            for (float x : CLAMPS) glowBox(pose, shine, x - 0.65F, -0.2F, -1.5F, x + 0.65F, 0.2F, -1.0F, accent, 255);
            pose.popPose();
        }
        for (int i = 0; i < PARTS.length; i++) {
            Part p = PARTS[i];
            if (at[i] == null || p.tone == SOLID) continue;
            int rgb = switch (p.tone) {
                case ACCENT_TONE -> accent;
                case HOT -> i == LENS && blink ? 0xFFFFFF : hot;
                default -> charging ? mix(DARK, mix(hot, 0xFFFFFF, 0.5F), 0.15F + 0.85F * stage[p.tone - BAND])
                        : mix(DARK, hot, 0.3F + 0.7F * wave[p.tone - BAND] * glow);
            };
            push(pose, at[i]);
            glowBox(pose, shine, p.x0, p.y0, p.z0, p.x1, p.y1, p.z1, rgb, 255);
            pose.popPose();
        }
        VertexConsumer fx = buffers.getBuffer(ArsenalRenderTypes.GLOW);
        for (Halo h : HALOS) {
            if (at[h.anchor] == null) continue;
            push(pose, at[h.anchor]);
            float k = h.coil < 0 ? 1 : charging ? stage[h.coil] : wave[h.coil];
            glowBox(pose, fx, h.x0, h.y0, h.z0, h.x1, h.y1, h.z1, ACCENT, (int) (h.alpha * glow * k));
            pose.popPose();
        }
        // Parts in flight are wrapped in light. Seen up close in first person, a dozen parts' light adds up, so it is kept faint.
        for (int i = 0; i < PARTS.length; i++) {
            if (done[i] <= 0 || done[i] >= 1) continue;
            Part p = PARTS[i];
            float g = firstPerson ? 0.18F : 0.35F;
            push(pose, at[i]);
            glowBox(pose, fx, p.x0 - g, p.y0 - g, p.z0 - g, p.x1 + g, p.y1 + g, p.z1 + g, ACCENT,
                    (int) ((firstPerson ? 55 : 170) * (1 - done[i] * 0.6F)));
            pose.popPose();
            if (!firstPerson) continue;
            // In first person each part drags a faint, fading tail along its path.
            for (int k = 1; k <= TRAIL; k++) {
                float behind = done[i] - k * 0.07F;
                if (behind <= 0) break;
                push(pose, sweep(hand, p, i, behind));
                float s = 0.06F * k;
                glowBox(pose, fx, p.x0 - s, p.y0 - s, p.z0 - s, p.x1 + s, p.y1 + s, p.z1 + s, ACCENT, 36 / (k + 1));
                pose.popPose();
            }
        }
        // First person: a part flashes white as it locks into place, the light spreading over it and fading.
        if (firstPerson && phase == ASSEMBLE) {
            push(pose, hand);
            for (Part p : PARTS) {
                float since = t - p.delay - FLIGHT;
                if (since < 0 || since >= LOCK_FLASH) continue;
                float k = since / LOCK_FLASH, g = 0.1F + 0.5F * k;
                glowBox(pose, fx, p.x0 - g, p.y0 - g, p.z0 - g, p.x1 + g, p.y1 + g, p.z1 + g, ACCENT, (int) (45 * (1 - k)));
                glowBox(pose, fx, p.x0 - 0.05F, p.y0 - 0.05F, p.z0 - 0.05F, p.x1 + 0.05F, p.y1 + 0.05F, p.z1 + 0.05F, 0xFFFFFF, (int) (50 * (1 - k)));
            }
            pose.popPose();
        }
        // Charging and firing: each lit coil is wrapped in light (flaring as it lights), and light fills the space between the rails.
        // Right in front of the eye in first person, that light is kept far fainter, or the front of the gun turns to a white block.
        float dim = firstPerson ? 0.35F : 1;
        if (charge > 0 && hand != null) {
            float pulse = 0.85F + 0.15F * Mth.sin(age * (1.2F + 2F * charge));
            push(pose, hand);
            for (int i = 0; i < 3; i++) {
                if (stage[i] <= 0) continue;
                float x0 = 2.3F + i * 1.85F;
                float pop = phase == CHARGE ? Math.max(0, 1 - (t - Rules.RAIL_STAGES[i]) / 5) : 0;
                float g = 0.25F + 0.2F * charge + 0.6F * pop;
                glowBox(pose, fx, x0 - g, -1.5F - g, -1.05F - g, x0 + 0.85F + g, 1.5F + g, 1.05F + g, ACCENT,
                        (int) (dim * Math.min(255, 160 * stage[i] * pulse + 90 * pop)));
            }
            glowBox(pose, fx, 1.55F, -0.46F, -0.52F, 7.95F, 0.46F, 0.52F, ACCENT, (int) (dim * 200 * charge * pulse));
            if (locked) glowBox(pose, fx, -0.6F, -2.2F, -0.7F, 0.1F, -1.2F, 0.7F, blink ? 0xFFFFFF : ACCENT, blink ? 220 : 120);
            pose.popPose();
        }
        // Last, the white core.
        if (at[CORE] != null) {
            push(pose, at[CORE]);
            glowBox(pose, fx, 1.6F, -0.12F, -0.12F, 8.0F, 0.12F, 0.12F, 0xFFFFFF, (int) (160 * glow));
            pose.popPose();
        }
        if (charge > 0 && hand != null) {
            push(pose, hand);
            glowBox(pose, fx, 1.6F, -0.2F, -0.2F, 9.2F, 0.2F, 0.2F, 0xFFFFFF, (int) (dim * 240 * charge));
            pose.popPose();
        }
    }

    /**
     * A flying part's transform: its centre swings round the vertical axis of {@code base} from the back's side, staying at least
     * CLEARANCE from the axis and arcing a little upward, while it turns from the back's orientation to the hands' and shrinks a
     * little on the way (flying straight would go through the torso).
     */
    private static Matrix4f orbit(Matrix4f base, Matrix4f from, Matrix4f to, Part p, float d) {
        float e = ease(d), arc = Mth.sin(e * Mth.PI);
        Vector3f c = new Vector3f((p.x0 + p.x1) / 2, (p.y0 + p.y1) / 2, (p.z0 + p.z1) / 2);
        Matrix4f toBody = new Matrix4f(base).invert();
        Vector3f a = toBody.transformPosition(from.transformPosition(c, new Vector3f()));
        Vector3f b = toBody.transformPosition(to.transformPosition(c, new Vector3f()));
        Vector3f behind = toBody.transformDirection(from.transformDirection(0, 0, 1, new Vector3f()));
        float angleA = (float) Math.atan2(a.x, a.z), angleB = (float) Math.atan2(b.x, b.z);
        float back = (float) Math.atan2(behind.x, behind.z);
        // Two ways round: take the one whose midpoint is nearer the back, so nothing crosses in front of the body.
        float turn = Mth.wrapDegrees((angleB - angleA) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
        float other = turn - Math.signum(turn) * Mth.TWO_PI;
        float offTurn = Math.abs(Mth.wrapDegrees((angleA + turn / 2 - back) * Mth.RAD_TO_DEG));
        float offOther = Math.abs(Mth.wrapDegrees((angleA + other / 2 - back) * Mth.RAD_TO_DEG));
        float angle = angleA + (offOther < offTurn ? other : turn) * e;
        float radius = Mth.lerp(e, (float) Mth.length(a.x, a.z), (float) Mth.length(b.x, b.z));
        radius += Math.max(0, CLEARANCE - radius) * arc;
        // The body frame is the model's, where +Y points down: rising is -Y.
        Vector3f point = new Vector3f(Mth.sin(angle) * radius, Mth.lerp(e, a.y, b.y) - 0.3F * arc, Mth.cos(angle) * radius);
        base.transformPosition(point);
        return between(from, to, point, c, e, arc);
    }

    /**
     * First person has no body to go round. Each part starts somewhere of its own behind the view, scattered all round the line of
     * sight (by the golden angle, so neighbours never share a direction), sweeps forward along a curve that bows outward, tumbling
     * and growing to full size, and settles into the hands.
     */
    private static Matrix4f sweep(Matrix4f hand, Part p, int index, float d) {
        float e = ease(d), u = 1 - e;
        Vector3f c = new Vector3f((p.x0 + p.x1) / 2, (p.y0 + p.y1) / 2, (p.z0 + p.z1) / 2);
        // Gun pixels: -X is back toward the viewer; Y and Z span the plane across the line of sight.
        float angle = index * 2.39996F, spread = 9 + 7 * hash(index, 1), back = 14 + 10 * hash(index, 2);
        float dy = Mth.sin(angle) * spread, dz = Mth.cos(angle) * spread;
        Vector3f start = new Vector3f(c.x - back, c.y + dy, c.z + dz);
        float bow = 0.5F + 0.4F * hash(index, 3);
        Vector3f bend = new Vector3f((start.x + c.x) / 2, c.y + dy * bow - 3, c.z + dz * bow);
        Vector3f at = new Vector3f(start).mul(u * u).add(new Vector3f(bend).mul(2 * u * e)).add(new Vector3f(c).mul(e * e));
        Vector3f axis = new Vector3f(hash(index, 4) - 0.5F, hash(index, 5) - 0.5F, hash(index, 6) - 0.5F).add(0.01F, 0.02F, 0.03F).normalize();
        Quaternionf tumble = new Quaternionf().rotationAxis(u * (1.5F + 1.5F * hash(index, 7)) * Mth.PI, axis.x, axis.y, axis.z);
        return new Matrix4f(hand).translate(at).rotate(tumble).scale(0.35F + 0.65F * e).translate(-c.x, -c.y, -c.z);
    }

    /** A fixed pseudo-random number in [0, 1) for a part, so each part always takes the same path. */
    private static float hash(int index, int salt) {
        int h = index * 0x9E3779B1 + salt * 0x85EBCA77;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 12;
        return (h >>> 8) / (float) (1 << 24);
    }

    private static Matrix4f between(Matrix4f from, Matrix4f to, Vector3f point, Vector3f centre, float e, float arc) {
        Quaternionf q = from.getUnnormalizedRotation(new Quaternionf()).slerp(to.getUnnormalizedRotation(new Quaternionf()), e);
        float s = Mth.lerp(e, from.getScale(new Vector3f()).x, to.getScale(new Vector3f()).x) * (1 - 0.3F * arc);
        return new Matrix4f().translation(point).rotate(q).scale(s).translate(-centre.x, -centre.y, -centre.z);
    }

    private static float ease(float x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    /** Start drawing in the given frame. Pop when done. */
    private static void push(PoseStack pose, Matrix4f frame) {
        pose.pushPose();
        pose.last().pose().set(frame);
        pose.last().normal().set(frame.getUnnormalizedRotation(new Quaternionf()));
    }

    private static int mix(int a, int b, float k) {
        k = Mth.clamp(k, 0, 1);
        int r = (int) (((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * k);
        int g = (int) (((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * k);
        int bl = (int) ((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * k);
        return (r << 16) | (g << 8) | bl;
    }

    /** A lit, shaded box on the white texture. */
    private static void box(PoseStack pose, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1, int light, int rgb) {
        PoseStack.Pose p = pose.last();
        quad(vc, p, light, rgb, 0, -1, 0, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        quad(vc, p, light, rgb, 0, 1, 0, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0);
        quad(vc, p, light, rgb, 0, 0, -1, x0, y1, z0, x1, y1, z0, x1, y0, z0, x0, y0, z0);
        quad(vc, p, light, rgb, 0, 0, 1, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        quad(vc, p, light, rgb, -1, 0, 0, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        quad(vc, p, light, rgb, 1, 0, 0, x1, y1, z0, x1, y1, z1, x1, y0, z1, x1, y0, z0);
    }

    private static void quad(VertexConsumer vc, PoseStack.Pose p, int light, int rgb, float nx, float ny, float nz,
                             float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float dx, float dy, float dz) {
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        float[][] corners = {{ax, ay, az, 0, 0}, {bx, by, bz, 1, 0}, {cx, cy, cz, 1, 1}, {dx, dy, dz, 0, 1}};
        for (float[] v : corners) {
            vc.vertex(p.pose(), v[0], v[1], v[2]).color(r, g, b, 255).uv(v[3], v[4]).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(light).normal(p.normal(), nx, ny, nz).endVertex();
        }
    }

    /** Additive light: every face both ways round, so no face vanishes to culling from any side. */
    private static void glowBox(PoseStack pose, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1, int rgb, int alpha) {
        if (alpha <= 0) return;
        PoseStack.Pose p = pose.last();
        float[][][] faces = {
                {{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}},
                {{x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}},
                {{x0, y0, z0}, {x1, y0, z0}, {x1, y1, z0}, {x0, y1, z0}},
                {{x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}},
                {{x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {x0, y1, z0}},
                {{x1, y0, z0}, {x1, y0, z1}, {x1, y1, z1}, {x1, y1, z0}},
        };
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF, a = Math.min(255, alpha);
        for (float[][] f : faces) {
            for (int i = 0; i < 4; i++) vc.vertex(p.pose(), f[i][0], f[i][1], f[i][2]).color(r, g, b, a).endVertex();
            for (int i = 3; i >= 0; i--) vc.vertex(p.pose(), f[i][0], f[i][1], f[i][2]).color(r, g, b, a).endVertex();
        }
    }
}

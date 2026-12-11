package io.github.genichimaruo.singuloarsenal.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singuloarsenal.client.art.ArsenalRenderTypes;
import io.github.genichimaruo.singuloarsenal.client.art.Canvas;
import io.github.genichimaruo.singuloarsenal.client.art.RailgunArt;
import io.github.genichimaruo.singuloarsenal.core.Fe;
import io.github.genichimaruo.singuloarsenal.core.Rules;
import io.github.genichimaruo.singuloarsenal.net.CarryPayload;
import io.github.genichimaruo.singuloarsenal.net.FxPayload;
import io.github.genichimaruo.singuloarsenal.net.RailgunDesignPayload;
import io.github.genichimaruo.singuloarsenal.weapon.AssemblyRailgunItem;
import io.github.genichimaruo.singuloarsenal.weapon.RailgunCarry;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * What each player's railgun is doing, seen from this client: whether it is folded on their back, assembling, held, charging, just
 * fired or flying back. Also draws the aiming line while it charges and the shot's light.
 *
 * <p>The light always ends where the shot really lands: the first thing on the eye ray the server damages along, or, once fired,
 * where the server says it stopped. The barrel is turned onto a point down the line of sight at that distance, so the light runs
 * straight out of the muzzle; the distance follows smoothly and never comes nearer than {@link #MIN_AIM}, so a wall in front of the
 * player never wrenches the gun about.
 */
public final class RailgunClient {
    /** What the gun is doing and for how long, in ticks. */
    public record View(int phase, float t, float glow, boolean onBack) {}

    private record Track(boolean holding, long heldSince, long releasedAt) {}
    private record Shot(Vec3 to, long born) {}
    private record Muzzle(Vec3 position, long frame) {}

    private static final Map<Integer, Track> TRACKS = new HashMap<>();
    private static final Map<Integer, Boolean> CARRYING = new HashMap<>();
    private static final Map<Integer, Shot> SHOTS = new HashMap<>();
    private static final Map<Integer, Muzzle> MUZZLES = new HashMap<>();
    /** Where each shot's light starts, fixed in the world at the moment it fired so recoil and movement never drag it. */
    private static final Map<Integer, Vec3> SHOT_FROM = new HashMap<>();
    /** How far down the line of sight each player's barrel points: last tick's and this tick's, for smooth frames. */
    private static final Map<Integer, float[]> AIM = new HashMap<>();
    /** The barrel never turns toward anything nearer than this. */
    private static final float MIN_AIM = 6;
    /** How much of the way to a new distance the barrel turns each tick. */
    private static final float AIM_FOLLOW = 0.3F;
    /** A gun seen for the first time is already assembled; only drawing it in view plays the assembly. */
    private static final long LONG_AGO = -1_000_000;
    private static long frame;
    private static ClientLevel scene;
    /** Whether the server says this player has found the gun's design memory. Kept across dimension changes, not servers. */
    private static boolean designKnown;

    private RailgunClient() {}

    static void register() {
        CarryPayload.setClientHandler(carry -> {
            resetScene(Minecraft.getInstance().level);
            if (carry.carrying()) CARRYING.put(carry.entity(), true);
            else CARRYING.remove(carry.entity());
        });
        RailgunDesignPayload.setClientHandler(design -> designKnown = design.known());
        MinecraftForge.EVENT_BUS.addListener(RailgunClient::tick);
        MinecraftForge.EVENT_BUS.addListener(RailgunClient::world);
        MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> designKnown = false);
    }

    /** Whether the gun may be listed in JEI: once this player has held the gunner's design memory. */
    public static boolean designKnown() {
        return designKnown;
    }

    /** Called by FxClient for the shot packet. Only where it ended is kept: the light always starts at the muzzle as drawn. */
    static void fired(FxPayload fx) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        SHOTS.put(fx.entity(), new Shot(fx.b(), mc.level.getGameTime()));
        SHOT_FROM.remove(fx.entity());
    }

    private static boolean holds(Player player) {
        return player.getMainHandItem().getItem() instanceof AssemblyRailgunItem;
    }

    private static boolean carrying(Player player) {
        if (player == Minecraft.getInstance().player) return RailgunCarry.carrying(player);
        return CARRYING.getOrDefault(player.getId(), false);
    }

    private static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        resetScene(mc.level);
        if (mc.level == null) return;
        long now = mc.level.getGameTime();
        for (Player player : mc.level.players()) {
            boolean holding = holds(player);
            Track track = TRACKS.get(player.getId());
            if (track == null) {
                TRACKS.put(player.getId(), new Track(holding, LONG_AGO, LONG_AGO));
            } else if (holding != track.holding) {
                TRACKS.put(player.getId(), holding ? new Track(true, now, track.releasedAt) : new Track(false, track.heldSince, now));
            }
        }
        TRACKS.keySet().removeIf(id -> mc.level.getEntity(id) == null);
        AIM.keySet().removeIf(id -> !TRACKS.containsKey(id));
        for (Player player : mc.level.players()) {
            if (!holds(player)) continue;
            float wanted = (float) Math.max(MIN_AIM, landing(player, 1).distanceTo(player.getEyePosition(1)));
            float[] aim = AIM.computeIfAbsent(player.getId(), id -> new float[]{wanted, wanted});
            aim[0] = aim[1];
            aim[1] += (wanted - aim[1]) * AIM_FOLLOW;
        }
        SHOTS.values().removeIf(shot -> now - shot.born > Rules.RAIL_FIRE);
        SHOT_FROM.keySet().removeIf(id -> !SHOTS.containsKey(id));
    }

    private static void resetScene(ClientLevel level) {
        if (scene == level) return;
        TRACKS.clear();
        CARRYING.clear();
        SHOTS.clear();
        MUZZLES.clear();
        AIM.clear();
        SHOT_FROM.clear();
        scene = level;
    }

    /** What to draw for this player now, or null for nothing at all. */
    public static View view(Player player, float partial) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        long now = mc.level.getGameTime();
        Track track = TRACKS.get(player.getId());
        boolean holding = holds(player);
        boolean onBack = holding || carrying(player);
        ItemStack gun = holding ? player.getMainHandItem() : ItemStack.EMPTY;
        float glow = 0.85F + 0.1F * Mth.sin((now + partial) * 0.2F);
        if (holding && Fe.stored(gun) < Rules.RAIL_SHOT_FE) glow = 0.3F;
        if (holding) {
            // The tick event may not have seen this draw yet: then it has only just begun.
            float t = track != null && track.holding ? now - track.heldSince + partial : partial;
            if (t < Rules.RAIL_ASSEMBLE) return new View(RailgunArt.ASSEMBLE, t, glow, onBack);
            float charge = AssemblyRailgunItem.chargeTicks(gun, now, partial);
            if (charge >= 0) return new View(RailgunArt.CHARGE, charge, glow, onBack);
            float since = sinceShot(player, partial);
            if (since >= 0 && since < Rules.RAIL_FIRE) return new View(RailgunArt.FIRE, since, glow, onBack);
            return new View(RailgunArt.HELD, 0, glow, onBack);
        }
        float s = track != null && !track.holding ? now - track.releasedAt + partial : Float.MAX_VALUE;
        // Only parts that went back to a carried gun are drawn flying home; a gun that was dropped simply goes.
        if (onBack && s < Rules.RAIL_STOW) return new View(RailgunArt.STOW, s, glow, true);
        return onBack ? new View(RailgunArt.STOWED, 0, glow, true) : null;
    }

    private static float sinceShot(Player player, float partial) {
        Shot shot = SHOTS.get(player.getId());
        var level = Minecraft.getInstance().level;
        return shot == null || level == null ? -1 : level.getGameTime() - shot.born + partial;
    }

    /**
     * Where the shot lands, in world space: while its light is up, where the server says it stopped; otherwise the first block on
     * the eye ray, the same ray the server damages along.
     */
    private static Vec3 landing(Player player, float partial) {
        Shot shot = SHOTS.get(player.getId());
        float since = sinceShot(player, partial);
        if (shot != null && since >= 0 && since < Rules.RAIL_FIRE) return shot.to;
        Vec3 eye = player.getEyePosition(partial);
        return player.level().clip(new ClipContext(eye, eye.add(player.getViewVector(partial).scale(Rules.RAIL_RANGE)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getLocation();
    }

    /** The point the barrel is turned onto: toward the landing point, at the smoothed distance. */
    public static Vec3 target(Player player, float partial) {
        Vec3 eye = player.getEyePosition(partial);
        Vec3 land = landing(player, partial);
        Vec3 direction = land.distanceToSqr(eye) > 1.0E-4 ? land.subtract(eye).normalize() : player.getViewVector(partial);
        float[] aim = AIM.get(player.getId());
        float distance = aim == null ? (float) Math.max(MIN_AIM, land.distanceTo(eye)) : Mth.lerp(partial, aim[0], aim[1]);
        return eye.add(direction.scale(distance));
    }

    /**
     * Turns the current frame about its origin so its +X (the barrel, whose axis must pass through the origin) points exactly at a
     * world point. Run in the frame the gun is drawn in, before anything moves the gun along its own axis.
     */
    static void aimAt(PoseStack pose, Vec3 target, boolean firstPerson) {
        // A shadow pass uses the light's camera. Outside the world pass a body is in GUI space, where world directions mean nothing;
        // the first-person hand is drawn after the world, but with the main camera.
        if (ShaderCompat.shadowPass() || !(firstPerson || FxClient.inLevel())) return;
        var mc = Minecraft.getInstance();
        Vec3 rel = target.subtract(mc.gameRenderer.getMainCamera().getPosition());
        Vector3f local = RenderSpace.worldToPose().transformPosition((float) rel.x, (float) rel.y, (float) rel.z, new Vector3f());
        new Matrix4f(pose.last().pose()).invert().transformPosition(local);
        if (local.lengthSquared() < 1.0E-6F) return;
        local.normalize();
        pose.mulPose(new Quaternionf().rotationTo(1, 0, 0, local.x, local.y, local.z));
    }

    /** Remembers where this player's muzzle was drawn, in world space. */
    static void rememberMuzzle(Player player, Matrix4f hand) {
        // Neither the light's camera nor a paper doll's GUI space puts the muzzle anywhere in the world.
        if (ShaderCompat.shadowPass() || !FxClient.inLevel()) return;
        Vector3f tip = hand.transformPosition(RailgunArt.MUZZLE_X, 0, 0, new Vector3f());
        RenderSpace.worldToPose().invert().transformPosition(tip);
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        MUZZLES.put(player.getId(), new Muzzle(camera.add(tip.x, tip.y, tip.z), frame));
    }

    private static boolean firstPerson(Player player) {
        var mc = Minecraft.getInstance();
        return player == mc.player && mc.options.getCameraType().isFirstPerson() && !mc.options.hideGui;
    }

    /** The muzzle as drawn this frame, or an estimate for a player who was not drawn (culled). */
    private static Vec3 muzzle(Player player) {
        Muzzle known = MUZZLES.get(player.getId());
        return known != null && known.frame == frame ? known.position : AssemblyRailgunItem.muzzle(player);
    }

    /**
     * First person: the hand is drawn after the world, with its own projection and a cleared depth buffer, so its light is drawn
     * here with the hand, in the hand's own space, from the muzzle exactly as it appears on screen.
     */
    static void drawFirstPerson(Player owner, Matrix4f hand, Matrix4f rest, MultiBufferSource buffers, View view, float partial) {
        if (ShaderCompat.shadowPass()) return;
        Matrix4f worldToPose = RenderSpace.worldToPose();
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Vec3 from = toWorld(view.phase() == RailgunArt.FIRE ? rest : hand, worldToPose);
        // The shot's light is let go at the muzzle the moment it fires; the kick that follows moves only the gun.
        if (view.phase() == RailgunArt.FIRE) from = SHOT_FROM.computeIfAbsent(owner.getId(), id -> camera.add(toWorld(rest, worldToPose))).subtract(camera);
        Vec3 to = landing(owner, partial).subtract(camera);
        PoseStack beam = new PoseStack();
        RenderSpace.mulPose(beam, worldToPose);
        // The pose is camera-relative world space, so the eye is at its origin. Held this close, the light is drawn at half the
        // thickness other players see, or it would fill the view.
        drawBeam(beam, buffers, view, owner.tickCount + partial, from, to, Vec3.ZERO, FIRST_PERSON_SCALE);
    }

    /** How thick the local player's own light is drawn, against what everyone else sees. */
    private static final float FIRST_PERSON_SCALE = 0.5F;
    /** Sides of every round part of the light. */
    private static final int SIDES = 16;
    /**
     * However far away, the light never gets thinner than this angle of view (radians, from its axis to its edge): far off, a real
     * tube would shrink below a pixel. Near the eye the tube's own radius rules, so it is drawn in true perspective.
     */
    private static final float MIN_CORE_ANGLE = 0.0022F, MIN_SHEATH_ANGLE = 0.006F;
    /** The shot's shock rings are this far apart along the line, in blocks, the first one this far out from the muzzle. */
    private static final float RING_SPACING = 2.5F, RING_START = 1.5F;

    /**
     * The aiming line or the shot, as a solid round tube. Its core is opaque, white along the middle and shading to aqua toward its
     * sides as seen from the eye, so it reads as round rather than as a flat band, and stays visible over a bright sky or a birch
     * trunk where additive light would vanish. Additive light round it is brightest along the middle and fades to its sides. The
     * shot also throws rings out round the line, and lights up the muzzle and where it lands.
     *
     * @param camera the eye, in the pose's space
     * @param scale  thickness against what other players see
     */
    private static void drawBeam(PoseStack pose, MultiBufferSource buffers, View view, float age, Vec3 from, Vec3 to, Vec3 camera, float scale) {
        float core, sheath, sheathAlpha;
        int center;
        boolean shot = view.phase() == RailgunArt.FIRE;
        float k;
        if (view.phase() == RailgunArt.CHARGE) {
            k = Rules.railCharge(view.t());
            boolean locked = view.t() >= Rules.RAIL_CHARGE - Rules.RAIL_LOCK;
            center = locked && ((int) (age * 0.8F)) % 2 == 0 ? 0xFFFFFF : 0xC8FFF2;
            core = (0.022F + 0.02F * k) * scale;
            sheath = (0.07F + 0.09F * k) * scale;
            sheathAlpha = 0.3F + 0.35F * k;
        } else if (shot && view.t() < Rules.RAIL_BEAM_TICKS) {
            k = 1 - view.t() / Rules.RAIL_BEAM_TICKS;
            center = 0xFFFFFF;
            core = (0.05F + 0.1F * k) * scale;
            sheath = (0.16F + 0.42F * k) * scale;
            sheathAlpha = 0.75F * k;
        } else {
            return;
        }
        // One buffer at a time: asking for the next closes the one before.
        VertexConsumer solid = buffers.getBuffer(ArsenalRenderTypes.SHINE);
        roundTube(pose, solid, from, to, camera, core, MIN_CORE_ANGLE, center, RailgunArt.ACCENT, 1, false);
        VertexConsumer glow = buffers.getBuffer(ArsenalRenderTypes.GLOW);
        roundTube(pose, glow, from, to, camera, sheath, MIN_SHEATH_ANGLE, RailgunArt.ACCENT, RailgunArt.ACCENT, sheathAlpha, true);
        if (!shot) {
            Canvas.glowBall(pose, glow, from, (0.08F + 0.17F * k) * scale, RailgunArt.ACCENT, (120 + 100 * k) / 255F, camera);
            return;
        }
        // The rings spread outward as the shot fades.
        rings(pose, glow, from, to, (0.3F + 0.5F * (1 - k)) * scale, 0.5F * k);
        for (Vec3 end : new Vec3[]{from, to}) {
            Canvas.glowBall(pose, glow, end, (0.2F + 0.45F * k) * scale, RailgunArt.ACCENT, 200 * k / 255F, camera);
            Canvas.glowBall(pose, glow, end, (0.1F + 0.2F * k) * scale, 0xFFFFFF, 240 * k / 255F, camera);
        }
    }

    /**
     * A round tube from {@code from} to {@code to}, cut into lengths so its radius can grow with distance to keep it at least
     * {@code minAngle} wide. Each vertex is coloured by how squarely its side faces the eye: {@code center} where it does,
     * {@code rim} at the outline. Additive light ({@code fade}) fades out toward the outline instead, so it is soft-edged.
     */
    private static void roundTube(PoseStack pose, VertexConsumer out, Vec3 from, Vec3 to, Vec3 camera, float radius, float minAngle,
                                  int center, int rim, float alpha, boolean fade) {
        Vec3 delta = to.subtract(from);
        double length = delta.length();
        if (length < 1.0E-3 || radius <= 0 || alpha <= 0) return;
        Vec3 axis = delta.scale(1 / length), u = Canvas.perpendicular(axis), v = axis.cross(u);
        int segments = Mth.clamp((int) (length / 2), 4, 24);
        Matrix4f m = pose.last().pose();
        for (int i = 0; i < segments; i++) {
            Vec3 c0 = from.add(axis.scale(length * i / segments)), c1 = from.add(axis.scale(length * (i + 1) / segments));
            double r0 = Math.max(radius, minAngle * c0.distanceTo(camera)), r1 = Math.max(radius, minAngle * c1.distanceTo(camera));
            Vec3 eye0 = toward(camera.subtract(c0), axis, u), eye1 = toward(camera.subtract(c1), axis, u);
            for (int j = 0; j < SIDES; j++) {
                double a = Mth.TWO_PI * j / SIDES, b = Mth.TWO_PI * (j + 1) / SIDES;
                Vec3 n0 = u.scale(Math.cos(a)).add(v.scale(Math.sin(a))), n1 = u.scale(Math.cos(b)).add(v.scale(Math.sin(b)));
                shaded(m, out, c0, n0, r0, eye0, center, rim, alpha, fade);
                shaded(m, out, c1, n0, r1, eye1, center, rim, alpha, fade);
                shaded(m, out, c1, n1, r1, eye1, center, rim, alpha, fade);
                shaded(m, out, c0, n1, r0, eye0, center, rim, alpha, fade);
            }
        }
    }

    /** The direction from the axis toward the eye, square to the axis. */
    private static Vec3 toward(Vec3 eye, Vec3 axis, Vec3 fallback) {
        Vec3 across = eye.subtract(axis.scale(eye.dot(axis)));
        return across.lengthSqr() < 1.0E-8 ? fallback : across.normalize();
    }

    private static void shaded(Matrix4f m, VertexConsumer out, Vec3 c, Vec3 normal, double radius, Vec3 eye, int center, int rim,
                               float alpha, boolean fade) {
        float facing = (float) Math.max(0, normal.dot(eye));
        // Eased so the bright middle is broad and the colour turns only near the outline, as on a lit glass rod.
        float lit = facing * (2 - facing);
        float a = fade ? alpha * facing * facing : alpha;
        Vec3 p = c.add(normal.scale(radius));
        out.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(
                (int) Mth.lerp(lit, (rim >> 16) & 255, (center >> 16) & 255), (int) Mth.lerp(lit, (rim >> 8) & 255, (center >> 8) & 255),
                (int) Mth.lerp(lit, rim & 255, center & 255), Mth.clamp((int) (a * 255), 0, 255)).endVertex();
    }

    /** Thin rings of light round the shot's line, square to it, at even steps out from the muzzle. */
    private static void rings(PoseStack pose, VertexConsumer out, Vec3 from, Vec3 to, float radius, float alpha) {
        Vec3 delta = to.subtract(from);
        double length = delta.length();
        if (length < RING_START || radius <= 0 || alpha <= 0) return;
        Vec3 axis = delta.scale(1 / length), u = Canvas.perpendicular(axis), v = axis.cross(u);
        float inner = radius * 0.78F;
        Matrix4f m = pose.last().pose();
        int r = (RailgunArt.ACCENT >> 16) & 255, g = (RailgunArt.ACCENT >> 8) & 255, b = RailgunArt.ACCENT & 255;
        for (double s = RING_START; s < length; s += RING_SPACING) {
            Vec3 c = from.add(axis.scale(s));
            // Fainter toward the far end, so the rings lead the eye down the line.
            int edge = Mth.clamp((int) (alpha * 255 * (1 - 0.6 * s / length)), 0, 255);
            for (int j = 0; j < SIDES * 2; j++) {
                double a0 = Math.PI * j / SIDES, a1 = Math.PI * (j + 1) / SIDES;
                Vec3 n0 = u.scale(Math.cos(a0)).add(v.scale(Math.sin(a0))), n1 = u.scale(Math.cos(a1)).add(v.scale(Math.sin(a1)));
                ringPoint(m, out, c.add(n0.scale(inner)), r, g, b, 0);
                ringPoint(m, out, c.add(n0.scale(radius)), r, g, b, edge);
                ringPoint(m, out, c.add(n1.scale(radius)), r, g, b, edge);
                ringPoint(m, out, c.add(n1.scale(inner)), r, g, b, 0);
            }
        }
    }

    private static void ringPoint(Matrix4f m, VertexConsumer out, Vec3 p, int r, int g, int b, int alpha) {
        out.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(r, g, b, alpha).endVertex();
    }

    /** A frame's muzzle in camera-relative world space. */
    private static Vec3 toWorld(Matrix4f frame, Matrix4f worldToPose) {
        Vector3f tip = frame.transformPosition(RailgunArt.MUZZLE_X, 0, 0, new Vector3f());
        new Matrix4f(worldToPose).invert().transformPosition(tip);
        return new Vec3(tip.x, tip.y, tip.z);
    }

    private static void world(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || ShaderCompat.shadowPass()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float partial = event.getPartialTick();
        Vec3 camera = event.getCamera().getPosition();
        PoseStack pose = new PoseStack();
        pose.pushPose();
        RenderSpace.mulPose(pose, new Matrix4f().set(new org.joml.Matrix3f(com.mojang.blaze3d.systems.RenderSystem.getInverseViewRotationMatrix()).invert()));
        pose.translate(-camera.x, -camera.y, -camera.z);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        for (Player player : mc.level.players()) {
            // The local first-person gun draws its own light with the hand.
            if (firstPerson(player)) continue;
            View view = view(player, partial);
            if (view == null) continue;
            if (view.phase != RailgunArt.CHARGE && view.phase != RailgunArt.FIRE) continue;
            Vec3 from = view.phase == RailgunArt.FIRE ? SHOT_FROM.computeIfAbsent(player.getId(), id -> muzzle(player)) : muzzle(player);
            drawBeam(pose, buffers, view, player.tickCount + partial, from, landing(player, partial), camera, 1);
        }
        buffers.endBatch(ArsenalRenderTypes.SHINE);
        buffers.endBatch(ArsenalRenderTypes.GLOW);
        pose.popPose();
        frame++;
    }
}

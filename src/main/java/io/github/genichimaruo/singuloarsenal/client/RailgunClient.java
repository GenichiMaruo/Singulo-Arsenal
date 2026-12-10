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
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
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

    private RailgunClient() {}

    static void register() {
        CarryPayload.setClientHandler(carry -> CARRYING.put(carry.entity(), carry.carrying()));
        NeoForge.EVENT_BUS.addListener(RailgunClient::tick);
        NeoForge.EVENT_BUS.addListener(RailgunClient::world);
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

    private static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (scene != mc.level) {
            TRACKS.clear();
            CARRYING.clear();
            SHOTS.clear();
            MUZZLES.clear();
            AIM.clear();
            SHOT_FROM.clear();
            scene = mc.level;
        }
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
    static void aimAt(PoseStack pose, Vec3 target) {
        var mc = Minecraft.getInstance();
        // A shadow pass uses the light's camera; the inventory's paper doll is drawn in GUI space, where world directions mean nothing.
        if (ShaderCompat.shadowPass() || mc.screen instanceof net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen) return;
        Vec3 rel = target.subtract(mc.gameRenderer.getMainCamera().getPosition());
        Vector3f local = RenderSpace.worldToPose().transformPosition((float) rel.x, (float) rel.y, (float) rel.z, new Vector3f());
        new Matrix4f(pose.last().pose()).invert().transformPosition(local);
        if (local.lengthSquared() < 1.0E-6F) return;
        local.normalize();
        pose.mulPose(new Quaternionf().rotationTo(1, 0, 0, local.x, local.y, local.z));
    }

    /** Remembers where this player's muzzle was drawn, in world space. */
    static void rememberMuzzle(Player player, Matrix4f hand) {
        if (ShaderCompat.shadowPass()) return;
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
        beam.mulPose(worldToPose);
        float age = owner.tickCount + partial;
        // Drawn as a flat band on screen, its width set in pixels at each end: the hand has its own projection, so a 3D tube's width
        // cannot be relied on there. It narrows toward the far end. The core is an opaque glowing band, because additive light
        // vanishes over a bright sky or a birch trunk and shows over dark ground; only a faint edge is additive.
        float core;
        int coreColor, edgeAlpha;
        if (view.phase() == RailgunArt.CHARGE) {
            float k = Rules.railCharge(view.t());
            boolean locked = view.t() >= Rules.RAIL_CHARGE - Rules.RAIL_LOCK;
            coreColor = locked && ((int) (age * 0.8F)) % 2 == 0 ? 0xFFFFFF : RailgunArt.ACCENT;
            core = 0.0045F + 0.0055F * k;
            edgeAlpha = (int) (40 + 50 * k);
        } else if (view.phase() == RailgunArt.FIRE && view.t() < Rules.RAIL_BEAM_TICKS) {
            float k = 1 - view.t() / Rules.RAIL_BEAM_TICKS;
            coreColor = 0xE8FFFA;
            core = 0.0075F + 0.0175F * k;
            edgeAlpha = (int) (110 * k);
        } else {
            return;
        }
        float height = Minecraft.getInstance().getWindow().getHeight();
        // Both buffers are taken up front: switching between them mid-draw would close the first.
        VertexConsumer solid = buffers.getBuffer(ArsenalRenderTypes.SHINE);
        ribbon(beam, solid, from, to, core * height, core * height * TIP_WIDTH, coreColor, 255);
        VertexConsumer glow = buffers.getBuffer(ArsenalRenderTypes.GLOW);
        ribbon(beam, glow, from, to, 2 * core * height, 2 * core * height * TIP_WIDTH, RailgunArt.ACCENT, edgeAlpha);
    }

    /** First person: the far end of the line is this fraction of its width at the muzzle. */
    private static final float TIP_WIDTH = 0.3F;

    /**
     * A flat band from {@code from} to {@code to} (in the frame of {@code pose}) whose half-width on screen is given in pixels at
     * each end. Both ends are projected with the matrices actually in use, the band is laid out across the line in pixels, and its
     * corners are taken back into the pose's space at their own ends' depths.
     */
    private static void ribbon(PoseStack pose, VertexConsumer out, Vec3 from, Vec3 to, float rootHalf, float tipHalf, int rgb, int alpha) {
        Matrix4f toClip = new Matrix4f(com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix())
                .mul(com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix()).mul(pose.last().pose());
        org.joml.Vector4f a = toClip.transform(new org.joml.Vector4f((float) from.x, (float) from.y, (float) from.z, 1));
        org.joml.Vector4f b = toClip.transform(new org.joml.Vector4f((float) to.x, (float) to.y, (float) to.z, 1));
        if (a.w <= 0.01F || b.w <= 0.01F || alpha <= 0) return;
        var window = Minecraft.getInstance().getWindow();
        float width = window.getWidth(), height = window.getHeight();
        float dx = (b.x / b.w - a.x / a.w) * width / 2, dy = (b.y / b.w - a.y / a.w) * height / 2;
        float length = Mth.sqrt(dx * dx + dy * dy);
        if (length < 1.0E-3F) return;
        // Across the line, in pixels, then as a shift in normalized device coordinates.
        float nx = -dy / length * 2 / width, ny = dx / length * 2 / height;
        Matrix4f fromClip = new Matrix4f(toClip).invert();
        Matrix4f last = pose.last().pose();
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, bl = rgb & 255;
        float[][] corners = {{-rootHalf, 0}, {rootHalf, 0}, {tipHalf, 1}, {-tipHalf, 1}};
        for (float[] corner : corners) {
            org.joml.Vector4f end = corner[1] == 0 ? a : b;
            org.joml.Vector4f clip = new org.joml.Vector4f(end.x + nx * corner[0] * end.w, end.y + ny * corner[0] * end.w, end.z, end.w);
            org.joml.Vector4f back = fromClip.transform(clip);
            out.addVertex(last, back.x / back.w, back.y / back.w, back.z / back.w).setColor(r, g, bl, alpha);
        }
    }

    /** A frame's muzzle in camera-relative world space. */
    private static Vec3 toWorld(Matrix4f frame, Matrix4f worldToPose) {
        Vector3f tip = frame.transformPosition(RailgunArt.MUZZLE_X, 0, 0, new Vector3f());
        new Matrix4f(worldToPose).invert().transformPosition(tip);
        return new Vec3(tip.x, tip.y, tip.z);
    }

    /** The aiming line: thin, thicker and brighter as the charge builds, blinking white at the end. */
    private static void aimLine(PoseStack pose, VertexConsumer glow, Vec3 from, Vec3 to, float t, float age, Vec3 camera) {
        float k = Rules.railCharge(t);
        boolean locked = t >= Rules.RAIL_CHARGE - Rules.RAIL_LOCK;
        int color = locked && ((int) (age * 0.8F)) % 2 == 0 ? 0xFFFFFF : RailgunArt.ACCENT;
        Canvas.tube(pose, glow, from, to, (0.04F + 0.064F * k) / 2, color, (70 + 120 * k) / 255F);
        Canvas.glowBall(pose, glow, from, 0.08F + 0.17F * k, RailgunArt.ACCENT, (120 + 100 * k) / 255F, camera);
    }

    /** The shot: a wide aqua sheath round a white core, both narrowing and fading. */
    private static void shotLight(PoseStack pose, VertexConsumer glow, Vec3 from, Vec3 to, float t, Vec3 camera) {
        if (t < 0 || t >= Rules.RAIL_BEAM_TICKS) return;
        float k = 1 - t / Rules.RAIL_BEAM_TICKS;
        Canvas.tube(pose, glow, from, to, (0.32F + 0.8F * k) / 2, RailgunArt.ACCENT, 170 * k / 255F);
        Canvas.tube(pose, glow, from, to, (0.11F + 0.19F * k) / 2, 0xFFFFFF, 250 * k / 255F);
        for (Vec3 end : new Vec3[]{from, to}) {
            Canvas.glowBall(pose, glow, end, 0.2F + 0.45F * k, RailgunArt.ACCENT, 200 * k / 255F, camera);
            Canvas.glowBall(pose, glow, end, 0.1F + 0.2F * k, 0xFFFFFF, 240 * k / 255F, camera);
        }
    }

    private static void world(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        Vec3 camera = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.mulPose(event.getModelViewMatrix());
        pose.translate(-camera.x, -camera.y, -camera.z);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer glow = buffers.getBuffer(ArsenalRenderTypes.GLOW);
        for (Player player : mc.level.players()) {
            // The local first-person gun draws its own light with the hand.
            if (firstPerson(player)) continue;
            View view = view(player, partial);
            if (view == null) continue;
            if (view.phase != RailgunArt.CHARGE && view.phase != RailgunArt.FIRE) continue;
            Vec3 from = view.phase == RailgunArt.FIRE ? SHOT_FROM.computeIfAbsent(player.getId(), id -> muzzle(player)) : muzzle(player);
            Vec3 to = landing(player, partial);
            if (view.phase == RailgunArt.CHARGE) aimLine(pose, glow, from, to, view.t, player.tickCount + partial, camera);
            else shotLight(pose, glow, from, to, view.t, camera);
        }
        buffers.endBatch(ArsenalRenderTypes.GLOW);
        pose.popPose();
        frame++;
    }
}

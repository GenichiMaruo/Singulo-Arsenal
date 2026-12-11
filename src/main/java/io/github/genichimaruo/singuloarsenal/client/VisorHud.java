package io.github.genichimaruo.singuloarsenal.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singuloarsenal.SinguloArsenal;
import io.github.genichimaruo.singuloarsenal.armor.ArmorSet;
import io.github.genichimaruo.singuloarsenal.armor.SuitEvents;
import io.github.genichimaruo.singuloarsenal.armor.SuitItem;
import io.github.genichimaruo.singuloarsenal.core.ArsenalData;
import io.github.genichimaruo.singuloarsenal.core.Fe;
import io.github.genichimaruo.singuloarsenal.core.Powered;
import io.github.genichimaruo.singuloarsenal.core.Rules;
import io.github.genichimaruo.singuloarsenal.tool.AccretionDrillItem;
import io.github.genichimaruo.singuloarsenal.weapon.AssemblyRailgunItem;
import io.github.genichimaruo.singuloarsenal.weapon.JetCannonItem;
import io.github.genichimaruo.singuloarsenal.weapon.Weapons;
import net.minecraft.util.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * The visor of an Arsenal helmet: everything the suit tells its wearer, laid out as a helmet's heads-up display, and only while one
 * is worn. Putting one on seals the visor: the view goes dark and is projected back onto the inside of the glass, opening from a
 * line across the middle under scanlines and the set's tint, and the readouts come up one after another.
 *
 * <p>Two layers. The feed (the projected view: its boot, the darkened rim and the visor's frame) lies over the camera overlays and
 * under the crosshair and hotbar, like the pumpkin's. The readouts lie over the crosshair. Points in the world are put on screen with
 * the matrices of this frame's level pass, so markers sit on what they mark at any field of view.
 */
public final class VisorHud {
    private static final Identifier FEED = SinguloArsenal.id("visor_feed"), READOUTS = SinguloArsenal.id("visor_readouts");
    /** How long the visor takes to come up, in milliseconds. */
    private static final float BOOT_MS = 2200;
    /** How far the visor picks out what the wearer is looking at. */
    private static final double TARGET_RANGE = 64;
    private static final String[] HEADINGS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
    private static final int WHITE = 0xF2F6F8, WARN = 0xFF5A5A, BOSS = 0xFF9A4A;

    /** The set of the helmet worn last tick, or null. */
    private static ArmorSet worn;
    private static boolean bootPending;
    private static long bootStart = Long.MIN_VALUE / 4;
    private static final Matrix4f PROJECTION = new Matrix4f(), VIEW = new Matrix4f();
    private static Vec3 eye = Vec3.ZERO;
    private static boolean projected;
    private static int targetId = -1;

    private VisorHud() {}

    static void register(IEventBus bus) {
        bus.addListener(VisorHud::layers);
        NeoForge.EVENT_BUS.addListener(VisorHud::tick);
        NeoForge.EVENT_BUS.addListener(VisorHud::level);
    }

    private static void layers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, FEED, VisorHud::feed);
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, READOUTS, VisorHud::readouts);
    }

    /** The set of the Arsenal helmet a player wears, or null. */
    public static ArmorSet helmet(Player player) {
        return player.getItemBySlot(EquipmentSlot.HEAD).getItem() instanceof SuitItem suit && suit.getType() == ArmorType.HELMET
                ? suit.set : null;
    }

    private static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        ArmorSet set = mc.player == null ? null : helmet(mc.player);
        // A helmet put on, or swapped for another set's, seals and boots the visor again.
        if (set != null && set != worn) bootPending = true;
        worn = set;
        targetId = set == null ? -1 : pick(mc.player);
    }

    private static void level(RenderLevelStageEvent.AfterLevel event) {
        if (ShaderCompat.shadowPass()) return;
        var camera = event.getLevelRenderState().cameraRenderState;
        PROJECTION.set(camera.projectionMatrix);
        VIEW.set(event.getModelViewMatrix());
        eye = camera.pos;
        projected = true;
    }

    /** The living thing under the crosshair, out to {@link #TARGET_RANGE} and not through blocks. */
    private static int pick(Player player) {
        Vec3 from = player.getEyePosition(), look = player.getViewVector(1);
        Vec3 to = player.level().clip(new ClipContext(from, from.add(look.scale(TARGET_RANGE)), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player)).getLocation();
        var hit = ProjectileUtil.getEntityHitResult(player, from, to, player.getBoundingBox().expandTowards(to.subtract(from)).inflate(1),
                e -> e instanceof LivingEntity living && living.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand)
                        && !e.isInvisibleTo(player), from.distanceToSqr(to));
        return hit == null ? -1 : hit.getEntity().getId();
    }

    private static boolean visible(Minecraft mc) {
        return worn != null && mc.player != null && mc.level != null && !mc.options.hideGui && !mc.player.isSpectator() && mc.screen == null;
    }

    /** Milliseconds since the visor began to boot. */
    private static float sinceBoot() {
        return Util.getMillis() - bootStart;
    }

    /** How far an element that comes up at {@code start} ms into the boot has faded in. */
    private static float appear(float boot, float start) {
        return Mth.clamp((boot - start) / 250F, 0, 1);
    }

    private static int accent(ArmorSet set) {
        return switch (set) {
            case MEISSNER -> 0x7CE8FF;
            case DEGENERACY -> 0xFFB061;
            case COLLAPSAR -> 0xFFD98A;
        };
    }

    // ---- The feed: the view as projected inside the visor ------------------------------------------------------------

    private static void feed(GuiGraphicsExtractor gui, DeltaTracker delta) {
        var mc = Minecraft.getInstance();
        if (!visible(mc)) return;
        if (bootPending) {
            bootStart = Util.getMillis();
            bootPending = false;
        }
        // The feed is what the wearer's own eyes see; from behind the player there is no visor in front of the camera.
        if (!mc.options.getCameraType().isFirstPerson()) return;
        float boot = sinceBoot();
        int w = gui.guiWidth(), h = gui.guiHeight(), color = accent(worn);
        rim(gui, w, h);
        if (boot < BOOT_MS) seal(gui, w, h, boot, color);
        frame(gui, w, h, color, appear(boot, 500));
    }

    /** The edge of the glass: the view darkens toward the rim, as through a helmet's visor. */
    private static void rim(GuiGraphicsExtractor gui, int w, int h) {
        int dark = 0x58020508, clear = 0x00020508;
        float side = w * 0.09F, top = h * 0.13F;
        quad(gui, 0, 0, 0, h, side, h, side, 0, dark, dark, clear, clear);
        quad(gui, w - side, 0, w - side, h, w, h, w, 0, clear, clear, dark, dark);
        quad(gui, 0, 0, 0, top, w, top, w, 0, dark, clear, clear, dark);
        quad(gui, 0, h - top, 0, h, w, h, w, h - top, clear, dark, dark, clear);
    }

    /**
     * The visor sealing and its feed coming up. Dark at first, a line of light across the middle; the picture then opens out from
     * that line like a tube warming up, under scanlines and the set's tint, with a few bands of interference rolling down it, and
     * settles into the plain view.
     */
    private static void seal(GuiGraphicsExtractor gui, int w, int h, float boot, int color) {
        float half = h / 2F;
        if (boot < 250) {
            rect(gui, 0, 0, w, h, 0xF4000000);
            float span = w * ease(boot / 250);
            rect(gui, w / 2F - span / 2, half - 0.5F, w / 2F + span / 2, half + 0.5F, argb(color, 0.9F));
            return;
        }
        float open = ease((boot - 250) / 450), gap = half * open;
        float top = half - gap, bottom = half + gap;
        rect(gui, 0, 0, w, top, 0xF4000000);
        rect(gui, 0, bottom, w, h, 0xF4000000);
        float settle = 1 - Mth.clamp((boot - 250) / 1350, 0, 1);
        // The set's tint and the scanlines of the projected picture, fading as it settles.
        rect(gui, 0, top, w, bottom, argb(color, 0.2F * settle));
        int lines = argb(0x000000, 0.42F * settle);
        if (lines != 0) for (int y = (int) top; y < bottom; y += 3) rect(gui, 0, y, w, y + 1, lines);
        // The opening edges glow, and go out once the picture is fully open.
        int edge = argb(color, 0.85F * (1 - open * 0.8F));
        rect(gui, 0, top - 1, w, top, edge);
        rect(gui, 0, bottom, w, bottom + 1, edge);
        float noise = 1 - Mth.clamp((boot - 600) / 900, 0, 1);
        if (boot > 600 && noise > 0) {
            for (int i = 0; i < 3; i++) {
                float y = (boot * (0.21F + 0.07F * i) + i * h / 3F) % h;
                if (y < top || y > bottom) continue;
                rect(gui, 0, y, w, y + 2 + i, argb(color, 0.16F * noise));
            }
        }
    }

    /** The visor's frame: chamfered corner rails and level marks at each side. */
    private static void frame(GuiGraphicsExtractor gui, int w, int h, int color, float alpha) {
        if (alpha <= 0) return;
        int c = argb(color, 0.5F * alpha), faint = argb(color, 0.3F * alpha);
        float m = 8, chamfer = 6, along = 34, down = 22;
        for (int corner = 0; corner < 4; corner++) {
            boolean right = corner % 2 == 1, low = corner >= 2;
            float x = right ? w - m : m, y = low ? h - m : m, sx = right ? -1 : 1, sy = low ? -1 : 1;
            line(gui, x + sx * chamfer, y, x + sx * along, y, 1, c);
            line(gui, x, y + sy * chamfer, x + sx * chamfer, y, 1, c);
            line(gui, x, y + sy * chamfer, x, y + sy * down, 1, c);
        }
        for (float x : new float[]{m, w - m - 6}) rect(gui, x, h / 2F - 0.5F, x + 6, h / 2F + 0.5F, faint);
    }

    // ---- The readouts ------------------------------------------------------------------------------------------------

    private static void readouts(GuiGraphicsExtractor gui, DeltaTracker delta) {
        var mc = Minecraft.getInstance();
        if (!visible(mc)) return;
        float partial = delta.getGameTimeDeltaPartialTick(true), boot = sinceBoot();
        int w = gui.guiWidth(), h = gui.guiHeight(), color = accent(worn);
        float alpha;
        if ((alpha = appear(boot, 1300)) > 0) targets(gui, mc, partial, w, h, color, alpha);
        if ((alpha = appear(boot, 1300)) > 0) reticle(gui, mc, partial, w, h, color, alpha);
        // The debug screen fills both upper corners with text of its own.
        if (!mc.getDebugOverlay().showDebugScreen()) {
            if ((alpha = appear(boot, 900)) > 0) compass(gui, mc, partial, w, color, alpha);
            if ((alpha = appear(boot, 1000)) > 0) suit(gui, mc, color, alpha);
            if ((alpha = appear(boot, 1150)) > 0) held(gui, mc, partial, w, h, color, alpha);
        }
        if (boot < BOOT_MS) bootText(gui, mc, boot, w, h, color);
    }

    /** The heading, as a tape across the top of the visor. */
    private static void compass(GuiGraphicsExtractor gui, Minecraft mc, float partial, int w, int color, float alpha) {
        Font font = mc.font;
        float cx = w / 2F, half = Math.min(80, w * 0.2F), base = 22, span = 60;
        float heading = Mth.positiveModulo(mc.player.getViewYRot(partial) + 180, 360);
        rect(gui, cx - half, base, cx + half, base + 1, argb(color, 0.3F * alpha));
        for (int deg = 0; deg < 360; deg += 15) {
            float d = Mth.wrapDegrees(deg - heading);
            if (Math.abs(d) > span) continue;
            float x = cx + d / span * half, fade = alpha * (1 - Math.abs(d) / span);
            boolean major = deg % 45 == 0;
            rect(gui, x - 0.5F, base - (major ? 5 : 2.5F), x + 0.5F, base, argb(color, 0.85F * fade));
            if (major) centered(gui, font, HEADINGS[deg / 45], x, base - 15, argb(deg == 0 ? WHITE : color, fade));
        }
        triangle(gui, cx, base + 2, cx - 3, base + 6, cx + 3, base + 6, argb(WHITE, alpha));
        centered(gui, font, String.format("%03d", Math.round(heading) % 360), cx, base + 8, argb(WHITE, alpha));
    }

    /** Upper left: the suit, its charge, what its set is doing, and each worn piece. */
    private static void suit(GuiGraphicsExtractor gui, Minecraft mc, int color, float alpha) {
        Font font = mc.font;
        Player player = mc.player;
        int x = 16, y = 16;
        rect(gui, x, y + 1, x + 5, y + 6, argb(color, alpha));
        text(gui, font, Component.translatable("hud.singulo_arsenal." + worn.id), x + 9, y, argb(color, alpha));
        y += 12;
        long stored = 0, capacity = 0;
        for (EquipmentSlot slot : SuitEvents.SLOTS) {
            ItemStack piece = player.getItemBySlot(slot);
            if (!(piece.getItem() instanceof SuitItem)) continue;
            stored += Fe.stored(piece);
            capacity += Fe.capacity(piece);
        }
        float charge = capacity == 0 ? 0 : (float) stored / capacity;
        segments(gui, x, y, 20, charge, color, alpha);
        text(gui, font, Component.literal(Math.round(charge * 100) + "%"), x + 84, y - 2, argb(charge < 0.2F ? WARN : WHITE, alpha));
        y += 10;
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        if (chest.getItem() instanceof SuitItem suit) {
            long now = mc.level.getGameTime();
            int load = ArsenalData.get(chest, ArsenalData.LOAD);
            if (suit.set == ArmorSet.DEGENERACY) {
                long locked = ArsenalData.time(chest, ArsenalData.LOCKED_UNTIL) - now;
                Component line = locked > 0 ? Component.translatable("hud.singulo_arsenal.collapsed", seconds(locked))
                        : Component.translatable("hud.singulo_arsenal.pressure", load, Rules.PRESSURE_MAX);
                text(gui, font, line, x, y, argb(locked > 0 ? 0xFF8A5A : 0xFFC36B, alpha));
                y += 11;
            } else if (suit.set == ArmorSet.COLLAPSAR) {
                text(gui, font, Component.translatable("hud.singulo_arsenal.phase." + Rules.phaseOf(load), load, Rules.LOAD_MAX), x, y, argb(0xFFE2A0, alpha));
                y += 11;
                long ready = ArsenalData.time(chest, ArsenalData.HORIZON_READY) - now;
                if (ready > 0) {
                    text(gui, font, Component.translatable("hud.singulo_arsenal.horizon_cooling", seconds(ready)), x, y, argb(0xB8A8FF, alpha));
                    y += 11;
                }
            }
        }
        // Each piece: its icon and its own charge.
        y += 2;
        for (EquipmentSlot slot : SuitEvents.SLOTS) {
            ItemStack piece = player.getItemBySlot(slot);
            if (piece.isEmpty()) {
                rect(gui, x + 2, y + 4, x + 8, y + 5, argb(color, 0.25F * alpha));
            } else {
                // Items cannot be faded, so the icons wait until the panel is mostly up.
                if (alpha > 0.6F) icon(gui, piece, x, y, 0.625F);
                if (piece.getItem() instanceof Powered) {
                    bar(gui, x + 14, y + 3, 40, (float) Fe.stored(piece) / Math.max(1, Fe.capacity(piece)), color, alpha);
                }
            }
            y += 11;
        }
    }

    /** Lower right: what is in hand, its charge and its mode. */
    private static void held(GuiGraphicsExtractor gui, Minecraft mc, float partial, int w, int h, int color, float alpha) {
        ItemStack held = mc.player.getMainHandItem();
        if (!(held.getItem() instanceof Powered) || held.getItem() instanceof SuitItem) return;
        Font font = mc.font;
        int right = w - 16, y = (int) (h * 0.6F);
        String name = font.plainSubstrByWidth(held.getHoverName().getString(), 110);
        if (alpha > 0.6F) icon(gui, held, right - 16, y - 4, 1);
        text(gui, font, Component.literal(name), right - 20 - font.width(name), y, argb(WHITE, alpha));
        y += 12;
        float charge = (float) Fe.stored(held) / Math.max(1, Fe.capacity(held));
        String percent = Math.round(charge * 100) + "%";
        text(gui, font, Component.literal(percent), right - font.width(percent), y - 2, argb(charge < 0.2F ? WARN : WHITE, alpha));
        segments(gui, right - font.width(percent) - 84, y, 20, charge, color, alpha);
        y += 10;
        Component mode = null;
        if (held.getItem() instanceof AccretionDrillItem) {
            mode = Component.translatable("tool.singulo_arsenal.drill_mode." + AccretionDrillItem.mode(held));
        } else if (held.getItem() instanceof JetCannonItem) {
            Component terrain = Component.translatable(JetCannonItem.breaksTerrain(held) ? "hud.singulo_arsenal.terrain_break" : "hud.singulo_arsenal.terrain_protect");
            mode = Component.translatable("hud.singulo_arsenal.magazine", JetCannonItem.shotsLeft(held), Rules.CANNON_MAGAZINE, terrain);
        }
        if (mode != null) text(gui, font, mode, right - font.width(mode), y, argb(0xFFE2A0, alpha));
    }

    /** Round the crosshair: the railgun's charge and the cannon's rounds. */
    private static void reticle(GuiGraphicsExtractor gui, Minecraft mc, float partial, int w, int h, int color, float alpha) {
        ItemStack held = mc.player.getMainHandItem();
        long now = mc.level.getGameTime();
        float cx = w / 2F, cy = h / 2F, radius = 11;
        if (held.getItem() instanceof AssemblyRailgunItem) {
            ring(gui, cx, cy, radius, 1, 0, 1, argb(color, 0.22F * alpha));
            for (int stage : Rules.RAIL_STAGES) {
                float angle = Mth.TWO_PI * stage / Rules.RAIL_CHARGE - Mth.HALF_PI;
                line(gui, cx + Mth.cos(angle) * (radius - 2.5F), cy + Mth.sin(angle) * (radius - 2.5F),
                        cx + Mth.cos(angle) * (radius + 2.5F), cy + Mth.sin(angle) * (radius + 2.5F), 1, argb(color, 0.6F * alpha));
            }
            float t = AssemblyRailgunItem.chargeTicks(held, now, partial);
            if (t >= 0) {
                boolean locked = t >= Rules.RAIL_CHARGE - Rules.RAIL_LOCK;
                boolean blink = locked && ((int) ((now + partial) * 0.8F)) % 2 == 0;
                int c = argb(blink ? WHITE : color, alpha);
                ring(gui, cx, cy, radius, 1.6F, 0, Rules.railCharge(t), c);
                if (locked) {
                    // Locked: four marks close in on the aim point.
                    for (int i = 0; i < 4; i++) {
                        float angle = Mth.HALF_PI * i + Mth.PI / 4;
                        line(gui, cx + Mth.cos(angle) * (radius + 5), cy + Mth.sin(angle) * (radius + 5),
                                cx + Mth.cos(angle) * (radius + 1.5F), cy + Mth.sin(angle) * (radius + 1.5F), 1, c);
                    }
                }
            } else {
                float cooling = mc.player.getCooldowns().getCooldownPercent(held, partial);
                if (cooling > 0) ring(gui, cx, cy, radius, 1.2F, 0, 1 - cooling, argb(color, 0.5F * alpha));
            }
        } else if (held.getItem() instanceof JetCannonItem) {
            int left = JetCannonItem.shotsLeft(held), rounds = Rules.CANNON_MAGAZINE;
            for (int i = 0; i < rounds; i++) {
                float x = cx - (rounds - 1) * 4 + i * 8, y = cy + 15;
                rect(gui, x - 1.5F, y - 1.5F, x + 1.5F, y + 1.5F, argb(i < left ? color : 0x40484F, alpha));
            }
            float reload = Weapons.reloadProgress(held, now, partial);
            if (reload >= 0) ring(gui, cx, cy, radius, 1.2F, 0, reload, argb(0xFFC36B, alpha));
            float charge = JetCannonItem.chargeProgress(held, now, partial);
            if (charge >= 0) ring(gui, cx, cy, radius, 1.6F, 0, charge, argb(color, alpha));
        }
    }

    /**
     * [ ] markers. What the wearer is looking at is marked in white with its name, health and distance. The Meissner helmet's SQUID
     * magnetometer also marks every hostile thing within its range, through walls, fainter with distance; those out of view are shown
     * by a pointer round the middle of the visor.
     */
    private static void targets(GuiGraphicsExtractor gui, Minecraft mc, float partial, int w, int h, int color, float alpha) {
        if (!projected) return;
        Vec3 from = mc.player.getEyePosition(partial);
        if (worn == ArmorSet.MEISSNER) {
            for (LivingEntity enemy : mc.level.getEntitiesOfClass(LivingEntity.class, mc.player.getBoundingBox().inflate(Rules.SQUID_RANGE),
                    e -> e instanceof Enemy && e.isAlive())) {
                if (enemy.getId() == targetId) continue;
                double distance = center(enemy, partial).distanceTo(from);
                if (distance > Rules.SQUID_RANGE) continue;
                float fade = alpha * (float) (0.75 * (1 - distance / Rules.SQUID_RANGE) + 0.25);
                int c = enemy.getMaxHealth() >= 100 ? BOSS : color;
                float[] box = screenBox(enemy, partial, w, h);
                if (box != null) bracket(gui, box, argb(c, fade), 0);
                else pointer(gui, center(enemy, partial), w, h, argb(c, fade));
            }
        }
        Entity picked = targetId < 0 ? null : mc.level.getEntity(targetId);
        if (picked instanceof LivingEntity target && target.isAlive()) {
            float[] box = screenBox(target, partial, w, h);
            if (box == null) return;
            // The lock tightens onto the target as it is picked up.
            float pulse = 1.5F * (1 + Mth.sin(Util.getMillis() / 160F));
            bracket(gui, box, argb(WHITE, alpha), pulse);
            tag(gui, mc.font, target, box, from.distanceTo(center(target, partial)), w, color, alpha);
        }
    }

    /** Name, health and distance beside a marked target, on whichever side has room. */
    private static void tag(GuiGraphicsExtractor gui, Font font, LivingEntity target, float[] box, double distance, int w, int color, float alpha) {
        String name = font.plainSubstrByWidth(target.getDisplayName().getString(), 90);
        Component range = Component.translatable("hud.singulo_arsenal.visor.distance", String.format("%.1f", distance));
        int width = Math.max(Math.max(font.width(name), font.width(range)), 40);
        boolean left = box[2] + 6 + width > w - 4;
        float x = left ? box[0] - 6 - width : box[2] + 6, y = box[1];
        // A dark plate with a lit edge, so the tag reads over a bright sky and over other markers.
        rect(gui, x - 3, y - 3, x + width + 3, y + 26, argb(0x04080C, 0.55F * alpha));
        rect(gui, left ? x + width + 2 : x - 3, y - 3, left ? x + width + 3 : x - 2, y + 26, argb(color, alpha));
        text(gui, font, Component.literal(name), (int) x, (int) y, argb(WHITE, alpha));
        float health = Mth.clamp(target.getHealth() / Math.max(1, target.getMaxHealth()), 0, 1);
        bar(gui, x, y + 11, 40, health, health < 0.3F ? WARN : color, alpha);
        text(gui, font, range, (int) x, (int) y + 16, argb(color, alpha));
    }

    private static void bootText(GuiGraphicsExtractor gui, Minecraft mc, float boot, int w, int h, int color) {
        float fade = appear(boot, 450) * (1 - Mth.clamp((boot - 1700) / 500, 0, 1));
        if (fade <= 0) return;
        Font font = mc.font;
        // Above the middle, clear of anything the crosshair is on.
        float cx = w / 2F, y = Math.max(46, h / 2F - 80);
        centered(gui, font, Component.translatable("hud.singulo_arsenal." + worn.id).getString(), cx, y, argb(color, fade));
        typed(gui, font, Component.translatable("hud.singulo_arsenal.visor.online").getString(), cx, y + 12, boot - 650, argb(WHITE, fade));
        if (worn == ArmorSet.MEISSNER) {
            typed(gui, font, Component.translatable("hud.singulo_arsenal.visor.squid").getString(), cx, y + 24, boot - 1050, argb(color, fade));
        }
    }

    /** A line of text typed out a character every 35 ms, centered on where its whole length will lie. */
    private static void typed(GuiGraphicsExtractor gui, Font font, String line, float cx, float y, float since, int argb) {
        if (since <= 0 || argb == 0) return;
        int shown = Math.min(line.length(), (int) (since / 35));
        float x = cx - font.width(line) / 2F;
        gui.text(font, line.substring(0, shown), (int) x, (int) y, argb, true);
        if (shown < line.length()) {
            float caret = x + font.width(line.substring(0, shown)) + 1;
            rect(gui, caret, y, caret + 4, y + 8, argb);
        }
    }

    // ---- World to visor ----------------------------------------------------------------------------------------------

    private static Vec3 center(Entity entity, float partial) {
        return entity.getPosition(partial).add(0, entity.getBbHeight() / 2, 0);
    }

    /** Where a world point lands on the visor, or null behind the eye. */
    private static float[] toScreen(Vec3 point, int w, int h) {
        Vector4f clip = new Vector4f((float) (point.x - eye.x), (float) (point.y - eye.y), (float) (point.z - eye.z), 1);
        VIEW.transform(clip);
        PROJECTION.transform(clip);
        if (clip.w <= 0.05F) return null;
        return new float[]{(clip.x / clip.w * 0.5F + 0.5F) * w, (0.5F - clip.y / clip.w * 0.5F) * h};
    }

    /** The screen rectangle round an entity's box, or null if any of it is behind the eye or all of it off the visor. */
    private static float[] screenBox(Entity entity, float partial, int w, int h) {
        AABB box = entity.getBoundingBox().move(entity.getPosition(partial).subtract(entity.position())).inflate(0.05);
        float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            float[] p = toScreen(new Vec3((i & 1) == 0 ? box.minX : box.maxX, (i & 2) == 0 ? box.minY : box.maxY, (i & 4) == 0 ? box.minZ : box.maxZ), w, h);
            if (p == null) return null;
            x0 = Math.min(x0, p[0]);
            y0 = Math.min(y0, p[1]);
            x1 = Math.max(x1, p[0]);
            y1 = Math.max(y1, p[1]);
        }
        if (x1 < 0 || y1 < 0 || x0 > w || y0 > h) return null;
        return new float[]{x0, y0, x1, y1};
    }

    /** A [ ] round a screen box, opened out by {@code spread}. */
    private static void bracket(GuiGraphicsExtractor gui, float[] box, int argb, float spread) {
        if (argb == 0) return;
        float cx = (box[0] + box[2]) / 2, cy = (box[1] + box[3]) / 2;
        float hw = Math.max(5, (box[2] - box[0]) / 2 + 2 + spread), hh = Math.max(6, (box[3] - box[1]) / 2 + 2 + spread);
        float x0 = cx - hw, x1 = cx + hw, y0 = cy - hh, y1 = cy + hh, tick = Math.min(4, hw / 2);
        rect(gui, x0, y0, x0 + 1, y1, argb);
        rect(gui, x0, y0, x0 + tick, y0 + 1, argb);
        rect(gui, x0, y1 - 1, x0 + tick, y1, argb);
        rect(gui, x1 - 1, y0, x1, y1, argb);
        rect(gui, x1 - tick, y0, x1, y0 + 1, argb);
        rect(gui, x1 - tick, y1 - 1, x1, y1, argb);
    }

    /** A pointer on a ring round the middle of the visor, toward something out of view. */
    private static void pointer(GuiGraphicsExtractor gui, Vec3 point, int w, int h, int argb) {
        if (argb == 0) return;
        Vector4f view = VIEW.transform(new Vector4f((float) (point.x - eye.x), (float) (point.y - eye.y), (float) (point.z - eye.z), 1));
        float dx = view.x, dy = -view.y, length = Mth.sqrt(dx * dx + dy * dy);
        if (length < 1.0E-4F) {
            dx = 0;
            dy = 1;
        } else {
            dx /= length;
            dy /= length;
        }
        // Kept clear of the hotbar and the status bars over it.
        float rx = Math.min(w * 0.42F, h * 0.55F), ry = Math.min(h * 0.38F, h / 2F - 62);
        float x = w / 2F + dx * rx, y = h / 2F + dy * ry, nx = -dy;
        triangle(gui, x + dx * 6, y + dy * 6, x + nx * 3.5F, y + dx * 3.5F, x - nx * 3.5F, y - dx * 3.5F, argb);
    }

    // ---- Drawing -----------------------------------------------------------------------------------------------------

    private static float ease(float x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    private static long seconds(long ticks) {
        return Math.max(0, (ticks + 19) / 20);
    }

    /** A colour at an opacity, or 0 when too faint to draw (the font treats an alpha under 4 as opaque). */
    private static int argb(int rgb, float alpha) {
        int a = (int) (Mth.clamp(alpha, 0, 1) * 255);
        return a < 5 ? 0 : (a << 24) | (rgb & 0xFFFFFF);
    }

    private static void text(GuiGraphicsExtractor gui, Font font, Component line, int x, int y, int argb) {
        if (argb != 0) gui.text(font, line, x, y, argb, true);
    }

    private static void centered(GuiGraphicsExtractor gui, Font font, String line, float cx, float y, int argb) {
        if (argb != 0) gui.text(font, line, (int) (cx - font.width(line) / 2F), (int) y, argb, true);
    }

    private static void icon(GuiGraphicsExtractor gui, ItemStack stack, float x, float y, float scale) {
        gui.pose().pushMatrix();
        gui.pose().translate(x, y);
        gui.pose().scale(scale, scale);
        gui.item(stack, 0, 0);
        gui.pose().popMatrix();
    }

    /** A charge as a row of cells, the last few in red when low. */
    private static void segments(GuiGraphicsExtractor gui, float x, float y, int cells, float fraction, int color, float alpha) {
        int lit = Math.round(Mth.clamp(fraction, 0, 1) * cells);
        int on = argb(fraction < 0.2F ? WARN : color, alpha), off = argb(color, 0.15F * alpha);
        for (int i = 0; i < cells; i++) rect(gui, x + i * 4, y, x + i * 4 + 3, y + 4, i < lit ? on : off);
    }

    private static void bar(GuiGraphicsExtractor gui, float x, float y, float width, float fraction, int color, float alpha) {
        rect(gui, x, y, x + width, y + 2, argb(color, 0.15F * alpha));
        rect(gui, x, y, x + width * Mth.clamp(fraction, 0, 1), y + 2, argb(fraction < 0.2F ? WARN : color, alpha));
    }

    /** An arc of a ring from {@code from} to {@code to} of a full turn, clockwise from the top. */
    private static void ring(GuiGraphicsExtractor gui, float cx, float cy, float radius, float thickness, float from, float to, int argb) {
        if (argb == 0 || to <= from) return;
        int steps = Math.max(2, (int) (48 * (to - from)));
        float inner = radius - thickness / 2, outer = radius + thickness / 2;
        for (int i = 0; i < steps; i++) {
            float a0 = Mth.TWO_PI * Mth.lerp((float) i / steps, from, to) - Mth.HALF_PI;
            float a1 = Mth.TWO_PI * Mth.lerp((float) (i + 1) / steps, from, to) - Mth.HALF_PI;
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0), c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            quad(gui, cx + c0 * inner, cy + s0 * inner, cx + c0 * outer, cy + s0 * outer, cx + c1 * outer, cy + s1 * outer,
                    cx + c1 * inner, cy + s1 * inner, argb, argb, argb, argb);
        }
    }

    private static void line(GuiGraphicsExtractor gui, float x0, float y0, float x1, float y1, float thickness, int argb) {
        float dx = x1 - x0, dy = y1 - y0, length = Mth.sqrt(dx * dx + dy * dy);
        if (argb == 0 || length < 1.0E-3F) return;
        float nx = -dy / length * thickness / 2, ny = dx / length * thickness / 2;
        quad(gui, x0 + nx, y0 + ny, x0 - nx, y0 - ny, x1 - nx, y1 - ny, x1 + nx, y1 + ny, argb, argb, argb, argb);
    }

    private static void rect(GuiGraphicsExtractor gui, float x0, float y0, float x1, float y1, int argb) {
        if (argb != 0 && x1 > x0 && y1 > y0) quad(gui, x0, y0, x0, y1, x1, y1, x1, y0, argb, argb, argb, argb);
    }

    private static void triangle(GuiGraphicsExtractor gui, float x0, float y0, float x1, float y1, float x2, float y2, int argb) {
        if (argb != 0) quad(gui, x0, y0, x1, y1, x2, y2, x2, y2, argb, argb, argb, argb);
    }

    /**
     * A quad with a colour at each corner. The GUI culls back faces, so the corners are put in the winding vanilla's own fills use,
     * whichever way they were given.
     */
    private static void quad(GuiGraphicsExtractor gui, float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3,
                             int c0, int c1, int c2, int c3) {
        float area = (x0 * y1 - x1 * y0) + (x1 * y2 - x2 * y1) + (x2 * y3 - x3 * y2) + (x3 * y0 - x0 * y3);
        var pose = new Matrix3x2f(gui.pose());
        int left = Mth.floor(Math.min(Math.min(x0, x1), Math.min(x2, x3)));
        int top = Mth.floor(Math.min(Math.min(y0, y1), Math.min(y2, y3)));
        int right = Mth.ceil(Math.max(Math.max(x0, x1), Math.max(x2, x3)));
        int bottom = Mth.ceil(Math.max(Math.max(y0, y1), Math.max(y2, y3)));
        var scissor = gui.peekScissorStack();
        var bounds = new ScreenRectangle(left, top, right - left, bottom - top).transformMaxBounds(pose);
        if (scissor != null) bounds = scissor.intersection(bounds);
        if (bounds == null) return;
        if (area <= 0) {
            gui.submitGuiElementRenderState(new VisorQuad(pose, x0, y0, x1, y1, x2, y2, x3, y3, c0, c1, c2, c3, scissor, bounds));
        } else {
            gui.submitGuiElementRenderState(new VisorQuad(pose, x3, y3, x2, y2, x1, y1, x0, y0, c3, c2, c1, c0, scissor, bounds));
        }
    }

    private record VisorQuad(Matrix3x2fc pose, float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3,
                             int c0, int c1, int c2, int c3, ScreenRectangle scissorArea, ScreenRectangle bounds)
            implements GuiElementRenderState {
        @Override public void buildVertices(VertexConsumer out) {
            out.addVertexWith2DPose(pose, x0, y0).setColor(c0);
            out.addVertexWith2DPose(pose, x1, y1).setColor(c1);
            out.addVertexWith2DPose(pose, x2, y2).setColor(c2);
            out.addVertexWith2DPose(pose, x3, y3).setColor(c3);
        }
        @Override public RenderPipeline pipeline() { return RenderPipelines.GUI; }
        @Override public TextureSetup textureSetup() { return TextureSetup.noTexture(); }
    }
}

package io.github.genichimaruo.singuloarsenal.weapon;

import io.github.genichimaruo.singuloarsenal.core.ArsenalDamage;
import io.github.genichimaruo.singuloarsenal.core.ArsenalData;
import io.github.genichimaruo.singuloarsenal.core.Fe;
import io.github.genichimaruo.singuloarsenal.core.Rules;
import io.github.genichimaruo.singuloarsenal.net.FxPayload;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The gunner android's folding railgun, built from her own design record. Carried, it rides folded across the lower back. Drawn, its
 * parts fly round the body in light and lock together in the hands. Left click charges it: the three coils light in turn and the shot
 * goes off by itself, piercing everything along a straight line until a wall stops it.
 */
public final class AssemblyRailgunItem extends Item implements ArsenalWeapon {
    /** When each player last drew the gun, and the last tick it was seen in their hand. */
    private record Drawn(long since, long seen) {}

    /** Kept per side: the owner's client runs the same checks, so it never asks for a charge the server would refuse. */
    private static final Map<UUID, Drawn> SERVER_DRAWN = new HashMap<>(), CLIENT_DRAWN = new HashMap<>();

    private static Map<UUID, Drawn> drawn(Level level) {
        return level.isClientSide ? CLIENT_DRAWN : SERVER_DRAWN;
    }

    public AssemblyRailgunItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant());
    }

    @Override public int capacity() { return Rules.RAIL_CAPACITY; }
    @Override public int stage() { return 5; }
    @Override public InteractionResult useOn(UseOnContext context) { return Fe.chargeFromBlock(context); }
    @Override public boolean shouldCauseReequipAnimation(ItemStack from, ItemStack to, boolean changed) { return !ItemStack.isSameItem(from, to); }
    @Override public boolean isBarVisible(ItemStack stack) { return true; }
    @Override public int getBarWidth(ItemStack stack) { return Math.round(13F * Fe.stored(stack) / Math.max(1, Fe.capacity(stack))); }
    @Override public int getBarColor(ItemStack stack) { return 0x6EF0D2; }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!(entity instanceof Player player)) return;
        if (player.getMainHandItem() != stack) {
            // Putting the gun away drops the charge.
            if (!level.isClientSide && ArsenalData.has(stack, ArsenalData.CHARGE_UNTIL)) ArsenalData.remove(stack, ArsenalData.CHARGE_UNTIL);
            return;
        }
        long now = level.getGameTime();
        Map<UUID, Drawn> all = drawn(level);
        Drawn drawn = all.get(player.getUUID());
        // A gap of even one tick means the gun was put away (or the player left) and has to be assembled again.
        if (drawn == null || drawn.seen < now - 1) {
            drawn = new Drawn(now, now);
            if (!level.isClientSide) Weapons.sound(player, "android.railgun_assemble", 0.8F, 1);
        }
        all.put(player.getUUID(), new Drawn(drawn.since, now));
        if (level instanceof ServerLevel server && player instanceof ServerPlayer shooter) tickCharge(stack, shooter, server);
    }

    /** Whether the parts have reached the hands. Public so GameTests exercise the real path. */
    public static boolean assembled(Player player, long now) {
        Drawn drawn = drawn(player.level()).get(player.getUUID());
        return drawn != null && drawn.seen >= now - 1 && now - drawn.since >= Rules.RAIL_ASSEMBLE;
    }

    /** Ticks into the charge, including the frame fraction, or -1 when not charging. Stored on the stack, so every client sees it. */
    public static float chargeTicks(ItemStack stack, long now, float partial) {
        long remaining = ArsenalData.time(stack, ArsenalData.CHARGE_UNTIL) - now;
        return remaining <= 0 || remaining > Rules.RAIL_CHARGE ? -1 : Rules.RAIL_CHARGE - remaining + partial;
    }

    /**
     * Whether a click could start a charge now. Run on the client as well, to avoid sending clicks the server would refuse. Energy is
     * left to the server, which tells the player when it runs short.
     */
    public static boolean ready(Player player, ItemStack stack, long now) {
        return stack.getItem() instanceof AssemblyRailgunItem item && assembled(player, now) && chargeTicks(stack, now, 0) < 0
                && !player.getCooldowns().isOnCooldown(item);
    }

    /** The left-click packet lands here. It carries no values; everything is decided from server state. */
    public static boolean tryCharge(ServerPlayer player) {
        ItemStack stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof AssemblyRailgunItem) || !player.isAlive() || player.isSpectator()) return false;
        long now = player.serverLevel().getGameTime();
        if (!ready(player, stack, now)) return false;
        if (Fe.stored(stack) < Rules.RAIL_SHOT_FE) {
            player.displayClientMessage(Component.translatable("message.singulo_arsenal.no_energy"), true);
            return false;
        }
        ArsenalData.set(stack, ArsenalData.CHARGE_UNTIL, now + Rules.RAIL_CHARGE);
        Weapons.sound(player, "android.railgun_charge", 1, 1);
        return true;
    }

    /** The charge ran its full length: the shot goes off. Public so GameTests exercise the real path. */
    public static void tickCharge(ItemStack stack, ServerPlayer player, ServerLevel level) {
        long until = ArsenalData.time(stack, ArsenalData.CHARGE_UNTIL);
        long now = level.getGameTime();
        if (until == 0 || now < until) return;
        ArsenalData.remove(stack, ArsenalData.CHARGE_UNTIL);
        // A charge left over from before a relog must not go off by itself.
        if (now - until <= 2) fire(stack, player, level);
    }

    /** Public so GameTests exercise the real path. Returns how many targets were hit, or -1 when the shot never went off. */
    public static int fire(ItemStack stack, ServerPlayer player, ServerLevel level) {
        if (!Fe.spend(stack, Rules.RAIL_SHOT_FE)) {
            player.displayClientMessage(Component.translatable("message.singulo_arsenal.no_energy"), true);
            return -1;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        Vec3 end = level.clip(new ClipContext(eye, eye.add(look.scale(Rules.RAIL_RANGE)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getLocation();
        var source = ArsenalDamage.source(level, ArsenalDamage.RAIL, player);
        float damage = Weapons.amplified(stack, Rules.RAIL_DAMAGE);
        List<LivingEntity> hit = ArsenalDamage.along(player, eye, end, Rules.RAIL_RADIUS);
        for (LivingEntity target : hit) target.hurt(source, damage);
        player.getCooldowns().addCooldown(stack.getItem(), Weapons.cooled(stack, Rules.RAIL_COOLDOWN));
        FxPayload.sendLine(level, FxPayload.RAIL, player, muzzle(player), end);
        Weapons.sound(player, "android.railgun_fire", 6, 1);
        return hit.size();
    }

    /** Roughly where the muzzle is from the eye. Clients that drew the gun this frame use the drawn muzzle instead. */
    public static Vec3 muzzle(Player player) {
        Vec3 look = player.getLookAngle().normalize();
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        right = right.lengthSqr() < 1.0E-6 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 up = right.cross(look);
        int side = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? 1 : -1;
        return player.getEyePosition().add(look.scale(1.1)).add(right.scale(0.3 * side)).add(up.scale(-0.25));
    }

    @Override
    public void appendHoverText(ItemStack stack, Level context, List<Component> lines, TooltipFlag flag) {
        Weapons.describe(BuiltInRegistries.ITEM.getKey(this).getPath(), stack, stage(), lines);
    }

    @Override
    public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> consumer) {
        io.github.genichimaruo.singuloarsenal.client.ArsenalClient.extensions(consumer);
    }

    /** Forget a player who left, so a rejoin assembles the gun again. */
    public static void forget(Player player) {
        SERVER_DRAWN.remove(player.getUUID());
        CLIENT_DRAWN.remove(player.getUUID());
    }
}

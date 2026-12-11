package io.github.genichimaruo.singuloarsenal.weapon;

import io.github.genichimaruo.singuloarsenal.net.CarryPayload;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Tells clients who carries the railgun, so it can be drawn folded on their back. */
public final class RailgunCarry {
    private static final int CHECK_EVERY = 5;
    private static final Map<UUID, Boolean> SENT = new HashMap<>();

    private RailgunCarry() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(RailgunCarry::tick);
        NeoForge.EVENT_BUS.addListener(RailgunCarry::startTracking);
        NeoForge.EVENT_BUS.addListener(RailgunCarry::loggedOut);
    }

    public static boolean carrying(Player player) {
        for (ItemStack stack : player.getInventory().items) if (stack.getItem() instanceof AssemblyRailgunItem) return true;
        for (ItemStack stack : player.getInventory().offhand) if (stack.getItem() instanceof AssemblyRailgunItem) return true;
        return false;
    }

    private static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % CHECK_EVERY != 0) return;
        boolean carrying = carrying(player);
        Boolean sent = SENT.put(player.getUUID(), carrying);
        if (sent == null ? !carrying : sent == carrying) return;
        var payload = new CarryPayload(player.getId(), carrying);
        // GameTest and other fake players have no negotiated channel.
        for (ServerPlayer viewer : player.serverLevel().players()) {
            if (viewer.connection != null && viewer.connection.hasChannel(CarryPayload.TYPE)) PacketDistributor.sendToPlayer(viewer, payload);
        }
    }

    /** A player coming into view brings their current state with them. */
    private static void startTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer target && event.getEntity() instanceof ServerPlayer viewer
                && viewer.connection != null && viewer.connection.hasChannel(CarryPayload.TYPE)) {
            PacketDistributor.sendToPlayer(viewer, new CarryPayload(target.getId(), carrying(target)));
        }
    }

    private static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        SENT.remove(event.getEntity().getUUID());
        AssemblyRailgunItem.forget(event.getEntity());
    }
}

package io.github.genichimaruo.singuloarsenal.net;
import io.github.genichimaruo.singuloarsenal.weapon.JetCannonItem;
import java.util.function.Supplier;
import net.minecraftforge.network.NetworkEvent;
/** The server decides whether the held cannon may fire. */
public record FirePayload() {
    public static final FirePayload INSTANCE = new FirePayload();
    public static void handle(FirePayload packet, Supplier<NetworkEvent.Context> context) {
        var player = context.get().getSender();
        if (player != null) {
            if (player.getMainHandItem().getItem() instanceof io.github.genichimaruo.singuloarsenal.weapon.AssemblyRailgunItem) {
                io.github.genichimaruo.singuloarsenal.weapon.AssemblyRailgunItem.tryCharge(player);
            } else JetCannonItem.tryFire(player);
        }
        context.get().setPacketHandled(true);
    }
}

package io.github.genichimaruo.singuloarsenal.net;

import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** Server-owned railgun state used only by the receiving client. */
public record CarryPayload(int entity, boolean carrying) {
    private static Consumer<CarryPayload> clientHandler = carry -> {};
    public static void encode(CarryPayload carry, FriendlyByteBuf buffer) {
        buffer.writeVarInt(carry.entity);
        buffer.writeBoolean(carry.carrying);
    }
    public static CarryPayload decode(FriendlyByteBuf buffer) { return new CarryPayload(buffer.readVarInt(), buffer.readBoolean()); }
    public static void setClientHandler(Consumer<CarryPayload> handler) { clientHandler = handler; }
    public static void handle(CarryPayload carry, Supplier<NetworkEvent.Context> context) {
        clientHandler.accept(carry);
        context.get().setPacketHandled(true);
    }
}

package io.github.genichimaruo.singuloarsenal.net;

import io.github.genichimaruo.singuloarsenal.SinguloArsenal;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Whether a player carries the railgun anywhere in their inventory. Clients only ever see other players' hands and armor, but the
 * folded gun is drawn on the back of whoever carries it. Purely cosmetic.
 */
public record CarryPayload(int entity, boolean carrying) implements CustomPacketPayload {
    public static final Type<CarryPayload> TYPE = new Type<>(SinguloArsenal.id("carry"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CarryPayload> CODEC = StreamCodec.of((buf, carry) -> {
        buf.writeVarInt(carry.entity);
        buf.writeBoolean(carry.carrying);
    }, buf -> new CarryPayload(buf.readVarInt(), buf.readBoolean()));

    private static Consumer<CarryPayload> clientHandler = carry -> {};

    public static void setClientHandler(Consumer<CarryPayload> handler) { clientHandler = handler; }

    public static void handle(CarryPayload carry, IPayloadContext context) {
        context.enqueueWork(() -> clientHandler.accept(carry));
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

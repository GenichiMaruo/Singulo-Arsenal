package io.github.genichimaruo.singuloarsenal.net;

import io.github.genichimaruo.singuloarsenal.SinguloArsenal;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Tells a player's own client whether they have found the railgun's design memory, so JEI can list the gun. */
public record RailgunDesignPayload(boolean known) implements CustomPacketPayload {
    public static final Type<RailgunDesignPayload> TYPE = new Type<>(SinguloArsenal.id("railgun_design"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RailgunDesignPayload> CODEC = StreamCodec.of(
            (buf, design) -> buf.writeBoolean(design.known), buf -> new RailgunDesignPayload(buf.readBoolean()));

    private static Consumer<RailgunDesignPayload> clientHandler = design -> {};

    public static void setClientHandler(Consumer<RailgunDesignPayload> handler) { clientHandler = handler; }

    public static void handle(RailgunDesignPayload design, IPayloadContext context) {
        context.enqueueWork(() -> clientHandler.accept(design));
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

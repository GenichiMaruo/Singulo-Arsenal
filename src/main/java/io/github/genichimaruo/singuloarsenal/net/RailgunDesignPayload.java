package io.github.genichimaruo.singuloarsenal.net;

import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** Server-owned railgun state used only by the receiving client. */
public record RailgunDesignPayload(boolean known) {
    private static Consumer<RailgunDesignPayload> clientHandler = design -> {};
    public static void encode(RailgunDesignPayload design, FriendlyByteBuf buffer) {
        buffer.writeBoolean(design.known);
    }
    public static RailgunDesignPayload decode(FriendlyByteBuf buffer) { return new RailgunDesignPayload(buffer.readBoolean()); }
    public static void setClientHandler(Consumer<RailgunDesignPayload> handler) { clientHandler = handler; }
    public static void handle(RailgunDesignPayload design, Supplier<NetworkEvent.Context> context) {
        clientHandler.accept(design);
        context.get().setPacketHandled(true);
    }
}

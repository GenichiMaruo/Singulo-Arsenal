package io.github.genichimaruo.singuloarsenal.net;

import io.github.genichimaruo.singuloarsenal.SinguloArsenal;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

public final class ArsenalNetwork {
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(SinguloArsenal.id("main"), () -> "3", "3"::equals, "3"::equals);
    private ArsenalNetwork() {}
    public static void register() {
        CHANNEL.messageBuilder(AbilityPayload.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder((packet, buffer) -> {}).decoder(buffer -> AbilityPayload.INSTANCE)
                .consumerMainThread(AbilityPayload::handle).add();
        CHANNEL.messageBuilder(FxPayload.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(FxPayload::encode).decoder(FxPayload::decode)
                .consumerMainThread(FxPayload::handle).add();
        CHANNEL.messageBuilder(FirePayload.class, 2, NetworkDirection.PLAY_TO_SERVER)
                .encoder((packet, buffer) -> {}).decoder(buffer -> FirePayload.INSTANCE)
                .consumerMainThread(FirePayload::handle).add();
        CHANNEL.messageBuilder(ScanPayload.class, 3, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ScanPayload::encode).decoder(ScanPayload::decode)
                .consumerMainThread(ScanPayload::handle).add();
        CHANNEL.messageBuilder(CarryPayload.class, 4, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(CarryPayload::encode).decoder(CarryPayload::decode)
                .consumerMainThread(CarryPayload::handle).add();
        CHANNEL.messageBuilder(RailgunDesignPayload.class, 5, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(RailgunDesignPayload::encode).decoder(RailgunDesignPayload::decode)
                .consumerMainThread(RailgunDesignPayload::handle).add();
    }
}

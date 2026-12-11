package io.github.genichimaruo.singuloarsenal.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.genichimaruo.singuloarsenal.ArsenalItems;
import io.github.genichimaruo.singuloarsenal.SinguloArsenal;
import io.github.genichimaruo.singuloarsenal.core.Tips;
import io.github.genichimaruo.singuloarsenal.module.ModuleContent;
import io.github.genichimaruo.singuloarsenal.net.AbilityPayload;
import io.github.genichimaruo.singuloarsenal.net.FirePayload;
import io.github.genichimaruo.singuloarsenal.weapon.CasimirBladeItem;
import io.github.genichimaruo.singuloarsenal.weapon.JetCannonItem;
import io.github.genichimaruo.singuloarsenal.weapon.TidalReaverItem;
import io.github.genichimaruo.singuloarsenal.weapon.Weapons;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.entity.ArmorStandRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import org.lwjgl.glfw.GLFW;

public final class ArsenalClient {
    // G and H are taken by Singulo. Rebindable in Controls.
    private static final KeyMapping ABILITY = new KeyMapping("key.singulo_arsenal.ability", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_V, "key.categories.singulo_arsenal");

    private static boolean triggerPulled, triggerHeld;
    private static int triggerWait;

    public static void register() {
        IEventBus bus = net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext.get().getModEventBus();
        bus.addListener(ArsenalClient::keys);
        bus.addListener(ArsenalClient::layers);
        bus.addListener(JetTube::registerShaders);
        bus.addListener(ArsenalClient::machineRenderers);
        bus.addListener(ArsenalClient::screens);
        FxClient.register();
        RailgunClient.register();
        VisorHud.register(bus);
        Tips.detail = net.minecraft.client.gui.screens.Screen::hasShiftDown;
        MinecraftForge.EVENT_BUS.addListener(ArsenalClient::tick);
        MinecraftForge.EVENT_BUS.addListener(ArsenalClient::trigger);
        MinecraftForge.EVENT_BUS.addListener(ArsenalClient::hand);
    }

    private static void keys(RegisterKeyMappingsEvent event) {
        event.register(ABILITY);
    }

    public static void extensions(java.util.function.Consumer<IClientItemExtensions> consumer) {
        IClientItemExtensions gear = new IClientItemExtensions() {
            private GearRenderer renderer;
            @Override public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) renderer = new GearRenderer();
                return renderer;
            }
            @Override public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
                if (hand != InteractionHand.MAIN_HAND) return null;
                if (stack.getItem() instanceof JetCannonItem) {
                    boolean reloading = Weapons.reloadProgress(stack, entity.level().getGameTime(), 0) >= 0;
                    return reloading ? CannonReloadPose.pose() : HumanoidModel.ArmPose.CROSSBOW_HOLD;
                }
                // Shouldered and aimed along the view, both hands on it.
                if (stack.getItem() instanceof io.github.genichimaruo.singuloarsenal.weapon.AssemblyRailgunItem) return HumanoidModel.ArmPose.CROSSBOW_HOLD;
                if (stack.getItem() instanceof TidalReaverItem && TidalReaverItem.focusProgress(stack, entity.level().getGameTime(), 0) >= 0) return HumanoidModel.ArmPose.THROW_SPEAR;
                if (entity.isUsingItem() && stack.getItem() instanceof CasimirBladeItem) return HumanoidModel.ArmPose.BLOCK;
                return null;
            }
        };
        consumer.accept(gear);
    }

    private static void machineRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ModuleContent.INTEGRATOR_ENTITY.get(), IntegratorRenderer::new);
    }

    private static void screens(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent event) {
        event.enqueueWork(() -> net.minecraft.client.gui.screens.MenuScreens.register(ModuleContent.INTEGRATOR_MENU.get(), IntegratorScreen::new));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void layers(EntityRenderersEvent.AddLayers event) {
        for (var skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer renderer) {
                renderer.addLayer(new SuitLayer<>(renderer));
                renderer.addLayer(new RailgunLayer<>(renderer));
            }
        }
        if (event.getRenderer(EntityType.ARMOR_STAND) instanceof ArmorStandRenderer renderer) renderer.addLayer(new SuitLayer(renderer));
    }

    /** A main-hand cannon already draws its support arm. Keep the other held item out
     * of that first-person pass, without changing inventory or gameplay. */
    private static void hand(RenderHandEvent event) {
        if (event.getHand() == InteractionHand.OFF_HAND && holdingCannon(Minecraft.getInstance())) {
            event.setCanceled(true);
        }
    }

    private static boolean holdingCannon(Minecraft mc) {
        return mc.player != null && mc.player.getMainHandItem().getItem() instanceof JetCannonItem;
    }

    private static boolean holdingRailgun(Minecraft mc) {
        return mc.player != null && mc.player.getMainHandItem().getItem() instanceof io.github.genichimaruo.singuloarsenal.weapon.AssemblyRailgunItem;
    }

    /** With a gun in hand, left click is the trigger: it neither swings, breaks blocks nor hits at arm's length. */
    private static void trigger(InputEvent.InteractionKeyMappingTriggered event) {
        var mc = Minecraft.getInstance();
        if (!event.isAttack() || !(holdingCannon(mc) || holdingRailgun(mc))) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        // Vanilla repeats this event every tick while the button is held on a block.
        if (!triggerHeld) triggerPulled = true;
    }

    private static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        while (ABILITY.consumeClick()) {
            if (mc.player != null && mc.screen == null && mc.getConnection() != null) io.github.genichimaruo.singuloarsenal.net.ArsenalNetwork.CHANNEL.sendToServer(AbilityPayload.INSTANCE);
        }
        ActiveSounds.tick(mc);
        // One click, one shot: holding the button down does not fire again.
        boolean down = mc.options.keyAttack.isDown();
        boolean wanted = triggerPulled || (down && !triggerHeld);
        triggerPulled = false;
        triggerHeld = down;
        if (triggerWait > 0) triggerWait--;
        boolean ready = mc.level != null && (holdingCannon(mc) && JetCannonItem.ready(mc.player.getMainHandItem(), mc.level.getGameTime())
                || holdingRailgun(mc) && io.github.genichimaruo.singuloarsenal.weapon.AssemblyRailgunItem.ready(mc.player, mc.player.getMainHandItem(), mc.level.getGameTime()));
        if (wanted && triggerWait == 0 && mc.screen == null && ready && mc.getConnection() != null) {
            io.github.genichimaruo.singuloarsenal.net.ArsenalNetwork.CHANNEL.sendToServer(FirePayload.INSTANCE);
            // Long enough for the server's answer to reach this client, so one click is one packet.
            triggerWait = 4;
        }
    }
}

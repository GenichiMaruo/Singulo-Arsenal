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

import net.minecraft.client.renderer.entity.ArmorStandRenderer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.lwjgl.glfw.GLFW;

@Mod(value = SinguloArsenal.MOD_ID, dist = Dist.CLIENT)
public final class ArsenalClient {
    // G and H are taken by Singulo. Rebindable in Controls.
    private static final KeyMapping ABILITY = new KeyMapping("key.singulo_arsenal.ability", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_V, new KeyMapping.Category(net.minecraft.resources.Identifier.fromNamespaceAndPath("singulo_arsenal", "main")));

    private static boolean triggerPulled, triggerHeld;
    private static int triggerWait;

    public ArsenalClient(IEventBus bus) {
        bus.addListener(ArsenalClient::keys);
        bus.addListener(ArsenalClient::extensions);
        bus.addListener(ArsenalClient::layers);
        bus.addListener(JetTube::registerPipelines);
        bus.addListener(io.github.genichimaruo.singuloarsenal.client.art.ArsenalRenderTypes::register);
        bus.addListener(ArsenalClient::specialModels);
        bus.addListener(ArsenalRenderState::register);
        bus.addListener(ArsenalClient::machineRenderers);
        bus.addListener(ArsenalClient::screens);
        FxClient.register();
        RailgunClient.register();
        VisorHud.register(bus);
        Tips.detail = () -> InputConstants.isKeyDown(Minecraft.getInstance().getWindow(), GLFW.GLFW_KEY_LEFT_SHIFT) || InputConstants.isKeyDown(Minecraft.getInstance().getWindow(), GLFW.GLFW_KEY_RIGHT_SHIFT);
        NeoForge.EVENT_BUS.addListener(ArsenalClient::tick);
        NeoForge.EVENT_BUS.addListener(ArsenalClient::trigger);
        NeoForge.EVENT_BUS.addListener(ArsenalClient::hand);
    }

    private static void keys(RegisterKeyMappingsEvent event) {
        event.registerCategory(ABILITY.getCategory());
        event.register(ABILITY);
    }

    private static void extensions(RegisterClientExtensionsEvent event) {
        IClientItemExtensions gear = new IClientItemExtensions() {
            @Override public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
                if (hand != InteractionHand.MAIN_HAND) return null;
                if (stack.getItem() instanceof JetCannonItem) {
                    boolean reloading = Weapons.reloadProgress(stack, entity.level().getGameTime(), 0) >= 0;
                    return reloading ? CannonReloadPose.pose() : HumanoidModel.ArmPose.CROSSBOW_HOLD;
                }
                if (stack.getItem() instanceof io.github.genichimaruo.singuloarsenal.weapon.AssemblyRailgunItem) return HumanoidModel.ArmPose.CROSSBOW_HOLD;
                if (stack.getItem() instanceof TidalReaverItem && TidalReaverItem.focusProgress(stack, entity.level().getGameTime(), 0) >= 0) return HumanoidModel.ArmPose.THROW_TRIDENT;
                if (entity.isUsingItem() && stack.getItem() instanceof CasimirBladeItem) return HumanoidModel.ArmPose.BLOCK;
                return null;
            }
        };
        event.registerItem(gear, ArsenalItems.powered().toArray(new Item[0]));
        event.registerItem(gear, ModuleContent.INTEGRATOR_ITEM.get());
    }

    private static void specialModels(net.neoforged.neoforge.client.event.RegisterSpecialModelRendererEvent event) {
        event.register(net.minecraft.resources.Identifier.fromNamespaceAndPath("singulo_arsenal", "gear"), GearRenderer.Unbaked.CODEC);
    }
    private static void machineRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ModuleContent.INTEGRATOR_ENTITY.get(), IntegratorRenderer::new);
    }

    private static void screens(net.neoforged.neoforge.client.event.RegisterMenuScreensEvent event) {
        event.register(ModuleContent.INTEGRATOR_MENU.get(), IntegratorScreen::new);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void layers(EntityRenderersEvent.AddLayers event) {
        for (var skin : event.getSkins()) {
            if (event.getPlayerRenderer(skin) instanceof AvatarRenderer renderer) {
                renderer.addLayer(new SuitLayer<>(renderer));
                renderer.addLayer(new RailgunLayer(renderer));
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

    private static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        while (ABILITY.consumeClick()) {
            if (mc.player != null && mc.screen == null && mc.getConnection() != null) ClientPacketDistributor.sendToServer(AbilityPayload.INSTANCE);
        }
        ActiveSounds.tick(mc);
        // One click, one shot: holding the button down does not fire again.
        boolean down = mc.options.keyAttack.isDown();
        boolean wanted = triggerPulled || (down && !triggerHeld);
        triggerPulled = false;
        triggerHeld = down;
        if (triggerWait > 0) triggerWait--;
        boolean ready = mc.level != null && (holdingCannon(mc) && JetCannonItem.ready(mc.player.getMainHandItem(), mc.level.getGameTime())
                || holdingRailgun(mc) && RailgunClient.ready(mc.player));
        if (wanted && triggerWait == 0 && mc.screen == null && ready && mc.getConnection() != null) {
            ClientPacketDistributor.sendToServer(FirePayload.INSTANCE);
            // Long enough for the server's answer to reach this client, so one click is one packet.
            triggerWait = 4;
        }
    }
}

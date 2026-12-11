package io.github.genichimaruo.singuloarsenal.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.genichimaruo.singuloarsenal.client.art.RailgunArt;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;

/**
 * The railgun on a player, as the gunner android wears it: folded across the lower back while carried, its parts flying round the
 * body in light to the hands when drawn, and back again when put away. The hand-held item renderer stays out of third person.
 */
public final class RailgunLayer<T extends Player, M extends HumanoidModel<T>> extends RenderLayer<T, M> {
    private static final float PX = 1 / 16F;

    public RailgunLayer(RenderLayerParent<T, M> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, T player, float limbSwing, float limbSwingAmount,
                       float partial, float age, float netHeadYaw, float headPitch) {
        if (player.isInvisible()) return;
        RailgunClient.View view = RailgunClient.view(player, partial);
        if (view == null) return;
        M model = getParentModel();
        Matrix4f base = new Matrix4f(pose.last().pose());
        Matrix4f back = backFrame(pose, model);
        Matrix4f hand = RailgunArt.needsHands(view.phase(), view.t()) ? handFrame(pose, model, player, partial) : null;
        RailgunArt.draw(pose, buffers, light, base, back, hand, view.onBack(), view.phase(), view.t(),
                player.tickCount + partial, view.glow());
        if (hand != null) RailgunClient.rememberMuzzle(player, hand);
    }

    /**
     * Folded across the small of the back, muzzle to the wearer's left and raised a little, clear of a chestplate. The clamps press on
     * the back; the rest stands off it.
     */
    private Matrix4f backFrame(PoseStack pose, M model) {
        pose.pushPose();
        model.body.translateAndRotate(pose);
        pose.translate(0, 8.6F * PX, 4.0F * PX);
        pose.mulPose(Axis.ZP.rotationDegrees(-14));
        pose.scale(PX, PX, PX);
        Matrix4f frame = new Matrix4f(pose.last().pose());
        pose.popPose();
        return frame;
    }

    /**
     * Grip in the fist of the main arm, the barrel's axis just above it, then turned at the wrist so the barrel points exactly at
     * {@link RailgunClient#target}: the aiming line and the shot are drawn from this muzzle to that same point.
     */
    private Matrix4f handFrame(PoseStack pose, M model, T player, float partial) {
        boolean right = player.getMainArm() == HumanoidArm.RIGHT;
        pose.pushPose();
        (right ? model.rightArm : model.leftArm).translateAndRotate(pose);
        pose.translate((right ? -1 : 1) * PX, 10 * PX, -1.7F * PX);
        pose.mulPose(RailgunArt.TO_HAND);
        pose.scale(PX, PX, PX);
        // The origin is on the barrel's axis, so turning about it keeps the muzzle on the line to the target.
        RailgunClient.aimAt(pose, RailgunClient.target(player, partial), false);
        pose.translate(-RailgunArt.GRIP_X, 0, 0);
        Matrix4f frame = new Matrix4f(pose.last().pose());
        pose.popPose();
        return frame;
    }
}

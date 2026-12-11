package io.github.genichimaruo.singuloarsenal.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.genichimaruo.singuloarsenal.client.art.RailgunArt;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import org.joml.Matrix4f;

/**
 * The railgun on a player, as the gunner android wears it: folded across the lower back while carried, its parts flying round the
 * body in light to the hands when drawn, and back again when put away. The hand-held item renderer stays out of third person.
 */
public final class RailgunLayer<M extends HumanoidModel<AvatarRenderState>> extends RenderLayer<AvatarRenderState, M> {
    private static final float PX = 1 / 16F;

    public RailgunLayer(RenderLayerParent<AvatarRenderState, M> parent) {
        super(parent);
    }

    @Override
    public void submit(PoseStack entityPose, SubmitNodeCollector collector, int light, AvatarRenderState state, float yaw, float pitch) {
        if (state.isInvisible) return;
        var snapshot = state.getRenderData(ArsenalRenderState.RAILGUN);
        if (snapshot == null) return;
        boolean world = Boolean.TRUE.equals(state.getRenderData(ArsenalRenderState.WORLD));
        var view = snapshot.view();
        GeometrySnapshot buffers = new GeometrySnapshot();
        PoseStack pose = new PoseStack();
        pose.mulPose(entityPose.last().pose());
        M model = getParentModel();
        Matrix4f base = new Matrix4f(pose.last().pose());
        Matrix4f back = backFrame(pose, model);
        Matrix4f hand = RailgunArt.needsHands(view.phase(), view.t()) ? handFrame(pose, model, snapshot, world) : null;
        RailgunArt.draw(pose, buffers, light, base, back, hand, view.onBack(), view.phase(), view.t(), snapshot.age(), view.glow());
        if (hand != null && world) RailgunClient.rememberMuzzle(snapshot, hand);
        buffers.submit(new PoseStack(), collector);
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
    private Matrix4f handFrame(PoseStack pose, M model, RailgunClient.Snapshot snapshot, boolean world) {
        boolean right = snapshot.rightHanded();
        pose.pushPose();
        (right ? model.rightArm : model.leftArm).translateAndRotate(pose);
        pose.translate((right ? -1 : 1) * PX, 10 * PX, -1.7F * PX);
        pose.mulPose(RailgunArt.TO_HAND);
        pose.scale(PX, PX, PX);
        // The origin is on the barrel's axis, so turning about it keeps the muzzle on the line to the target.
        RailgunClient.aimAt(pose, snapshot.aim(), world);
        pose.translate(-RailgunArt.GRIP_X, 0, 0);
        Matrix4f frame = new Matrix4f(pose.last().pose());
        pose.popPose();
        return frame;
    }
}

package com.example.plashpalatka.client;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector4f;

import com.example.plashpalatka.PlashPalatkaMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

/**
 * The pilotka: a rigid boat-shaped side cap (a turned-up band round the head, three stepped layers of crown that
 * rise towards the back, tilted a little) with the red star badge on the front. It is a plain model, no cloth
 * physics. The star is drawn as one quad from a 16x16 area of the texture, so it is sharper than a model box.
 *
 * <p>Texture 128x64. The cap boxes must match {@code BOXES} in tools/generate_pilotka.py.
 */
public class PilotkaModel<T extends LivingEntity> extends HumanoidModel<T> {
    public static final ModelLayerLocation LAYER_LOCATION =
            new ModelLayerLocation(new ResourceLocation(PlashPalatkaMod.MODID, "pilotka"), "main");

    private static final float TEX_W = 128.0F;
    private static final float TEX_H = 64.0F;
    // the badge's 16x16 area of the texture (u, v), see BADGE in tools/generate_pilotka.py
    private static final float BADGE_U = 64.0F;
    private static final float BADGE_V = 0.0F;

    @Nullable
    private static PilotkaModel<LivingEntity> instance;

    private final Vector4f v4 = new Vector4f();
    private final Vector3f nv = new Vector3f();

    public PilotkaModel(ModelPart root) {
        super(root);
    }

    public static void bake(EntityModelSet models) {
        instance = new PilotkaModel<>(models.bakeLayer(LAYER_LOCATION));
    }

    @Nullable
    public static PilotkaModel<LivingEntity> getInstance() {
        return instance;
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = HumanoidModel.createMesh(CubeDeformation.NONE, 0.0F);
        PartDefinition root = mesh.getRoot();

        // The band round the head (inflated a little so it clears the hair layer of the skin).
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-4.0F, -8.0F, -4.0F, 8.0F, 2.0F, 8.0F, new CubeDeformation(0.45F)), PartPose.ZERO);
        // The crown: three stepped layers, tilted so the front sits low and the back high.
        head.addOrReplaceChild("crown", CubeListBuilder.create()
                .texOffs(0, 10).addBox(-3.5F, -1.0F, -4.0F, 7.0F, 1.0F, 8.0F)
                .texOffs(32, 0).addBox(-2.5F, -2.0F, -3.0F, 5.0F, 1.0F, 6.0F)
                .texOffs(32, 8).addBox(-1.5F, -3.0F, -2.5F, 3.0F, 1.0F, 5.0F),
                PartPose.offsetAndRotation(0.0F, -8.1F, 0.0F, 0.13F, 0.0F, 0.0F));

        // Hat, body, arms and legs hold fully transparent placeholder cubes (never visible): some mods read the
        // cubes of an armor model's parts, and a completely empty part can confuse them.
        root.addOrReplaceChild("hat", CubeListBuilder.create()
                .texOffs(88, 32).addBox(-4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F, new CubeDeformation(0.5F)), PartPose.ZERO);
        root.addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(0, 32).addBox(-4.0F, 0.0F, -2.0F, 8.0F, 12.0F, 4.0F), PartPose.ZERO);
        root.addOrReplaceChild("right_arm", CubeListBuilder.create()
                .texOffs(24, 32).addBox(-3.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F), PartPose.offset(-5.0F, 2.0F, 0.0F));
        root.addOrReplaceChild("left_arm", CubeListBuilder.create()
                .texOffs(40, 32).addBox(-1.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F), PartPose.offset(5.0F, 2.0F, 0.0F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create()
                .texOffs(56, 32).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F), PartPose.offset(-1.9F, 12.0F, 0.0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create()
                .texOffs(72, 32).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F), PartPose.offset(1.9F, 12.0F, 0.0F));

        return LayerDefinition.create(mesh, (int) TEX_W, (int) TEX_H);
    }

    @Override
    public void renderToBuffer(PoseStack poseStack, VertexConsumer buffer, int packedLight, int packedOverlay,
                               float red, float green, float blue, float alpha) {
        super.renderToBuffer(poseStack, buffer, packedLight, packedOverlay, red, green, blue, alpha);
        if (!this.head.visible) {
            return;
        }
        // the star badge, on the front of the band, centred
        poseStack.pushPose();
        this.head.translateAndRotate(poseStack);
        PoseStack.Pose pose = poseStack.last();
        float half = 1.45F;
        float yTop = -8.35F;
        float yBottom = yTop + 2 * half;
        float z = -4.47F;
        float u0 = BADGE_U / TEX_W;
        float u1 = (BADGE_U + 16.0F) / TEX_W;
        float v0 = BADGE_V / TEX_H;
        float v1 = (BADGE_V + 16.0F) / TEX_H;
        vertex(buffer, pose, -half, yTop, z, u0, v0, packedOverlay, packedLight, red, green, blue, alpha);
        vertex(buffer, pose, half, yTop, z, u1, v0, packedOverlay, packedLight, red, green, blue, alpha);
        vertex(buffer, pose, half, yBottom, z, u1, v1, packedOverlay, packedLight, red, green, blue, alpha);
        vertex(buffer, pose, -half, yBottom, z, u0, v1, packedOverlay, packedLight, red, green, blue, alpha);
        poseStack.popPose();
    }

    private void vertex(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z, float u, float v,
                        int overlay, int light, float red, float green, float blue, float alpha) {
        v4.set(x / 16.0F, y / 16.0F, z / 16.0F, 1.0F);
        pose.pose().transform(v4);
        nv.set(0.0F, 0.0F, -1.0F);
        pose.normal().transform(nv);
        buffer.vertex(v4.x(), v4.y(), v4.z(), red, green, blue, alpha, u, v, overlay, light, nv.x(), nv.y(), nv.z());
    }
}

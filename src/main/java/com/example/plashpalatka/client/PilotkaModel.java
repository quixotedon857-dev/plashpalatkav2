package com.example.plashpalatka.client;

import java.util.ArrayList;
import java.util.List;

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
 * The pilotka: a rigid, smooth side cap with the red star badge on the front. No cloth physics.
 *
 * <p>Instead of model boxes the cap is a pre-built curved mesh (built once, drawn by hand like the cape cloth):
 * <ul>
 *   <li>the shell: cross-sections are a gable (a sloped roof meeting in a ridge) with rounded corners and straight
 *       walls down to the band; the ridge rises towards the back like the real boat shape;</li>
 *   <li>a turned-up cuff: a slightly offset, lighter shell over the lower part of the walls, with edge strips;</li>
 *   <li>the front and back panels closing the ends of the gable;</li>
 *   <li>the star badge as one quad on the front panel.</li>
 * </ul>
 * The shell stays outside the skin's hair layer (|x| &lt; 4.5, |z| &lt; 4.5, y &gt; -8.5) everywhere, so hair does not
 * poke through. The formulas must stay in sync with the preview scripts; the texture layout with
 * tools/generate_pilotka.py (128x128).
 */
public class PilotkaModel<T extends LivingEntity> extends HumanoidModel<T> {
    public static final ModelLayerLocation LAYER_LOCATION =
            new ModelLayerLocation(new ResourceLocation(PlashPalatkaMod.MODID, "pilotka"), "main");

    private static final float TEX_W = 128.0F;
    private static final float TEX_H = 128.0F;

    // regions of the texture (u, v, width, height) - see tools/generate_pilotka.py
    private static final float SURF_U = 0.0F;
    private static final float SURF_V = 0.0F;
    private static final float SURF_W = 64.0F;
    private static final float SURF_H = 32.0F;
    private static final float CUFF_U = 0.0F;
    private static final float CUFF_V = 32.0F;
    private static final float CUFF_W = 64.0F;
    private static final float CUFF_H = 8.0F;
    private static final float END_U = 0.0F;
    private static final float END_V = 40.0F;
    private static final float END_W = 32.0F;
    private static final float END_H = 12.0F;
    private static final float BADGE_U = 64.0F;
    private static final float BADGE_V = 0.0F;
    private static final float INSET = 0.02F;           // keeps the sampling inside a region

    // mesh resolution
    private static final int NS = 16;                    // rows along the cap, front to back
    private static final int HALF = 36;                  // columns from the ridge to one side's band
    private static final int NT = 2 * HALF;
    private static final int CUFF_COLS = 2;              // columns of the cuff, from the band upwards

    // shape (head space, y points down; the head box is y -8..0, the skin's hair layer reaches -8.5)
    private static final float Z0 = -4.75F;
    private static final float Z1 = 4.75F;
    private static final float CUFF_OFFSET = 0.2F;

    /** Every vertex: x, y, z, nx, ny, nz, u, v (u and v already divided by the texture size); 4 per quad. */
    private static final float[][] MESH = buildMesh();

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

        // Every part holds a fully transparent placeholder cube (never visible; the texture is empty there): some
        // mods read the cubes of an armor model's parts, and a completely empty part can confuse them.
        root.addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(0, 64).addBox(-4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F, new CubeDeformation(0.5F)), PartPose.ZERO);
        root.addOrReplaceChild("hat", CubeListBuilder.create()
                .texOffs(32, 64).addBox(-4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F, new CubeDeformation(0.5F)), PartPose.ZERO);
        root.addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(64, 64).addBox(-4.0F, 0.0F, -2.0F, 8.0F, 12.0F, 4.0F), PartPose.ZERO);
        root.addOrReplaceChild("right_arm", CubeListBuilder.create()
                .texOffs(88, 64).addBox(-3.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F), PartPose.offset(-5.0F, 2.0F, 0.0F));
        root.addOrReplaceChild("left_arm", CubeListBuilder.create()
                .texOffs(104, 64).addBox(-1.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F), PartPose.offset(5.0F, 2.0F, 0.0F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create()
                .texOffs(0, 88).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F), PartPose.offset(-1.9F, 12.0F, 0.0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create()
                .texOffs(16, 88).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F), PartPose.offset(1.9F, 12.0F, 0.0F));

        return LayerDefinition.create(mesh, (int) TEX_W, (int) TEX_H);
    }

    @Override
    public void renderToBuffer(PoseStack poseStack, VertexConsumer buffer, int packedLight, int packedOverlay,
                               float red, float green, float blue, float alpha) {
        super.renderToBuffer(poseStack, buffer, packedLight, packedOverlay, red, green, blue, alpha);
        if (!this.head.visible) {
            return;
        }
        poseStack.pushPose();
        this.head.translateAndRotate(poseStack);
        PoseStack.Pose pose = poseStack.last();

        for (float[] v : MESH) {
            put(buffer, pose, v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7],
                    packedOverlay, packedLight, red, green, blue, alpha);
        }

        // the star badge on the front panel, just in front of it
        float half = 1.15F;
        float yTop = -8.95F;
        float yBottom = yTop + 2.0F * half;
        float z = Z0 - 0.03F;
        float u0 = (BADGE_U + INSET) / TEX_W;
        float u1 = (BADGE_U + 16.0F - INSET) / TEX_W;
        float v0 = (BADGE_V + INSET) / TEX_H;
        float v1 = (BADGE_V + 16.0F - INSET) / TEX_H;
        put(buffer, pose, -half, yTop, z, 0.0F, 0.0F, -1.0F, u0, v0, packedOverlay, packedLight, red, green, blue, alpha);
        put(buffer, pose, half, yTop, z, 0.0F, 0.0F, -1.0F, u1, v0, packedOverlay, packedLight, red, green, blue, alpha);
        put(buffer, pose, half, yBottom, z, 0.0F, 0.0F, -1.0F, u1, v1, packedOverlay, packedLight, red, green, blue, alpha);
        put(buffer, pose, -half, yBottom, z, 0.0F, 0.0F, -1.0F, u0, v1, packedOverlay, packedLight, red, green, blue, alpha);
        poseStack.popPose();
    }

    private void put(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z,
                     float nx, float ny, float nz, float u, float v,
                     int overlay, int light, float red, float green, float blue, float alpha) {
        v4.set(x / 16.0F, y / 16.0F, z / 16.0F, 1.0F);
        pose.pose().transform(v4);
        nv.set(nx, ny, nz);
        pose.normal().transform(nv);
        buffer.vertex(v4.x(), v4.y(), v4.z(), red, green, blue, alpha, u, v, overlay, light, nv.x(), nv.y(), nv.z());
    }

    // ------------------------------------------------------------------------------------------------------------
    // mesh construction (runs once)
    // ------------------------------------------------------------------------------------------------------------

    private static float sstep(float a, float b, float x) {
        float t = Math.max(0.0F, Math.min(1.0F, (x - a) / (b - a)));
        return t * t * (3.0F - 2.0F * t);
    }

    private static float clamp01(float x) {
        return Math.max(0.0F, Math.min(1.0F, x));
    }

    /**
     * Half cross-section at row s (0 front .. 1 back), from the ridge (x = 0) down the roof, round the corner and
     * down the wall to the band: HALF + 1 points {x, y} spaced evenly along the curve.
     */
    private static float[][] profile(float s) {
        float w = 4.6F + 0.1F * (float) Math.sin(Math.PI * s);                         // half width: just wider than the head
        float yb = -6.2F + 0.15F * sstep(0.0F, 0.5F, s);                                // band height: higher at the sides/back
        float arch = (float) Math.sin(Math.PI * Math.pow(s, 1.6));                      // 0 at the ends, 1 at s = 0.68
        float yt = -9.2F - 0.8F * s - 1.7F * arch;        // height of the crest: low bow and stern, high behind the middle
        float yc = -8.9F - 0.6F * arch;                   // height where the wall ends and the sloping roof starts
        float rc = 0.6F;                                  // small rounding of that edge: no puffy shoulders

        // The crest is 2 * XE wide; from its edge the roof is a straight slope down to the wall (a tent), which keeps
        // the cap close to the head. Direction from the wall corner towards the crest edge:
        final float xe = 1.7F;
        float dx = xe - w;
        float dy = yt - yc;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        dx /= len;
        dy /= len;
        float p0x = w + dx * rc;
        float p0y = yc + dy * rc;
        float p2y = yc + rc;

        // dense polyline: crest with three sharp V creases, sloping roof, rounded edge (quadratic bezier), wall, band
        List<float[]> pts = new ArrayList<>();
        // Control points of the crest: x and depth below the crest line. Linear between them, so the creases stay
        // sharp: four standing crests (x = +-0.6 and +-1.7) with a V crease between each pair (x = 0 and +-1.15).
        float ga = (float) Math.pow(arch, 0.8);                                         // 0 at the ends: creases fade out
        float[] gx = {0.0F, 0.6F, 1.15F, xe, p0x};
        float[] gh = {2.2F * ga, 0.0F, 2.2F * ga, 0.0F, p0y - yt};
        for (int k = 0; k <= 80; k++) {
            float x = p0x * k / 80.0F;
            int seg = 0;
            while (seg < gx.length - 2 && x > gx[seg + 1]) {
                seg++;
            }
            float f = (x - gx[seg]) / (gx[seg + 1] - gx[seg]);
            pts.add(new float[] {x, yt + gh[seg] + (gh[seg + 1] - gh[seg]) * f});
        }
        for (int k = 1; k < 16; k++) {
            float u = k / 16.0F;
            float a = (1.0F - u) * (1.0F - u);
            float b = 2.0F * u * (1.0F - u);
            float c = u * u;
            pts.add(new float[] {a * p0x + b * w + c * w, a * p0y + b * yc + c * p2y});
        }
        pts.add(new float[] {w, p2y});
        pts.add(new float[] {w, yb});

        int n = pts.size();
        float[] acc = new float[n];
        for (int i = 1; i < n; i++) {
            float ex = pts.get(i)[0] - pts.get(i - 1)[0];
            float ey = pts.get(i)[1] - pts.get(i - 1)[1];
            acc[i] = acc[i - 1] + (float) Math.sqrt(ex * ex + ey * ey);
        }
        float[][] out = new float[HALF + 1][];
        for (int k = 0; k <= HALF; k++) {
            float d = acc[n - 1] * k / HALF;
            int i = 1;
            while (i < n - 1 && acc[i] < d) {
                i++;
            }
            float span = Math.max(1.0E-6F, acc[i] - acc[i - 1]);
            float f = (d - acc[i - 1]) / span;
            float[] a = pts.get(i - 1);
            float[] b = pts.get(i);
            out[k] = new float[] {a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f};
        }
        return out;
    }

    private static void addVertex(List<float[]> out, float[] p, float nx, float ny, float nz, float tu, float tv) {
        out.add(new float[] {p[0], p[1], p[2], nx, ny, nz, tu / TEX_W, tv / TEX_H});
    }

    private static float[][] buildMesh() {
        // 1. the grid of the shell: pos[row][column]; column 0 and NT are the band, HALF is the ridge
        float[][][] pos = new float[NS + 1][NT + 1][];
        for (int i = 0; i <= NS; i++) {
            float s = (float) i / NS;
            float z = Z0 + (Z1 - Z0) * s;
            float[][] pr = profile(s);
            for (int j = 0; j <= NT; j++) {
                float x;
                float y;
                if (j >= HALF) {
                    x = pr[j - HALF][0];
                    y = pr[j - HALF][1];
                } else {
                    x = -pr[HALF - j][0];
                    y = pr[HALF - j][1];
                }
                pos[i][j] = new float[] {x, y, z};
            }
        }

        // 2. smooth outward normals from the neighbouring grid points
        float[][][] nrm = new float[NS + 1][NT + 1][];
        for (int i = 0; i <= NS; i++) {
            for (int j = 0; j <= NT; j++) {
                float[] a = pos[Math.min(i + 1, NS)][j];
                float[] b = pos[Math.max(i - 1, 0)][j];
                float[] c = pos[i][Math.min(j + 1, NT)];
                float[] d = pos[i][Math.max(j - 1, 0)];
                float sx = a[0] - b[0];
                float sy = a[1] - b[1];
                float sz = a[2] - b[2];
                float tx = c[0] - d[0];
                float ty = c[1] - d[1];
                float tz = c[2] - d[2];
                float nx = sy * tz - sz * ty;
                float ny = sz * tx - sx * tz;
                float nz = sx * ty - sy * tx;
                float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (l < 1.0E-6F) {
                    nx = 0.0F;
                    ny = -1.0F;
                    nz = 0.0F;
                    l = 1.0F;
                }
                nx /= l;
                ny /= l;
                nz /= l;
                float[] p = pos[i][j];
                if (nx * p[0] + ny * (p[1] + 5.0F) + nz * p[2] < 0.0F) {     // make it point away from the head
                    nx = -nx;
                    ny = -ny;
                    nz = -nz;
                }
                nrm[i][j] = new float[] {nx, ny, nz};
            }
        }

        List<float[]> out = new ArrayList<>();

        // 3. the shell
        for (int i = 0; i < NS; i++) {
            for (int j = 0; j < NT; j++) {
                for (int k = 0; k < 4; k++) {
                    int ii = i + (k == 1 || k == 2 ? 1 : 0);
                    int jj = j + (k >= 2 ? 1 : 0);
                    float tu = SURF_U + INSET + (SURF_W - 2 * INSET) * jj / NT;
                    float tv = SURF_V + INSET + (SURF_H - 2 * INSET) * ii / NS;
                    float[] n = nrm[ii][jj];
                    addVertex(out, pos[ii][jj], n[0], n[1], n[2], tu, tv);
                }
            }
        }

        // 4. the cuff: an offset shell over the lower walls (both sides), plus its top and bottom edge strips
        for (int side = 0; side < 2; side++) {
            for (int c = 0; c < CUFF_COLS; c++) {
                // k = columns counted from the band upwards; the quad spans k = c .. c + 1
                for (int i = 0; i < NS; i++) {
                    for (int q = 0; q < 4; q++) {
                        int ii = i + (q == 1 || q == 2 ? 1 : 0);
                        int k = c + (q >= 2 ? 1 : 0);
                        int jj = side == 0 ? k : NT - k;
                        float[] p = pos[ii][jj];
                        float[] n = nrm[ii][jj];
                        float[] pc = {p[0] + n[0] * CUFF_OFFSET, p[1] + n[1] * CUFF_OFFSET, p[2] + n[2] * CUFF_OFFSET};
                        float tu = CUFF_U + INSET + (CUFF_W - 2 * INSET) * ii / NS;
                        float tv = CUFF_V + CUFF_H - INSET - (CUFF_H - 2 * INSET) * k / CUFF_COLS;
                        addVertex(out, pc, n[0], n[1], n[2], tu, tv);
                    }
                }
            }
            // edge strips joining the offset shell back to the surface: top (k = CUFF_COLS) and bottom (k = 0)
            for (int edge = 0; edge < 2; edge++) {
                int k = edge == 0 ? CUFF_COLS : 0;
                int jj = side == 0 ? k : NT - k;
                float tvEdge = edge == 0 ? CUFF_V + 0.5F : CUFF_V + CUFF_H - 0.5F;
                for (int i = 0; i < NS; i++) {
                    for (int q = 0; q < 4; q++) {
                        int ii = i + (q == 1 || q == 2 ? 1 : 0);
                        boolean shell = q == 0 || q == 1;
                        float[] p = pos[ii][jj];
                        float[] n = nrm[ii][jj];
                        float[] pv = shell
                                ? new float[] {p[0] + n[0] * CUFF_OFFSET, p[1] + n[1] * CUFF_OFFSET, p[2] + n[2] * CUFF_OFFSET}
                                : p;
                        float tu = CUFF_U + INSET + (CUFF_W - 2 * INSET) * ii / NS;
                        addVertex(out, pv, n[0], n[1], n[2], tu, tvEdge);
                    }
                }
            }
        }

        // 5. the front and back panels closing the ends of the gable (flat, between the arch and the band line)
        for (int end = 0; end < 2; end++) {
            int i = end == 0 ? 0 : NS;
            float nz = end == 0 ? -1.0F : 1.0F;
            float yBand = pos[i][0][1];
            float z = pos[i][0][2];
            for (int j = 0; j < NT; j++) {
                float x0 = pos[i][j][0];
                float x1 = pos[i][j + 1][0];
                if (Math.abs(x1 - x0) < 1.0E-4F) {
                    continue;                                               // a wall column: no width
                }
                float[][] corner = {
                        {x0, yBand}, {x1, yBand}, {x1, pos[i][j + 1][1]}, {x0, pos[i][j][1]}};
                for (float[] c : corner) {
                    float tu = END_U + INSET + (END_W - 2 * INSET) * clamp01((c[0] + 5.0F) / 10.0F);
                    float tv = END_V + INSET + (END_H - 2 * INSET) * clamp01((c[1] + 11.0F) / 6.0F);
                    addVertex(out, new float[] {c[0], c[1], z}, 0.0F, 0.0F, nz, tu, tv);
                }
            }
        }

        return out.toArray(new float[0][]);
    }
}

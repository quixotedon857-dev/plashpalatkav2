package com.example.plashpalatka.client;

import java.util.Map;
import java.util.WeakHashMap;

import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

import com.example.plashpalatka.PlashPalatkaMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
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
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Plash-Palatka worn model.
 *
 * Almost everything is simulated cloth, not boxes. Each piece is a grid of particles (Verlet integration)
 * joined by distance constraints and pinned along one edge to the wearer's body:
 *
 *  - the back drape (hangs from the shoulders, tapers to a point)
 *  - the hood, folded down as a funnel-shaped collar around the back of the neck
 *  - one shoulder / upper-arm cover per side, draped over the arm and pushed around by it
 *  - the two ends of the neck drawstring
 *
 * The cloth feels gravity and air drag and collides with the torso, arms and legs. Every piece is drawn as a
 * single sheet (one layer, no overlapping geometry) with smooth per-vertex normals. Only a collar band and the
 * strip of drawstring across the neck are ordinary model parts.
 *
 * Nothing hangs in front of the torso, so it works with female-gender mods.
 *
 * Texture: 128x128. Box UVs and the cloth regions MUST match tools/generate_textures.py.
 */
public class PlashPalatkaModel<T extends LivingEntity> extends HumanoidModel<T> {

    public static final ModelLayerLocation LAYER_LOCATION =
            new ModelLayerLocation(new ResourceLocation(PlashPalatkaMod.MODID, "plash_palatka"), "main");

    private static PlashPalatkaModel<LivingEntity> instance;

    /** Per-wearer cloth state. Weak keys, so entries vanish with their entity. */
    private static final Map<LivingEntity, ClothState> STATES = new WeakHashMap<>();

    // ---- tuning (model units are 1/16 block; times in seconds) ----
    private static final float GRAVITY = 150.0F;        // units/s^2
    private static final float DRAG_NORMAL = 0.3F;      // air resistance against the cloth's face
    private static final float DRAG_TANGENT = 0.2F;     // air resistance along the cloth
    private static final float FLUTTER = 0.12F;         // ripple strength while moving
    private static final float DAMPING = 0.5F;         // per second
    private static final int ITERATIONS = 5;
    private static final float GROUND_Y = 23.6F;        // model-space y of the floor
    private static final float TEX = 128.0F;
    // capsule radii: right arm, left arm, right leg, left leg
    private static final float[] CAP_RADIUS = {2.8F, 2.8F, 2.6F, 2.6F};

    // collision behaviour of a piece
    private static final int MODE_CAPE = 0;   // hangs behind the body: torso pushes it back
    private static final int MODE_HOOD = 1;   // rests on the shoulders: pushed out of the torso on the nearest side
    private static final int MODE_CORD = 2;   // hangs in front: torso pushes it forward
    private static final int MODE_FLAP = 3;   // lies over an arm: only the arm pushes it

    private static final ResourceLocation CLOTH_TEXTURE =
            new ResourceLocation(PlashPalatkaMod.MODID, "textures/models/armor/plash_palatka_cloth.png");

    private static final Topology CAPE = makeCape();
    private static final Topology HOOD = makeHood();
    private static final Topology FLAP_R = makeFlap(-1);
    private static final Topology FLAP_L = makeFlap(1);
    private static final Topology CORD_R = makeCord(-1.3F);
    private static final Topology CORD_L = makeCord(1.3F);
    private static final Topology LIP_R = makeLip(-1);
    private static final Topology LIP_L = makeLip(1);
    private static final Topology[] PIECES = {CAPE, HOOD, FLAP_R, FLAP_L, CORD_R, CORD_L, LIP_R, LIP_L};
    private static final int IDX_CAPE = 0;
    private static final int IDX_HOOD = 1;
    private static final int IDX_CORD_R = 4;
    private static final int IDX_CORD_L = 5;
    private static final float WELD_STIFFNESS = 0.8F;
    private static final float CAPE_WALL = 2.2F;   // in body space: the cape stays behind this plane

    // Welds between the back edge of each shoulder cover and the side edge of the cape, so they stay one garment.
    // Each cover particle is tied to the point a fraction SEAM_T of the way between two neighbouring cape edge particles.
    private static final int[] SEAM_PIECE;   // which shoulder cover (index into PIECES)
    private static final int[] SEAM_FLAP;    // particle on the shoulder cover
    private static final int[] SEAM_CAPE;    // upper cape edge particle
    private static final int[] SEAM_CAPE2;   // lower cape edge particle
    private static final float[] SEAM_T;

    static {
        int firstRow = 4;
        int lastRow = 11;
        int total = (lastRow - firstRow + 1) * 2;
        SEAM_PIECE = new int[total];
        SEAM_FLAP = new int[total];
        SEAM_CAPE = new int[total];
        SEAM_CAPE2 = new int[total];
        SEAM_T = new float[total];
        int n = 0;
        for (int p = 2; p <= 3; p++) {
            Topology f = PIECES[p];
            int col = p == 2 ? f.nc - 1 : 0;           // the edge of the cover that lies at the back (z = +2.6)
            int edge = p == 2 ? 0 : CAPE.nc - 1;       // the cape edge column on the same side
            for (int r = firstRow; r <= lastRow; r++) {
                int i = r * f.nc + col;
                float fy = f.ly[i];
                int rr = 0;
                while (rr < CAPE.nr - 2 && CAPE.ly[(rr + 1) * CAPE.nc + edge] < fy) {
                    rr++;
                }
                int a = rr * CAPE.nc + edge;
                int b = (rr + 1) * CAPE.nc + edge;
                float t = (fy - CAPE.ly[a]) / (CAPE.ly[b] - CAPE.ly[a]);
                SEAM_PIECE[n] = p;
                SEAM_FLAP[n] = i;
                SEAM_CAPE[n] = a;
                SEAM_CAPE2[n] = b;
                SEAM_T[n] = Mth.clamp(t, 0.0F, 1.0F);
                n++;
            }
        }
    }

    // The outer edge of each front drape is tied to the front edge of the shoulder cover (same idea as above).
    private static final int[] LIPSEAM_PIECE;   // front drape (index into PIECES)
    private static final int[] LIPSEAM_LIP;     // particle on the front drape
    private static final int[] LIPSEAM_A;       // upper particle on the cover's front edge
    private static final int[] LIPSEAM_B;       // lower particle on the cover's front edge
    private static final float[] LIPSEAM_T;

    static {
        int total = (LIP_R.nr - 1) * 2;
        LIPSEAM_PIECE = new int[total];
        LIPSEAM_LIP = new int[total];
        LIPSEAM_A = new int[total];
        LIPSEAM_B = new int[total];
        LIPSEAM_T = new float[total];
        int n = 0;
        for (int p = 6; p <= 7; p++) {
            Topology lip = PIECES[p];
            Topology cover = p == 6 ? FLAP_R : FLAP_L;
            int outerCol = p == 6 ? lip.nc - 1 : 0;
            int coverCol = p == 6 ? 0 : cover.nc - 1;
            for (int r = 1; r < lip.nr; r++) {
                int i = r * lip.nc + outerCol;
                float y = lip.ly[i];
                boolean beyond = y > cover.ly[(cover.nr - 1) * cover.nc + coverCol] + 0.05F;   // hangs free below the cover's hem
                int rr = 3;
                while (rr < cover.nr - 2 && cover.ly[(rr + 1) * cover.nc + coverCol] < y) {
                    rr++;
                }
                float y0 = cover.ly[rr * cover.nc + coverCol];
                float y1 = cover.ly[(rr + 1) * cover.nc + coverCol];
                LIPSEAM_PIECE[n] = p;
                LIPSEAM_LIP[n] = i;
                LIPSEAM_A[n] = rr * cover.nc + coverCol;
                LIPSEAM_B[n] = (rr + 1) * cover.nc + coverCol;
                LIPSEAM_T[n] = beyond ? -1.0F : Mth.clamp((y - y0) / (y1 - y0), 0.0F, 1.0F);
                n++;
            }
        }
    }

    @Nullable
    private ClothState current;

    // scratch objects (render thread only)
    private final Quaternionf bodyQ = new Quaternionf();
    private final Quaternionf bodyQi = new Quaternionf();
    private final Quaternionf tmpQ = new Quaternionf();
    private final Vector3f tv = new Vector3f();
    private final Vector4f v4 = new Vector4f();
    private final Vector3f nv = new Vector3f();
    private final float[] capA = new float[12];
    private final float[] capB = new float[12];
    private final float[] pt3 = new float[3];

    /** Brightness (0..1) of an average pixel of the worn textures; the dye colour is divided by it to get the tint. */
    public static final float TEXTURE_LEVEL = 235.0F / 255.0F;

    private final ModelPart cordStrip;
    private boolean clothDrawn;

    public PlashPalatkaModel(ModelPart root) {
        super(root);
        this.cordStrip = root.getChild("cord_strip");
    }

    /** Called from {@link ClientModEvents} each time models are (re)baked. */
    public static void bake(EntityModelSet models) {
        instance = new PlashPalatkaModel<>(models.bakeLayer(LAYER_LOCATION));
        STATES.clear();
    }

    @Nullable
    public static PlashPalatkaModel<LivingEntity> getInstance() {
        return instance;
    }

    // ------------------------------------------------------------------------------------------ geometry

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = HumanoidModel.createMesh(CubeDeformation.NONE, 0.0F);
        PartDefinition root = mesh.getRoot();

        // Head, hat, arms and legs hold fully transparent placeholder cubes (never visible). Some mods
        // (ragdolls, gore, dismemberment) read the cubes of an armor model's parts; a completely empty part
        // can confuse them, a normal-sized invisible one cannot.
        root.addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(70, 64).addBox(-4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F), PartPose.ZERO);
        root.addOrReplaceChild("hat", CubeListBuilder.create()
                .texOffs(70, 102).addBox(-4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F, new CubeDeformation(0.5F)), PartPose.ZERO);
        root.addOrReplaceChild("right_leg", CubeListBuilder.create()
                .texOffs(70, 84).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F), PartPose.offset(-1.9F, 12.0F, 0.0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create()
                .texOffs(88, 84).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F), PartPose.offset(1.9F, 12.0F, 0.0F));
        root.addOrReplaceChild("right_arm", CubeListBuilder.create()
                .texOffs(106, 96).addBox(-3.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F), PartPose.offset(-5.0F, 2.0F, 0.0F));
        root.addOrReplaceChild("left_arm", CubeListBuilder.create()
                .texOffs(106, 112).addBox(-1.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F), PartPose.offset(5.0F, 2.0F, 0.0F));

        // Collar band + the strip of drawstring that goes round the neck (negative deformation = thin).
        root.addOrReplaceChild("body", CubeListBuilder.create()
                        .texOffs(0, 34).addBox(-4.5F, -0.5F, -3.0F, 9.0F, 2.0F, 1.0F, new CubeDeformation(-0.25F)),
                PartPose.ZERO);
        // the neck strip is its own part: the dye tints the canvas, but the drawstring stays white
        root.addOrReplaceChild("cord_strip", CubeListBuilder.create()
                        .texOffs(98, 0).addBox(-3.0F, 0.6F, -3.5F, 6.0F, 1.0F, 1.0F, new CubeDeformation(-0.3F)),
                PartPose.ZERO);

        return LayerDefinition.create(mesh, 128, 128);
    }

    // ------------------------------------------------------------------------------------------ cloth data

    /** The shape of a piece of cloth: rest positions in body space, constraints and texture region. */
    private static final class Topology {
        final int nc;
        final int nr;
        final int n;
        final int mode;
        final int pin;      // number of particles pinned to the body (the first pinRows rows)
        final float gravityScale;   // heavier cloth hangs more and flutters less
        final float windScale;
        final float[] lx;
        final float[] ly;
        final float[] lz;
        final int[] ca;
        final int[] cb;
        final float[] rest;
        final float[] stiff;
        final int count;
        final int u0;
        final int v0;
        final int uw;
        final int vh;

        Topology(int nc, int nr, float[] lx, float[] ly, float[] lz, int u0, int v0, int uw, int vh, int mode, int pinRows,
                 float bend, float gravityScale, float windScale) {
            this.nc = nc;
            this.pin = nc * pinRows;
            this.gravityScale = gravityScale;
            this.windScale = windScale;
            this.nr = nr;
            this.n = nc * nr;
            this.mode = mode;
            this.lx = lx;
            this.ly = ly;
            this.lz = lz;
            this.u0 = u0;
            this.v0 = v0;
            this.uw = uw;
            this.vh = vh;

            int max = n * 8;
            int[] a = new int[max];
            int[] b = new int[max];
            float[] k = new float[max];
            int m = 0;
            for (int r = 0; r < nr; r++) {
                for (int c = 0; c < nc; c++) {
                    int i = r * nc + c;
                    if (c + 1 < nc) {
                        a[m] = i; b[m] = i + 1; k[m++] = 1.0F;                  // structural
                    }
                    if (r + 1 < nr) {
                        a[m] = i; b[m] = i + nc; k[m++] = 1.0F;
                    }
                    if (c + 1 < nc && r + 1 < nr) {
                        a[m] = i; b[m] = i + nc + 1; k[m++] = 0.5F;             // shear
                        a[m] = i + 1; b[m] = i + nc; k[m++] = 0.5F;
                    }
                    if (c + 2 < nc) {
                        a[m] = i; b[m] = i + 2; k[m++] = bend;                  // bend: stiff canvas
                    }
                    if (r + 2 < nr) {
                        a[m] = i; b[m] = i + 2 * nc; k[m++] = bend;
                    }
                }
            }
            this.count = m;
            this.ca = a;
            this.cb = b;
            this.stiff = k;
            this.rest = new float[m];
            for (int j = 0; j < m; j++) {
                float dx = lx[b[j]] - lx[a[j]];
                float dy = ly[b[j]] - ly[a[j]];
                float dz = lz[b[j]] - lz[a[j]];
                this.rest[j] = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            }
        }
    }

    /** Height of the shoulder line (model y) at distance ax from the centre line; cape and shoulder covers share it. */
    private static float shoulderY(float ax) {
        float[] xs = {0.0F, 3.5F, 5.0F, 6.5F, 8.0F, 9.0F};
        float[] ys = {-0.5F, -0.6F, -1.0F, -1.2F, -0.6F, 1.0F};
        if (ax >= xs[xs.length - 1]) {
            return ys[ys.length - 1];
        }
        for (int i = 1; i < xs.length; i++) {
            if (ax <= xs[i]) {
                float t = (ax - xs[i - 1]) / (xs[i] - xs[i - 1]);
                return ys[i - 1] + (ys[i] - ys[i - 1]) * t;
            }
        }
        return ys[0];
    }

    /**
     * Back drape: starts as wide as the shoulders and runs on into the shoulder covers (same z, same shoulder
     * line), is widest over the hips and tapers to a point.
     */
    private static Topology makeCape() {
        int nc = 7;
        int nr = 10;
        float[] w = {16.0F, 17.6F, 17.3F, 16.9F, 16.2F, 13.6F, 9.4F, 6.2F, 3.0F, 0.3F};
        float dy = 2.5F;
        float[] lx = new float[nc * nr];
        float[] ly = new float[nc * nr];
        float[] lz = new float[nc * nr];
        for (int r = 0; r < nr; r++) {
            for (int c = 0; c < nc; c++) {
                int i = r * nc + c;
                float x = ((float) c / (nc - 1) - 0.5F) * w[r];
                lx[i] = x;
                ly[i] = r * dy + shoulderY(Math.abs(x));
                lz[i] = 2.6F;
            }
        }
        return new Topology(nc, nr, lx, ly, lz, 0, 64, 40, 64, MODE_CAPE, 1, 0.15F, 1.5F, 0.75F);
    }

    /**
     * Hood folded down: a funnel (cone) of cloth around the back and sides of the neck. Because it is a ring
     * and not a flat sheet it has real volume; its top four rings are pinned so it keeps that shape (only the hem moves).
     */
    private static Topology makeHood() {
        int nc = 7;
        int nr = 5;
        float spread = 110.0F * Mth.DEG_TO_RAD;   // how far round the neck it reaches on each side of the back
        // how far behind the neck the funnel reaches at the back, row by row: it flares, then curls back in to
        // meet the cape, so the underside of the hood is closed instead of hanging open
        float[] backReach = {3.6F, 4.5F, 5.0F, 4.4F, 3.7F};
        float[] lx = new float[nc * nr];
        float[] ly = new float[nc * nr];
        float[] lz = new float[nc * nr];
        for (int r = 0; r < nr; r++) {
            float radius = 3.6F + r * 0.9F;
            for (int c = 0; c < nc; c++) {
                int i = r * nc + c;
                float theta = ((float) c / (nc - 1) - 0.5F) * 2.0F * spread;
                float f = Math.max(0.0F, Mth.cos(theta));
                float q = f * f;                                   // 0 at the sides, 1 straight behind
                float reach = radius * (1.0F - q) + backReach[r] * q;
                float x = radius * Mth.sin(theta);
                // straight behind the neck the hood hangs down in a bunch; to the sides it lies on the shoulder cover
                float yBehind = -1.6F + r * 1.0F;
                float yOnShoulder = shoulderY(Math.abs(x)) - 0.5F;
                lx[i] = x;
                ly[i] = yBehind * q + yOnShoulder * (1.0F - q);
                lz[i] = reach * Mth.cos(theta);
            }
        }
        return new Topology(nc, nr, lx, ly, lz, 44, 64, 24, 20, MODE_HOOD, 4, 0.25F, 1.3F, 0.4F);
    }

    /**
     * Cover over one shoulder and upper arm. The strip starts at the base of the neck, arches over the top of
     * the shoulder and runs down the outside of the arm. side: -1 = right, +1 = left.
     * The first four rows (over the top of the shoulder) are pinned, so the shoulder stays firm like thick
     * canvas; only the part hanging down the arm moves.
     */
    private static Topology makeFlap(int side) {
        int nc = 6;
        int nr = 12;
        float[] ax = {3.5F, 5.0F, 6.5F, 8.0F, 9.0F, 9.2F, 9.1F, 9.0F, 8.9F, 8.8F, 8.8F, 8.6F};      // distance from the body's centre line
        float[] ay = {-0.6F, -1.0F, -1.2F, -0.6F, 1.0F, 3.0F, 5.0F, 7.0F, 9.0F, 11.0F, 12.4F, 14.4F};   // runs on below the arm, down the side of the hip
        float[] wrap = {0.0F, 0.0F, 0.0F, 0.0F, 0.5F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F};   // how much the sheet curls round the arm
        // across the sheet, from the front edge to the back edge (which joins the cape): where it sits in z
        float[] zAcross = {-2.9F, -2.6F, -2.2F, -0.8F, 1.0F, 2.6F};
        float[] frontRow = {0.75F, 0.9F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F};   // near the neck the front edge stays short
        float[] hemRow = {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1.0F};                   // only the last row is lifted at the front: the hem slopes down towards the back
        float[] hemAcross = {1.6F, 1.2F, 0.8F, 0.4F, 0.1F, 0.0F};
        float radius = 3.4F;
        float[] lx = new float[nc * nr];
        float[] ly = new float[nc * nr];
        float[] lz = new float[nc * nr];
        for (int r = 0; r < nr; r++) {
            for (int c = 0; c < nc; c++) {
                int i = r * nc + c;
                int k = side < 0 ? c : nc - 1 - c;    // the back edge is the last column on the right, the first on the left
                float z = zAcross[k];
                if (z < 0.0F) {
                    z *= frontRow[r];
                }
                float curl = radius - Mth.sqrt(Math.max(0.0F, radius * radius - z * z));
                lx[i] = side * (ax[r] - wrap[r] * curl);
                ly[i] = ay[r] - hemRow[r] * hemAcross[k];
                lz[i] = z;
            }
        }
        return new Topology(nc, nr, lx, ly, lz, 106, 64, 22, 28, MODE_FLAP, 4, 0.35F, 1.6F, 0.35F);
    }

    /**
     * Loose front drape of the shoulder cover: a tapered sheet that hangs from the front of the shoulder and
     * runs diagonally down the front of the upper arm, wide at the neck side and narrowing to a point at the
     * outside of the arm (a curved front edge, not a rectangle). Its outer edge is the cover's own front edge, so
     * the two are one piece of cloth. Unlike the cover it is not rigid, so the swinging arm pushes it aside and it
     * never turns into a stiff plate in front of the chest. side: -1 = right, +1 = left.
     */
    private static Topology makeLip(int side) {
        int nc = 4;
        int nr = 13;
        Topology cover = side < 0 ? FLAP_R : FLAP_L;
        int coverCol = side < 0 ? 0 : cover.nc - 1;      // the front edge of the cover
        float[] lx = new float[nc * nr];
        float[] ly = new float[nc * nr];
        float[] lz = new float[nc * nr];
        for (int r = 0; r < nr; r++) {
            float t = (float) r / (nr - 1);
            float bottom = cover.ly[(cover.nr - 1) * cover.nc + coverCol];   // the cover's lowest front point
            float y = -0.6F + r * ((bottom + 0.6F) / (nr - 1));       // the last row lands on it
            float outer = Math.abs(coverEdge(cover, coverCol, y, 0));
            float curve = 0.55F * t + 0.45F * t * t;                // smooth curved edge, steeper towards the tip
            float inner = 5.0F + (outer - 5.0F) * curve;
            inner = Math.min(inner, outer - 0.4F);       // keep a little width at the tip
            for (int c = 0; c < nc; c++) {
                int i = r * nc + c;
                int k = side < 0 ? c : nc - 1 - c;       // k = 0 is the inner edge, nc-1 the outer edge
                float dist = inner + (outer - inner) * k / (nc - 1);
                lx[i] = side * dist;
                ly[i] = y + (shoulderY(dist) + 0.6F) * (1.0F - t);
                lz[i] = -2.9F;
            }
        }
        return new Topology(nc, nr, lx, ly, lz, 106, 64, 22, 28, MODE_FLAP, 1, 0.3F, 1.4F, 0.4F);
    }

    /** Rest position (axis 0 = x, 1 = y, 2 = z) of a cover's edge column at height y, between its rows 3.. */
    private static float coverEdge(Topology f, int col, float y, int axis) {
        float[] v = axis == 0 ? f.lx : axis == 1 ? f.ly : f.lz;
        int rr = 3;
        while (rr < f.nr - 2 && f.ly[(rr + 1) * f.nc + col] < y) {
            rr++;
        }
        float y0 = f.ly[rr * f.nc + col];
        float y1 = f.ly[(rr + 1) * f.nc + col];
        float t = Mth.clamp((y - y0) / (y1 - y0), 0.0F, 1.0F);
        return v[rr * f.nc + col] * (1.0F - t) + v[(rr + 1) * f.nc + col] * t;
    }

    /** One end of the neck drawstring: a thin ribbon hanging from the knot. */
    private static Topology makeCord(float xOffset) {
        int nc = 2;
        int nr = 6;
        float[] lx = new float[nc * nr];
        float[] ly = new float[nc * nr];
        float[] lz = new float[nc * nr];
        for (int r = 0; r < nr; r++) {
            for (int c = 0; c < nc; c++) {
                int i = r * nc + c;
                lx[i] = xOffset + (c - 0.5F) * 0.5F;
                ly[i] = 1.3F + r * 0.8F;
                lz[i] = -3.3F;
            }
        }
        return new Topology(nc, nr, lx, ly, lz, 112, 0, 4, 6, MODE_CORD, 1, 0.12F, 1.0F, 1.0F);
    }

    /** Live particles of one piece of cloth. */
    private static final class Cloth {
        final float[] x;
        final float[] y;
        final float[] z;
        final float[] px;
        final float[] py;
        final float[] pz;
        final float[] nx;
        final float[] ny;
        final float[] nz;
        final float[] ax;   // anchors (top row)
        final float[] ay;
        final float[] az;
        boolean ready;

        Cloth(Topology t) {
            x = new float[t.n];
            y = new float[t.n];
            z = new float[t.n];
            px = new float[t.n];
            py = new float[t.n];
            pz = new float[t.n];
            nx = new float[t.n];
            ny = new float[t.n];
            nz = new float[t.n];
            ax = new float[t.pin];
            ay = new float[t.pin];
            az = new float[t.pin];
        }
    }

    private static final class ClothState {
        final Cloth[] pieces = new Cloth[PIECES.length];
        boolean hasLast;
        double lx;
        double ly;
        double lz;
        float lyaw;
        float lastTime;
        // motion since the last simulated frame, in the model frame
        boolean pending;
        float dt;
        float fx;
        float fy;
        float fz;
        float dyaw;
        float speed;

        ClothState() {
            for (int k = 0; k < pieces.length; k++) {
                pieces[k] = new Cloth(PIECES[k]);
            }
        }

        void invalidate() {
            for (Cloth c : pieces) {
                c.ready = false;
            }
            pending = false;
        }
    }

    // ------------------------------------------------------------------------------------------ per-wearer update

    /**
     * Records the wearer's movement since the last frame. Must be called right before the model is rendered
     * for that wearer; pt is the frame's partial tick. The cloth itself is stepped in {@link #renderToBuffer},
     * because only there are the final limb poses known.
     */
    public void prepare(LivingEntity e, float pt) {
        this.clothDrawn = false;   // dyeable armor is rendered in two passes; the cloth is drawn in the first only
        ClothState s = STATES.computeIfAbsent(e, k -> new ClothState());
        this.current = s;

        float time = e.tickCount + pt;
        double ex = Mth.lerp((double) pt, e.xo, e.getX());
        double ey = Mth.lerp((double) pt, e.yo, e.getY());
        double ez = Mth.lerp((double) pt, e.zo, e.getZ());
        float yaw = Mth.rotLerp(pt, e.yBodyRotO, e.yBodyRot);

        if (!s.hasLast) {
            s.hasLast = true;
            s.lx = ex;
            s.ly = ey;
            s.lz = ez;
            s.lyaw = yaw;
            s.lastTime = time;
            return;
        }

        float dt = (time - s.lastTime) / 20.0F;
        if (dt < 0.0F || dt > 0.5F) {
            // respawn, dimension change, long pause: restart the cloth where it hangs
            s.invalidate();
            s.lx = ex;
            s.ly = ey;
            s.lz = ez;
            s.lyaw = yaw;
            s.lastTime = time;
            return;
        }
        if (dt <= 0.0F) {
            return;   // same frame rendered again (second armor layer, GUI, ...)
        }

        double ddx = ex - s.lx;
        double ddy = ey - s.ly;
        double ddz = ez - s.lz;
        if (ddx * ddx + ddy * ddy + ddz * ddz > 100.0D) {
            s.invalidate();   // teleport
        } else {
            float scale = e instanceof Player ? 0.9375F : 1.0F;
            float k = 16.0F / scale;            // blocks -> model units
            float psi = yaw * Mth.DEG_TO_RAD;
            float sin = Mth.sin(psi);
            float cos = Mth.cos(psi);
            // world displacement expressed in the wearer's model frame (+x = left, -z = forward, +y = down)
            float fx = (float) ((ddx * cos + ddz * sin) * k);
            float fz = (float) ((ddx * sin - ddz * cos) * k);
            float fy = (float) (-ddy * k);
            s.fx += fx;
            s.fy += fy;
            s.fz += fz;
            s.dyaw += Mth.wrapDegrees(yaw - s.lyaw) * Mth.DEG_TO_RAD;
            s.dt += dt;
            s.speed = (float) Math.sqrt(fx * fx + fy * fy + fz * fz) / dt;
            s.pending = true;
        }
        s.lx = ex;
        s.ly = ey;
        s.lz = ez;
        s.lyaw = yaw;
        s.lastTime = time;
    }

    // ------------------------------------------------------------------------------------------ render

    @Override
    public void renderToBuffer(PoseStack poseStack, VertexConsumer buffer, int packedLight, int packedOverlay,
                               float red, float green, float blue, float alpha) {
        boolean firstPass = !this.clothDrawn;
        // the armor layer hands us the dye colour; the textures are neutral grey, so it becomes a tint
        float tr = Math.min(1.0F, red / TEXTURE_LEVEL);
        float tg = Math.min(1.0F, green / TEXTURE_LEVEL);
        float tb = Math.min(1.0F, blue / TEXTURE_LEVEL);

        // rigid parts first (collar, neck strip), into the buffer the armor layer gave us
        super.renderToBuffer(poseStack, buffer, packedLight, packedOverlay, tr, tg, tb, alpha);
        this.cordStrip.copyFrom(this.body);
        this.cordStrip.render(poseStack, buffer, packedLight, packedOverlay, 1.0F, 1.0F, 1.0F, alpha);

        ClothState s = this.current;
        if (s != null && firstPass) {
            this.clothDrawn = true;
            updatePoses();
            for (int k = 0; k < PIECES.length; k++) {
                if (!s.pieces[k].ready) {
                    initCloth(s.pieces[k], PIECES[k]);
                    s.pieces[k].ready = true;
                }
            }
            if (s.pending) {
                step(s);
            }
            snapSeams(s);
            snapLips(s);
            // the cloth has its own texture; asking for it ends the armor batch, which is fine: we are done with it
            VertexConsumer clothBuffer = Minecraft.getInstance().renderBuffers().bufferSource()
                    .getBuffer(RenderType.armorCutoutNoCull(CLOTH_TEXTURE));
            PoseStack.Pose pose = poseStack.last();
            for (int k = 0; k < PIECES.length; k++) {
                boolean cord = k == IDX_CORD_R || k == IDX_CORD_L;   // the drawstring ends stay white
                drawCloth(s.pieces[k], PIECES[k], pose, clothBuffer, packedOverlay, packedLight,
                        cord ? 1.0F : tr, cord ? 1.0F : tg, cord ? 1.0F : tb, alpha);
            }
        }
    }

    /** Body rotation and limb capsules for this frame (poses were copied from the player model already). */
    private void updatePoses() {
        bodyQ.rotationZYX(this.body.zRot, this.body.yRot, this.body.xRot);
        bodyQi.set(bodyQ).conjugate();
        setCapsule(0, this.rightArm, -1.0F, 0.0F, 10.0F);
        setCapsule(1, this.leftArm, 1.0F, 0.0F, 10.0F);
        setCapsule(2, this.rightLeg, 0.0F, 0.0F, 11.5F);
        setCapsule(3, this.leftLeg, 0.0F, 0.0F, 11.5F);
    }

    private void setCapsule(int i, ModelPart part, float axisX, float y0, float y1) {
        tmpQ.rotationZYX(part.zRot, part.yRot, part.xRot);
        tv.set(axisX, y0, 0.0F);
        tmpQ.transform(tv);
        capA[i * 3] = part.x + tv.x;
        capA[i * 3 + 1] = part.y + tv.y;
        capA[i * 3 + 2] = part.z + tv.z;
        tv.set(axisX, y1, 0.0F);
        tmpQ.transform(tv);
        capB[i * 3] = part.x + tv.x;
        capB[i * 3 + 1] = part.y + tv.y;
        capB[i * 3 + 2] = part.z + tv.z;
    }

    /** Converts a body-space point to the model frame. */
    private void bodyToModel(float lx, float ly, float lz, float[] out) {
        tv.set(lx, ly, lz);
        bodyQ.transform(tv);
        out[0] = this.body.x + tv.x;
        out[1] = this.body.y + tv.y;
        out[2] = this.body.z + tv.z;
    }

    private void computeAnchors(Cloth c, Topology t) {
        for (int k = 0; k < t.pin; k++) {
            bodyToModel(t.lx[k], t.ly[k], t.lz[k], pt3);
            c.ax[k] = pt3[0];
            c.ay[k] = pt3[1];
            c.az[k] = pt3[2];
        }
    }

    private void initCloth(Cloth c, Topology t) {
        for (int i = 0; i < t.n; i++) {
            bodyToModel(t.lx[i], t.ly[i], t.lz[i], pt3);
            c.x[i] = pt3[0];
            c.y[i] = pt3[1];
            c.z[i] = pt3[2];
            c.px[i] = pt3[0];
            c.py[i] = pt3[1];
            c.pz[i] = pt3[2];
        }
    }

    // ------------------------------------------------------------------------------------------ simulation

    private void step(ClothState s) {
        float dt = s.dt;
        s.pending = false;
        s.dt = 0.0F;
        if (dt <= 0.0F) {
            return;
        }
        // The wearer moved and turned; the air did not. Shift every particle the opposite way.
        for (int k = 0; k < PIECES.length; k++) {
            applyFrameMotion(s.pieces[k], s.dyaw, s.fx, s.fy, s.fz);
            computeAnchors(s.pieces[k], PIECES[k]);
        }
        s.dyaw = 0.0F;
        s.fx = 0.0F;
        s.fy = 0.0F;
        s.fz = 0.0F;

        int sub = Mth.clamp((int) Math.ceil(dt / 0.012F), 1, 6);
        float h = dt / sub;
        for (int i = 0; i < sub; i++) {
            for (int k = 0; k < PIECES.length; k++) {
                simulate(s.pieces[k], PIECES[k], h, s.lastTime, s.speed);
            }
            weldSeams(s);
            separateHood(s.pieces[IDX_HOOD], s.pieces[IDX_CAPE]);
        }
    }

    /** Pulls the back edge of each shoulder cover and the side of the cape together. */
    private static void weldSeams(ClothState s) {
        Cloth cape = s.pieces[IDX_CAPE];
        for (int k = 0; k < SEAM_T.length; k++) {
            int piece = SEAM_PIECE[k];
            Cloth cover = s.pieces[piece];
            int a = SEAM_FLAP[k];
            int b = SEAM_CAPE[k];
            int c = SEAM_CAPE2[k];
            float t = SEAM_T[k];
            float wa = a < PIECES[piece].pin ? 0.0F : 1.0F;
            float wb = b < CAPE.pin ? 0.0F : 1.0F - t;
            float wc = c < CAPE.pin ? 0.0F : t;
            float inv = wa + wb * (1.0F - t) + wc * t;
            if (wa + wb + wc == 0.0F || inv < 1.0E-6F) {
                continue;
            }
            float tx = cape.x[b] * (1.0F - t) + cape.x[c] * t;
            float ty = cape.y[b] * (1.0F - t) + cape.y[c] * t;
            float tz = cape.z[b] * (1.0F - t) + cape.z[c] * t;
            float dx = tx - cover.x[a];
            float dy = ty - cover.y[a];
            float dz = tz - cover.z[a];
            float k2 = WELD_STIFFNESS / inv;
            cover.x[a] += dx * k2 * wa;
            cover.y[a] += dy * k2 * wa;
            cover.z[a] += dz * k2 * wa;
            cape.x[b] -= dx * k2 * wb;
            cape.y[b] -= dy * k2 * wb;
            cape.z[b] -= dz * k2 * wb;
            cape.x[c] -= dx * k2 * wc;
            cape.y[c] -= dy * k2 * wc;
            cape.z[c] -= dz * k2 * wc;
        }
    }

    /**
     * Last word on the seam: puts the back edge of each shoulder cover exactly onto the side edge of the cape,
     * so no gap can show however the cloth moved this frame. Velocity is kept.
     */
    private static void snapSeams(ClothState s) {
        Cloth cape = s.pieces[IDX_CAPE];
        for (int k = 0; k < SEAM_T.length; k++) {
            Cloth cover = s.pieces[SEAM_PIECE[k]];
            int a = SEAM_FLAP[k];
            int b = SEAM_CAPE[k];
            int c = SEAM_CAPE2[k];
            float t = SEAM_T[k];
            float dx = cape.x[b] * (1.0F - t) + cape.x[c] * t - cover.x[a];
            float dy = cape.y[b] * (1.0F - t) + cape.y[c] * t - cover.y[a];
            float dz = cape.z[b] * (1.0F - t) + cape.z[c] * t - cover.z[a];
            cover.x[a] += dx;
            cover.y[a] += dy;
            cover.z[a] += dz;
            cover.px[a] += dx;
            cover.py[a] += dy;
            cover.pz[a] += dz;
        }
    }

    /** Keeps the outer edge of each front drape exactly on the front edge of its shoulder cover. */
    private static void snapLips(ClothState s) {
        for (int k = 0; k < LIPSEAM_T.length; k++) {
            int p = LIPSEAM_PIECE[k];
            Cloth lip = s.pieces[p];
            Cloth cover = s.pieces[p == 6 ? 2 : 3];
            int i = LIPSEAM_LIP[k];
            int a = LIPSEAM_A[k];
            int b = LIPSEAM_B[k];
            float t = LIPSEAM_T[k];
            if (t < 0.0F) {
                continue;
            }
            float dx = cover.x[a] * (1.0F - t) + cover.x[b] * t - lip.x[i];
            float dy = cover.y[a] * (1.0F - t) + cover.y[b] * t - lip.y[i];
            float dz = cover.z[a] * (1.0F - t) + cover.z[b] * t - lip.z[i];
            lip.x[i] += dx;
            lip.y[i] += dy;
            lip.z[i] += dz;
            lip.px[i] += dx;
            lip.py[i] += dy;
            lip.pz[i] += dz;
        }
    }

    private static void applyFrameMotion(Cloth c, float dyaw, float fx, float fy, float fz) {
        float cs = Mth.cos(dyaw);
        float sn = Mth.sin(dyaw);
        int n = c.x.length;
        for (int i = 0; i < n; i++) {
            float xx = c.x[i];
            float zz = c.z[i];
            c.x[i] = xx * cs - zz * sn - fx;
            c.z[i] = xx * sn + zz * cs - fz;
            c.y[i] -= fy;
            xx = c.px[i];
            zz = c.pz[i];
            c.px[i] = xx * cs - zz * sn - fx;
            c.pz[i] = xx * sn + zz * cs - fz;
            c.py[i] -= fy;
        }
    }

    private void simulate(Cloth c, Topology t, float h, float time, float speed) {
        int nc = t.pin;   // particles below this index are pinned to the body
        computeNormals(c, t);

        float damp = Math.max(0.0F, 1.0F - DAMPING * h);
        float inv = 1.0F / h;
        float flutter = FLUTTER * t.windScale * Math.min(speed, 120.0F);
        float gravity = GRAVITY * t.gravityScale;
        float dragN = DRAG_NORMAL * t.windScale;
        float dragT = DRAG_TANGENT * t.windScale;
        for (int i = nc; i < t.n; i++) {
            float vx = c.x[i] - c.px[i];
            float vy = c.y[i] - c.py[i];
            float vz = c.z[i] - c.pz[i];
            // velocity relative to still air (frame motion was already removed from the particles)
            float sx = vx * inv;
            float sy = vy * inv;
            float sz = vz * inv;
            float nx = c.nx[i];
            float ny = c.ny[i];
            float nz = c.nz[i];
            float vn = sx * nx + sy * ny + sz * nz;
            float ripple = flutter * Mth.sin(time * 0.55F + i * 1.7F);
            float ax = -dragN * vn * nx - dragT * sx + ripple * nx;
            float ay = gravity - dragN * vn * ny - dragT * sy + ripple * ny;
            float az = -dragN * vn * nz - dragT * sz + ripple * nz;
            c.px[i] = c.x[i];
            c.py[i] = c.y[i];
            c.pz[i] = c.z[i];
            c.x[i] += vx * damp + ax * h * h;
            c.y[i] += vy * damp + ay * h * h;
            c.z[i] += vz * damp + az * h * h;
        }
        // pin the top edge to the body
        for (int k = 0; k < nc; k++) {
            c.x[k] = c.ax[k];
            c.y[k] = c.ay[k];
            c.z[k] = c.az[k];
            c.px[k] = c.ax[k];
            c.py[k] = c.ay[k];
            c.pz[k] = c.az[k];
        }

        for (int it = 0; it < ITERATIONS; it++) {
            for (int j = 0; j < t.count; j++) {
                int a = t.ca[j];
                int b = t.cb[j];
                float wa = a < nc ? 0.0F : 1.0F;
                float wb = b < nc ? 0.0F : 1.0F;
                float ws = wa + wb;
                if (ws == 0.0F) {
                    continue;
                }
                float dx = c.x[b] - c.x[a];
                float dy = c.y[b] - c.y[a];
                float dz = c.z[b] - c.z[a];
                float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (len < 1.0E-5F) {
                    continue;
                }
                float f = (len - t.rest[j]) / len * t.stiff[j] / ws;
                c.x[a] += dx * f * wa;
                c.y[a] += dy * f * wa;
                c.z[a] += dz * f * wa;
                c.x[b] -= dx * f * wb;
                c.y[b] -= dy * f * wb;
                c.z[b] -= dz * f * wb;
            }
        }

        for (int i = nc; i < t.n; i++) {
            collide(c, i, t.mode);
            if (c.y[i] > GROUND_Y) {
                c.y[i] = GROUND_Y;
            }
        }
    }

    /** Pushes a particle out of the torso, arms and legs. What the torso does depends on the piece. */
    private void collide(Cloth c, int i, int mode) {
        if (mode != MODE_FLAP) {
            tv.set(c.x[i] - this.body.x, c.y[i] - this.body.y, c.z[i] - this.body.z);
            bodyQi.transform(tv);
            boolean moved = false;
            if (mode == MODE_CAPE) {
                // hangs behind the body: anything inside the torso is pushed back
                if (Math.abs(tv.x) < 4.5F && tv.y > -1.0F && tv.y < 12.5F && tv.z > -2.6F && tv.z < 2.5F) {
                    tv.z = 2.5F;
                    moved = true;
                }
                // the cape never goes round to the front, however hard it is flung (jumping, sprinting, falling)
                if (tv.z < CAPE_WALL) {
                    tv.z = CAPE_WALL;
                    moved = true;
                }
            } else if (mode == MODE_CORD) {
                // hangs in front: pushed forward, off the chest
                if (Math.abs(tv.x) < 4.6F && tv.y > -1.0F && tv.y < 12.6F && tv.z > -3.0F && tv.z < 0.5F) {
                    tv.z = -3.0F;
                    moved = true;
                }
            } else {
                // hood: pushed out of the torso through the nearest face
                if (Math.abs(tv.x) < 4.6F && tv.y > -1.0F && tv.y < 12.5F && Math.abs(tv.z) < 2.6F) {
                    float dxp = 4.6F - tv.x;
                    float dxn = tv.x + 4.6F;
                    float dzp = 2.6F - tv.z;
                    float dzn = tv.z + 2.6F;
                    float dyn = tv.y + 1.0F;
                    float m = Math.min(Math.min(Math.min(dxp, dxn), Math.min(dzp, dzn)), dyn);
                    if (m == dyn) {
                        tv.y = -1.0F;
                    } else if (m == dzp) {
                        tv.z = 2.6F;
                    } else if (m == dzn) {
                        tv.z = -2.6F;
                    } else if (m == dxp) {
                        tv.x = 4.6F;
                    } else {
                        tv.x = -4.6F;
                    }
                    moved = true;
                }
            }
            if (mode == MODE_HOOD) {
                // the hood rests on top of the shoulder cover instead of sinking into it, so no slit opens between them
                float axx = Math.abs(tv.x);
                if (axx > 3.2F && axx < 9.0F && tv.z > -3.0F && tv.z < 2.4F) {
                    float top = shoulderY(axx) - 0.45F;
                    if (tv.y > top && tv.y < top + 4.0F) {
                        tv.y = top;
                        moved = true;
                    }
                }
            }
            if (moved) {
                bodyQ.transform(tv);
                c.x[i] = this.body.x + tv.x;
                c.y[i] = this.body.y + tv.y;
                c.z[i] = this.body.z + tv.z;
            }
        }
        if (mode == MODE_CORD) {
            return;
        }
        // arms and legs: capsules
        for (int k = 0; k < 4; k++) {
            int o = k * 3;
            float abx = capB[o] - capA[o];
            float aby = capB[o + 1] - capA[o + 1];
            float abz = capB[o + 2] - capA[o + 2];
            float apx = c.x[i] - capA[o];
            float apy = c.y[i] - capA[o + 1];
            float apz = c.z[i] - capA[o + 2];
            float len2 = abx * abx + aby * aby + abz * abz;
            float t = len2 > 1.0E-6F ? Mth.clamp((apx * abx + apy * aby + apz * abz) / len2, 0.0F, 1.0F) : 0.0F;
            float cx = capA[o] + abx * t;
            float cy = capA[o + 1] + aby * t;
            float cz = capA[o + 2] + abz * t;
            float dx = c.x[i] - cx;
            float dy = c.y[i] - cy;
            float dz = c.z[i] - cz;
            float d2 = dx * dx + dy * dy + dz * dz;
            float r = CAP_RADIUS[k];
            if (d2 < r * r) {
                float d = (float) Math.sqrt(d2);
                if (d < 1.0E-4F) {
                    dx = 0.0F;
                    dy = 0.0F;
                    dz = 1.0F;
                    d = 1.0F;
                }
                float sc = r / d;
                c.x[i] = cx + dx * sc;
                c.y[i] = cy + dy * sc;
                c.z[i] = cz + dz * sc;
            }
        }
    }

    /** Keeps the folded hood on the outside of the cape. */
    private static void separateHood(Cloth hood, Cloth cape) {
        for (int i = HOOD.pin; i < HOOD.n; i++) {
            float best = Float.MAX_VALUE;
            int bj = -1;
            for (int j = 0; j < CAPE.n; j++) {
                float dx = hood.x[i] - cape.x[j];
                float dy = hood.y[i] - cape.y[j];
                float dz = hood.z[i] - cape.z[j];
                float d2 = dx * dx + dy * dy + dz * dz;
                if (d2 < best) {
                    best = d2;
                    bj = j;
                }
            }
            if (bj < 0 || best > 9.0F) {
                continue;
            }
            float d = (hood.x[i] - cape.x[bj]) * cape.nx[bj]
                    + (hood.y[i] - cape.y[bj]) * cape.ny[bj]
                    + (hood.z[i] - cape.z[bj]) * cape.nz[bj];
            if (d < 0.45F) {
                // push sideways/back only, never up or down, so the hood cannot be lifted off the shoulders
                float hl = (float) Math.sqrt(cape.nx[bj] * cape.nx[bj] + cape.nz[bj] * cape.nz[bj]);
                if (hl > 0.2F) {
                    float push = (0.45F - d) / hl;
                    hood.x[i] += cape.nx[bj] * push;
                    hood.z[i] += cape.nz[bj] * push;
                }
            }
        }
    }

    /** Smooth per-particle normals, oriented so the outer face looks away from the body. */
    private static void computeNormals(Cloth c, Topology t) {
        int nc = t.nc;
        int nr = t.nr;
        for (int r = 0; r < nr; r++) {
            for (int col = 0; col < nc; col++) {
                int c0 = r * nc + Math.max(col - 1, 0);
                int c1 = r * nc + Math.min(col + 1, nc - 1);
                int r0 = Math.max(r - 1, 0) * nc + col;
                int r1 = Math.min(r + 1, nr - 1) * nc + col;
                float ux = c.x[c1] - c.x[c0];
                float uy = c.y[c1] - c.y[c0];
                float uz = c.z[c1] - c.z[c0];
                float vx = c.x[r1] - c.x[r0];
                float vy = c.y[r1] - c.y[r0];
                float vz = c.z[r1] - c.z[r0];
                float nx = uy * vz - uz * vy;
                float ny = uz * vx - ux * vz;
                float nz = ux * vy - uy * vx;
                float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                int i = r * nc + col;
                if (len < 1.0E-5F) {
                    c.nx[i] = 0.0F;
                    c.ny[i] = 0.0F;
                    c.nz[i] = 1.0F;
                } else {
                    c.nx[i] = nx / len;
                    c.ny[i] = ny / len;
                    c.nz[i] = nz / len;
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------ drawing

    /**
     * One layer of quads. The armor render type does not cull back faces, so the sheet is visible from both
     * sides. (Two stacked layers z-fight and flicker dark, which is why there is only one.)
     */
    private void drawCloth(Cloth c, Topology t, PoseStack.Pose pose, VertexConsumer buf, int overlay, int light,
                           float red, float green, float blue, float alpha) {
        computeNormals(c, t);
        int nc = t.nc;
        for (int r = 0; r < t.nr - 1; r++) {
            for (int col = 0; col < nc - 1; col++) {
                int i00 = r * nc + col;
                emit(buf, pose, c, t, i00, col, r, overlay, light, red, green, blue, alpha);
                emit(buf, pose, c, t, i00 + 1, col + 1, r, overlay, light, red, green, blue, alpha);
                emit(buf, pose, c, t, i00 + 1 + nc, col + 1, r + 1, overlay, light, red, green, blue, alpha);
                emit(buf, pose, c, t, i00 + nc, col, r + 1, overlay, light, red, green, blue, alpha);
            }
        }
    }

    private void emit(VertexConsumer buf, PoseStack.Pose pose, Cloth c, Topology t, int i, int col, int row,
                      int overlay, int light, float red, float green, float blue, float alpha) {
        float u = (t.u0 + 0.5F + (float) col / (t.nc - 1) * (t.uw - 1)) / TEX;
        float v = (t.v0 + 0.5F + (float) row / (t.nr - 1) * (t.vh - 1)) / TEX;

        v4.set(c.x[i] / 16.0F, c.y[i] / 16.0F, c.z[i] / 16.0F, 1.0F);
        pose.pose().transform(v4);
        nv.set(c.nx[i], c.ny[i], c.nz[i]);
        pose.normal().transform(nv);
        buf.vertex(v4.x(), v4.y(), v4.z(), red, green, blue, alpha, u, v, overlay, light, nv.x(), nv.y(), nv.z());
    }
}

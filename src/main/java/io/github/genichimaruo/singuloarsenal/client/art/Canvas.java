package io.github.genichimaruo.singuloarsenal.client.art;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singuloarsenal.SinguloArsenal;
import java.util.function.Consumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Draws everything the mod shows: plain coloured geometry, in three passes. A piece of art is one function that describes
 * solid plates, self-lit strips and additive halos together; {@link #draw} runs it once per pass, and each call only emits
 * in its own pass. That keeps art readable and never interleaves render types, which would invalidate the shared buffer.
 */
public final class Canvas {
    public static final ResourceLocation WHITE = SinguloArsenal.id("textures/misc/white.png");
    private static final RenderType SOLID = RenderType.entityCutoutNoCull(WHITE);
    private static final RenderType LIT = RenderType.entityTranslucentEmissive(WHITE);
    private static final int SOLID_PASS = 0, LIT_PASS = 1, GLOW_PASS = 2;
    /** Width of the tiling material PNGs, in texels. One texel covers one model pixel. */
    private static final int MATERIAL_SIZE = 32;
    private static final int FINE_SIZE = 64;
    private static final ResourceLocation FINE = SinguloArsenal.id("textures/misc/material_fine.png");
    private static final RenderType FINE_SOLID = RenderType.entityCutoutNoCull(FINE);

    public final PoseStack pose;
    /** Game time in ticks, for animation. */
    public final float t;
    private final int light;
    private final int overlay;
    private int pass;
    private int coarseSides;
    private int hoopGapFrom = -1, hoopGapTo = -1;
    private int vertexAlpha = 255;
    private VertexConsumer out;

    private final boolean textured;
    /** Bevel width in model pixels. */
    private final float bevel;
    /** Texels of the material per model pixel. */
    private final int density;
    private final int materialSize;
    /** Fine materials also shade each plate top to bottom, which large weapon surfaces need to avoid looking flat. */
    private final boolean gradient;
    /** Whether the pose is camera-relative, so {@link #faceCamera} can find the camera. False in GUI rendering. */
    private final boolean billboard;

    private Canvas(PoseStack pose, float t, int light, int overlay, boolean textured, float bevel, int density, int materialSize, boolean gradient, boolean billboard) {
        this.pose = pose;
        this.t = t;
        this.light = light;
        this.overlay = overlay;
        this.textured = textured;
        this.bevel = bevel;
        this.density = density;
        this.materialSize = materialSize;
        this.gradient = gradient;
        this.billboard = billboard;
    }

    /** Flat-coloured drawing in a camera-relative pose. */
    public static void draw(PoseStack pose, MultiBufferSource buffers, float t, int light, int overlay, Consumer<Canvas> art) {
        run(new Canvas(pose, t, light, overlay, false, 0, 1, 32, false, true), buffers, SOLID, art);
    }

    /** Suits: one texel per model pixel and a one-pixel bevel. All plate edges must lie on the model's pixel grid. */
    public static void drawMaterial(PoseStack pose, MultiBufferSource buffers, float t, int light, int overlay, ResourceLocation material, boolean billboard, Consumer<Canvas> art) {
        run(new Canvas(pose, t, light, overlay, true, 1, 1, MATERIAL_SIZE, false, billboard), buffers, RenderType.entityCutoutNoCull(material), art);
    }

    /** Weapons: two texels per model pixel, a half-pixel bevel and a vertical gradient, because weapons are seen up close. */
    public static void drawFine(PoseStack pose, MultiBufferSource buffers, float t, int light, int overlay, boolean billboard, Consumer<Canvas> art) {
        run(new Canvas(pose, t, light, overlay, true, 0.5F, 2, FINE_SIZE, true, billboard), buffers, FINE_SOLID, art);
    }

    /**
     * Draws what {@link #drawFine} has queued in a shared buffer source, and nothing else: another mod drawing in the same stage
     * may have geometry queued there that it means to draw later, under its own state.
     */
    public static void endFine(MultiBufferSource.BufferSource buffers) {
        buffers.endBatch(FINE_SOLID);
        buffers.endBatch(LIT);
        buffers.endBatch(ArsenalRenderTypes.GLOW);
    }

    private static void run(Canvas canvas, MultiBufferSource buffers, RenderType solid, Consumer<Canvas> art) {
        canvas.pass = SOLID_PASS;
        canvas.out = buffers.getBuffer(solid);
        art.accept(canvas);
        canvas.pass = LIT_PASS;
        canvas.out = buffers.getBuffer(LIT);
        art.accept(canvas);
        canvas.pass = GLOW_PASS;
        canvas.out = buffers.getBuffer(ArsenalRenderTypes.GLOW);
        art.accept(canvas);
    }

    // ---- boxes ---------------------------------------------------------------------------------------------------

    /** A solid plate. Corners may be given in any order. */
    public void box(double x0, double y0, double z0, double x1, double y1, double z1, int rgb) {
        if (pass != SOLID_PASS) return;
        if (textured) material(x0, y0, z0, x1, y1, z1, rgb, true);
        else cuboid(x0, y0, z0, x1, y1, z1, rgb, light);
    }

    /** A plate with the material but no bevel: for markings painted onto a surface and for single voxels. */
    public void flat(double x0, double y0, double z0, double x1, double y1, double z1, int rgb) {
        if (pass == SOLID_PASS) material(x0, y0, z0, x1, y1, z1, rgb, false);
    }

    /** A hollow circle of one-pixel voxels, so round parts stay on the same pixel scale as everything else. */
    public void voxelRing(double cx, double cy, double cz, int axis, int radius, int rgb, boolean selfLit) {
        java.util.Set<Long> done = new java.util.HashSet<>();
        for (int i = 0; i < radius * 16; i++) {
            double angle = i * Math.PI * 2 / (radius * 16);
            int u = (int) Math.round(Math.cos(angle) * radius), v = (int) Math.round(Math.sin(angle) * radius);
            if (!done.add(u * 1000L + v)) continue;
            double[] p = switch (axis) {
                case 0 -> new double[]{cx, cy + u, cz + v};
                case 1 -> new double[]{cx + u, cy, cz + v};
                default -> new double[]{cx + u, cy + v, cz};
            };
            voxel(p[0], p[1], p[2], rgb, selfLit);
        }
    }

    /** A ball of whole-pixel voxels. */
    public void voxelBall(double cx, double cy, double cz, double radius, int rgb) {
        int r = (int) Math.ceil(radius);
        for (int x = -r; x <= r; x++) for (int y = -r; y <= r; y++) for (int z = -r; z <= r; z++) {
            if (x * x + y * y + z * z <= radius * radius) voxel(cx + x, cy + y, cz + z, rgb, false);
        }
    }

    private void voxel(double x, double y, double z, int rgb, boolean selfLit) {
        if (selfLit) lit(x - 0.5, y - 0.5, z - 0.5, x + 0.5, y + 0.5, z + 0.5, rgb);
        else flat(x - 0.5, y - 0.5, z - 0.5, x + 0.5, y + 0.5, z + 0.5, rgb);
    }

    private void material(double ax, double ay, double az, double bx, double by, double bz, int rgb, boolean bevel) {
        float x0 = (float) Math.min(ax, bx), x1 = (float) Math.max(ax, bx);
        float y0 = (float) Math.min(ay, by), y1 = (float) Math.max(ay, by);
        float z0 = (float) Math.min(az, bz), z1 = (float) Math.max(az, bz);
        float w = x1 - x0, h = y1 - y0, d = z1 - z0;
        // Each plate starts somewhere different in the tile, on a whole texel. Chosen from its size and colour, never its position:
        // moving parts would otherwise have their texture jump every frame.
        int seed = Math.floorMod(Math.round(w * 2) * 7 + Math.round(h * 2) * 13 + Math.round(d * 2) * 5 + rgb * 3, materialSize);
        panel(x0, y0, z0, w, 0, 0, 0, h, 0, 0, 0, -1, seed, rgb, bevel);
        panel(x0, y0, z1, w, 0, 0, 0, h, 0, 0, 0, 1, seed + 11, rgb, bevel);
        panel(x0, y0, z0, 0, 0, d, 0, h, 0, -1, 0, 0, seed + 5, rgb, bevel);
        panel(x1, y0, z0, 0, 0, d, 0, h, 0, 1, 0, 0, seed + 17, rgb, bevel);
        panel(x0, y1, z0, w, 0, 0, 0, 0, d, 0, 1, 0, seed + 23, rgb, bevel);
        panel(x0, y0, z0, w, 0, 0, 0, 0, d, 0, -1, 0, seed + 29, rgb, bevel);
    }

    /** One face, from origin along U and V. With a bevel: a lit top edge, a shadowed bottom edge and darker sides. */
    private void panel(float ox, float oy, float oz, float ux, float uy, float uz, float vx, float vy, float vz, float nx, float ny, float nz, int seed, int rgb, boolean withBevel) {
        float width = Math.abs(ux + uy + uz), height = Math.abs(vx + vy + vz), e = bevel;
        // Icons have no world lighting to model them, so they get more contrast between faces instead.
        if (!billboard) rgb = shade(rgb, ny < 0 ? 1.55F : ny > 0 ? 0.9F : nx != 0 ? 1.3F : 1.12F);
        int top = gradient ? shade(rgb, 1.12F) : rgb, bottom = gradient ? shade(rgb, 0.76F) : rgb;
        if (!withBevel || width < 3 * e || height < 3 * e) {
            strip(ox, oy, oz, ux, uy, uz, vx, vy, vz, nx, ny, nz, seed, 0, width, 0, height, width, height, top, bottom);
            return;
        }
        int high = shade(rgb, 1.28F), low = shade(rgb, 0.58F);
        // Nine patches, every neighbour sharing whole edges. A long bevel strip beside short ones leaves T-junctions, and those open
        // one-pixel cracks that sparkle as the object moves.
        float[] across = {0, e, width - e, width}, down = {0, e, height - e, height};
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                float side = column == 0 ? 0.86F : column == 2 ? 0.78F : 1;
                int upper = row == 0 ? high : row == 2 ? low : column == 1 ? top : shade(top, side);
                int lower = row == 0 ? high : row == 2 ? low : column == 1 ? bottom : shade(bottom, side);
                strip(ox, oy, oz, ux, uy, uz, vx, vy, vz, nx, ny, nz, seed, across[column], across[column + 1], down[row], down[row + 1], width, height, upper, lower);
            }
        }
    }

    private void strip(float ox, float oy, float oz, float ux, float uy, float uz, float vx, float vy, float vz, float nx, float ny, float nz,
                       int seed, float u0, float u1, float v0, float v1, float width, float height, int rgbTop, int rgbBottom) {
        float a = u0 / width, b = u1 / width, c = v0 / height, d = v1 / height;
        float size = materialSize;
        float s0 = (seed + u0 * density) / size, s1 = (seed + u1 * density) / size, t0 = (seed + v0 * density) / size, t1 = (seed + v1 * density) / size;
        materialVertex(ox + ux * a + vx * c, oy + uy * a + vy * c, oz + uz * a + vz * c, s0, t0, nx, ny, nz, rgbTop);
        materialVertex(ox + ux * a + vx * d, oy + uy * a + vy * d, oz + uz * a + vz * d, s0, t1, nx, ny, nz, rgbBottom);
        materialVertex(ox + ux * b + vx * d, oy + uy * b + vy * d, oz + uz * b + vz * d, s1, t1, nx, ny, nz, rgbBottom);
        materialVertex(ox + ux * b + vx * c, oy + uy * b + vy * c, oz + uz * b + vz * c, s1, t0, nx, ny, nz, rgbTop);
    }

    private void materialVertex(float x, float y, float z, float u, float v, float nx, float ny, float nz, int rgb) {
        vertex(x, y, z, u, v, nx, ny, nz, rgb, light);
    }

    private static int shade(int rgb, float factor) {
        int r = Math.min(255, (int) (((rgb >> 16) & 255) * factor));
        int g = Math.min(255, (int) (((rgb >> 8) & 255) * factor));
        int b = Math.min(255, (int) ((rgb & 255) * factor));
        return (r << 16) | (g << 8) | b;
    }

    /** A self-lit strip: same geometry as a plate, ignoring world light. */
    public void lit(double x0, double y0, double z0, double x1, double y1, double z1, int rgb) {
        if (pass == LIT_PASS) cuboid(x0, y0, z0, x1, y1, z1, rgb, LightTexture.FULL_BRIGHT);
    }

    private void cuboid(double ax, double ay, double az, double bx, double by, double bz, int rgb, int lightmap) {
        float x0 = (float) Math.min(ax, bx), x1 = (float) Math.max(ax, bx);
        float y0 = (float) Math.min(ay, by), y1 = (float) Math.max(ay, by);
        float z0 = (float) Math.min(az, bz), z1 = (float) Math.max(az, bz);
        face(x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, 0, 0, -1, rgb, lightmap);
        face(x1, y0, z1, x1, y1, z1, x0, y1, z1, x0, y0, z1, 0, 0, 1, rgb, lightmap);
        face(x0, y0, z1, x0, y1, z1, x0, y1, z0, x0, y0, z0, -1, 0, 0, rgb, lightmap);
        face(x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, 1, 0, 0, rgb, lightmap);
        face(x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0, rgb, lightmap);
        face(x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, 0, -1, 0, rgb, lightmap);
    }

    private void face(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float dx, float dy, float dz,
                      float nx, float ny, float nz, int rgb, int lightmap) {
        vertex(ax, ay, az, 0, 0, nx, ny, nz, rgb, lightmap);
        vertex(bx, by, bz, 0, 1, nx, ny, nz, rgb, lightmap);
        vertex(cx, cy, cz, 1, 1, nx, ny, nz, rgb, lightmap);
        vertex(dx, dy, dz, 1, 0, nx, ny, nz, rgb, lightmap);
    }

    private void vertex(float x, float y, float z, float u, float v, float nx, float ny, float nz, int rgb, int lightmap) {
        out.vertex(pose.last().pose(), x, y, z).color((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, vertexAlpha)
                .uv(u, v).overlayCoords(overlay).uv2(lightmap).normal(pose.last().normal(), nx, ny, nz).endVertex();
    }

    // ---- round things --------------------------------------------------------------------------------------------

    /** Draws round parts as polygons of this many sides from here on: visibly faceted, at the same scale as the plates around them. */
    public void coarse(int sides) {
        coarseSides = sides;
    }

    /** A solid hoop with a square section. Axis: 0 = X, 1 = Y, 2 = Z. */
    public void hoop(double cx, double cy, double cz, int axis, double radius, double half, int rgb) {
        if (pass == SOLID_PASS) torus(cx, cy, cz, axis, radius, half, rgb, light);
    }

    /** A hoop with a run of facets left out, so something inside it can be seen from that side. */
    public void hoop(double cx, double cy, double cz, int axis, double radius, double half, int rgb, int openFrom, int openTo) {
        hoopGapFrom = openFrom;
        hoopGapTo = openTo;
        hoop(cx, cy, cz, axis, radius, half, rgb);
        hoopGapFrom = -1;
        hoopGapTo = -1;
    }

    /** A pane of tinted glass. Like everything self-lit it writes no depth, so what lies behind it is still drawn. */
    public void glass(double x0, double y0, double z0, double x1, double y1, double z1, int rgb, float alpha) {
        if (pass != LIT_PASS) return;
        vertexAlpha = Math.round(alpha * 255);
        cuboid(x0, y0, z0, x1, y1, z1, rgb, LightTexture.FULL_BRIGHT);
        vertexAlpha = 255;
    }

    public void litHoop(double cx, double cy, double cz, int axis, double radius, double half, int rgb) {
        if (pass == LIT_PASS) torus(cx, cy, cz, axis, radius, half, rgb, LightTexture.FULL_BRIGHT);
    }

    private void torus(double cx, double cy, double cz, int axis, double radius, double half, int rgb, int lightmap) {
        int segments = coarseSides > 0 ? coarseSides : 28;
        double in = radius - half, out2 = radius + half;
        // Half a step round, so a polygon sits with flats, not corners, on the axes.
        double start = coarseSides > 0 ? Math.PI / segments : 0;
        float step = (float) (2 * radius * Math.sin(Math.PI / segments));
        for (int i = 0; i < segments; i++) {
            if (i >= hoopGapFrom && i <= hoopGapTo && hoopGapFrom >= 0) continue;
            double a = start + i * Math.PI * 2 / segments, b = start + (i + 1) * Math.PI * 2 / segments;
            float u = i * step;
            quadOnRing(cx, cy, cz, axis, a, b, in, -half, in, half, rgb, lightmap, -1, u, step, (float) (2 * half));
            quadOnRing(cx, cy, cz, axis, a, b, out2, half, out2, -half, rgb, lightmap, 1, u, step, (float) (2 * half));
            quadOnRing(cx, cy, cz, axis, a, b, in, half, out2, half, rgb, lightmap, 0, u, step, (float) (2 * half));
            quadOnRing(cx, cy, cz, axis, a, b, out2, -half, in, -half, rgb, lightmap, 0, u, step, (float) (2 * half));
        }
    }

    /** {@code u}, {@code width} and {@code height} are in model pixels. Rings take the material at half the plates' density, so they read as coarser castings. */
    private void quadOnRing(double cx, double cy, double cz, int axis, double a, double b, double r0, double h0, double r1, double h1, int rgb, int lightmap, int radialNormal,
                            float u, float width, float height) {
        float[] p0 = onRing(cx, cy, cz, axis, a, r0, h0), p1 = onRing(cx, cy, cz, axis, b, r0, h0);
        float[] p2 = onRing(cx, cy, cz, axis, b, r1, h1), p3 = onRing(cx, cy, cz, axis, a, r1, h1);
        float[] n = radialNormal != 0
                ? onRing(0, 0, 0, axis, (a + b) / 2, radialNormal, 0)
                : onRing(0, 0, 0, axis, 0, 0, Math.signum(h0));
        float scale = Math.max(1, density / 2F) / materialSize;
        float s0 = u * scale, s1 = (u + width) * scale, t0 = 0, t1 = height * scale;
        vertex(p0[0], p0[1], p0[2], s0, t0, n[0], n[1], n[2], rgb, lightmap);
        vertex(p1[0], p1[1], p1[2], s1, t0, n[0], n[1], n[2], rgb, lightmap);
        vertex(p2[0], p2[1], p2[2], s1, t1, n[0], n[1], n[2], rgb, lightmap);
        vertex(p3[0], p3[1], p3[2], s0, t1, n[0], n[1], n[2], rgb, lightmap);
    }

    private static float[] onRing(double cx, double cy, double cz, int axis, double angle, double radius, double along) {
        double u = Math.cos(angle) * radius, v = Math.sin(angle) * radius;
        return switch (axis) {
            case 0 -> new float[]{(float) (cx + along), (float) (cy + u), (float) (cz + v)};
            case 1 -> new float[]{(float) (cx + u), (float) (cy + along), (float) (cz + v)};
            default -> new float[]{(float) (cx + u), (float) (cy + v), (float) (cz + along)};
        };
    }

    /** A volume of light round a hoop: nested square-section rings, brightest in the middle, solid from every side. */
    public void halo(double cx, double cy, double cz, int axis, double radius, double width, int rgb, float alpha) {
        if (pass != GLOW_PASS || alpha <= 0) return;
        int segments = coarseSides > 0 ? coarseSides : 32;
        double start = coarseSides > 0 ? Math.PI / segments : 0;
        for (int layer = 1; layer <= 3; layer++) {
            double half = width * layer / 3 * 0.6;
            float shade = alpha * (0.34F - 0.08F * layer);
            for (int i = 0; i < segments; i++) {
                double a = start + i * Math.PI * 2 / segments, b = start + (i + 1) * Math.PI * 2 / segments;
                double in = Math.max(0, radius - half), out2 = radius + half;
                glowQuad(cx, cy, cz, axis, a, b, in, -half, in, half, rgb, shade);
                glowQuad(cx, cy, cz, axis, a, b, out2, -half, out2, half, rgb, shade);
                glowQuad(cx, cy, cz, axis, a, b, in, half, out2, half, rgb, shade);
                glowQuad(cx, cy, cz, axis, a, b, in, -half, out2, -half, rgb, shade);
            }
        }
    }

    private void glowQuad(double cx, double cy, double cz, int axis, double a, double b, double r0, double h0, double r1, double h1, int rgb, float alpha) {
        glow(pose, out, onRing(cx, cy, cz, axis, a, r0, h0), rgb, alpha);
        glow(pose, out, onRing(cx, cy, cz, axis, b, r0, h0), rgb, alpha);
        glow(pose, out, onRing(cx, cy, cz, axis, b, r1, h1), rgb, alpha);
        glow(pose, out, onRing(cx, cy, cz, axis, a, r1, h1), rgb, alpha);
    }

    private static void glow(PoseStack pose, VertexConsumer out, float[] p, int rgb, float alpha) {
        out.vertex(pose.last().pose(), p[0], p[1], p[2])
                .color((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, Math.max(0, Math.min(255, (int) (alpha * 255)))).endVertex();
    }

    /** A low-poly sphere, solid in the first pass. Used for event horizons, which are simply black. */
    public void sphere(double cx, double cy, double cz, double radius, int rgb) {
        if (pass != SOLID_PASS) return;
        int rings = coarseSides > 0 ? 4 : 16, sectors = coarseSides > 0 ? coarseSides : 24;
        for (int i = 0; i < rings; i++) {
            double a0 = Math.PI * i / rings, a1 = Math.PI * (i + 1) / rings;
            for (int j = 0; j < sectors; j++) {
                double b0 = Math.PI * 2 * j / sectors, b1 = Math.PI * 2 * (j + 1) / sectors;
                spherePoint(cx, cy, cz, radius, a0, b0, rgb);
                spherePoint(cx, cy, cz, radius, a1, b0, rgb);
                spherePoint(cx, cy, cz, radius, a1, b1, rgb);
                spherePoint(cx, cy, cz, radius, a0, b1, rgb);
            }
        }
    }

    private void spherePoint(double cx, double cy, double cz, double radius, double polar, double azimuth, int rgb) {
        float x = (float) (Math.sin(polar) * Math.cos(azimuth)), y = (float) Math.cos(polar), z = (float) (Math.sin(polar) * Math.sin(azimuth));
        vertex((float) (cx + x * radius), (float) (cy + y * radius), (float) (cz + z * radius), 0, 0, x, y, z, rgb, light);
    }

    /** Turns the pose so +Z points at the camera and +Y stays as close to the current up as possible. */
    public void faceCamera() {
        if (!billboard) return;
        Vector3f camera = new Matrix4f(pose.last().pose()).invert().transformPosition(new Vector3f());
        if (camera.lengthSquared() < 1.0E-6F) return;
        Vector3f z = camera.normalize(new Vector3f());
        Vector3f x = new Vector3f(0, 1, 0).cross(z);
        if (x.lengthSquared() < 1.0E-4F) x.set(1, 0, 0);
        x.normalize();
        Vector3f y = new Vector3f(z).cross(x);
        pose.mulPose(new Quaternionf().setFromNormalized(new Matrix3f(x, y, z)));
    }

    /** The glow of an energised edge: a volume of light along Y at the given X and Z, in nested boxes, brightest at the core. */
    public void softBand(double x, double y0, double y1, double z, double width, int rgb, float alpha) {
        if (pass != GLOW_PASS || alpha <= 0) return;
        double depth = Math.max(0.3, width * 0.3);
        for (int layer = 1; layer <= 3; layer++) {
            double w = width * layer / 3, d = depth * layer / 3;
            float shade = alpha * (0.3F - 0.07F * layer);
            float x0 = (float) (x - w), x1 = (float) (x + w), z0 = (float) (z - d), z1 = (float) (z + d), a = (float) y0, b = (float) y1;
            glowFace(x0, a, z0, x0, b, z0, x1, b, z0, x1, a, z0, rgb, shade);
            glowFace(x0, a, z1, x0, b, z1, x1, b, z1, x1, a, z1, rgb, shade);
            glowFace(x0, a, z0, x0, b, z0, x0, b, z1, x0, a, z1, rgb, shade);
            glowFace(x1, a, z0, x1, b, z0, x1, b, z1, x1, a, z1, rgb, shade);
        }
    }

    private void glowFace(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float dx, float dy, float dz, int rgb, float alpha) {
        glow(pose, out, new float[]{ax, ay, az}, rgb, alpha);
        glow(pose, out, new float[]{bx, by, bz}, rgb, alpha);
        glow(pose, out, new float[]{cx, cy, cz}, rgb, alpha);
        glow(pose, out, new float[]{dx, dy, dz}, rgb, alpha);
    }

    /**
     * A black hole as it would look: a shadow, a thin photon ring, the far side of the disk bent up and over by lensing, and the
     * near side crossing in front. The disk is brighter on the side turning toward the viewer. Draw it in a pose that faces the
     * camera (+Z toward the viewer); it is depth-tested, so bodies still hide it.
     */
    public void blackHole(double radius, double diskReach, float intensity) {
        sphere(0, 0, 0, radius, 0x000000);
        if (pass != GLOW_PASS) return;
        double phase = t * 0.14;
        int segments = coarseSides > 0 ? coarseSides * 2 : 72;
        for (int i = 0; i < segments; i++) {
            double a = i * Math.PI * 2 / segments, b = (i + 1) * Math.PI * 2 / segments;
            // Lensed image of the far disk: strongest over the top, thin underneath.
            double lens = 0.42 + 0.58 * Math.max(0, Math.sin((a + b) / 2));
            ringQuad(a, b, radius * 1.06, radius * (1.5 + 0.5 * lens), 0, 0xFFE8BC, intensity * (float) (0.85 * lens), 0xFF9A4A, 0);
            // Photon ring: thin and nearly white all the way round.
            ringQuad(a, b, radius * 0.98, radius * 1.12, 0, 0xFFFFFF, intensity, 0xFFF4DC, intensity * 0.4F);
        }
        // The disk seen nearly edge-on. Its near half is in front of the shadow, its far half behind it.
        double flatten = 0.24;
        int bands = coarseSides > 0 ? 2 : 5;
        for (int band = 0; band < bands; band++) {
            double r0 = radius * (1.3 + (diskReach - 1.3) * band / bands), r1 = radius * (1.3 + (diskReach - 1.3) * (band + 1) / bands);
            float f0 = band / (float) bands, f1 = (band + 1) / (float) bands;
            for (int i = 0; i < segments; i++) {
                double a = i * Math.PI * 2 / segments, b = (i + 1) * Math.PI * 2 / segments;
                float a0 = diskAlpha(a, f0, phase, r0) * intensity, a1 = diskAlpha(a, f1, phase, r1) * intensity;
                float b0 = diskAlpha(b, f0, phase, r0) * intensity, b1 = diskAlpha(b, f1, phase, r1) * intensity;
                double z0 = Math.sin(a) < 0 ? radius * 1.15 : -radius * 1.15, z1 = Math.sin(b) < 0 ? radius * 1.15 : -radius * 1.15;
                if (z0 != z1) continue;
                glow(pose, out, new float[]{(float) (Math.cos(a) * r0), (float) (Math.sin(a) * r0 * flatten), (float) z0}, diskColor(f0), a0);
                glow(pose, out, new float[]{(float) (Math.cos(b) * r0), (float) (Math.sin(b) * r0 * flatten), (float) z0}, diskColor(f0), b0);
                glow(pose, out, new float[]{(float) (Math.cos(b) * r1), (float) (Math.sin(b) * r1 * flatten), (float) z0}, diskColor(f1), b1);
                glow(pose, out, new float[]{(float) (Math.cos(a) * r1), (float) (Math.sin(a) * r1 * flatten), (float) z0}, diskColor(f1), a1);
            }
        }
    }

    private void ringQuad(double a, double b, double r0, double r1, double z, int rgb0, float alpha0, int rgb1, float alpha1) {
        glow(pose, out, onRing(0, 0, z, 2, a, r0, 0), rgb0, alpha0);
        glow(pose, out, onRing(0, 0, z, 2, b, r0, 0), rgb0, alpha0);
        glow(pose, out, onRing(0, 0, z, 2, b, r1, 0), rgb1, alpha1);
        glow(pose, out, onRing(0, 0, z, 2, a, r1, 0), rgb1, alpha1);
    }

    private static float diskAlpha(double angle, float radial, double phase, double r) {
        double doppler = 0.34 + 0.66 * (0.5 - 0.5 * Math.cos(angle));
        double streaks = 0.72 + 0.28 * Math.sin(angle * 9 + r * 2.2 - phase * 3);
        return (float) ((1 - radial) * (1 - radial) * doppler * streaks * 1.25);
    }

    private static int diskColor(float radial) {
        int r = 255, g = (int) (244 - 130 * radial), b = (int) (214 - 170 * radial);
        return (r << 16) | (g << 8) | b;
    }

    // ---- world-space effects -------------------------------------------------------------------------------------

    /** An additive tube between two points, used for beams. Writes directly to a {@code GLOW}-type consumer. */
    public static void tube(PoseStack pose, VertexConsumer out, Vec3 start, Vec3 end, double radius, int rgb, float alpha) {
        Vec3 delta = end.subtract(start);
        if (delta.lengthSqr() < 1.0E-6 || radius <= 0 || alpha <= 0) return;
        Vec3 axis = delta.normalize(), u = perpendicular(axis), v = axis.cross(u);
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6, b = (i + 1) * Math.PI / 6;
            Vec3 r0 = u.scale(Math.cos(a) * radius).add(v.scale(Math.sin(a) * radius));
            Vec3 r1 = u.scale(Math.cos(b) * radius).add(v.scale(Math.sin(b) * radius));
            point(pose, out, start.add(r0), rgb, alpha);
            point(pose, out, end.add(r0), rgb, alpha);
            point(pose, out, end.add(r1), rgb, alpha);
            point(pose, out, start.add(r1), rgb, alpha);
        }
    }

    /** A ball of light, bright where it faces the camera and fading to nothing at its edge. */
    public static void glowBall(PoseStack pose, VertexConsumer out, Vec3 center, double radius, int rgb, float alpha, Vec3 camera) {
        ball(pose, out, center, radius, rgb, alpha, camera, false);
    }

    /** A bubble of light: clear in the middle and bright round its limb, so it reads as a thin spherical front. */
    public static void glowShell(PoseStack pose, VertexConsumer out, Vec3 center, double radius, int rgb, float alpha, Vec3 camera) {
        ball(pose, out, center, radius, rgb, alpha, camera, true);
    }

    private static void ball(PoseStack pose, VertexConsumer out, Vec3 center, double radius, int rgb, float alpha, Vec3 camera, boolean shell) {
        if (alpha <= 0 || radius <= 0) return;
        Vec3 view = camera.subtract(center);
        view = view.lengthSqr() < 1.0E-6 ? new Vec3(0, 1, 0) : view.normalize();
        // Large fronts are seen close up: keep their outline round.
        int rings = radius > 3 ? 18 : 10, sectors = radius > 3 ? 36 : 18;
        for (int i = 0; i < rings; i++) {
            double a0 = Math.PI * i / rings, a1 = Math.PI * (i + 1) / rings;
            for (int j = 0; j < sectors; j++) {
                double b0 = Math.PI * 2 * j / sectors, b1 = Math.PI * 2 * (j + 1) / sectors;
                ballPoint(pose, out, center, radius, a0, b0, rgb, alpha, view, shell);
                ballPoint(pose, out, center, radius, a1, b0, rgb, alpha, view, shell);
                ballPoint(pose, out, center, radius, a1, b1, rgb, alpha, view, shell);
                ballPoint(pose, out, center, radius, a0, b1, rgb, alpha, view, shell);
            }
        }
    }

    private static void ballPoint(PoseStack pose, VertexConsumer out, Vec3 center, double radius, double polar, double azimuth, int rgb, float alpha, Vec3 view, boolean shell) {
        Vec3 n = new Vec3(Math.sin(polar) * Math.cos(azimuth), Math.cos(polar), Math.sin(polar) * Math.sin(azimuth));
        double facing = n.dot(view);
        double k = shell ? Math.pow(1 - Math.abs(facing), 2.2) : Math.pow(Math.max(0, facing), 1.5);
        point(pose, out, center.add(n.scale(radius)), rgb, alpha * (float) k);
    }

    /** A small self-lit cube of debris. */
    public static void glowCube(PoseStack pose, VertexConsumer out, Vec3 c, double half, int rgb, float alpha) {
        if (alpha <= 0 || half <= 0) return;
        double[] s = {-half, half};
        for (int axis = 0; axis < 3; axis++) {
            for (double side : s) {
                for (int[] corner : new int[][]{{0, 0}, {1, 0}, {1, 1}, {0, 1}}) {
                    double u = s[corner[0]], v = s[corner[1]];
                    Vec3 offset = axis == 0 ? new Vec3(side, u, v) : axis == 1 ? new Vec3(u, side, v) : new Vec3(u, v, side);
                    point(pose, out, c.add(offset), rgb, alpha);
                }
            }
        }
    }

    private static void point(PoseStack pose, VertexConsumer out, Vec3 p, int rgb, float alpha) {
        out.vertex(pose.last().pose(), (float) p.x, (float) p.y, (float) p.z)
                .color((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, Math.max(0, Math.min(255, (int) (alpha * 255)))).endVertex();
    }

    public static Vec3 perpendicular(Vec3 axis) {
        return axis.cross(Math.abs(axis.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
    }

    public static int noOverlay() {
        return OverlayTexture.NO_OVERLAY;
    }
}

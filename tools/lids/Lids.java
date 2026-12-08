import java.awt.*;
import java.awt.font.*;
import java.awt.geom.*;
import java.awt.image.*;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Makes the picture lids in app/src/main/assets/lids (see make.sh). Each is lit per pixel: shapes with heights and
 * materials, then bevel normals, a studio to reflect, shadows and glass. Drawn in the cassette's millimetres at the
 * HiBy R4's 1334 x 750; the window is see-through. Needs Georgia, which macOS has.
 */
public class Lids {
    static final int SS = 2, W = 1334 * SS, H = 750 * SS, N = W * H;
    static final double PX = 11.172529 * SS;           // pixels per millimetre
    static float[] hgt = new float[N], ar = new float[N], ag = new float[N], ab = new float[N];
    static float[] metal = new float[N], rough = new float[N], brush = new float[N], flake = new float[N];
    static float[] shade = new float[N], hole = new float[N];
    static float[] gloss = new float[N], speck = new float[N], tooth = new float[N];
    static float[] pr = new float[N], pg = new float[N], pb = new float[N], pa = new float[N];   // printed on the glass
    static Rectangle2D pane;

    static void reset() {
        for (float[] f : new float[][]{hgt, ar, ag, ab, metal, rough, brush, flake, shade, hole, gloss, speck, tooth, pr, pg, pb, pa}) java.util.Arrays.fill(f, 0f);
    }

    static final class Mat {
        final float r, g, b, metal, rough, brush, flake, gloss, speck, tooth;
        Mat(int rgb, double metal, double rough, double brush, double flake, double gloss, double speck, double tooth) {
            r = lin((rgb >> 16) & 255); g = lin((rgb >> 8) & 255); b = lin(rgb & 255);
            this.metal = (float) metal; this.rough = (float) rough; this.brush = (float) brush; this.flake = (float) flake;
            this.gloss = (float) gloss; this.speck = (float) speck; this.tooth = (float) tooth;
        }
    }
    static float lin(int v) { return (float) Math.pow(v / 255.0, 2.2); }
    //                                  colour    metal rough brush flake gloss speck tooth
    static final Mat RED      = new Mat(0xcf2418, 0,   .20, 0,   0,   1.0, .03, .15);
    static final Mat CREAM    = new Mat(0xe6e0ce, 0,   .46, 0,   0,   .25, .07, .8);
    static final Mat SANDED   = new Mat(0xb9b8b4, .75, .58, 0,   1.0, 0,   .20, 1.0);
    static final Mat SILVER   = new Mat(0xc9cac8, 1,   .40, 1,   0,   0,   .02, 0);
    static final Mat CHROME   = new Mat(0xdfe2e4, 1,   .18, 0,   0,   0,   0,   0);
    static final Mat BLACK    = new Mat(0x131417, 0,   .18, 0,   0,   .9,  .02, .1);
    static final Mat SATIN    = new Mat(0x1c1d20, 0,   .45, 0,   0,   .15, .08, .8);
    static final Mat DEEP     = new Mat(0x08090a, 0,   .65, 0,   0,   0,   0,   0);
    static final Mat DARKRED  = new Mat(0x8c1c22, 0,   .35, 0,   0,   .5,  .05, .3);
    static final Mat GREY     = new Mat(0x8d8f90, .5,  .40, 0,   0,   0,   .05, .4);
    static final Mat IVORY    = new Mat(0xece4d6, 0,   .36, 0,   0,   .4,  .045, .45);
    static final Mat CHAMPAGNE= new Mat(0xc4bfb2, .85, .40, 1,   .25, 0,   .03, .2);
    static final Mat YELLOW   = new Mat(0xf2b705, 0,   .24, 0,   0,   .8,  .025, .2);
    static final Mat RUBBER   = new Mat(0x2b2d30, 0,   .70, 0,   0,   0,   .14, 1.1);
    static final Mat ABS_GREY = new Mat(0x74726d, 0,   .48, 0,   0,   .12, .08, .8);
    static final Mat BLUEPL   = new Mat(0x1668c4, .1,  .20, 0,   .25, .9,  .03, .1);
    static final Mat GUN      = new Mat(0x74767a, .8,  .46, 0,   .7,  .1,  .10, .6);
    static final Mat GLOSSK   = new Mat(0x0d0e10, 0,   .14, 0,   0,   .75, .015, .05);
    static final Mat PIANO    = new Mat(0x050607, 0,   .12, 0,   0,   .42, .01, .03);
    static Mat ink(int rgb) { return new Mat(rgb, 0, .55, 0, 0, 0, .05, 0); }

    // ---------------------------------------------------------------- shapes, in the cassette's millimetres
    static double X(double mm) { return (667 + (mm - 50.2) * 11.172529) * SS; }
    static double Y(double mm) { return (375 + (mm - 31.9) * 11.172529) * SS; }
    static Shape rr(double x0, double y0, double x1, double y1, double r) {
        return new RoundRectangle2D.Double(X(x0), Y(y0), (x1 - x0) * PX, (y1 - y0) * PX, 2 * r * PX, 2 * r * PX);
    }
    static Shape circle(double x, double y, double r) { return new Ellipse2D.Double(X(x - r), Y(y - r), 2 * r * PX, 2 * r * PX); }
    static Shape minus(Shape a, Shape b) { Area x = new Area(a); x.subtract(new Area(b)); return x; }

    static float[] cover(Shape s) {
        BufferedImage m = new BufferedImage(W, H, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = m.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setColor(Color.WHITE); g.fill(s); g.dispose();
        byte[] d = ((DataBufferByte) m.getRaster().getDataBuffer()).getData();
        float[] c = new float[N];
        for (int i = 0; i < N; i++) c[i] = (d[i] & 255) / 255f;
        return c;
    }

    /** Distance, in pixels, from each covered pixel to the nearest uncovered one (Felzenszwalb). */
    static float[] inside(float[] c) {
        float[] f = new float[N];
        for (int i = 0; i < N; i++) f[i] = c[i] > .5f ? 1e12f : 0f;
        int n = Math.max(W, H);
        float[] g = new float[n], d = new float[n], z = new float[n + 1]; int[] v = new int[n];
        for (int x = 0; x < W; x++) { for (int y = 0; y < H; y++) g[y] = f[y * W + x]; dt(g, d, v, z, H); for (int y = 0; y < H; y++) f[y * W + x] = d[y]; }
        for (int y = 0; y < H; y++) { for (int x = 0; x < W; x++) g[x] = f[y * W + x]; dt(g, d, v, z, W); for (int x = 0; x < W; x++) f[y * W + x] = (float) Math.sqrt(d[x]); }
        return f;
    }
    static void dt(float[] f, float[] d, int[] v, float[] z, int n) {
        int k = 0; v[0] = 0; z[0] = -1e20f; z[1] = 1e20f;
        for (int q = 1; q < n; q++) {
            float s;
            while (true) { s = (float) (((f[q] + (double) q * q) - (f[v[k]] + (double) v[k] * v[k])) / (2.0 * q - 2.0 * v[k])); if (s <= z[k] && k > 0) k--; else break; }
            k++; v[k] = q; z[k] = s; z[k + 1] = 1e20f;
        }
        k = 0;
        for (int q = 0; q < n; q++) { while (z[k + 1] < q) k++; float dx = q - v[k]; d[q] = dx * dx + f[v[k]]; }
    }

    static float[] blur(float[] s, double radiusMm) {
        int r = Math.max(1, (int) Math.round(radiusMm * PX));
        float[] a = s.clone(), b = new float[N];
        for (int pass = 0; pass < 3; pass++) {
            for (int y = 0; y < H; y++) { float sum = 0; for (int x = -r; x <= r; x++) sum += a[y * W + clamp(x, W)];
                for (int x = 0; x < W; x++) { b[y * W + x] = sum / (2 * r + 1); sum += a[y * W + clamp(x + r + 1, W)] - a[y * W + clamp(x - r, W)]; } }
            for (int x = 0; x < W; x++) { float sum = 0; for (int y = -r; y <= r; y++) sum += b[clamp(y, H) * W + x];
                for (int y = 0; y < H; y++) { a[y * W + x] = sum / (2 * r + 1); sum += b[clamp(y + r + 1, H) * W + x] - b[clamp(y - r, H) * W + x]; } }
        }
        return a;
    }
    static int clamp(int v, int n) { return v < 0 ? 0 : v >= n ? n - 1 : v; }

    /** Lays [s] on the lid: its surface [raise] mm above (or below) what's there, rolled over [bevel] mm at the edge. */
    static void put(Shape s, Mat m, double raise, double bevel) {
        float[] c = cover(s), d = raise != 0 ? inside(c) : null;
        double bp = Math.max(bevel * PX, 1);
        for (int i = 0; i < N; i++) {
            float a = c[i]; if (a <= 0) continue;
            ar[i] += (m.r - ar[i]) * a; ag[i] += (m.g - ag[i]) * a; ab[i] += (m.b - ab[i]) * a;
            metal[i] += (m.metal - metal[i]) * a; rough[i] += (m.rough - rough[i]) * a;
            brush[i] += (m.brush - brush[i]) * a; flake[i] += (m.flake - flake[i]) * a;
            gloss[i] += (m.gloss - gloss[i]) * a; speck[i] += (m.speck - speck[i]) * a; tooth[i] += (m.tooth - tooth[i]) * a;
            if (d != null && d[i] > 0) { double t = Math.min(d[i] / bp, 1); hgt[i] += (float) (raise * Math.sqrt(1 - (1 - t) * (1 - t))); }
        }
    }

    /** The soft shadow a raised part throws down and to the right, onto what's already there. */
    static void drop(Shape s, double dx, double dy, double soft, double strength) {
        float[] c = blur(cover(AffineTransform.getTranslateInstance(dx * PX, dy * PX).createTransformedShape(s)), soft);
        float[] self = cover(s);
        for (int i = 0; i < N; i++) shade[i] = Math.max(shade[i], (float) (c[i] * strength * (1 - self[i])));
    }

    // ---------------------------------------------------------------- lettering
    static Font bold, extra;
    static Shape text(Font f, String t, double x, double y, double sizeMm, double track, int anchor) {
        Font font = f.deriveFont((float) (sizeMm * PX)).deriveFont(java.util.Map.of(TextAttribute.TRACKING, track));
        Shape s = new TextLayout(t, font, new FontRenderContext(null, true, true)).getOutline(null);
        Rectangle2D b = s.getBounds2D();
        double ox = X(x) - (anchor == 0 ? b.getX() : anchor == 1 ? b.getCenterX() : b.getMaxX());
        return AffineTransform.getTranslateInstance(ox, Y(y)).createTransformedShape(s);
    }
    static Shape outline(Shape s, double mm) {
        return new BasicStroke((float) (mm * PX), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND).createStrokedShape(s);
    }
    static Shape poly(double... p) {
        Path2D.Double q = new Path2D.Double();
        q.moveTo(X(p[0]), Y(p[1]));
        for (int i = 2; i < p.length; i += 2) q.lineTo(X(p[i]), Y(p[i + 1]));
        q.closePath(); return q;
    }

    // ---------------------------------------------------------------- noise
    static float hash(int x, int y) { int h = x * 374761393 + y * 668265263; h = (h ^ (h >>> 13)) * 1274126177; return ((h ^ (h >>> 16)) & 0xffff) / 65535f; }
    static float noise(double x, double y) {
        int xi = (int) Math.floor(x), yi = (int) Math.floor(y); double fx = x - xi, fy = y - yi;
        fx = fx * fx * (3 - 2 * fx); fy = fy * fy * (3 - 2 * fy);
        double a = hash(xi, yi) + (hash(xi + 1, yi) - hash(xi, yi)) * fx, b = hash(xi, yi + 1) + (hash(xi + 1, yi + 1) - hash(xi, yi + 1)) * fx;
        return (float) (a + (b - a) * fy);
    }

    // ---------------------------------------------------------------- the studio the metal reflects
    static double gauss(double v, double w) { return Math.exp(-(v * v) / (w * w)); }
    static double env(double rx, double ry, double rough) {
        double w = rough * .16;
        double sky = .26 + .52 * smooth(.45, -.45, ry);
        double box = (.95 / (1 + w * 7)) * gauss(ry + .17 + .05 * rx, .075 + w);       // a long soft box high up
        double strip = (.45 / (1 + w * 7)) * gauss(rx + .21 + .25 * ry, .045 + w);       // a narrow one to the left
        double floor = .22 * gauss(ry - .2, .1 + w);
        return sky + box + strip + floor;
    }
    static double smooth(double a, double b, double v) { double t = Math.max(0, Math.min(1, (v - a) / (b - a))); return t * t * (3 - 2 * t); }

    static Shape turned(Shape s, double x, double y, double deg) {
        return AffineTransform.getRotateInstance(Math.toRadians(deg), X(x), Y(y)).createTransformedShape(s);
    }
    static Shape wide(Shape s, double x, double sx) {
        AffineTransform a = AffineTransform.getTranslateInstance(X(x), 0); a.scale(sx, 1); a.translate(-X(x), 0); return a.createTransformedShape(s);
    }
    static Shape line(double x0, double y0, double x1, double y1, double mm) { return outline(new Line2D.Double(X(x0), Y(y0), X(x1), Y(y1)), mm); }
    static Shape serif(String t, double x, double y, double size, double track, int anchor) {
        return text(new Font("Georgia", Font.BOLD, 1), t, x, y, size, track, anchor);
    }
    static void onGlass(Shape s, int rgb, double alpha) {
        float[] c = cover(s);
        for (int i = 0; i < N; i++) { float a = (float) (c[i] * alpha); if (a <= 0) continue;
            pr[i] += (((rgb >> 16) & 255) - pr[i]) * (pa[i] == 0 ? 1 : a); pg[i] += (((rgb >> 8) & 255) - pg[i]) * (pa[i] == 0 ? 1 : a); pb[i] += ((rgb & 255) - pb[i]) * (pa[i] == 0 ? 1 : a);
            pa[i] = pa[i] + a * (1 - pa[i]); }
    }
    static void window(Shape s) {
        float[] c = cover(s);
        for (int i = 0; i < N; i++) hole[i] = Math.max(hole[i], c[i]);
        pane = s.getBounds2D();
    }
    /** Years in a bag: faint scratches and a little dust. */
    static void wear(long seed, int scratches, int dust) {
        java.util.Random r = new java.util.Random(seed);
        for (int k = 0; k < scratches; k++) {
            double x = -9 + r.nextDouble() * 118, y = -1 + r.nextDouble() * 66, a = r.nextDouble() * Math.PI, l = .6 + r.nextDouble() * r.nextDouble() * 7;
            float[] c = cover(line(x, y, x + Math.cos(a) * l, y + Math.sin(a) * l * .5, .07 + r.nextDouble() * .05));
            double up = r.nextDouble() < .6 ? 1 : -1;
            for (int i = 0; i < N; i++) if (c[i] > 0) { float f = (float) (1 + up * c[i] * (.05 + .07 * r.nextFloat())); ar[i] *= f; ag[i] *= f; ab[i] *= f; rough[i] = Math.max(.1f, rough[i] - c[i] * .12f); }
        }
        for (int k = 0; k < dust; k++) {
            float[] c = null; double x = -9 + r.nextDouble() * 118, y = -1 + r.nextDouble() * 66, rad = .05 + r.nextDouble() * r.nextDouble() * .22;
            int cx = (int) X(x), cy = (int) Y(y), pr2 = (int) Math.ceil(rad * PX);
            double f = r.nextDouble() < .5 ? 1.22 : .68;
            for (int yy = cy - pr2; yy <= cy + pr2; yy++) for (int xx = cx - pr2; xx <= cx + pr2; xx++) {
                if (xx < 0 || yy < 0 || xx >= W || yy >= H || (xx - cx) * (xx - cx) + (yy - cy) * (yy - cy) > pr2 * pr2) continue;
                int i = yy * W + xx; ar[i] *= (float) f; ag[i] *= (float) f; ab[i] *= (float) f;
            }
        }
    }
    static final double X0 = -9.45, X1 = 109.85, Y0 = -1.65, Y1 = 65.45;
    /** The player's own body: a dark gap, a rolled edge, and a face that crowns very slightly. */
    static void body(Mat m, double radius, double roll) {
        put(rr(X0, Y0, X1, Y1, 0), DEEP, 0, 0);
        put(rr(X0 + .35, Y0 + .35, X1 - .35, Y1 - .35, radius), m, 1.6, roll);
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            double u = (x / (double) W - .5) * 2, v = (y / (double) H - .5) * 2;
            hgt[y * W + x] += (float) (1.1 * (1 - u * u * u * u * .5 - u * u * .5) * (1 - v * v));
        }
    }

    // ================================================================ the players

    /** Gloss red, a black panel with the window in it. */
    static void red() {
        body(RED, 4.5, 3.2);
        // the black panel, sunk a hair into the shell with a fine gap round it
        put(rr(4.4, 1.9, 104.6, 55.6, 2.4), DEEP, -.45, .3);
        put(rr(4.8, 2.3, 104.2, 55.2, 2.1), BLACK, .55, .5);
        put(text(extra, "CASSETTE", 54, 9.0, 8.4, .04, 1) , ink(0xf1f0ec), .05, .08);
        Shape arrow = poly(50.4, 10.7, 53.6, 9.75, 53.6, 10.25, 58, 10.25, 58, 11.15, 53.6, 11.15, 53.6, 11.65);
        put(outline(arrow, .18), ink(0xd8d8d4), 0, 0);
        // the left column: blue pinstripes and lettering running up it
        for (double x : new double[]{6.7, 7.5, 15.6}) put(rr(x, 12.6, x + .32, 53.2, .1), ink(0x2f8fe0), 0, 0);
        put(turned(text(extra, "STEREO", 12.6, 43, 4.6, .1, 1), 12.6, 43, -90), ink(0x4aa8ee), 0, 0);
        put(turned(text(bold, "STEREO CASSETTE PLAYER", 10.2, 23, 1.75, .14, 1), 10.2, 23, -90), ink(0x8fc2ea), 0, 0);
        // the window: a thin bright lip, a black step down to the glass
        Shape lip = rr(17.4, 12.0, 98.6, 51.6, 1.9);
        put(lip, GREY, .35, .35);
        put(rr(17.9, 12.5, 98.1, 51.1, 1.6), BLACK, -.75, .6);
        window(rr(19.0, 13.2, 96.8, 50.2, 1.1));
        onGlass(line(19, 48.4, 96.8, 48.4, .16), 0xe8e8e8, .35);
        onGlass(text(bold, "NORMAL / CrO2 · METAL", 94.8, 49.6, 1.3, .12, 2), 0xe4e4e4, .65);
        // on the red: the maker, the model, and the latch
        put(turned(serif("MATE", -2.4, 20, 4.9, .04, 1), -2.4, 20, -90), ink(0xf6efe9), .04, .08);
        put(text(bold, "CM-22", 102, 61.6, 3.3, .08, 2), ink(0xf6efe9), .04, .08);
        put(rr(6, 57.6, 22, 62.8, 2.4), DEEP, -.7, .5);
        Shape tab = rr(6.6, 58.1, 17.4, 62.3, 2.0);
        drop(tab, .4, .55, .45, .55);
        put(tab, RED, 1.7, 1.2);
        for (int i = 0; i < 4; i++) put(rr(9 + i * 1.8, 58.9, 9.55 + i * 1.8, 61.5, .27), DARKRED, -.35, .27);
        put(poly(24, 60.4, 26, 59.3, 26, 61.5), ink(0xf3d4cf), 0, 0);
        put(text(bold, "OPEN", 27.2, 61.2, 2.2, .1, 0), ink(0xf3d4cf), 0, 0);
        wear(22, 90, 260);
    }

    /** Warm cream paint, a smoked pane with a red crescent and printing on the plastic. */
    static void cream() {
        body(CREAM, 3.2, 2.2);
        put(rr(X0 + 1.2, 1.2, X1 - 1.2, 1.55, .15), SILVER, .2, .15);
        put(rr(X0 + 1.2, 62.1, X1 - 1.2, 62.45, .15), DEEP, -.3, .17);
        // the wordmark, printed
        put(wide(text(extra, "CASSETTE", 49, 9.8, 10.0, .03, 1), 49, 1.22), ink(0x0b0c0e), .06, .1);
        // the pane, rounded away on the left
        Area p = new Area(rr(1.5, 11.3, 104.5, 58.6, 2));
        Area cut = new Area(new RoundRectangle2D.Double(X(1.5), Y(11.3), 60 * PX, 80 * PX, 44 * PX, 50 * PX));
        cut.add(new Area(rr(22, 11.3, 104.5, 58.6, 2)));
        p.intersect(cut);
        Shape pn = p;
        put(outline(pn, 1.1), DEEP, -.35, .5);
        put(pn, BLACK, .7, .55);
        // the red crescent with its fine ribs
        Area red = new Area(p); red.intersect(new Area(rr(0, 0, 17.6, 70, 0)));
        Area inset = new Area(red); inset.intersect(new Area(AffineTransform.getTranslateInstance(.7 * PX, 0).createTransformedShape(red)));
        inset.intersect(new Area(rr(0, 13.3, 17.6, 57.7, 0)));
        put(inset, DARKRED, .12, .2);
        for (double y = 13.6; y < 57.6; y += .85) { Area rib = new Area(rr(0, y, 17.6, y + .3, 0)); rib.intersect(inset); put(rib, ink(0x6e1218), -.08, .12); }
        put(turned(text(extra, "STEREO", 9.6, 28.5, 4.4, .08, 1), 9.6, 28.5, 62), ink(0xf0e6e2), 0, 0);
        put(turned(text(bold, "STEREO CASSETTE PLAYER", 15.4, 36, 1.7, .08, 1), 15.4, 36, 90), ink(0xf0dcd8), 0, 0);
        put(rr(5.6, 44.4, 12.4, 53, .6), ink(0xf0e6e2), 0, 0);
        put(rr(6.0, 44.8, 12.0, 52.6, .4), DARKRED, 0, 0);
        put(turned(text(extra, "NR SYSTEM", 9.9, 48.7, 1.55, .04, 1), 9.9, 48.7, 90), ink(0xf6eeea), 0, 0);
        // the clear part
        put(rr(18.2, 12.4, 92.6, 57.4, 1), GREY, .12, .15);
        put(rr(18.55, 12.75, 92.25, 57.05, .8), BLACK, -.5, .4);
        window(rr(19.0, 13.2, 91.8, 56.7, .7));
        // printed on the plastic: the arrow, the tape gauge, the dot patch
        Shape arrow = poly(80.6, 21.6, 84, 20.0, 84, 20.9, 89.6, 20.9, 89.6, 22.3, 84, 22.3, 84, 23.2);
        onGlass(outline(arrow, .24), 0xf2f2ee, .95);
        int k = 0;
        for (String n : new String[]{"0", "50", "100"}) {
            double x = 38 + k * 9.6;
            onGlass(line(x, 20.5, x + 12.5, 52.4, .17), 0xf0f0ea, .62);
            onGlass(circle(x + 4.9, 33.0, .62), 0xf6f6f0, .92);
            onGlass(turned(text(bold, n, x + 13.4, 54.6, 1.8, .04, 1), x + 13.4, 54.6, 68), 0xf2f2ec, .85);
            k++;
        }
        for (int row = 0; row < 7; row++) for (int c = 0; c < 7; c++) if (row < 5 || c < 7 - (row - 4) * 2)
            onGlass(circle(81.4 + c * 1.5, 41.6 + row * 1.5, .6 - row * .02), 0xe8741c, .92);
        // the maker, running down the right side of the pane
        put(turned(wide(text(extra, "MATE", 98.6, 38, 6.4, .06, 1), 98.6, 1.12), 98.6, 35.8, 90), ink(0xeeeae2), .04, .08);
        put(turned(text(bold, "CM-24", -4.6, 47, 2.6, .08, 1), -4.6, 47, 90), ink(0x2a2a2c), 0, 0);
        // keys on the top edge, the right-hand one opens
        for (int i = 0; i < 3; i++) {
            Shape key = rr(78.2 + i * 8.9, 3.0, 86.2 + i * 8.9, 7.2, .7);
            drop(key, .3, .6, .4, .5);
            put(key, SILVER, 1.5, .7);
            put(rr(78.8 + i * 8.9, 4.9, 85.6 + i * 8.9, 5.2, .15), DEEP, -.25, .15);
        }
        put(text(bold, "OPEN", 100, 10.4, 2.0, .12, 1), ink(0x55524a), 0, 0);
        wear(24, 130, 480);
    }

    /** Sandblasted aluminium, one long slot, small print along the bottom. */
    static void slot() {
        body(SANDED, 7.5, 3.6);
        // a hairline parting groove just inside the edge
        Shape in = rr(X0 + 3.1, Y0 + 3.1, X1 - 3.1, Y1 - 3.1, 5);
        put(outline(in, .22), new Mat(0x6e6d6a, .6, .5, 0, 0, 0, 0, 0), -.16, .11);
        // the slot: a broad pressed dish, a polished chamfer, then the dark
        Shape dish = rr(9.4, 19.6, 91.0, 35.2, 7.8);
        put(dish, SANDED, -1.15, 2.9);
        put(rr(12.4, 22.2, 88.0, 32.6, 5.2), CHROME, -.45, .5);
        put(rr(13.0, 22.8, 87.4, 32.0, 4.6), BLACK, -1.2, .9);
        window(rr(13.8, 23.5, 86.6, 31.3, 3.9));
        for (double x : new double[]{43.5, 50.2, 56.9}) onGlass(circle(x, 27.4, .42), 0xcfd3d6, .75);
        // print
        put(wide(serif("MATE", -1.4, 10.4, 5.4, .04, 0), -1.4, 1.08), ink(0x1d1e20), .04, .08);
        for (double x : new double[]{88.8, 98.2}) { put(circle(x, 45.4, 3.1), ink(0x232426), 0, 0); put(circle(x, 45.4, 1.15), SANDED, 0, 0); }
        put(rr(90.8, 44.4, 96.2, 46.4, .2), ink(0x232426), 0, 0);
        put(wide(text(bold, "cassette", 93.5, 53.4, 4.6, .12, 1), 93.5, 1.1), ink(0x232426), .04, .08);
        double x = -1;
        for (String s : new String[]{"FM/AM", "AUTO REVERSE", "2×REC", "DEEP BASS", "A-B REPEAT"}) {
            Shape t2 = text(s.equals("DEEP BASS") ? extra : bold, s, x, 61, 2.45, .06, 0);
            put(s.equals("DEEP BASS") ? AffineTransform.getTranslateInstance(0, 0).createTransformedShape(t2) : t2, ink(0x3c3d3f), 0, 0);
            x = (t2.getBounds2D().getMaxX() / SS - 667) / 11.172529 + 50.2 + 3.4;
        }
        // side keys showing along the top, and the slide that opens it
        for (int i = 0; i < 3; i++) put(rr(34 + i * 11, Y0 + .35, 42.6 + i * 11, 1.0, .5), SATIN, .8, .5);
        put(rr(86.4, 6.2, 104.2, 11.6, 2.7), DEEP, -.55, .45);
        Shape slide = rr(92.4, 6.7, 103.7, 11.1, 2.2);
        drop(slide, .35, .5, .35, .45);
        put(slide, SILVER, 1.2, .9);
        for (int i = 0; i < 5; i++) put(rr(94.8 + i * 1.5, 7.5, 95.3 + i * 1.5, 10.3, .25), DEEP, -.3, .25);
        put(poly(84.6, 9.3, 82.6, 8.2, 82.6, 10.4), ink(0x3c3d3f), 0, 0);
        put(text(bold, "OPEN", 81.2, 10.1, 2.2, .1, 2), ink(0x3c3d3f), 0, 0);
        wear(97, 150, 380);
    }

    static Font round;
    /** A path in millimetres: "M x y L x y C x1 y1 x2 y2 x y Q cx cy x y Z". */
    static Shape path(String d) {
        Path2D.Double p = new Path2D.Double();
        java.util.Scanner s = new java.util.Scanner(d).useLocale(java.util.Locale.ROOT);
        while (s.hasNext()) switch (s.next()) {
            case "M" -> p.moveTo(X(s.nextDouble()), Y(s.nextDouble()));
            case "L" -> p.lineTo(X(s.nextDouble()), Y(s.nextDouble()));
            case "Q" -> p.quadTo(X(s.nextDouble()), Y(s.nextDouble()), X(s.nextDouble()), Y(s.nextDouble()));
            case "C" -> p.curveTo(X(s.nextDouble()), Y(s.nextDouble()), X(s.nextDouble()), Y(s.nextDouble()), X(s.nextDouble()), Y(s.nextDouble()));
            default -> p.closePath();
        }
        return p;
    }
    static Shape both(Shape a, Shape b) { Area x = new Area(a); x.intersect(new Area(b)); return x; }
    static Shape grow(Shape s, double mm) { Area a = new Area(s); a.add(new Area(outline(s, mm * 2))); return a; }
    /** Paint that isn't one tone all over: [f] scales the colour by place. */
    static void tone(Shape s, java.util.function.DoubleBinaryOperator f) {
        float[] c = cover(s);
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) { int i = y * W + x; if (c[i] <= 0) continue;
            float k = (float) (1 + (f.applyAsDouble((x / (double) SS - 667) / 11.172529 + 50.2, (y / (double) SS - 375) / 11.172529 + 31.9) - 1) * c[i]);
            ar[i] *= k; ag[i] *= k; ab[i] *= k; }
    }
    /** A raised slide with finger ridges in its slot. */
    static void slide(double x0, double y0, double x1, double y1, Mat m) {
        double r = (y1 - y0) / 2;
        put(rr(x0, y0, x1, y1, r), DEEP, -.55, .45);
        Shape s = rr(x0 + (x1 - x0) * .36, y0 + .45, x1 - .45, y1 - .45, r - .45);
        drop(s, .35, .5, .35, .45);
        put(s, m, 1.2, .9);
        for (int i = 0; i < 4; i++) { double x = x0 + (x1 - x0) * .53 + i * 1.5; put(rr(x, y0 + 1.3, x + .5, y1 - 1.3, .25), DEEP, -.3, .25); }
    }

    /** Champagne metal, a ribbed top, a black panel with a ruled window and a blue name. */
    static void silver() {
        body(CHAMPAGNE, 3, 1.9);
        put(rr(X0 + 2.2, .2, X1 - 2.2, 4.6, .8), DEEP, -.6, .45);
        for (double y = .9; y < 4.1; y += 1.05) put(rr(X0 + 2.8, y, X1 - 2.8, y + .6, .3), GUN, .55, .3);
        // the maker, raised out of the metal
        put(serif("MATE", 0, 7.6, 3.5, .14, 0), CHROME, .45, .22);
        Shape panel = path("M -4 8.4 L 104.4 8.4 L 104.4 55 Q 104.4 62 97.4 62 L 3 62 Q -4 62 -4 55 Z");
        drop(panel, 0, .35, .4, .3);
        put(grow(panel, .45), CHROME, .35, .35);
        put(panel, GLOSSK, .25, .5);
        put(text(bold, "STEREO CASSETTE PLAYER", 2, 11.6, 2.35, .05, 0), ink(0xe9e9e6), 0, 0);
        put(outline(text(extra, "STEREO", 101, 12, 3.4, .08, 2), .22), ink(0x35b58e), 0, 0);
        put(rr(1.4, 12.6, 98.8, 44.2, .8), ink(0xcfd1d2), .05, .12);
        put(rr(1.95, 13.15, 98.25, 43.65, .5), GLOSSK, -.55, .35);
        window(rr(2.5, 13.7, 97.7, 43.1, .35));
        for (double x : new double[]{28.95, 50.2, 71.45}) { onGlass(line(x, 13.7, x, 43.1, .13), 0xf4f4f0, .42); onGlass(circle(x, 27.2, .55), 0xffffff, .95); }
        onGlass(line(2.5, 27.2, 97.7, 27.2, .13), 0xf4f4f0, .42);
        for (int i = -4; i <= 4; i++) for (int j = -4; j <= 4; j++) if (Math.abs(i) + Math.abs(j) <= 4) {
            double x = 87.5 + i * 1.55, y = 23.4 + j * 1.55;
            onGlass(circle(x, y, .85), 0xff7a1f, .28); onGlass(circle(x, y, .5), 0xff9a3c, .95);
        }
        // the silver plate with the blue name
        Shape plate = path("M -2.4 46.2 L 102.8 46.2 L 102.8 55 Q 102.8 60.4 97.4 60.4 L 3 60.4 Q -2.4 60.4 -2.4 55 Z");
        put(plate, SILVER, .65, .5);
        put(text(round, "CASSETTE", 99, 56.9, 9.4, .02, 2), ink(0x2c55c8), .1, .12);
        slide(1.6, 50.6, 19.4, 55.8, SILVER);
        put(text(bold, "OPEN", 21.6, 54.2, 2.2, .12, 0), ink(0x4a4a48), 0, 0);
        wear(83, 120, 300);
    }

    /** Yellow, a thick rubber surround round the window, the keys along the bottom. */
    static void splash() {
        body(YELLOW, 7, 4.2);
        Shape surround = path("M 14 6.5 L 88 6.5 Q 95 6.5 97.6 12 Q 102.6 22 102.6 29 Q 102.6 36 97.6 44.5 Q 95 49.6 88 49.6 L 14 49.6 Q 7 49.6 4.6 44.5 Q 1 36 1 29 Q 1 20 4.6 12 Q 7 6.5 14 6.5 Z");
        drop(surround, .6, 1.1, 1.1, .5);
        put(grow(surround, .7), YELLOW, -.5, .7);
        put(surround, RUBBER, 2.3, 2.4);
        Shape well = rr(12.6, 10.2, 87.6, 46.6, 4.2);
        put(well, GLOSSK, -1.2, 1.2);
        window(rr(15.6, 13.2, 84.8, 41.6, 2.6));
        put(rr(15.6, 42.5, 84.8, 46, .6), DEEP, 0, 0);
        put(text(extra, "AUTO REVERSE", 50.2, 45.5, 3.1, .14, 1), ink(0xf1f2f2), 0, 0);
        put(poly(27.4, 44.25, 33.4, 42.9, 33.4, 45.6), ink(0x1fb8b0), 0, 0);
        put(poly(73, 44.25, 67, 42.9, 67, 45.6), ink(0x1fb8b0), 0, 0);
        put(turned(text(bold, "CASSETTE PLAYER  CM-B53", 94.2, 29, 2.1, .1, 1), 94.2, 29, 90), ink(0x3fd0c4), 0, 0);
        put(turned(serif("MATE", -3.4, 24, 4.2, .08, 1), -3.4, 24, -90), ink(0x1c1d1f), .05, .08);
        // the name
        put(wide(text(extra, "CASSETTE", -3.2, 55.4, 3.9, .06, 0), -3.2, 1.2), ink(0x1450a8), .06, .09);
        put(wide(turned(text(extra, "SPORTS", -3.4, 63, 8.4, .02, 0), -3.4, 63, 0), -3.4, 1.14), ink(0x1450a8), .08, .12);
        // the keys, black rubber in a moulded tray
        put(rr(44.6, 52.2, 106.4, 63.4, 2.4), DEEP, -.9, .6);
        for (int i = 0; i < 4; i++) {
            double x = 45.6 + i * 15.1;
            Shape k = rr(x, 53, x + 14.4, 62.6, 1.8);
            drop(k, .4, .7, .45, .55);
            put(k, RUBBER, 2.0, 1.5);
            put(text(bold, new String[]{"STOP", "REW", "PLAY", "OPEN"}[i], x + 7.2, 59.4, 2.5, .14, 1), ink(i == 3 ? 0xf2b705 : 0xdfe1e2), 0, 0);
        }
        screw(40.4, 57.8, 1.5);
        wear(90, 90, 200);
    }

    static void screw(double x, double y, double r) {
        put(circle(x, y, r * 1.35), DEEP, -.5, .4);
        put(circle(x, y, r), SILVER, .9, r * .6);
        put(rr(x - r * .62, y - r * .14, x + r * .62, y + r * .14, r * .1), DEEP, -.35, .15);
        put(rr(x - r * .14, y - r * .62, x + r * .14, y + r * .62, r * .1), DEEP, -.35, .15);
    }

    /** Yellow with a grey key module, a blue tuner panel and an orange name. */
    static void sports() {
        body(YELLOW, 6, 3.6);
        // the grey module and its keys
        Shape module = path("M -11 3 L 5.4 3 Q 9.6 3 9.6 8 L 9.6 56 Q 9.6 61 5.4 61 L -11 61 Z");
        drop(module, .8, .8, .8, .5);
        put(module, ABS_GREY, 2.0, 1.4);
        put(rr(-6.6, 11, 3.2, 53, 1.6), DEEP, -.8, .6);
        for (int i = 0; i < 4; i++) {
            double y = 11.8 + i * 10.2;
            Shape k = rr(-5.8, y, 2.4, y + 9.2, 1.6);
            drop(k, .5, .7, .45, .6);
            put(k, RUBBER, 2.2, 1.7);
        }
        for (int i = 0; i < 4; i++) put(turned(text(bold, new String[]{"STOP", "PLAY", "REW", "F.F"}[i], 6.4, 16.4 + i * 10.2, 2.1, .1, 1), 6.4, 16.4 + i * 10.2, 90), ink(0x2b2a28), 0, 0);
        screw(5.6, 6.8, 1.2); screw(5.6, 57.2, 1.2);
        // the window, set in a dark surround that leans in at the right
        Shape surround = path("M 16 9.8 L 90 9.8 Q 95 9.8 94 14.8 L 89.6 38.4 Q 88.6 44 83 44 L 19 44 Q 14 44 14 39 L 14 12 Q 14 9.8 16 9.8 Z");
        put(grow(surround, 1.0), YELLOW, -.8, 1.0);
        put(surround, GLOSSK, -.9, 1.1);
        window(path("M 18.4 13 L 87.6 13 Q 90 13 89.5 15.6 L 85.9 36.9 Q 85.1 41.4 80.6 41.4 L 20.4 41.4 Q 17.4 41.4 17.4 38.4 L 17.4 14 Q 17.4 13 18.4 13 Z"));
        // the tuner panel
        Shape blue = path("M 12.4 45.6 L 100 45.6 Q 106 45.6 106 51 L 106 57 Q 106 62.4 100 62.4 L 12.4 62.4 Z");
        drop(blue, .3, .7, .5, .35);
        put(blue, BLUEPL, .9, 1.0);
        put(rr(23, 53.6, 66, 54.8, .6), DEEP, -.6, .45);
        put(rr(41.2, 52.4, 42.4, 56, .4), ink(0xf6f6f2), .6, .4);
        String[] am = {"53", "70", "100", "120", "140", "170"}, fm = {"88", "92", "96", "100", "104", "108"};
        for (int i = 0; i < 6; i++) {
            double x = 26 + i * 7.4;
            put(text(bold, fm[i], x, 51.4, 2.5, .02, 1), ink(0xf4f8fc), 0, 0);
            put(text(bold, am[i], x, 59.8, 2.5, .02, 1), ink(0xf4f8fc), 0, 0);
            put(rr(x - .15, 52.2, x + .15, 53.1, .1), ink(0xf4f8fc), 0, 0);
        }
        put(text(extra, "FM", 18.6, 51.4, 2.6, .06, 1), ink(0xf4f8fc), 0, 0);
        put(text(extra, "AM", 18.6, 59.8, 2.6, .06, 1), ink(0xf4f8fc), 0, 0);
        put(text(bold, "MHz", 71, 51.4, 1.9, .04, 1), ink(0xcfe0f2), 0, 0);
        put(text(bold, "x10 kHz", 71.6, 59.8, 1.9, .04, 1), ink(0xcfe0f2), 0, 0);
        // the name, orange with a white rim
        Shape name = AffineTransform.getTranslateInstance(0, 0).createTransformedShape(text(round, "sports", 89.4, 56, 8.6, .0, 1));
        AffineTransform lean = AffineTransform.getTranslateInstance(X(89.4), Y(56)); lean.shear(-.2, 0); lean.translate(-X(89.4), -Y(56));
        name = lean.createTransformedShape(name);
        put(outline(name, 1.0), ink(0xf6f4ee), .08, .12);
        put(name, ink(0xf26a14), .08, .12);
        put(text(extra, "CASSETTE  FM/AM", 89.4, 61, 2.2, .1, 1), ink(0xf6f8fa), 0, 0);
        // the maker, a speaker's worth of dimples, and the latch
        put(serif("MATE", 98.6, 7.6, 3.9, .08, 2), ink(0x55524c), .05, .08);
        for (int i = 0; i < 2; i++) for (int j = 0; j < 6; j++) put(circle(98.4 + i * 4.2, 16 + j * 4.2, 1.1), YELLOW, -.75, 1.0);
        slide(13, 3.2, 30, 7.6, ABS_GREY);
        put(text(bold, "OPEN", 32, 6.6, 2.2, .12, 0), ink(0x4a3c08), 0, 0);
        wear(91, 90, 200);
    }

    /** Gloss black, a deep well with a name plate under the glass, the dial down the right side. */
    static void black() {
        body(PIANO, 4, 2.8);
        // the well the door sits in
        Shape well = rr(5.5, 5.6, 89, 58, 1.8);
        put(grow(well, .8), PIANO, -.5, .8);
        put(well, PIANO, -1.9, 1.2);
        Shape door = rr(10.4, 9, 89, 56.6, 1.2);
        drop(door, .5, .7, .8, .55);
        put(door, PIANO, 1.1, .7);
        put(rr(12.4, 10.4, 87.8, 43, 1.4), DEEP, -.7, .6);
        window(rr(13.6, 11.6, 86.6, 41.8, .9));
        // the plate, brushed black, with the silver name
        Shape plate = rr(13.4, 43.8, 86.8, 55.2, .7);
        drop(plate, .25, .5, .4, .5);
        put(plate, new Mat(0x25262a, .55, .42, 1, .2, .1, .04, .2), .7, .45);
        put(wide(text(round, "CASSETTE", 50.1, 49.6, 6.4, .04, 1), 50.1, 1.18), CHROME, .35, .18);
        put(text(bold, "FM/AM", 50.1, 52.3, 2.7, .1, 1), ink(0xd8492c), 0, 0);
        put(text(bold, "RADIO CASSETTE PLAYER  CM-F2015", 50.1, 54.4, 1.95, .1, 1), ink(0xd8492c), 0, 0);
        // the dial
        put(turned(serif("MATE", 93.2, 15, 4.5, .1, 1), 93.2, 15, 90), ink(0xe8e8e6), .05, .08);
        put(rr(100.5, 5.5, 102.3, 53, .9), DEEP, -.7, .5);
        put(rr(101.2, 6.5, 101.6, 52, .2), ink(0x5a5f66), 0, 0);
        String[] fm = {"88", "92", "96", "100", "104", "107"}, am = {"54", "6", "8", "10", "12", "16"};
        for (int i = 0; i < 6; i++) {
            double y = 12 + i * 7;
            put(turned(text(bold, fm[i], 105.2, y, 2.2, .02, 1), 105.2, y, 90), ink(0xdcdedf), 0, 0);
            put(turned(text(bold, am[i], 97.6, y, 2.2, .02, 1), 97.6, y, 90), ink(0xdcdedf), 0, 0);
            for (double d : new double[]{0, 3.5}) put(rr(103.1, y - .15 + d, 103.7, y + .15 + d, .1), ink(0xbfc2c4), 0, 0);
        }
        put(turned(text(extra, "FM", 105.2, 6.6, 2.3, .04, 1), 105.2, 6.6, 90), ink(0xeeeeee), 0, 0);
        put(turned(text(extra, "AM", 97.6, 6.6, 2.3, .04, 1), 97.6, 6.6, 90), ink(0xeeeeee), 0, 0);
        put(turned(text(bold, "MHz", 105.2, 54.5, 1.9, .02, 1), 105.2, 54.5, 90), ink(0xbfc2c4), 0, 0);
        put(turned(text(bold, "x100 kHz", 97.6, 52.5, 1.9, .02, 1), 97.6, 52.5, 90), ink(0xbfc2c4), 0, 0);
        put(rr(99.9, 32, 102.9, 34.2, .4), ink(0xf6f6f2), .9, .5);
        // the edge: a seam, a ridged silver strip and the catch
        put(rr(X0 + 1.2, 59.3, X1 - 1.2, 59.75, .2), DEEP, -.4, .2);
        slide(-5, 60.2, 11, 64.2, SILVER);
        put(text(bold, "OPEN", 13, 63.2, 2.1, .12, 0), ink(0xc9cbcc), 0, 0);
        put(rr(30, 60.9, 84, 63.6, 1.3), DEEP, -.6, .5);
        for (double x = 31.2; x < 82.6; x += 1.5) put(rr(x, 61.2, x + .8, 63.3, .35), SILVER, .7, .35);
        wear(89, 110, 190);
    }

    /** Black down one side, a gunmetal door that swings round it, the tuner above an odd-shaped window. */
    static void curve() {
        body(SATIN, 6.5, 3.4);
        Shape door = path("M 12.5 .4 L 99 .4 Q 106 .4 106 8 L 106 54 Q 106 63.8 95 63.8 L 21 63.8 C 21 55 11.5 51 10.6 40 C 9.6 27 18 17 12.5 .4 Z");
        drop(door, -.2, .8, 1.0, .55);
        put(grow(door, .5), DEEP, -.4, .35);
        put(door, GUN, 1.7, 2.2);
        tone(door, (x, y) -> .62 + .72 * smooth(8, 58, y));
        // the smoked panel: tuner scale, then the window
        Shape panel = path("M 19 1.8 L 94 1.8 Q 100.4 1.8 100.4 8 L 100.4 32 C 100.4 43 92 46.6 80 46.6 L 30 46.6 C 20 46.6 14.6 42 14.8 33 C 15 24 20 14 19 1.8 Z");
        put(grow(panel, .45), SILVER, .3, .3);
        put(panel, GLOSSK, -.35, .5);
        put(rr(25, 3, 92, 5.6, 1.3), DEEP, -.5, .5);
        put(rr(26.5, 4.1, 90.5, 4.5, .2), ink(0x6c7075), 0, 0);
        put(rr(52, 3.3, 54.6, 5.3, .4), ink(0x9fe05a), .5, .35);
        String[] fm = {"88", "92", "96", "100", "104", "108"}, am = {"5.3", "6", "8", "10", "12", "17"};
        for (int i = 0; i < 6; i++) {
            double x = 35 + i * 9.4;
            put(text(bold, fm[i], x, 8.6, 2.3, .02, 1), ink(0xeceeee), 0, 0);
            put(text(bold, am[i], x, 11.2, 2.3, .02, 1), ink(0xeceeee), 0, 0);
        }
        put(text(bold, "FM", 26, 8.6, 2.3, .06, 1), ink(0xeceeee), 0, 0);
        put(text(bold, "AM", 26, 11.2, 2.3, .06, 1), ink(0xeceeee), 0, 0);
        put(text(bold, "MHz", 93, 8.6, 1.9, .02, 1), ink(0xeceeee), 0, 0);
        put(text(bold, "kHz", 93, 11.2, 1.9, .02, 1), ink(0xeceeee), 0, 0);
        Shape glass = path("M 24 12.8 L 82 12.8 C 88 12.8 88.6 18 86.6 24 C 85 29 87 34 85 38.4 C 83 43 78 43.4 72 43 C 62 42.4 56 44.4 44 43.8 C 34 43.4 22 44.6 19 38 C 16.4 32 19.6 27 20.4 22 C 21.2 16 19.6 12.8 24 12.8 Z");
        put(grow(glass, .7), BLACK, -.45, .5);
        window(glass);
        put(text(bold, "ANTI-ROLLING", 92.6, 25, 1.9, .04, 1), ink(0xd8702a), 0, 0);
        put(text(bold, "MECHANISM", 92.6, 27.6, 1.9, .04, 1), ink(0xd8702a), 0, 0);
        // names on the door
        put(serif("MATE", 38, 56.2, 7.2, .1, 1), CHROME, .55, .28);
        put(text(round, "FM/AM", 100, 52.4, 3.9, .04, 2), ink(0xe4e6e8), .05, .08);
        put(wide(text(round, "CASSETTE", 100, 58.2, 5.4, .02, 2), 100, 1.04), ink(0xe4e6e8), .08, .12);
        put(text(bold, "CM-FX123", 100, 61.8, 2.1, .1, 2), ink(0xd0d3d6), 0, 0);
        put(outline(rr(64.4, 59.9, 72.6, 62.5, 1.3), .2), ink(0xd0d3d6), 0, 0);
        put(text(bold, "AVLS", 68.5, 62, 1.7, .08, 1), ink(0xd0d3d6), 0, 0);
        // the bass switch on the black side
        put(text(extra, "DEEP BASS", .8, 20.8, 2.7, .02, 1), ink(0xf0bc12), 0, 0);
        put(text(bold, "ON", .8, 26, 1.9, .06, 1), ink(0xcfd1d2), 0, 0);
        put(rr(-2.6, 27.6, 4.2, 45.4, 3.4), DEEP, -.8, .8);
        Shape knob = rr(-1.8, 28.4, 3.4, 40.6, 2.4);
        drop(knob, .35, .8, .5, .6);
        put(knob, SATIN, 1.9, 1.8);
        for (int i = 0; i < 4; i++) put(rr(-.8, 31.6 + i * 1.7, 2.4, 32.3 + i * 1.7, .3), DEEP, -.35, .3);
        put(text(bold, "OFF", .8, 49, 1.9, .06, 1), ink(0xcfd1d2), 0, 0);
        // the thumb wheel by the edge opens it (clear of the keys tray's grab strip along the screen's right side)
        Shape thumb = rr(99, 15, 107, 37, 3.2);
        drop(thumb, -.6, .8, .8, .6);
        put(thumb, RUBBER, 2.4, 2.0);
        for (double y = 18; y < 35; y += 1.7) put(rr(100.2, y, 106.4, y + .7, .3), DEEP, -.45, .3);
        put(text(bold, "OPEN", 103, 41.4, 2.0, .08, 1), ink(0xf2f3f4), 0, 0);
        wear(96, 90, 210);
    }

    public static void main(String[] args) throws Exception {
        String fonts = args[0];
        bold = Font.createFont(Font.TRUETYPE_FONT, new File(fonts, "BarlowCondensed-SemiBold.ttf"));
        extra = Font.createFont(Font.TRUETYPE_FONT, new File(fonts, "BarlowCondensed-ExtraBold.ttf"));
        round = Font.createFont(Font.TRUETYPE_FONT, new File(fonts, "Righteous-Regular.ttf"));
        // a picture to lay each lid over for a look at it; the lids themselves don't depend on it
        BufferedImage deck = args.length > 2 ? ImageIO.read(new File(args[2])) : new BufferedImage(W / SS, H / SS, BufferedImage.TYPE_INT_RGB);
        for (String name : new String[]{"silver", "cream", "red", "black", "splash", "sports", "curve", "slot"}) {
            reset();
            switch (name) {
                case "silver" -> silver(); case "cream" -> cream(); case "red" -> red(); case "black" -> black();
                case "splash" -> splash(); case "sports" -> sports(); case "curve" -> curve(); default -> slot();
            }
            light(deck, new File(args[1], name));
        }
    }

    static void light(BufferedImage deck, File to) throws Exception {
        double x0 = X0, x1 = X1, y0 = Y0, y1 = Y1;
        float[] soft = blur(hgt, .9);
        double lx = -.42, ly = -.74, lz = .52; { double l = Math.sqrt(lx * lx + ly * ly + lz * lz); lx /= l; ly /= l; lz /= l; }
        BufferedImage big = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D bg = big.createGraphics();
        bg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        bg.drawImage(deck, 0, 0, W, H, null); bg.dispose();
        int[] under = big.getRGB(0, 0, W, H, null, 0, W);
        float[] gd = inside(hole);
        int[] out = new int[N], asset = new int[N];
        double step = 1.0 / PX;
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            int i = y * W + x;
            double mx = (x / (double) SS - 667) / 11.172529 + 50.2, my = (y / (double) SS - 375) / 11.172529 + 31.9;
            double gx = (hgt[y * W + clamp(x + 2, W)] - hgt[y * W + clamp(x - 2, W)]) / (4 * step);
            double gy = (hgt[clamp(y + 2, H) * W + x] - hgt[clamp(y - 2, H) * W + x]) / (4 * step);
            // brushing runs along the player; paint has metallic flakes
            double streak = (noise(mx * .35, my * 17) - .5) + (noise(mx * 1.6, my * 41) - .5) * .8 + (noise(mx * .07, my * 5) - .5) * .6;
            double fx = noise(mx * 11, my * 11) - .5, fy = noise(mx * 11 + 97, my * 11 + 31) - .5;
            double rough2 = flake[i] * .11 + tooth[i] * .055;
            double nx = -gx + rough2 * fx, ny = -gy + brush[i] * streak * .06 + rough2 * fy, nz = 1;
            double nl = Math.sqrt(nx * nx + ny * ny + nz * nz); nx /= nl; ny /= nl; nz /= nl;
            double vx = (50.2 - mx), vy = (6 - my), vz = 230; { double l = Math.sqrt(vx * vx + vy * vy + vz * vz); vx /= l; vy /= l; vz /= l; }
            double nv = Math.max(0, nx * vx + ny * vy + nz * vz);
            double rx = 2 * nv * nx - vx, ry = 2 * nv * ny - vy;
            // what stands between this point and the lamp
            double block = 0;
            double h2 = Math.sqrt(lx * lx + ly * ly);
            for (int s = 1; s <= 14; s++) {
                double t = s * .22;
                int sx = clamp((int) (x + lx / h2 * t * PX), W), sy = clamp((int) (y + ly / h2 * t * PX), H);
                double over = hgt[sy * W + sx] - (hgt[i] + t * lz / h2);
                if (over > 0) block = Math.max(block, Math.min(1, over * 2.2));
            }
            double lit = 1 - block * .6;
            double diff = Math.max(0, nx * lx + ny * ly + nz * lz) * lit;
            double hx = lx + vx, hy = ly + vy, hz = lz + vz; { double l = Math.sqrt(hx * hx + hy * hy + hz * hz); hx /= l; hy /= l; hz /= l; }
            double shin = 2 / Math.max(.004, Math.pow(rough[i], 3));
            double spec = Math.pow(Math.max(0, nx * hx + ny * hy + nz * hz), shin) * lit;
            double ao = 1 - Math.max(0, Math.min(.55, (soft[i] - hgt[i]) * .75));
            ao *= 1 - shade[i];
            double e = env(rx, ry, rough[i]) * (1 - block * .35);
            double grain = 1 + brush[i] * streak * .09 + speck[i] * ((noise(mx * 14 + 7, my * 14) - .5) * 1.1 + (noise(mx * 2.3, my * 2.3 + 9) - .5) * .35)
                    + (noise(mx * .09 + 3, my * .09) - .5) * .05;
            // a gentle fall of light across the whole face
            double fall = 1.08 - .16 * smooth(0, 1, (mx - x0) / (x1 - x0) * .45 + (my - y0) / (y1 - y0) * .55);
            double u2 = (mx - x0) * .62 - (my - y0) * .78;
            double sheen = gloss[i] * (.55 * gauss(u2 - 6, 9) + .3 * gauss(u2 - 27, 3.2) + .18 * gauss(u2 + 16, 4) - .12 * smooth(30, 66, u2));
            double[] col = new double[3];
            float[] alb = {ar[i], ag[i], ab[i]};
            for (int k = 0; k < 3; k++) {
                double a = alb[k] * grain;
                double m = a * (e * .93 + diff * .22) + (a * .5 + .5) * spec * (.2 + .9 * (1 - rough[i]));
                double d = a * (.36 + .84 * diff) + .028 * e * (1.3 - rough[i]) + spec * .4 * (1 - rough[i]) + sheen * .075 + .018 * gloss[i] * e;
                double c = (m * metal[i] + d * (1 - metal[i])) * ao * fall;
                c = c > .8 ? .8 + .2 * (1 - Math.exp(-(c - .8) / .2)) : c;
                col[k] = Math.pow(Math.max(0, Math.min(1, c)), 1 / 2.2) * 255;
            }
            double g = hole[i];
            double al = 1;
            if (g > 0) {
                double d = gd[i] / PX;
                double left = (mx - ((pane.getX() / SS - 667) / 11.172529 + 50.2)), top = (my - ((pane.getY() / SS - 375) / 11.172529 + 31.9));
                // the frame's thickness shades the tape, more along the top and left; then the smoke of the plastic
                double through = (1 - Math.min(.8, .46 * Math.exp(-d / .8) + .4 * Math.exp(-top / 1.6) + .2 * Math.exp(-left / 1.4))) * .86;
                double q = left * .52 + top * .85;
                double glare = .13 * gauss(q - 14, 3.6) + .08 * gauss(q - 22, .8) + .06 * gauss(top - 1.0, .9) + .05 * gauss(q - 44, 7) + .022;
                glare *= 1 + (noise(mx * .5, my * .5) - .5) * .35;
                // light caught in the scuffed plastic, then whatever is printed on it
                double ga = 1 - through * (1 - glare);
                double[] gcol = {228 * glare / ga, 235 * glare / ga, 246 * glare / ga};
                double a2 = pa[i];
                if (a2 > 0) {
                    float[] p = {pr[i], pg[i], pb[i]};
                    double na = a2 + ga * (1 - a2);
                    for (int k = 0; k < 3; k++) gcol[k] = (p[k] * a2 + gcol[k] * ga * (1 - a2)) / na;
                    ga = na;
                }
                al = (1 - g) + ga * g;
                for (int k = 0; k < 3; k++) col[k] = (col[k] * (1 - g) + gcol[k] * ga * g) / al;
            }
            double film = (noise(x * .75, y * .75) - .5) * 5.5;
            for (int k = 0; k < 3; k++) col[k] += film * (g > .5 ? .35 : 1);
            asset[i] = (clamp((int) Math.round(al * 255), 256) << 24) | clamp((int) col[0], 256) << 16 | clamp((int) col[1], 256) << 8 | clamp((int) col[2], 256);
            int u = under[i];
            for (int k = 0; k < 3; k++) col[k] = ((u >> (16 - 8 * k)) & 255) * (1 - al) + col[k] * al;
            int dither = (int) ((hash(x, y) - .5) * 2);
            out[i] = 0xff000000 | clamp((int) col[0] + dither, 256) << 16 | clamp((int) col[1] + dither, 256) << 8 | clamp((int) col[2] + dither, 256);
        }
        big.setRGB(0, 0, W, H, out, 0, W);
        // down to the screen's own size, averaging four to one
        BufferedImage small = new BufferedImage(W / SS, H / SS, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < H / SS; y++) for (int x = 0; x < W / SS; x++) {
            int r = 0, g = 0, b = 0;
            for (int j = 0; j < SS; j++) for (int k = 0; k < SS; k++) { int p = out[(y * SS + j) * W + x * SS + k]; r += (p >> 16) & 255; g += (p >> 8) & 255; b += p & 255; }
            small.setRGB(x, y, (r / 4) << 16 | (g / 4) << 8 | (b / 4));
        }
        ImageIO.write(small, "png", new File(to.getPath() + ".png"));
        BufferedImage layer = new BufferedImage(W / SS, H / SS, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < H / SS; y++) for (int x = 0; x < W / SS; x++) {
            int al = 0, r = 0, g = 0, b = 0;
            for (int j = 0; j < SS; j++) for (int k = 0; k < SS; k++) { int p = asset[(y * SS + j) * W + x * SS + k]; int a2 = p >>> 24; al += a2; r += ((p >> 16) & 255) * a2; g += ((p >> 8) & 255) * a2; b += (p & 255) * a2; }
            layer.setRGB(x, y, al == 0 ? 0 : (al / 4) << 24 | (r / al) << 16 | (g / al) << 8 | (b / al));
        }
        ImageIO.write(layer, "png", new File(to.getPath() + "_layer.png"));
    }
}

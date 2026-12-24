// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

/** The picture "Silk": dark sheets lying over one another, each with light caught along its bent edge, in the accent's colour. */
final class Silk {
    // Each sheet's edge is a bent line: where it crosses the middle, how it leans, how it bends (how far, how often, from where), how wide its light, how bright.
    private static final float[][] SHEETS = {
        {-0.36f, -0.55f, 0.060f, 3.4f, 0.4f, 0.17f, 1.15f}, {-0.19f, -0.66f, 0.075f, 2.9f, 2.3f, 0.15f, 1.30f}, {-0.02f, -0.52f, 0.070f, 3.6f, 4.3f, 0.17f, 1.45f},
        {0.12f, -0.72f, 0.080f, 2.7f, 0.9f, 0.14f, 1.30f}, {0.30f, -0.60f, 0.060f, 3.9f, 3.0f, 0.18f, 1.40f}};

    private Silk() { }

    static int[] paint(int w, int h, int colour) {
        float cr = (colour >> 16 & 255) / 255f, cg = (colour >> 8 & 255) / 255f, cb = (colour & 255) / 255f;
        // The light's deep body is purer than its bright edge.
        final float r1, g1, b1;
        float low = Math.min(cr, Math.min(cg, cb)) * 0.85f; // grey is left out
        float r0 = cr - low, g0 = cg - low, b0 = cb - low, top = Math.max(r0, Math.max(g0, b0));
        if (top < 0.12f) { r1 = cr * 0.6f; g1 = cg * 0.63f; b1 = cb * 0.7f; } else { r1 = r0 / top * 0.9f; g1 = g0 / top * 0.72f; b1 = b0 / top * 0.95f; }
        int[] out = new int[w * h];
        float size = Math.max(w, h), px = 1 / size, wide = w > h ? 1.9f : 1;
        java.util.stream.IntStream.range(0, h).parallel().forEach(y -> {
            float v = (y - h / 2f) / size;
            for (int x = 0; x < w; x++) {
                float u = (x - w / 2f) / size;
                float r = 0.008f, g = 0.012f, b = 0.028f;
                for (float[] s : SHEETS) {
                    float along = v, bend = s[2] * (float) Math.sin(along * s[3] * 2 + s[4]);
                    float slope = s[1] + s[2] * s[3] * 2 * (float) Math.cos(along * s[3] * 2 + s[4]);
                    float far = (u - (s[0] * wide + s[1] * v + bend)) / (float) Math.sqrt(1 + slope * slope);
                    if (far < -4 * px) continue;
                    float cover = Math.min(1, (far + 1.2f * px) / (2.4f * px));
                    if (cover <= 0) continue;
                    // The light comes and goes along the edge.
                    float here = s[6] * (0.42f + 0.58f * (float) Math.pow(Math.sin(v * 3.3f + s[4] * 1.7f), 2));
                    float glow = 0.80f * here * (0.52f * (float) Math.exp(-far / (s[5] * 0.26f)) + 0.17f * (float) Math.exp(-far / s[5]));
                    float line = here * (float) Math.exp(-Math.pow(far / (1.5f * px), 2)) * 0.75f;
                    float nr = 0.008f + r1 * glow + (0.35f + 0.65f * cr) * line, ng = 0.012f + g1 * glow + (0.35f + 0.65f * cg) * line, nb = 0.028f + b1 * glow + (0.35f + 0.65f * cb) * line;
                    r += (nr - r) * cover;
                    g += (ng - g) * cover;
                    b += (nb - b) * cover;
                }
                out[y * w + x] = 0xFF000000 | part(r, x, y) << 16 | part(g, x, y) << 8 | part(b, x, y);
            }
        });
        return out;
    }

    /** With a grain too fine to see, so that the slow changes do not show steps. */
    private static int part(float v, int x, int y) {
        int n = x * 374761393 + y * 668265263;
        n = (n ^ n >>> 13) * 1274126177;
        return Math.max(0, Math.min(255, (int) (v * 255 + ((n ^ n >>> 16) & 255) / 256f)));
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

/** The picture "Flow": slow coloured light behind a pane of ribbed glass, each rib bending it a little. */
final class Flow {
    // Lights: across, down, how far each reaches both ways, its slant, and its colour.
    private static final float[][] LIGHTS = {
        {0.92f, 0.16f, 0.60f, 0.20f, -0.5f, 0.36f, 0.30f, 1.00f}, {0.05f, 0.34f, 0.62f, 0.15f, 0.55f, 0.95f, 0.22f, 0.62f},
        {0.75f, 0.52f, 0.66f, 0.13f, -0.45f, 1.00f, 0.48f, 0.24f}, {0.18f, 0.72f, 0.70f, 0.17f, 0.4f, 0.42f, 0.20f, 0.95f},
        {0.88f, 0.90f, 0.62f, 0.16f, -0.3f, 0.05f, 0.70f, 0.90f}};

    private Flow() { }

    static int[] paint(int w, int h) {
        int[] out = new int[w * h];
        float rib = h > w ? 1 / 9f : 1 / 18f;
        for (int x = 0; x < w; x++) {
            float u = (x + 0.5f) / w, n = u / rib, in = (n - (float) Math.floor(n)) * 2 - 1;
            // Each rib is a lens: what lies behind it is seen wider, and turned round at its sides.
            float bent = u - in * Math.abs(in) * rib * 1.5f, lit = 1 + 0.10f * (float) Math.pow(Math.max(0, -in), 5) - 0.20f * (float) Math.pow(Math.max(0, in), 7);
            float gleam = 0.13f * (float) Math.exp(-Math.pow((in + 0.90f) / 0.045f, 2));
            for (int y = 0; y < h; y++) {
                float v = (y + 0.5f) / h, sway = 0.035f * (float) Math.sin(v * 5.2f + bent * 4);
                float r = 0.035f, g = 0.03f, b = 0.12f + 0.05f * v;
                for (float[] l : LIGHTS) {
                    float dx = bent - l[0], dy = v + sway + in * 0.012f - l[1] - dx * l[4] * 0.5f;
                    float at = dx * dx / (l[2] * l[2]) + dy * dy / (l[3] * l[3]);
                    if (at > 7) continue;
                    float s = (float) Math.exp(-at * 0.95f) * 0.86f;
                    r += (l[5] - r) * s;
                    g += (l[6] - g) * s;
                    b += (l[7] - b) * s;
                }
                float grey = r * 0.3f + g * 0.55f + b * 0.15f;  // a little calmer, so that what lies on it can be read
                r = 0.80f * (r + (grey - r) * 0.14f);
                g = 0.80f * (g + (grey - g) * 0.14f);
                b = 0.84f * (b + (grey - b) * 0.10f);
                float shine = gleam * (0.35f + r * 0.4f + g * 0.3f + b * 0.3f);
                out[y * w + x] = 0xFF000000 | part(r * lit + shine, x, y) << 16 | part(g * lit + shine, x, y) << 8 | part(b * lit + shine, x, y);
            }
        }
        return out;
    }

    /** With a grain too fine to see, so that the slow changes do not show steps. */
    private static int part(float v, int x, int y) {
        int grain = (x * 73 ^ y * 151) & 7;
        return Math.max(0, Math.min(255, (int) (v * 255 + grain / 8f)));
    }
}

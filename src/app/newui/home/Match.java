// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Finds known icons in a picture of a home screen. An icon's middle is laid over every place of the
 * picture, small and at several sizes, and compared by how the colours rise and fall together; the
 * likely places are then looked at closely.
 */
final class Match {
    static final class Hit {
        int icon;
        float x, y, size, score;  // the middle and the width, in the picture's pixels
    }

    private static final int SMALL = 12, FINE = 22;
    private static final float[] SIZES = {0.108f, 0.117f, 0.127f, 0.137f, 0.148f, 0.160f, 0.173f};

    private Match() { }

    /** `icons` are squares `side` wide, ARGB. */
    static List<Hit> find(int[] pic, int w, int h, List<int[]> icons, int side, float sure) {
        int wide = Math.min(w, h);
        int[] few = mask(SMALL), many = mask(FINE);
        float[][] small = new float[icons.size()][], fine = new float[icons.size()][];
        IntStream.range(0, icons.size()).parallel().forEach(i -> {
            small[i] = seen(icons.get(i), side, side, side / 2f, side / 2f, side, SMALL, few);
            fine[i] = seen(icons.get(i), side, side, side / 2f, side / 2f, side, FINE, many);
        });
        List<Hit> likely = new ArrayList<>();
        for (float part : SIZES) {
            float cell = wide * part / SMALL;
            int cw = (int) (w / cell), ch = (int) (h / cell);
            int[] tiny = shrink(pic, w, h, cw, ch);
            float[] best = new float[cw * ch];
            int[][] who = new int[cw * ch][];
            IntStream.range(0, ch - SMALL + 1).parallel().forEach(y -> {
                float[] v = new float[few.length * 3 + 2];
                for (int x = 0; x <= cw - SMALL; x++) {
                    if (!take(tiny, cw, x, y, few, v)) continue;
                    int[] top = {-1, -1, -1, -1};
                    float[] at = {-1, -1, -1, -1};
                    for (int i = 0; i < small.length; i++) {
                        float[] t = small[i];
                        if (t == null) continue;
                        float s = 0;
                        for (int k = 0; k < t.length - 2; k++) s += v[k] * t[k];
                        for (int k = 0; k < 4; k++) {
                            if (s <= at[k]) continue;
                            for (int m = 3; m > k; m--) { at[m] = at[m - 1]; top[m] = top[m - 1]; }
                            at[k] = s;
                            top[k] = i;
                            break;
                        }
                    }
                    best[y * cw + x] = at[0];
                    who[y * cw + x] = top;
                }
            });
            for (int y = 1; y < ch - SMALL; y++) for (int x = 0; x <= cw - SMALL; x++) {
                float s = best[y * cw + x];
                if (s < 0.55f) continue;
                boolean peak = true;
                for (int dy = -2; dy <= 2 && peak; dy++) for (int dx = -2; dx <= 2; dx++) {
                    int nx = x + dx, ny = y + dy;
                    if (nx >= 0 && ny >= 0 && nx < cw && ny < ch && best[ny * cw + nx] > s) { peak = false; break; }
                }
                if (!peak) continue;
                for (int i : who[y * cw + x]) {
                    if (i < 0) continue;
                    Hit t = new Hit();
                    t.icon = i;
                    t.size = SMALL * cell;
                    t.x = (x + SMALL / 2f) * w / cw;
                    t.y = (y + SMALL / 2f) * h / ch;
                    t.score = s;
                    likely.add(t);
                }
            }
        }
        // Closer: from a picture half way down, moved and sized until it fits no better.
        int less = Math.max(1, Math.round(wide * 0.14f / 44)), hw = w / less, hh = h / less;
        int[] half = less == 1 ? pic : shrink(pic, w, h, hw, hh);
        likely.sort((a, b) -> Float.compare(b.score, a.score));
        List<Hit> close = likely.subList(0, Math.min(1600, likely.size()));
        close.parallelStream().forEach(t -> {
            float[] want = fine[t.icon];
            float x = t.x / less, y = t.y / less, s = t.size / less, step = s / 14, now = want == null ? -1 : score(half, hw, hh, x, y, s, want, many);
            for (int turn = 0; turn < 26 && step > 0.25f && now > -1; turn++) {
                float bx = x, by = y, bs = s, top = now;
                float[][] ways = {{step, 0, 0}, {-step, 0, 0}, {0, step, 0}, {0, -step, 0}, {0, 0, step}, {0, 0, -step}};
                for (float[] go : ways) {
                    float v = score(half, hw, hh, x + go[0], y + go[1], s + go[2], want, many);
                    if (v > top) { top = v; bx = x + go[0]; by = y + go[1]; bs = s + go[2]; }
                }
                if (top == now) step /= 2;
                x = bx; y = by; s = bs; now = top;
            }
            t.x = x * less;
            t.y = y * less;
            t.size = s * less;
            t.score = now;
        });
        List<Hit> sorted = new ArrayList<>(close), out = new ArrayList<>();
        sorted.sort((a, b) -> Float.compare(b.score, a.score));
        for (Hit t : sorted) {
            if (t.score < sure) break;
            boolean free = true;
            for (Hit o : out) free &= Math.hypot(o.x - t.x, o.y - t.y) > 0.8f * Math.max(o.size, t.size);
            if (free) out.add(t);
        }
        // Icons of one home screen are of one size: what is not was only alike.
        if (out.size() > 3) {
            List<Float> sizes = new ArrayList<>();
            for (Hit t : out) if (t.score > 0.9f) sizes.add(t.size);
            if (sizes.size() > 2) {
                sizes.sort(null);
                float usual = sizes.get(sizes.size() / 2);
                out.removeIf(t -> Math.abs(t.size - usual) > 0.16f * usual);
            }
        }
        return out;
    }

    private static float score(int[] p, int w, int h, float x, float y, float size, float[] want, int[] mask) {
        float[] v = seen(p, w, h, x, y, size, FINE, mask);
        if (v == null) return -1;
        float s = 0;
        int n = v.length - 2;
        for (int k = 0; k < n; k++) s += v[k] * want[k];
        // As light and as lively too: a slow change of colour goes with any other.
        float light = Math.abs(v[n] - want[n]) / 255, lively = Math.min(v[n + 1], want[n + 1]) / Math.max(v[n + 1], want[n + 1]);
        return s - 0.7f * light - 0.35f * (1 - lively);
    }

    /** The places of an n x n square that lie well inside an icon, whatever its corners are like. */
    private static int[] mask(int n) {
        List<Integer> in = new ArrayList<>();
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) if (Math.hypot(x + 0.5 - n / 2.0, y + 0.5 - n / 2.0) < n * 0.42) in.add(y * n + x);
        int[] out = new int[in.size()];
        for (int i = 0; i < out.length; i++) out[i] = in.get(i);
        return out;
    }

    private static boolean take(int[] p, int w, int x, int y, int[] mask, float[] v) {
        for (int k = 0; k < mask.length; k++) {
            int c = p[(y + mask[k] / SMALL) * w + x + mask[k] % SMALL];
            v[3 * k] = c >> 16 & 255;
            v[3 * k + 1] = c >> 8 & 255;
            v[3 * k + 2] = c & 255;
        }
        return even(v);
    }

    /** The colours round (x, y), each the mean of its small square; null where there is nothing to tell. */
    private static float[] seen(int[] p, int w, int h, float x, float y, float size, int n, int[] mask) {
        float[] v = new float[mask.length * 3 + 2];
        float cell = size / n;
        for (int k = 0; k < mask.length; k++) {
            float cx = x - size / 2 + mask[k] % n * cell, cy = y - size / 2 + mask[k] / n * cell;
            int x0 = Math.max(0, Math.round(cx)), y0 = Math.max(0, Math.round(cy)), x1 = Math.min(w, Math.max(x0 + 1, Math.round(cx + cell))), y1 = Math.min(h, Math.max(y0 + 1, Math.round(cy + cell)));
            float r = 0, g = 0, b = 0, all = 0;
            for (int j = y0; j < y1; j++) for (int i = x0; i < x1; i++) {
                int c = p[j * w + i];
                float a = (c >>> 24) / 255f;
                r += (c >> 16 & 255) * a + 255 * (1 - a);
                g += (c >> 8 & 255) * a + 255 * (1 - a);
                b += (c & 255) * a + 255 * (1 - a);
                all++;
            }
            if (all == 0) return null;
            v[3 * k] = r / all;
            v[3 * k + 1] = g / all;
            v[3 * k + 2] = b / all;
        }
        return even(v) ? v : null;
    }

    /** Round nought and of length one, with the mean and the spread at the end; false for a surface with nothing on it. */
    private static boolean even(float[] v) {
        int n = v.length - 2;
        float mean = 0, sum = 0;
        for (int k = 0; k < n; k++) mean += v[k];
        mean /= n;
        for (int k = 0; k < n; k++) {
            v[k] -= mean;
            sum += v[k] * v[k];
        }
        if (sum / n < 90) return false;
        float by = 1 / (float) Math.sqrt(sum);
        for (int k = 0; k < n; k++) v[k] *= by;
        v[n] = mean;
        v[n + 1] = (float) Math.sqrt(sum / n);
        return true;
    }

    private static int[] shrink(int[] p, int w, int h, int cw, int ch) {
        int[] out = new int[cw * ch];
        IntStream.range(0, ch).parallel().forEach(y -> {
            int y0 = (int) ((long) y * h / ch), y1 = Math.max(y0 + 1, (int) ((long) (y + 1) * h / ch));
            for (int x = 0; x < cw; x++) {
                int x0 = (int) ((long) x * w / cw), x1 = Math.max(x0 + 1, (int) ((long) (x + 1) * w / cw)), r = 0, g = 0, b = 0, n = 0;
                for (int j = y0; j < y1; j++) for (int i = x0; i < x1; i++) {
                    int c = p[j * w + i];
                    r += c >> 16 & 255;
                    g += c >> 8 & 255;
                    b += c & 255;
                    n++;
                }
                out[y * cw + x] = 0xFF000000 | r / n << 16 | g / n << 8 | b / n;
            }
        });
        return out;
    }
}

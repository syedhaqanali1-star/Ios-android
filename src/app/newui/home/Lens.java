// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.annotation.TargetApi;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.RuntimeShader;
import android.graphics.Shader;

/**
 * Glass as thick glass is: through its middle the picture shows a little out of focus, and at its
 * rounded edge the light is bent, so that the picture is drawn together and turned round there, its
 * colours a little apart. The graphics chip works it out, and only when the glass is drawn anew.
 */
@TargetApi(33)
final class Lens {
    private static final String CODE =
        "uniform shader pic; uniform shader mid; uniform shader soft;"
        + "uniform float2 size; uniform float2 place; uniform float r; uniform float d; uniform float clarity; uniform float rim; uniform float4 up; uniform float4 down;"
        + "half4 main(float2 p) {"
        + "  float2 h = size * 0.5; float2 c = p - h; float2 q = abs(c) - h + r; float2 m = max(q, float2(0.0));"
        + "  float far = length(m); float deep = r - far - min(max(q.x, q.y), 0.0);"
        + "  float2 n = q.x > 0.0 && q.y > 0.0 && far > 0.001 ? m / far : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));"
        + "  n *= float2(c.x < 0.0 ? -1.0 : 1.0, c.y < 0.0 ? -1.0 : 1.0);"
        + "  float band = min(r, 24.0 * d); float t = clamp(1.0 - deep / band, 0.0, 1.0);"
        + "  float bend = (1.0 - sqrt(max(0.0, 1.0 - t * t))) * band * 0.8;"
        + "  float2 g = place + p;"
        + "  float3 edge = float3(mid.eval(g - n * bend * 0.80).r, mid.eval(g - n * bend).g, mid.eval(g - n * bend * 1.20).b);"
        + "  edge = mix(edge, float3(pic.eval(g - n * bend).rgb), 0.18);"
        + "  float3 col = mix(float3(soft.eval(g).rgb), float3(mid.eval(g).rgb), clarity * 0.62);"
        + "  col = mix(col, edge, smoothstep(0.25, 0.95, t) * (0.28 + 0.34 * clarity));"
        + "  col = mix(float3(dot(col, float3(0.3, 0.55, 0.15))), col, 1.18);"
        + "  float4 tint = mix(up, down, p.y / size.y);"
        + "  col = mix(col, tint.rgb, tint.a * (1.0 - 0.45 * t * t));"
        + "  float f = dot(n, float2(-0.55, -0.835));"
        + "  float shine = pow(max(f, 0.0), 1.6) + 0.6 * pow(max(-f, 0.0), 2.4);"
        + "  float line = smoothstep(1.8 * d, 0.3 * d, deep);"
        + "  col *= 1.0 - smoothstep(0.35, 1.0, t) * (1.0 - line) * 0.16 * (1.0 - min(shine, 1.0));"
        + "  col += line * rim * (0.14 + 0.72 * shine) + t * t * t * 0.20 * shine * rim;"
        + "  col += 0.09 * rim * (1.0 - smoothstep(0.0, 1.0, p.x / min(size.x * 1.2, 300.0 * d) + p.y / min(size.y * 1.2, 170.0 * d)));"
        + "  return half4(half3(clamp(col, 0.0, 1.0)), 1.0);"
        + "}";

    final RuntimeShader shader = new RuntimeShader(CODE);
    private final Bitmap[] all;
    private final BitmapShader[] in = new BitmapShader[3];
    private final Matrix m = new Matrix();

    Lens(Bitmap pic, Bitmap mid, Bitmap soft, Theme t, float density) {
        all = new Bitmap[] {pic, mid, soft};
        for (int i = 0; i < 3; i++) {
            in[i] = new BitmapShader(all[i], Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            in[i].setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        }
        shader.setFloatUniform("d", density);
        shader.setFloatUniform("clarity", t.clarity);
        shader.setFloatUniform("rim", t.rim / 255f);
        tint("up", t.top);
        tint("down", t.bottom);
    }

    private void tint(String name, int c) {
        shader.setFloatUniform(name, Color.red(c) / 255f, Color.green(c) / 255f, Color.blue(c) / 255f, Color.alpha(c) / 255f);
    }

    /** The glass is this large and lies here in its window, which the picture fills. */
    void lay(float w, float h, float r, int x, int y, int windowW, int windowH) {
        shader.setFloatUniform("size", w, h);
        shader.setFloatUniform("place", x, y);
        shader.setFloatUniform("r", Math.max(1, r));
        String[] names = {"pic", "mid", "soft"};
        for (int i = 0; i < 3; i++) {
            m.setScale(windowW / (float) all[i].getWidth(), windowH / (float) all[i].getHeight());
            in[i].setLocalMatrix(m);
            shader.setInputShader(names[i], in[i]);
        }
    }
}

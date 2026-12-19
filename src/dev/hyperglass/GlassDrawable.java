package dev.hyperglass;

import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.Log;
import android.view.View;

final class GlassDrawable extends Drawable {
    private static final String TAG = "HyperGlass";
    private static final String LENS_SHADER =
        "uniform shader content;\n" +
        "uniform float2 size;\n" +
        "uniform float2 offset;\n" +
        "uniform float4 cornerRadii;\n" +
        "uniform float refractionHeight;\n" +
        "uniform float refractionAmount;\n" +
        "uniform float magnification;\n" +
        "uniform float dispersion;\n" +
        "uniform float depthEffect;\n" +
        "float radiusAt(float2 coord, float4 radii) {\n" +
        "  if (coord.x >= 0.0) { if (coord.y <= 0.0) return radii.y; else return radii.z; }\n" +
        "  else { if (coord.y <= 0.0) return radii.x; else return radii.w; }\n" +
        "}\n" +
        "float sdRoundedRect(float2 coord, float2 halfSize, float radius) {\n" +
        "  float2 cornerCoord = abs(coord) - (halfSize - float2(radius));\n" +
        "  float outside = length(max(cornerCoord, 0.0)) - radius;\n" +
        "  float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);\n" +
        "  return outside + inside;\n" +
        "}\n" +
        "float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {\n" +
        "  float2 cornerCoord = abs(coord) - (halfSize - float2(radius));\n" +
        "  if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {\n" +
        "    return sign(coord) * normalize(max(cornerCoord, 0.0));\n" +
        "  } else {\n" +
        "    float gradX = step(cornerCoord.y, cornerCoord.x);\n" +
        "    return sign(coord) * float2(gradX, 1.0 - gradX);\n" +
        "  }\n" +
        "}\n" +
        "float circleMap(float x) { return 1.0 - sqrt(1.0 - x * x); }\n" +
        "half4 main(float2 coord) {\n" +
        "  float2 halfSize = size * 0.5;\n" +
        "  float2 local = coord + offset;\n" +
        "  float2 centered = local - halfSize;\n" +
        "  float radius = radiusAt(local, cornerRadii);\n" +
        "  float sd = sdRoundedRect(centered, halfSize, radius);\n" +
        "  float2 sampleLocal = halfSize + centered / magnification;\n" +
        "  float d = 0.0;\n" +
        "  float2 grad = float2(0.0);\n" +
        "  if (sd < 0.0) {\n" +
        "    float inside = min(-sd, refractionHeight);\n" +
        "    float edge = 1.0 - inside / refractionHeight;\n" +
        "    d = circleMap(edge) * refractionAmount;\n" +
        "    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));\n" +
        "    float2 radial = centered / max(length(centered), 0.0001);\n" +
        "    grad = normalize(gradSdRoundedRect(centered, halfSize, gradRadius) + depthEffect * radial);\n" +
        "  }\n" +
        "  float2 sampleNode = sampleLocal - offset + d * grad;\n" +
        "  half4 base = content.eval(sampleNode);\n" +
        "  if (abs(d) > 0.0001) {\n" +
        "    float2 ca = grad * d * dispersion;\n" +
        "    half rr = content.eval(sampleNode + ca).r;\n" +
        "    half bb = content.eval(sampleNode - ca).b;\n" +
        "    base = half4(rr, base.g, bb, base.a);\n" +
        "  }\n" +
        "  return base;\n" +
        "}\n";

    private final View host;
    private final Backdrop backdrop;
    private final float density;
    private final int pad;
    private final int[] hostLoc = new int[2];
    private final Path clip = new Path();
    private final RectF rect = new RectF();
    private final RenderNode node = new RenderNode("HyperGlass");
    private final Paint tintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glossPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint innerShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fallbackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private RenderEffect chain;
    private RuntimeShader lens;
    private int chainW;
    private int chainH;
    private int baseColor;
    private boolean night;
    private final Boolean darkOverride;
    private boolean glBroken;
    private boolean lensBroken;
    private boolean loggedFailure;

    GlassDrawable(View host, Backdrop backdrop, Boolean darkOverride) {
        this.host = host;
        this.backdrop = backdrop;
        this.darkOverride = darkOverride;
        this.density = host.getResources().getDisplayMetrics().density;
        this.pad = Math.round(density * 28f);
        this.node.setPosition(0, 0, 1, 1);
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(Math.max(density * 1.1f, 1f));
        refreshTheme();
    }

    private void refreshTheme() {
        Configuration c = host.getResources().getConfiguration();
        boolean n = darkOverride != null
                ? darkOverride
                : (c.uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        if (n == night && baseColor != 0) {
            return;
        }
        night = n;
        baseColor = n ? 0xFF0A0A0D : 0xFFF3F3F6;
        tintPaint.setColor(n ? 0x29000000 : 0x33FFFFFF);
        rimPaint.setColor(n ? 0x70FFFFFF : 0x66000000);
        fallbackPaint.setColor(n ? 0xCC19191D : 0xCCFFFFFF);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        int w = b.width();
        int h = b.height();
        if (w <= 0 || h <= 0) {
            return;
        }
        refreshTheme();
        int rootW = host.getRootView() == null ? 0 : host.getRootView().getWidth();
        float radius;
        if (rootW > 0 && w >= rootW * 0.90f) {
            // Full-width third-party navigation bars: rounded glass panel, not a full capsule.
            radius = Math.min(density * 24f, h * 0.5f);
        } else {
            radius = h * 0.5f;
        }
        buildClip(b, radius);
        updateGloss(b);
        boolean drew = false;
        if (canvas.isHardwareAccelerated() && Build.VERSION.SDK_INT >= 31 && !glBroken && backdropReady()) {
            try {
                drawGlass(canvas, b, w, h, radius);
                drew = true;
            } catch (Throwable t) {
                glBroken = true;
                if (!loggedFailure) {
                    loggedFailure = true;
                    Log.e(TAG, "glass render failed, using flat fallback", t);
                }
            }
        }
        if (!drew) {
            canvas.drawRoundRect(rect, radius, radius, fallbackPaint);
        }
        canvas.save();
        canvas.clipPath(clip);
        canvas.drawRect(rect, tintPaint);
        canvas.drawRect(rect, glossPaint);
        canvas.drawRect(rect, innerShadowPaint);
        canvas.restore();
        canvas.drawRoundRect(rect, radius, radius, rimPaint);
    }

    private void buildClip(Rect b, float radius) {
        rect.set(b);
        clip.reset();
        clip.addRoundRect(rect, radius, radius, Path.Direction.CW);
    }

    private void updateGloss(Rect b) {
        float top = b.top;
        float mid = b.top + b.height() * 0.55f;
        glossPaint.setShader(new LinearGradient(0f, top, 0f, mid,
                night ? 0x2EFFFFFF : 0x4AFFFFFF,
                night ? 0x00FFFFFF : 0x00FFFFFF,
                Shader.TileMode.CLAMP));
        innerShadowPaint.setShader(new LinearGradient(0f, b.bottom, 0f, b.bottom - b.height() * 0.42f,
                night ? 0x30000000 : 0x22000000,
                0x00000000, Shader.TileMode.CLAMP));
        rimPaint.setShader(new LinearGradient(0f, b.top, 0f, b.bottom,
                night ? 0xCCFFFFFF : 0x99000000,
                night ? 0x3DFFFFFF : 0x33000000,
                Shader.TileMode.CLAMP));
    }

    private boolean backdropReady() {
        View c = backdrop == null ? null : backdrop.view();
        return c != null && c.isAttachedToWindow() && c.getWidth() > 0;
    }

    private void drawGlass(Canvas canvas, Rect b, int w, int h, float radius) {
        int sw = w + pad * 2;
        int sh = h + pad * 2;
        View content = backdrop.view();
        node.setPosition(0, 0, sw, sh);
        RecordingCanvas rc = node.beginRecording(sw, sh);
        try {
            rc.drawColor(baseColor);
            host.getLocationOnScreen(hostLoc);
            content.getLocationOnScreen(backdrop.loc);
            rc.save();
            rc.translate(backdrop.loc[0] - (hostLoc[0] - pad), backdrop.loc[1] - (hostLoc[1] - pad));
            content.draw(rc);
            rc.restore();
        } finally {
            node.endRecording();
        }
        if (chain == null || chainW != w || chainH != h) {
            chain = buildChain(w, h, radius);
            chainW = w;
            chainH = h;
            node.setRenderEffect(chain);
        }
        canvas.save();
        canvas.clipPath(clip);
        canvas.translate(b.left - pad, b.top - pad);
        canvas.drawRenderNode(node);
        canvas.restore();
    }

    private RenderEffect buildChain(int w, int h, float radius) {
        float blur = density * 4f;
        ColorMatrix cm = new ColorMatrix();
        cm.setSaturation(1.5f);
        RenderEffect sat = RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(cm));
        RenderEffect blurEffect = RenderEffect.createBlurEffect(blur, blur, sat, Shader.TileMode.CLAMP);
        if (Build.VERSION.SDK_INT >= 33 && !lensBroken) {
            try {
                if (lens == null) {
                    lens = new RuntimeShader(LENS_SHADER);
                }
                lens.setFloatUniform("size", (float) w, (float) h);
                lens.setFloatUniform("offset", (float) -pad, (float) -pad);
                lens.setFloatUniform("cornerRadii", radius, radius, radius, radius);
                lens.setFloatUniform("refractionHeight", density * 24f);
                lens.setFloatUniform("refractionAmount", density * -26f);
                lens.setFloatUniform("magnification", 1.05f);
                lens.setFloatUniform("dispersion", 0.07f);
                lens.setFloatUniform("depthEffect", 0.06f);
                RenderEffect lensEffect = RenderEffect.createRuntimeShaderEffect(lens, "content");
                return RenderEffect.createChainEffect(lensEffect, blurEffect);
            } catch (Throwable t) {
                lensBroken = true;
                Log.e(TAG, "AGSL lens unavailable; using blur only", t);
            }
        }
        return blurEffect;
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(android.graphics.ColorFilter colorFilter) {
    }

    @Override
    public int getOpacity() {
        return android.graphics.PixelFormat.TRANSLUCENT;
    }
}

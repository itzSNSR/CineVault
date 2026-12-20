/*
 * AGSL shaders adapted from:
 * - Kyant0/AndroidLiquidGlass "backdrop" 2.0.1 (Apache License 2.0, Copyright 2025 Kyant)
 *   https://github.com/Kyant0/AndroidLiquidGlass
 * - ntvien/liquid-glass (Apache License 2.0, Copyright 2026 ntvien)
 *   https://github.com/ntvien/liquid-glass
 *   (saturation folded into refraction shader pass; RuntimeShader caching)
 * - styropyr0/PrismalAGSL (MIT License, Copyright (c) 2026 Saurav Sajeev)
 *   https://github.com/styropyr0/PrismalAGSL
 *   (convex dome optical magnification mathematics from droplet_magnify.agsl)
 *
 * Modified for CineVault: combined convex dome optical magnification with
 * rounded-rectangle SDF edge refraction, NaN-safe normalize guards, and
 * edge-clamped coordinate sampling.
 */

package com.example.ui.glass

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import org.intellij.lang.annotations.Language

@Language("AGSL")
private const val ROUNDED_RECT_SDF = """
float radiusAt(float2 centeredCoord, float4 radii) {
    if (centeredCoord.x >= 0.0) {
        if (centeredCoord.y <= 0.0) return radii.y;
        else return radii.z;
    } else {
        if (centeredCoord.y <= 0.0) return radii.x;
        else return radii.w;
    }
}

float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    float outside = length(max(cornerCoord, 0.0)) - radius;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}

float2 safeNormalize(float2 v) {
    float len = length(v);
    if (len < 0.0001) return float2(0.0, 0.0);
    return v / len;
}

float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        return sign(coord) * safeNormalize(max(cornerCoord, 0.0));
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}

half4 applyVibrancy(half4 c, float saturation) {
    if (c.a <= 0.0) return c;
    half3 rgb = c.rgb / c.a;
    half l = dot(rgb, half3(0.213, 0.715, 0.072));
    return half4(clamp(mix(half3(l), rgb, half(saturation)), 0.0, 1.0) * c.a, c.a);
}

float circleMap(float x) {
    float clamped = clamp(x, 0.0, 1.0);
    return 1.0 - sqrt(max(0.0, 1.0 - clamped * clamped));
}

float2 domeMagnifyCoord(float2 coord, float2 offset, float2 halfSize, float magnification) {
    if (magnification <= 0.0001) return coord;
    float2 safeHalf = max(halfSize, float2(1.0));
    float2 p = (coord + offset) - safeHalf;
    float r = min(length(p / safeHalf), 1.0);
    float dome = sqrt(max(0.0, 1.0 - r * r));
    // Convex lens zoom on the sampled backdrop only (icons/text render separately above).
    float scale = 1.0 / (1.0 + magnification * dome);
    return safeHalf - offset + p * scale;
}
"""

@Language("AGSL")
internal const val ROUNDED_RECT_REFRACTION_SHADER = """
uniform shader content;

uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;
uniform float magnification;
uniform float saturation;

$ROUNDED_RECT_SDF

half4 main(float2 coord) {
    float2 halfSize = max(size * 0.5, float2(1.0));
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float2 baseCoord = domeMagnifyCoord(coord, offset, halfSize, magnification);
    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight || refractionHeight <= 0.001) {
        return applyVibrancy(content.eval(baseCoord), saturation);
    }
    sd = min(sd, 0.0);

    float d = circleMap(1.0 - (-sd / refractionHeight)) * refractionAmount;
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 grad = safeNormalize(
        gradSdRoundedRect(centeredCoord, halfSize, gradRadius) +
        depthEffect * safeNormalize(centeredCoord)
    );

    float2 refractedCoord = baseCoord + d * grad;
    return applyVibrancy(content.eval(refractedCoord), saturation);
}
"""

@Language("AGSL")
internal const val ROUNDED_RECT_DISPERSION_SHADER = """
uniform shader content;

uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;
uniform float magnification;
uniform float chromaticAberration;
uniform float saturation;

$ROUNDED_RECT_SDF

half4 main(float2 coord) {
    float2 halfSize = max(size * 0.5, float2(1.0));
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float2 baseCoord = domeMagnifyCoord(coord, offset, halfSize, magnification);
    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight || refractionHeight <= 0.001) {
        return applyVibrancy(content.eval(baseCoord), saturation);
    }
    sd = min(sd, 0.0);

    float d = circleMap(1.0 - (-sd / refractionHeight)) * refractionAmount;
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 grad = safeNormalize(
        gradSdRoundedRect(centeredCoord, halfSize, gradRadius) +
        depthEffect * safeNormalize(centeredCoord)
    );

    float2 refractedCoord = baseCoord + d * grad;
    float denom = max(halfSize.x * halfSize.y, 1.0);
    float dispersionIntensity = chromaticAberration * ((centeredCoord.x * centeredCoord.y) / denom);
    float2 dispersedCoord = d * grad * dispersionIntensity;

    half4 color = half4(0.0);

    half4 red = applyVibrancy(content.eval(refractedCoord + dispersedCoord), saturation);
    color.r += red.r / 3.5;
    color.a += red.a / 7.0;

    half4 orange = applyVibrancy(content.eval(refractedCoord + dispersedCoord * (2.0 / 3.0)), saturation);
    color.r += orange.r / 3.5;
    color.g += orange.g / 7.0;
    color.a += orange.a / 7.0;

    half4 yellow = applyVibrancy(content.eval(refractedCoord + dispersedCoord * (1.0 / 3.0)), saturation);
    color.r += yellow.r / 3.5;
    color.g += yellow.g / 3.5;
    color.a += yellow.a / 7.0;

    half4 green = applyVibrancy(content.eval(refractedCoord), saturation);
    color.g += green.g / 3.5;
    color.a += green.a / 7.0;

    half4 cyan = applyVibrancy(content.eval(refractedCoord - dispersedCoord * (1.0 / 3.0)), saturation);
    color.g += cyan.g / 3.5;
    color.b += cyan.b / 3.0;
    color.a += cyan.a / 7.0;

    half4 blue = applyVibrancy(content.eval(refractedCoord - dispersedCoord * (2.0 / 3.0)), saturation);
    color.b += blue.b / 3.0;
    color.a += blue.a / 7.0;

    half4 purple = applyVibrancy(content.eval(refractedCoord - dispersedCoord), saturation);
    color.r += purple.r / 7.0;
    color.b += purple.b / 3.0;
    color.a += purple.a / 7.0;

    return color;
}
"""

@Language("AGSL")
internal const val DEFAULT_HIGHLIGHT_SHADER = """
uniform float2 size;
uniform float4 cornerRadii;
layout(color) uniform half4 color;
uniform float angle;
uniform float falloff;

$ROUNDED_RECT_SDF

half4 main(float2 coord) {
    float2 halfSize = max(size * 0.5, float2(1.0));
    float2 centeredCoord = coord - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 grad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);
    float2 normal = float2(cos(angle), sin(angle));
    float d = dot(grad, normal);
    float intensity = pow(abs(d), falloff);
    return color * intensity;
}
"""

@Language("AGSL")
internal const val INTERACTIVE_GLOW_SHADER = """
uniform float2 size;
layout(color) uniform half4 color;
uniform float radius;
uniform float2 position;

half4 main(float2 coord) {
    float dist = distance(coord, position);
    float safeRadius = max(radius, 1.0);
    float intensity = smoothstep(safeRadius, safeRadius * 0.45, dist);
    return color * intensity;
}
"""

/**
 * Per-node RuntimeShader cache so shaders are compiled once per key and reused across frames.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class CineShaderCache {
    private val shaders = HashMap<String, RuntimeShader>()

    fun obtain(key: String, source: String): RuntimeShader {
        return shaders.getOrPut(key) { RuntimeShader(source) }
    }

    fun clear() {
        shaders.clear()
    }
}

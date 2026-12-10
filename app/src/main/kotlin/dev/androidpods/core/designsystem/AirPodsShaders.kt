// SPDX-License-Identifier: GPL-3.0-or-later
package dev.androidpods.core.designsystem

// AirPods 4 and their case as real 3D bodies, ray-marched in AGSL: no model files, no 3D library.
// Units: the square canvas spans -1..1, y up, the camera sits at z = 4.
// The segment, ellipsoid, cylinder, smooth-blend and normal formulas follow Inigo Quilez's articles
// (iquilezles.org/articles; its code snippets are MIT licensed, copyright Inigo Quilez).

private const val HEADER = """
uniform float2 resolution;
uniform float yaw;
uniform float pitch;
layout(color) uniform half4 bodyColor;
layout(color) uniform half4 meshColor;

float3 toObject(float3 v) {
    float cp = cos(pitch); float sp = sin(pitch);
    v = float3(v.x, cp * v.y - sp * v.z, sp * v.y + cp * v.z);
    float cy = cos(yaw); float sy = sin(yaw);
    return float3(cy * v.x - sy * v.z, v.y, sy * v.x + cy * v.z);
}
"""

// Needs map(p) and surface(p, colour) from the shape above it.
private const val RENDER = """
float3 normalAt(float3 p) {
    const float2 k = float2(1.0, -1.0);
    const float h = 0.002;
    return normalize(k.xyy * map(p + k.xyy * h) + k.yyx * map(p + k.yyx * h) +
                     k.yxy * map(p + k.yxy * h) + k.xxx * map(p + k.xxx * h));
}

half4 main(float2 fragCoord) {
    float2 uv = (fragCoord - 0.5 * resolution) / resolution.y;
    float3 ro = toObject(float3(0.0, 0.0, 4.0));
    float3 rd = toObject(normalize(float3(2.0 * uv.x, -2.0 * uv.y, -4.0)));

    // Skip pixels that miss the bounding sphere.
    float b = dot(ro, rd);
    float disc = b * b - dot(ro, ro) + 1.44;
    if (disc < 0.0) return half4(0.0);

    float t = -b - sqrt(disc);
    float tEnd = -b + sqrt(disc);
    float nearest = 1000.0;
    float tHit = t;
    for (int i = 0; i < 72; i++) {
        float d = map(ro + rd * t);
        // Distance to the surface in pixels: anything under one pixel smooths the outline.
        float inPixels = d / (t * 0.5 / resolution.y);
        if (inPixels < nearest) { nearest = inPixels; tHit = t; }
        if (d < 0.001) { nearest = 0.0; break; }
        t += d;
        if (t > tEnd) break;
    }
    float alpha = clamp(1.0 - nearest, 0.0, 1.0);
    if (alpha <= 0.0) return half4(0.0);

    float3 p = ro + rd * tHit;
    float3 n = normalAt(p);
    float3 key = toObject(normalize(float3(-0.55, 0.75, 0.6)));
    float3 fill = toObject(normalize(float3(0.8, -0.25, 0.45)));
    float diffuse = clamp((dot(n, key) + 0.35) / 1.35, 0.0, 1.0);
    float occlusion = clamp(1.0 - 2.5 * (0.12 - map(p + n * 0.12)), 0.45, 1.0);
    float gloss = pow(max(dot(reflect(-key, n), -rd), 0.0), 28.0);
    float rim = pow(1.0 - max(dot(n, -rd), 0.0), 2.0);

    float3 base = float3(bodyColor.rgb);
    float4 material = surface(p, base);
    float3 colour = material.rgb * (0.62 + 0.38 * diffuse + 0.10 * max(dot(n, fill), 0.0)) * occlusion;
    colour += float3(gloss * material.a);
    // Darker towards the edge, so a white body stays readable on a white card.
    colour *= 1.0 - 0.3 * rim;
    colour = clamp(colour, 0.0, 1.0);
    return half4(half3(colour * alpha), half(alpha));
}
"""

// surface() returns rgb = colour, a = gloss strength.
internal const val AIRPOD_SHADER = HEADER + """
uniform float mirror; // 1 = left, -1 = right

// The left bud as modelled: its speaker points to +x, towards the case in the middle.
const float3 HEAD = float3(0.0, 0.34, 0.0);
const float3 SPEAKER = float3(0.82, -0.12, 0.56);

float ellipsoid(float3 p, float3 r) {
    float k0 = length(p / r);
    float k1 = max(length(p / (r * r)), 0.0001);
    return k0 * (k0 - 1.0) / k1;
}

float roundedCylinder(float3 p, float radius, float edge, float halfHeight) {
    float2 d = float2(length(p.xz) - radius + edge, abs(p.y) - halfHeight + edge);
    return min(max(d.x, d.y), 0.0) + length(max(d, 0.0)) - edge;
}

float blend(float a, float b, float k) {
    float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0);
    return mix(b, a, h) - k * h * (1.0 - h);
}

float stroke(float2 p, float2 a, float2 b) {
    float2 pa = p - a;
    float2 ba = b - a;
    return length(pa - ba * clamp(dot(pa, ba) / dot(ba, ba), 0.0, 1.0));
}

float map(float3 p) {
    p.x *= mirror;
    float3 q = p - HEAD;
    float bulb = ellipsoid(q - float3(-0.07, 0.02, -0.02), float3(0.42, 0.45, 0.38));
    float lobe = ellipsoid(q - float3(0.14, -0.04, 0.05), float3(0.36, 0.36, 0.31));
    // The head is sliced off where the speaker sits, with a softened edge.
    float head = -blend(-blend(bulb, lobe, 0.12), 0.40 - dot(q, SPEAKER), 0.05);
    float stem = roundedCylinder(p - float3(-0.10, -0.31, -0.03), 0.165, 0.075, 0.51);
    return blend(head, stem, 0.09);
}

float4 surface(float3 original, float3 base) {
    float3 p = original;
    p.x *= mirror;
    float3 q = p - HEAD;
    float3 mesh = float3(meshColor.rgb);
    float3 colour = base;
    float gloss = 0.4;

    // Speaker: woven mesh on the sliced face, with a white rim around it.
    float3 across = normalize(cross(float3(0.0, 1.0, 0.0), SPEAKER));
    float3 onFace = q - float3(0.347, -0.07, 0.191);
    float2 face = float2(dot(onFace, across), dot(onFace, cross(SPEAKER, across)));
    float speaker = (1.0 - smoothstep(0.93, 1.03, length(face / float2(0.165, 0.23)))) * step(0.33, dot(q, SPEAKER));
    float weave = 0.65 + 1.1 * abs(sin(face.x * 110.0) * sin(face.y * 110.0));
    colour = mix(colour, mesh * weave, speaker);
    gloss = mix(gloss, 0.05, speaker);

    // Black oval sensor on the front.
    float2 s = q.xy - float2(-0.05, 0.02);
    float2 axis = float2(0.85, -0.527);
    float pill = length(s - axis * clamp(dot(s, axis), -0.05, 0.05)) - 0.062;
    float sensor = (1.0 - smoothstep(-0.006, 0.006, pill)) * step(0.15, q.z);
    colour = mix(colour, mesh * 0.25, sensor);
    gloss = mix(gloss, 0.7, sensor);

    // Microphone mesh: a crescent along the outer top edge.
    float2 e = (q.xy - float2(-0.07, 0.02)) / float2(0.42, 0.45);
    float along = (atan(e.y, e.x) - 2.0) / 0.55;
    float taper = max(1.0 - along * along, 0.0);
    float band = abs(length(e) - 0.84) - 0.07 * taper;
    float vent = (1.0 - smoothstep(-0.012, 0.012, band)) * step(0.01, taper) * step(-0.1, q.z);
    colour = mix(colour, mesh, vent);
    gloss = mix(gloss, 0.1, vent);

    // "L" or "R", drawn unmirrored so it never reads backwards.
    float2 t = original.xy - float2(-0.06 * mirror, -0.38);
    float letter;
    if (mirror > 0.0) {
        letter = min(stroke(t, float2(-0.032, 0.065), float2(-0.032, -0.065)),
                     stroke(t, float2(-0.032, -0.065), float2(0.04, -0.065)));
    } else {
        float2 bowl = t - float2(0.006, 0.0345);
        letter = min(stroke(t, float2(-0.036, -0.065), float2(-0.036, 0.065)),
                     stroke(t, float2(0.0, 0.004), float2(0.038, -0.065)));
        letter = min(letter, min(stroke(t, float2(-0.036, 0.065), float2(0.006, 0.065)),
                                 stroke(t, float2(-0.036, 0.004), float2(0.006, 0.004))));
        if (bowl.x > 0.0) {
            letter = min(letter, abs(length(bowl) - 0.0305));
        }
    }
    float printed = (1.0 - smoothstep(0.007, 0.013, letter)) * step(0.0, original.z);
    colour = mix(colour, mesh, printed * 0.55);

    // Two chrome charging contacts at the foot of the stem.
    float2 c = float2((abs(p.x + 0.10) - 0.095) * 1.7, p.y + 0.765);
    float chrome = (1.0 - smoothstep(0.058, 0.07, length(c))) * step(0.0, p.z);
    colour = mix(colour, float3(0.66, 0.68, 0.71), chrome);
    colour = mix(colour, mesh, chrome * (1.0 - smoothstep(0.012, 0.024, length(c))));
    gloss = mix(gloss, 0.9, chrome);

    return float4(colour, gloss);
}
""" + RENDER

internal const val AIRPODS_CASE_SHADER = HEADER + """
layout(color) uniform half4 ledColor;
uniform float ledAlpha;

// A squircle in all three directions: curved everywhere, so no flat patch catches the light.
float map(float3 p) {
    const float3 size = float3(0.74, 0.68, 0.40);
    float3 q = abs(p) / size;
    float3 q3 = q * q * q;
    float k = sqrt(sqrt(dot(q3, q)));
    return (k - 1.0) * k * k * k / max(length(q3 / size), 0.0001);
}

float4 surface(float3 p, float3 base) {
    float seam = 1.0 - smoothstep(0.008, 0.018, abs(p.y - 0.26));
    float3 colour = mix(base, float3(meshColor.rgb), seam * 0.4);
    float front = step(0.0, p.z);
    float fromLed = length(p.xy - float2(0.0, -0.08));
    float3 led = float3(ledColor.rgb);
    colour = mix(colour, led, front * ledAlpha * 0.45 * exp(-fromLed * fromLed * 90.0));
    colour = mix(colour, mix(led, float3(1.0), 0.25), front * (1.0 - smoothstep(0.045, 0.06, fromLed)) * ledAlpha);
    return float4(colour, mix(0.22, 0.05, seam));
}
""" + RENDER

#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};

uniform sampler2D Sampler0;

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;

layout(location = 0) out vec4 fragColor;

float sdRoundedBox(vec2 p, vec2 b, float r) {
    vec2 q = abs(p) - b + vec2(r);
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

// Smooth 17-tap Gaussian disk with tight bilinear spacing (zero pixelation, crystalline iOS glass)
vec3 sampleSmoothGlass(sampler2D tex, vec2 uv, vec2 texelSize, float radiusPx) {
    if (radiusPx <= 0.4) {
        return texture(tex, clamp(uv, 0.001, 0.999)).rgb;
    }
    vec3 acc = texture(tex, clamp(uv, 0.001, 0.999)).rgb;
    float wSum = 1.0;

    float r1 = radiusPx * 0.48;
    float w1 = 0.78;
    for (int i = 0; i < 6; i++) {
        float a = float(i) * 1.04719755;
        vec2 off = vec2(cos(a), sin(a)) * r1 * texelSize;
        acc += texture(tex, clamp(uv + off, 0.001, 0.999)).rgb * w1;
        wSum += w1;
    }

    float r2 = radiusPx;
    float w2 = 0.42;
    for (int i = 0; i < 10; i++) {
        float a = float(i) * 0.62831853 + 0.31415926;
        vec2 off = vec2(cos(a), sin(a)) * r2 * texelSize;
        acc += texture(tex, clamp(uv + off, 0.001, 0.999)).rgb * w2;
        wSum += w2;
    }

    return acc / wSum;
}

void main() {
    vec2 texSize = vec2(textureSize(Sampler0, 0));
    vec2 texelSize = 1.0 / max(texSize, vec2(1.0));

    // Reconstruct physical panel dimensions from UV derivatives
    vec2 panelPx = vec2(
        1.0 / max(abs(dFdx(texCoord0.x)), 1e-5),
        1.0 / max(abs(dFdy(texCoord0.y)), 1e-5)
    );
    vec2 halfSize = panelPx * 0.5;
    vec2 localPx = (texCoord0 - 0.5) * panelPx;

    // Decode packed per-panel parameters from vertexColor
    float radiusPx = clamp(vertexColor.r * 0.5 * min(panelPx.x, panelPx.y), 1.0, min(halfSize.x, halfSize.y) - 0.5);
    float glassTint = clamp(vertexColor.g, 0.0, 1.0);
    float refractAmt = vertexColor.b * 1.5;
    float panelAlpha = vertexColor.a;

    float d = sdRoundedBox(localPx, halfSize, radiusPx);
    float edgeMask = 1.0 - smoothstep(-1.1, 0.5, d);
    if (edgeMask <= 0.005) {
        discard;
    }

    // Analytical SDF gradient pointing outward from panel center in GUI space (+Y down)
    float eps = 1.0;
    vec2 grad = vec2(
        sdRoundedBox(localPx + vec2(eps, 0.0), halfSize, radiusPx) - sdRoundedBox(localPx - vec2(eps, 0.0), halfSize, radiusPx),
        sdRoundedBox(localPx + vec2(0.0, eps), halfSize, radiusPx) - sdRoundedBox(localPx - vec2(0.0, eps), halfSize, radiusPx)
    );
    vec2 gradNorm = length(grad) > 1e-4 ? normalize(grad) : vec2(0.0, -1.0);

    // Outward normal mapped to OpenGL bottom-up framebuffer UV space (+Y up)
    vec2 outDirUv = vec2(gradNorm.x, -gradNorm.y);
    vec2 screenUv = gl_FragCoord.xy * texelSize;

    // iOS 26 Liquid Glass lens profile
    float bevelWidth = clamp(min(panelPx.x, panelPx.y) * 0.14, 18.0, 44.0);
    float bevelT = clamp(1.0 + d / bevelWidth, 0.0, 1.0);
    float bendCurve = pow(bevelT, 2.1);

    vec2 centerMag = vec2(-localPx.x, localPx.y) * (0.022 * refractAmt) * texelSize;
    float edgeBendPx = bendCurve * (bevelWidth * 0.88) * refractAmt;
    vec2 baseOffset = (-outDirUv * edgeBendPx) * texelSize + centerMag;

    // Slightly softer diffusion when tinted like iOS Control Center / Dark Liquid Glass, sharp refracted rim
    float centerBlur = mix(3.2, 6.8, glassTint);
    float blurRadius = mix(centerBlur, 2.0, bevelT);

    vec3 glass;
    if (bevelT > 0.02 && refractAmt > 0.02) {
        float disp = 0.16 * bendCurve * refractAmt;
        vec2 uvR = screenUv + baseOffset * (1.0 + disp);
        vec2 uvG = screenUv + baseOffset;
        vec2 uvB = screenUv + baseOffset * (1.0 - disp);

        float r = sampleSmoothGlass(Sampler0, uvR, texelSize, blurRadius).r;
        float g = sampleSmoothGlass(Sampler0, uvG, texelSize, blurRadius).g;
        float b = sampleSmoothGlass(Sampler0, uvB, texelSize, blurRadius).b;
        glass = vec3(r, g, b);
    } else {
        glass = sampleSmoothGlass(Sampler0, screenUv + centerMag, texelSize, blurRadius);
    }

    // Apple Vibrancy: keep refracted world colors luminous and saturated even through dark glass
    float luma = dot(glass, vec3(0.299, 0.587, 0.114));
    glass = mix(vec3(luma), glass, 1.18 + glassTint * 0.22);

    // iPhone / iOS 26 Dark & Tinted Liquid Glass optical absorption (Beer-Lambert curve, NOT muddy gray mix)
    float transmit = mix(1.0, 0.24, pow(glassTint, 0.88));
    vec3 absorbed = pow(max(glass, vec3(0.0)), vec3(1.0 + glassTint * 0.42)) * transmit;
    vec3 obsidianBase = vec3(0.026, 0.030, 0.042) * (glassTint * 0.62);
    float bevelBand = smoothstep(-bevelWidth * 0.55, -3.5, d) * (1.0 - smoothstep(-3.5, -0.5, d));
    glass = (absorbed + obsidianBase) * (1.0 - bevelBand * mix(0.06, 0.18, glassTint));

    // iOS 26 directional specular rim lighting & Fresnel caustics on top of the glass surface
    vec3 normal3d = normalize(vec3(gradNorm.x * bevelT * 0.92, -gradNorm.y * bevelT * 0.92, 1.0 - bevelT * 0.35));
    float cosTheta = clamp(abs(normal3d.z), 0.0, 1.0);
    float fresnel = pow(1.0 - cosTheta, 3.2);

    float diagTopLeft = max(0.0, dot(gradNorm, normalize(vec2(-0.68, -0.73))));
    float diagBottomRight = max(0.0, dot(gradNorm, normalize(vec2(0.68, 0.73))));
    float rimLine = smoothstep(-2.4, -0.35, d);
    float innerCaustic = smoothstep(-6.0, -1.0, d) * (0.25 + 0.75 * diagTopLeft);

    float sheenStrength = mix(1.0, 0.72, glassTint);
    glass = mix(glass, vec3(0.96, 0.98, 1.0), fresnel * 0.34 * sheenStrength * panelAlpha);
    glass += vec3(0.95, 0.98, 1.0) * rimLine * (0.12 + 0.40 * diagTopLeft + 0.22 * diagBottomRight) * sheenStrength * panelAlpha;
    glass += vec3(0.92, 0.96, 1.0) * innerCaustic * 0.09 * sheenStrength * panelAlpha;

    fragColor = vec4(glass, edgeMask * panelAlpha);
}

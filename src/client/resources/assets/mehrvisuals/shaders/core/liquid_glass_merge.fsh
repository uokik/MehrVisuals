#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;

layout(location = 0) out vec4 fragColor;

float sdRoundedBox(vec2 p, vec2 b, float r) {
    vec2 q = abs(p) - b + vec2(r);
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

float smin(float a, float b, float k) {
    if (k <= 0.001) {
        return min(a, b);
    }
    float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0);
    return mix(b, a, h) - k * h * (1.0 - h);
}

float unpack16(float hiByte, float loByte) {
    float hi = floor(hiByte * 255.0 + 0.5);
    float lo = floor(loByte * 255.0 + 0.5);
    return (hi * 256.0 + lo) / 65535.0;
}

float evalClusterSdf(vec2 p, vec2 quadPx, int baseRow, float smoothK, out float outRefDim) {
    float d = 1e6;
    float refDim = 24.0;
    float minExisting = 1e6;

    for (int i = 0; i < 8; i++) {
        vec4 c2 = texelFetch(Sampler1, ivec2(i, baseRow + 2), 0);
        if (c2.g <= 0.02) {
            break;
        }
        vec4 c0 = texelFetch(Sampler1, ivec2(i, baseRow), 0);
        vec4 c1 = texelFetch(Sampler1, ivec2(i, baseRow + 1), 0);

        vec2 center = vec2(unpack16(c0.r, c0.g), unpack16(c0.b, c0.a)) * quadPx;
        vec2 halfSize = max(vec2(1.0), vec2(unpack16(c1.r, c1.g), unpack16(c1.b, c1.a)) * quadPx);
        float minSide = min(halfSize.x, halfSize.y);
        float r = clamp(c2.r * minSide, 1.0, minSide - 0.25);

        float di = sdRoundedBox(p - center, halfSize, r);
        if (i == 0) {
            d = di;
            minExisting = minSide * 2.0;
            refDim = minExisting;
        } else {
            float pairMin = min(minExisting, minSide * 2.0);
            float k = min(smoothK, pairMin * 1.15);
            d = smin(d, di, k);
            minExisting = max(minExisting, minSide * 2.0);
            refDim = max(refDim, minSide * 2.0);
        }
    }

    outRefDim = refDim;
    return d;
}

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

    int clusterId = clamp(int(floor(texCoord0.y)), 0, 7);
    int baseRow = clusterId * 3;
    vec2 localUv = vec2(texCoord0.x, clamp((texCoord0.y - float(clusterId) - 0.1) / 0.8, 0.0, 1.0));

    vec2 quadPx = vec2(
        1.0 / max(abs(dFdx(texCoord0.x)), 1e-5),
        0.8 / max(abs(dFdy(texCoord0.y)), 1e-5)
    );
    vec2 localPx = localUv * quadPx;
    vec2 centeredPx = localPx - quadPx * 0.5;

    float smoothK = vertexColor.r * 36.0;
    float glassTint = clamp(vertexColor.g, 0.0, 1.0);
    float refractAmt = vertexColor.b * 1.5;
    float panelAlpha = vertexColor.a;

    float refDim = 24.0;
    float d = evalClusterSdf(localPx, quadPx, baseRow, smoothK, refDim);
    float edgeMask = 1.0 - smoothstep(-1.1, 0.5, d);
    if (edgeMask <= 0.005) {
        discard;
    }

    float eps = 1.0;
    float dummyDim = 0.0;
    vec2 grad = vec2(
        evalClusterSdf(localPx + vec2(eps, 0.0), quadPx, baseRow, smoothK, dummyDim)
            - evalClusterSdf(localPx - vec2(eps, 0.0), quadPx, baseRow, smoothK, dummyDim),
        evalClusterSdf(localPx + vec2(0.0, eps), quadPx, baseRow, smoothK, dummyDim)
            - evalClusterSdf(localPx - vec2(0.0, eps), quadPx, baseRow, smoothK, dummyDim)
    );
    vec2 gradNorm = length(grad) > 1e-4 ? normalize(grad) : vec2(0.0, -1.0);

    vec2 outDirUv = vec2(gradNorm.x, -gradNorm.y);
    vec2 screenUv = gl_FragCoord.xy * texelSize;

    // Continuous iOS 26 Liquid Glass lens across the entire merged droplet silhouette (matched 1:1 to liquid_glass.fsh)
    float bevelWidth = clamp(refDim * 0.14, 18.0, 44.0);
    float bevelT = clamp(1.0 + d / bevelWidth, 0.0, 1.0);
    float bendCurve = pow(bevelT, 2.1);

    vec2 centerMag = vec2(-centeredPx.x, centeredPx.y) * (0.022 * refractAmt) * texelSize;
    float edgeBendPx = bendCurve * (bevelWidth * 0.88) * refractAmt;
    vec2 baseOffset = (-outDirUv * edgeBendPx) * texelSize + centerMag;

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

    float luma = dot(glass, vec3(0.299, 0.587, 0.114));
    glass = mix(vec3(luma), glass, 1.18 + glassTint * 0.22);

    float transmit = mix(1.0, 0.24, pow(glassTint, 0.88));
    vec3 absorbed = pow(max(glass, vec3(0.0)), vec3(1.0 + glassTint * 0.42)) * transmit;
    vec3 obsidianBase = vec3(0.026, 0.030, 0.042) * (glassTint * 0.62);
    float bevelBand = smoothstep(-bevelWidth * 0.55, -3.5, d) * (1.0 - smoothstep(-3.5, -0.5, d));
    glass = (absorbed + obsidianBase) * (1.0 - bevelBand * mix(0.06, 0.18, glassTint));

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

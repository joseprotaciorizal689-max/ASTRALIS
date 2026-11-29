package com.example.renderer

/**
 * GLSL ES 3.00 shaders for Astralis real-time 3D universe engine.
 */
object ShaderSources {

    private const val NOISE_GLSL = """
        vec3 mod289(vec3 x) { return x - floor(x * (1.0 / 289.0)) * 289.0; }
        vec4 mod289(vec4 x) { return x - floor(x * (1.0 / 289.0)) * 289.0; }
        vec4 permute(vec4 x) { return mod289(((x * 34.0) + 1.0) * x); }
        vec4 taylorInvSqrt(vec4 r) { return 1.79284291400159 - 0.85373472095314 * r; }

        float snoise(vec3 v) {
            const vec2 C = vec2(1.0 / 6.0, 1.0 / 3.0);
            const vec4 D = vec4(0.0, 0.5, 1.0, 2.0);
            vec3 i = floor(v + dot(v, C.yyy));
            vec3 x0 = v - i + dot(i, C.xxx);
            vec3 g = step(x0.yzx, x0.xyz);
            vec3 l = 1.0 - g;
            vec3 i1 = min(g.xyz, l.zxy);
            vec3 i2 = max(g.xyz, l.zxy);
            vec3 x1 = x0 - i1 + C.xxx;
            vec3 x2 = x0 - i2 + C.yyy;
            vec3 x3 = x0 - D.yyy;
            i = mod289(i);
            vec4 p = permute(permute(permute(
                i.z + vec4(0.0, i1.z, i2.z, 1.0))
                + i.y + vec4(0.0, i1.y, i2.y, 1.0))
                + i.x + vec4(0.0, i1.x, i2.x, 1.0));
            float n_ = 0.142857142857;
            vec3 ns = n_ * D.wyz - D.xzx;
            vec4 j = p - 49.0 * floor(p * ns.z * ns.z);
            vec4 x_ = floor(j * ns.z);
            vec4 y_ = floor(j - 7.0 * x_);
            vec4 x = x_ * ns.x + ns.yyyy;
            vec4 y = y_ * ns.x + ns.yyyy;
            vec4 h = 1.0 - abs(x) - abs(y);
            vec4 b0 = vec4(x.xy, y.xy);
            vec4 b1 = vec4(x.zw, y.zw);
            vec4 s0 = floor(b0) * 2.0 + 1.0;
            vec4 s1 = floor(b1) * 2.0 + 1.0;
            vec4 sh = -step(h, vec4(0.0));
            vec4 a0 = b0.xzyw + s0.xzyw * sh.xxyy;
            vec4 a1 = b1.xzyw + s1.xzyw * sh.zzww;
            vec3 p0 = vec3(a0.xy, h.x);
            vec3 p1 = vec3(a0.zw, h.y);
            vec3 p2 = vec3(a1.xy, h.z);
            vec3 p3 = vec3(a1.zw, h.w);
            vec4 norm = taylorInvSqrt(vec4(dot(p0,p0), dot(p1,p1), dot(p2,p2), dot(p3,p3)));
            p0 *= norm.x; p1 *= norm.y; p2 *= norm.z; p3 *= norm.w;
            vec4 m = max(0.6 - vec4(dot(x0,x0), dot(x1,x1), dot(x2,x2), dot(x3,x3)), 0.0);
            m = m * m;
            return 42.0 * dot(m * m, vec4(dot(p0,x0), dot(p1,x1), dot(p2,x2), dot(p3,x3)));
        }

        float fbm(vec3 p) {
            float v = 0.0;
            float a = 0.5;
            for (int i = 0; i < 4; i++) {
                v += a * snoise(p);
                p = p * 2.07 + vec3(13.1, 7.7, 5.3);
                a *= 0.5;
            }
            return v;
        }

        float fbm2(vec3 p) {
            float v = 0.0;
            float a = 0.5;
            for (int i = 0; i < 2; i++) {
                v += a * snoise(p);
                p = p * 2.13 + vec3(9.7, 5.1, 11.3);
                a *= 0.5;
            }
            return v;
        }

        float fbm3(vec3 p) {
            float v = 0.0;
            float a = 0.5;
            for (int i = 0; i < 3; i++) {
                v += a * snoise(p);
                p = p * 2.11 + vec3(7.3, 11.9, 3.7);
                a *= 0.5;
            }
            return v;
        }

        float ridgedFbm3(vec3 p) {
            float v = 0.0;
            float a = 0.5;
            float w = 1.0;
            for (int i = 0; i < 3; i++) {
                float n = 1.0 - abs(snoise(p));
                n = n * n * w;
                w = clamp(n * 1.6, 0.0, 1.0);
                v += n * a;
                p = p * 2.13 + vec3(5.9, 17.3, 9.1);
                a *= 0.5;
            }
            return v;
        }

        float ridgedFbm(vec3 p) {
            float v = 0.0;
            float a = 0.5;
            float w = 1.0;
            for (int i = 0; i < 4; i++) {
                float n = 1.0 - abs(snoise(p));
                n = n * n * w;
                w = clamp(n * 1.6, 0.0, 1.0);
                v += n * a;
                p = p * 2.13 + vec3(5.9, 17.3, 9.1);
                a *= 0.5;
            }
            return v;
        }
    """

    private const val CLOUD_FIELD_GLSL = """
        float planetaryCloudDensity(vec3 p, float time, float seed, int detail, float camDistRatio) {
            vec3 sOff = vec3(seed * 0.37, seed * 0.71, seed * 0.19);
            // Slow time-based Coriolis zonal drift (never framerate-coupled)
            float zonalShear = time * (0.0026 + 0.0014 * cos(p.y * 3.14159));
            float ca = cos(zonalShear);
            float sa = sin(zonalShear);
            vec3 pr = vec3(p.x * ca - p.z * sa, p.y, p.x * sa + p.z * ca) + sOff * 0.02;

            // Synoptic cyclone domain warp (reduced to 2D/3-axis snoise, LOD-scaled by distance)
            vec3 warp = vec3(
                snoise(pr * 2.1 + vec3(1.7, 4.3, 2.1)),
                snoise(pr * 2.1 + vec3(6.2, 1.1, 8.4)),
                snoise(pr * 2.1 + vec3(3.9, 7.5, 0.8))
            );
            vec3 pw = normalize(pr + warp * 0.24);

            // Equatorial ITCZ band + mid-latitude storm tracks
            float itcz = exp(-p.y * p.y * 16.0) * 0.16;
            float sb = abs(p.y) - 0.52;
            float stormBelt = exp(-(sb * sb) * 18.0) * 0.12;
            float macro = (detail >= 2 && camDistRatio < 18.0) ? fbm2(pw * 2.6) : snoise(pw * 2.6) * 0.65;
            float fine = (detail >= 2 && camDistRatio < 12.0) ? snoise(pw * 8.2 + warp * 0.65) * 0.30 : 0.0;
            float wisps = (detail >= 3 && camDistRatio < 4.5) ? snoise(pw * 21.0 + warp * 0.9) * 0.15 : 0.0;

            float d = macro + fine + wisps + itcz + stormBelt;
            return smoothstep(0.07, 0.55, d);
        }
    """

    const val PLANET_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPosition;
        layout(location = 1) in vec3 aNormal;

        uniform mat4 uModelMatrix;
        uniform mat4 uViewProjMatrix;
        uniform vec3 uCamRelativePos; // object center relative to camera in render units
        uniform vec3 uSunDir;

        out vec3 vObjNormal;
        out vec3 vWorldNormal;
        out vec3 vFragFromCam;
        out vec3 vSunLocal;

        void main() {
            vec4 worldPos = uModelMatrix * vec4(aPosition, 1.0);
            vec3 fragCam = uCamRelativePos + worldPos.xyz;
            float scaleEst = max(length(uModelMatrix[0].xyz), 1e-6);
            mat3 rotOnly = mat3(uModelMatrix) / scaleEst;
            vObjNormal = normalize(aPosition);
            vWorldNormal = normalize(rotOnly * aNormal);
            vFragFromCam = fragCam;
            vSunLocal = normalize(transpose(rotOnly) * normalize(uSunDir));
            gl_Position = uViewProjMatrix * vec4(fragCam, 1.0);
        }
    """

    const val PLANET_FRAG = """#version 300 es
        precision highp float;
        in vec3 vObjNormal;
        in vec3 vWorldNormal;
        in vec3 vFragFromCam;
        in vec3 vSunLocal;

        uniform mat4 uModelMatrix;
        uniform int uStyle;
        uniform int uSurfaceDetail;
        uniform float uTime;
        uniform float uSeed;
        uniform float uCloudsEnabled;
        uniform float uCamDistRatio;
        uniform float uScreenCoverage;
        uniform vec3 uSunDir;
        uniform vec3 uPrimaryColor;
        uniform vec3 uSecondaryColor;
        uniform vec3 uAtmoColor;
        uniform sampler2D uPlanetDetailTex;
        uniform sampler2D uBiomeLut;
        uniform sampler2D uPlanetRingsTex;
        uniform float uHasTexAssets;
        uniform float uHasRings;
        uniform vec3 uRingNormal;
        uniform float uRingInner;
        uniform float uRingOuter;
        uniform float uPlanetRadiusRender;
        uniform vec3 uCamRelativePos;

        out vec4 fragColor;

        $NOISE_GLSL
        $CLOUD_FIELD_GLSL

        vec4 sampleTriplanar(sampler2D tex, vec3 p, float scale) {
            vec3 w = abs(p);
            w = w * w + vec3(1e-4);
            w /= (w.x + w.y + w.z);
            vec4 tx = texture(tex, p.yz * scale);
            vec4 ty = texture(tex, p.zx * scale);
            vec4 tz = texture(tex, p.xy * scale);
            return tx * w.x + ty * w.y + tz * w.z;
        }

        vec3 sampleBiomeLut(float u, float rowIndex) {
            float v = (rowIndex * 3.0 + 1.5) / 32.0;
            return texture(uBiomeLut, vec2(clamp(u, 0.01, 0.99), v)).rgb;
        }

        mediump float sampleReliefFast(vec3 p, vec3 pw, vec3 sOff, float landInterior, int lod) {
            float texGrain = (uHasTexAssets > 0.5) ? (sampleTriplanar(uPlanetDetailTex, p, 3.5).g * 0.14) : 0.0;
            if (uStyle == 0) {
                float r = (lod >= 3)
                    ? ridgedFbm3(pw * 4.2 + sOff * 0.02)
                    : fbm2(pw * 4.2 + sOff * 0.02);
                return r * 0.28 * landInterior + snoise(p * 14.0) * 0.045 + texGrain * landInterior;
            } else if (uStyle == 1) {
                float c1 = abs(snoise(p * 8.5 + sOff));
                float c2 = abs(snoise(p * 20.0 + sOff * 1.5));
                return smoothstep(0.0, 0.24, c1) * 0.30 + smoothstep(0.0, 0.20, c2) * 0.18 + texGrain;
            } else if (uStyle == 3) {
                float rift = 1.0 - smoothstep(0.0, 0.08, abs(snoise(p * 4.5 + sOff)));
                return fbm2(p * 3.8 + sOff) * 0.65 - rift * 0.22 + texGrain;
            } else {
                return fbm2(p * 4.0 + sOff) + texGrain;
            }
        }

        vec3 computeFastBumpNormal(vec3 p, vec3 pw, vec3 N, vec3 sOff, float landInterior, float strength, int lod) {
            float eps = 0.004;
            vec3 upRef = (abs(p.y) < 0.99) ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0);
            vec3 T = normalize(cross(upRef, p));
            vec3 B = cross(p, T);
            float h0 = sampleReliefFast(p, pw, sOff, landInterior, lod);
            float hT = sampleReliefFast(normalize(p + T * eps), normalize(pw + T * eps), sOff, landInterior, lod);
            float hB = sampleReliefFast(normalize(p + B * eps), normalize(pw + B * eps), sOff, landInterior, lod);
            vec3 tangentGrad = (T * ((hT - h0) / eps) + B * ((hB - h0) / eps)) * strength;
            float scaleEst = max(length(uModelMatrix[0].xyz), 1e-6);
            mat3 rotOnly = mat3(uModelMatrix) / scaleEst;
            return normalize(N - rotOnly * tangentGrad);
        }

        void main() {
            vec3 N = normalize(vWorldNormal);
            vec3 V = normalize(-vFragFromCam);
            vec3 L = normalize(uSunDir);
            vec3 p = normalize(vObjNormal);
            vec3 seedOffset = vec3(uSeed * 1.37, uSeed * 2.91, uSeed * 0.73);

            float closeFactor = clamp(1.0 - smoothstep(1.15, 5.5, uCamDistRatio), 0.0, 1.0);
            int effectiveLod = uSurfaceDetail;
            if (uCamDistRatio > 9.0 && uScreenCoverage < 0.16 && effectiveLod > 1) {
                effectiveLod = 1;
            } else if (uCamDistRatio > 4.2 && uScreenCoverage < 0.35 && effectiveLod > 2) {
                effectiveLod = 2;
            }

            // Style 10: Self-luminous Star Plasma (HDR radiance > 1.0 triggers natural bloom)
            if (uStyle == 10) {
                float gran = (effectiveLod >= 2)
                    ? fbm3(p * 7.8 + vec3(uTime * 0.06, -uTime * 0.04, uTime * 0.05))
                    : fbm2(p * 7.8 + vec3(uTime * 0.06, -uTime * 0.04, uTime * 0.05));
                float finePlasma = (uHasTexAssets > 0.5)
                    ? (sampleTriplanar(uPlanetDetailTex, p + vec3(uTime * 0.01), 4.0).a - 0.5) * 0.32
                    : 0.0;
                float spot = smoothstep(0.44, 0.64, snoise(p * 3.6 + vec3(uTime * 0.015)));
                float ndotv = max(dot(N, V), 0.0001);
                float limb = pow(ndotv, 0.45);
                vec3 coreCol = mix(uSecondaryColor, uPrimaryColor, clamp(0.55 + gran * 0.55 + finePlasma, 0.0, 1.0));
                coreCol *= (1.0 - spot * 0.45);
                coreCol = mix(uSecondaryColor * 0.90, coreCol * 1.65, limb);
                fragColor = vec4(coreCol, 1.0);
                return;
            }

            float ndotl = dot(N, L);
            float dayFactor = smoothstep(-0.16, 0.24, ndotl);
            float tw = (ndotl + 0.03) * 7.5;
            float twilight = exp(-(tw * tw)) * 0.48;
            vec3 H = normalize(L + V);

            vec4 texDetail = (uHasTexAssets > 0.5) ? sampleTriplanar(uPlanetDetailTex, p + seedOffset * 0.01, 2.4) : vec4(0.5);
            vec4 closeDetail = (uHasTexAssets > 0.5 && closeFactor > 0.03)
                ? sampleTriplanar(uPlanetDetailTex, p + seedOffset * 0.03, 14.0)
                : vec4(0.5);

            vec3 albedo = uPrimaryColor;
            float specular = 0.0;
            vec3 nightEmissive = vec3(0.0);
            float bumpNdotl = ndotl;
            float cloudShadow = 0.0;

            if (uStyle == 0) {
                vec3 plateWarp = vec3(
                    fbm2(p * 1.45 + vec3(4.1, 1.7, 2.9)),
                    fbm2(p * 1.45 + vec3(9.3, 5.2, 1.1)),
                    fbm2(p * 1.45 + vec3(2.4, 8.6, 6.7))
                );
                vec3 pw = normalize(p + plateWarp * 0.36);
                float contBase = (effectiveLod >= 2)
                    ? fbm(pw * 1.65 + seedOffset * 0.01)
                    : fbm2(pw * 1.65 + seedOffset * 0.01);
                float coastalDetail = (effectiveLod >= 2)
                    ? fbm2(p * 9.5 + vec3(3.2)) * 0.16
                    : snoise(p * 8.0) * 0.12;
                float landInterior = smoothstep(0.015, 0.25, contBase);
                float ridge = (effectiveLod >= 2 && landInterior > 0.02)
                    ? ridgedFbm3(pw * 4.2 + seedOffset * 0.02)
                    : 0.20;
                float elevation = contBase + coastalDetail + ridge * 0.26 * landInterior + (texDetail.g - 0.3) * 0.08 * landInterior;

                float lat = abs(p.y);
                float polarNoise = snoise(p * 6.5) * 0.06;
                float iceMask = smoothstep(0.75, 0.90, lat + polarNoise + max(elevation, 0.0) * 0.14);
                float landBlend = smoothstep(-0.018, 0.022, elevation);

                float shelf = smoothstep(-0.24, 0.0, elevation);
                vec3 oceanCol = (uHasTexAssets > 0.5)
                    ? sampleBiomeLut(shelf, 0.0)
                    : mix(vec3(0.015, 0.065, 0.21), vec3(0.06, 0.38, 0.54), shelf);

                vec3 oceanN = N;
                if (effectiveLod >= 3 && closeFactor > 0.08 && landBlend < 0.98 && iceMask < 0.95) {
                    float wave = (uHasTexAssets > 0.5)
                        ? (closeDetail.a - 0.5) * 1.5
                        : snoise(p * 115.0 + vec3(uTime * 0.12));
                    oceanN = normalize(N + vec3(wave * 0.014, 0.0, -wave * 0.014));
                }
                float fresnelWater = 0.02 + 0.98 * pow(max(1.0 - max(dot(oceanN, V), 0.0), 0.0001), 5.0);
                float sunGlint = pow(max(dot(oceanN, H), 0.0001), 72.0) * 0.95;
                float oceanSpec = (sunGlint + fresnelWater * 0.20) * (1.0 - landBlend) * (1.0 - iceMask);

                float moisture = (landBlend > 0.01) ? fbm2(pw * 2.8 + vec3(11.4, 2.2, 7.8)) : 0.0;
                float stb = (lat - 0.30) * 4.4;
                float subtropicBelt = exp(-(stb * stb));
                float aridMask = clamp(subtropicBelt * 0.85 + smoothstep(0.05, 0.45, -moisture) * 0.55, 0.0, 1.0);
                float tropicalMask = smoothstep(0.32, 0.05, lat) * smoothstep(-0.15, 0.28, moisture);
                float borealMask = smoothstep(0.50, 0.72, lat);

                float elevNorm = clamp(elevation * 1.55, 0.0, 1.0);
                vec3 humidLand = (uHasTexAssets > 0.5) ? sampleBiomeLut(elevNorm, 1.0) : vec3(0.14, 0.31, 0.14);
                vec3 aridLand = (uHasTexAssets > 0.5) ? sampleBiomeLut(elevNorm, 2.0) : vec3(0.64, 0.52, 0.34);
                vec3 rainforest = vec3(0.055, 0.23, 0.095);
                vec3 boreal = vec3(0.11, 0.20, 0.13);

                vec3 landCol = mix(humidLand, rainforest, tropicalMask * 0.65);
                landCol = mix(landCol, aridLand, smoothstep(0.28, 0.82, aridMask));
                landCol = mix(landCol, boreal, borealMask * (1.0 - aridMask * 0.4));

                if (closeFactor > 0.03 && landBlend > 0.05) {
                    float microGrain = (uHasTexAssets > 0.5)
                        ? (closeDetail.a - 0.5) * 0.22 * closeFactor
                        : snoise(p * 46.0 + seedOffset * 0.3) * 0.08 * closeFactor;
                    landCol *= (1.0 + microGrain);
                }

                albedo = mix(oceanCol, landCol, landBlend);
                albedo = mix(albedo, vec3(0.91, 0.95, 0.99), iceMask);
                specular = oceanSpec;

                if (effectiveLod >= 2 && landBlend > 0.04 && uCamDistRatio < 8.5) {
                    vec3 bumpN = computeFastBumpNormal(p, pw, N, seedOffset, landInterior, 0.072 * landBlend * (1.0 - iceMask * 0.6), effectiveLod);
                    bumpNdotl = dot(bumpN, L);
                }

                if (uCloudsEnabled > 0.5 && effectiveLod >= 2 && ndotl > -0.10) {
                    vec3 pCloudShadow = normalize(p + vSunLocal * 0.011);
                    cloudShadow = planetaryCloudDensity(pCloudShadow, uTime, uSeed, effectiveLod, uCamDistRatio) * 0.58;
                }

                float nightMask = smoothstep(0.06, -0.22, ndotl);
                if (nightMask > 0.005 && landBlend > 0.1) {
                    float metro = smoothstep(0.18, 0.52, snoise(p * 12.0 + vec3(2.1)));
                    float urban = smoothstep(0.05, 0.45, snoise(p * 34.0)) * smoothstep(0.10, 0.45, snoise(p * 74.0));
                    float coastalBelt = 1.0 - smoothstep(0.02, 0.25, elevation);
                    float habitableLat = (1.0 - smoothstep(0.42, 0.70, lat)) * (1.0 - iceMask);
                    float cityDensity = metro * urban * coastalBelt * habitableLat * landBlend;
                    float cloudAtten = (uCloudsEnabled > 0.5) ? (1.0 - cloudShadow * 1.15) : 1.0;
                    nightEmissive = vec3(1.0, 0.72, 0.36) * cityDensity * nightMask * clamp(cloudAtten, 0.2, 1.0) * 1.75;
                }
            } else if (uStyle == 1) {
                float baseNoise = (effectiveLod >= 2) ? fbm3(p * 3.5 + seedOffset) : fbm2(p * 3.5 + seedOffset);
                float c1 = abs(snoise(p * 9.0 + seedOffset));
                float c2 = abs(snoise(p * 22.0 + seedOffset * 1.7));
                float rim1 = smoothstep(0.14, 0.24, c1) * (1.0 - smoothstep(0.24, 0.36, c1));
                float craters = smoothstep(0.0, 0.24, c1) * 0.30 + smoothstep(0.0, 0.20, c2) * 0.20 + rim1 * 0.16;
                float texCrater = (uHasTexAssets > 0.5) ? (texDetail.b * 0.42 + closeDetail.b * 0.18 * closeFactor) : 0.24;
                float maria = smoothstep(-0.24, 0.20, baseNoise);
                albedo = mix(uSecondaryColor, uPrimaryColor, maria) * (0.56 + craters * 0.62 + texCrater * 0.38);
                if (effectiveLod >= 2 && uCamDistRatio < 8.5) {
                    bumpNdotl = dot(computeFastBumpNormal(p, p, N, seedOffset, 1.0, 0.062, effectiveLod), L);
                }
            } else if (uStyle == 2) {
                float swirl = (effectiveLod >= 2)
                    ? fbm3(vec3(p.x * 2.4 + uTime * 0.006, p.y * 5.2, p.z * 2.4))
                    : fbm2(vec3(p.x * 2.4 + uTime * 0.006, p.y * 5.2, p.z * 2.4));
                float fineHaze = (effectiveLod >= 2 && closeFactor > 0.05) ? snoise(p * 11.0 + vec3(swirl * 1.6)) * 0.14 : 0.0;
                float bands = clamp(0.5 + 0.5 * sin(p.y * 11.5 + swirl * 3.6 + fineHaze), 0.0, 1.0);
                vec3 lutHaze = (uHasTexAssets > 0.5) ? sampleBiomeLut(bands, 4.0) : mix(uSecondaryColor, uPrimaryColor, bands);
                albedo = mix(mix(uSecondaryColor, uPrimaryColor, bands * 0.76 + swirl * 0.24), lutHaze, 0.45);
            } else if (uStyle == 3) {
                float terrain = (effectiveLod >= 2) ? fbm3(p * 3.2 + seedOffset) : fbm2(p * 3.2 + seedOffset);
                float fine = (effectiveLod >= 2) ? fbm2(p * 13.5) : 0.0;
                float micro = (closeFactor > 0.04)
                    ? ((uHasTexAssets > 0.5) ? (closeDetail.a - 0.5) * 0.18 * closeFactor : snoise(p * 42.0 + seedOffset) * 0.07 * closeFactor)
                    : 0.0;
                float rift = 1.0 - smoothstep(0.0, 0.075, abs(snoise(p * 4.5 + seedOffset)));
                float ice = smoothstep(0.84, 0.94, abs(p.y) + terrain * 0.04);
                float marsT = smoothstep(-0.24, 0.30, terrain + fine * 0.22 + (texDetail.r - 0.5) * 0.16);
                vec3 marsPalette = (uHasTexAssets > 0.5) ? sampleBiomeLut(marsT, 3.0) : mix(uSecondaryColor, uPrimaryColor, marsT);
                albedo = mix(mix(uSecondaryColor, uPrimaryColor, marsT), marsPalette, 0.48) * (1.0 + micro);
                albedo = mix(albedo, uSecondaryColor * 0.72, rift * 0.48);
                albedo = mix(albedo, vec3(0.94, 0.92, 0.90), ice);
                if (effectiveLod >= 2 && uCamDistRatio < 8.5) {
                    bumpNdotl = dot(computeFastBumpNormal(p, p, N, seedOffset, 1.0, 0.064, effectiveLod), L);
                }
            } else if (uStyle == 4 || uStyle == 5 || uStyle == 6 || uStyle == 7) {
                float zonalDrift = uTime * 0.004 * cos(p.y * 5.0);
                vec3 jetP = vec3(p.x * 2.1 + zonalDrift, p.y * 10.5, p.z * 2.1) + seedOffset;
                float turb = (effectiveLod >= 2) ? fbm3(jetP) : fbm2(jetP);
                float shearWarp = (effectiveLod >= 2) ? fbm2(jetP * 2.3 + vec3(turb * 1.8, 0.0, turb * 1.4)) : turb * 0.5;
                float fineEddy = (effectiveLod >= 3 || closeFactor > 0.25)
                    ? snoise(jetP * 5.6 + vec3(shearWarp * 2.2)) * 0.16 * (0.65 + 0.35 * closeFactor)
                    : 0.0;
                float freq = (uStyle == 4) ? 24.0 : (uStyle == 5) ? 18.0 : 12.0;
                float rawBand = 0.5 + 0.5 * sin(p.y * freq + turb * 2.8 + shearWarp * 1.6 + fineEddy + (texDetail.r - 0.5) * 0.45);
                float crispBand = smoothstep(0.18, 0.84, rawBand);
                float gasLimbDark = pow(max(dot(N, V), 0.0001), 0.16);
                float lutRow = (uStyle == 4) ? 5.0 : (uStyle == 5) ? 6.0 : 7.0;
                vec3 lutCol = (uHasTexAssets > 0.5) ? sampleBiomeLut(crispBand, lutRow) : mix(uSecondaryColor, uPrimaryColor, crispBand);
                albedo = mix(mix(uSecondaryColor, uPrimaryColor, crispBand), lutCol, 0.42) * mix(0.76, 1.04, gasLimbDark);
                if (uStyle == 4) {
                    vec3 spotCenter = normalize(vec3(0.82, -0.35, 0.45));
                    float dSpot = length((p - spotCenter) * vec3(1.0, 1.85, 1.0));
                    float grs = 1.0 - smoothstep(0.075, 0.20, dSpot + turb * 0.022);
                    float grsCore = 1.0 - smoothstep(0.02, 0.11, dSpot);
                    vec3 spotCol = mix(vec3(0.84, 0.32, 0.18), vec3(0.95, 0.52, 0.30), grsCore * 0.65);
                    albedo = mix(albedo, spotCol, grs * 0.90);
                } else if (uStyle == 7) {
                    float cirrus = smoothstep(0.30, 0.54, fbm2(vec3(p.x * 2.2, p.y * 15.0, p.z * 2.2) + vec3(shearWarp)));
                    albedo = mix(albedo, vec3(0.84, 0.94, 1.0), cirrus * 0.48);
                }
            } else if (uStyle == 8) {
                float n = fbm2(p * 3.8 + seedOffset);
                float cracks = 1.0 - smoothstep(0.0, 0.065, abs(snoise(p * 11.5 + seedOffset)));
                float iceT = smoothstep(0.0, 0.45, n + (texDetail.r - 0.5) * 0.15);
                vec3 cryoLut = (uHasTexAssets > 0.5) ? sampleBiomeLut(iceT, 8.0) : uPrimaryColor;
                albedo = mix(mix(uPrimaryColor, uSecondaryColor, iceT), cryoLut, 0.38);
                albedo = mix(albedo, uSecondaryColor * 0.70, cracks * 0.58);
                if (effectiveLod >= 2 && uCamDistRatio < 8.5) {
                    bumpNdotl = dot(computeFastBumpNormal(p, p, N, seedOffset, 1.0, 0.044, effectiveLod), L);
                }
            } else {
                float h = (effectiveLod >= 2) ? fbm3(p * 2.8 + seedOffset) : fbm2(p * 2.8 + seedOffset);
                if (uStyle == 9) {
                    float landBlend = smoothstep(-0.02, 0.03, h);
                    vec3 sea = mix(vec3(0.02, 0.11, 0.34), uPrimaryColor, smoothstep(-0.3, 0.02, h));
                    vec3 land = mix(vec3(0.14, 0.35, 0.22), uSecondaryColor, smoothstep(0.03, 0.45, h));
                    albedo = mix(sea, land, landBlend) * (1.0 + (closeDetail.a - 0.5) * 0.15 * closeFactor);
                    specular = pow(max(dot(N, H), 0.0001), 48.0) * 0.58 * (1.0 - landBlend);
                    if (uCloudsEnabled > 0.5 && effectiveLod >= 2 && ndotl > -0.10) {
                        cloudShadow = planetaryCloudDensity(normalize(p + vSunLocal * 0.01), uTime, uSeed, effectiveLod, uCamDistRatio) * 0.48;
                    }
                } else if (uStyle == 11) {
                    float fissure = 1.0 - smoothstep(0.0, 0.10, abs(snoise(p * 6.5 + seedOffset)));
                    float lavaT = smoothstep(-0.2, 0.4, h);
                    vec3 crustCol = (uHasTexAssets > 0.5) ? sampleBiomeLut(lavaT * 0.55, 9.0) : mix(vec3(0.11, 0.09, 0.09), uSecondaryColor, lavaT);
                    albedo = crustCol;
                    nightEmissive = vec3(1.15, 0.38, 0.05) * fissure * 2.05;
                } else {
                    albedo = mix(uSecondaryColor, uPrimaryColor, smoothstep(-0.3, 0.4, h + (texDetail.r - 0.5) * 0.15));
                    if (effectiveLod >= 2 && uCamDistRatio < 8.5) {
                        bumpNdotl = dot(computeFastBumpNormal(p, p, N, seedOffset, 1.0, 0.048, effectiveLod), L);
                    }
                }
            }

            // Analytical shadow cast onto planet from planetary rings
            float ringShadow = 1.0;
            if (uHasRings > 0.5 && uPlanetRadiusRender > 1e-5) {
                vec3 posWorld = vFragFromCam - uCamRelativePos;
                float denom = dot(L, uRingNormal);
                if (abs(denom) > 0.01) {
                    float tHit = -dot(posWorld, uRingNormal) / denom;
                    if (tHit > 0.0) {
                        vec3 pRing = posWorld + L * tHit;
                        float rNorm = length(pRing) / uPlanetRadiusRender;
                        if (rNorm > uRingInner && rNorm < uRingOuter) {
                            float radT = clamp((rNorm - uRingInner) / max(uRingOuter - uRingInner, 0.01), 0.0, 1.0);
                            float ringDens = (uHasTexAssets > 0.5)
                                ? texture(uPlanetRingsTex, vec2(radT, 0.5)).a
                                : (0.50 + 0.30 * sin(radT * 140.0));
                            float edgeFade = smoothstep(0.0, 0.05, radT) * (1.0 - smoothstep(0.92, 1.0, radT));
                            ringShadow = 1.0 - clamp(ringDens * edgeFade * 0.78, 0.0, 0.82);
                        }
                    }
                }
            }

            mediump float terrainDay = smoothstep(-0.16, 0.26, mix(ndotl, bumpNdotl, 0.65));
            mediump float sunlit = terrainDay * (1.0 - cloudShadow) * ringShadow;
            mediump float fresnelLimb = pow(max(1.0 - max(dot(N, V), 0.0), 0.0001), 3.4);

            mediump vec3 sunLightColor = mix(vec3(1.0, 0.98, 0.95), vec3(1.0, 0.62, 0.36), twilight * 0.85);
            mediump vec3 litColor = albedo * (sunlit * sunLightColor + 0.022);
            litColor += vec3(specular * dayFactor * (1.0 - cloudShadow) * ringShadow);
            litColor += uAtmoColor * fresnelLimb * (dayFactor * 0.42 + twilight * 0.45) * mix(0.45, 1.0, ringShadow);
            litColor += nightEmissive;

            fragColor = vec4(litColor, 1.0);
        }
    """

    const val CLOUD_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPosition;
        layout(location = 1) in vec3 aNormal;

        uniform mat4 uModelMatrix;
        uniform mat4 uViewProjMatrix;
        uniform vec3 uCamRelativePos;

        out vec3 vObjNormal;
        out vec3 vWorldNormal;
        out vec3 vFragFromCam;

        void main() {
            vec4 worldPos = uModelMatrix * vec4(aPosition, 1.0);
            vec3 fragCam = uCamRelativePos + worldPos.xyz;
            vObjNormal = normalize(aPosition);
            vWorldNormal = normalize(mat3(uModelMatrix) * aNormal);
            vFragFromCam = fragCam;
            gl_Position = uViewProjMatrix * vec4(fragCam, 1.0);
        }
    """

    const val CLOUD_FRAG = """#version 300 es
        precision highp float;
        in vec3 vObjNormal;
        in vec3 vWorldNormal;
        in vec3 vFragFromCam;

        uniform float uTime;
        uniform float uSeed;
        uniform int uSurfaceDetail;
        uniform float uCamDistRatio;
        uniform vec3 uSunDir;
        uniform vec3 uAtmoColor;
        uniform sampler2D uPlanetCloudsTex;
        uniform sampler2D uPlanetRingsTex;
        uniform float uHasTexAssets;
        uniform float uHasRings;
        uniform vec3 uRingNormal;
        uniform float uRingInner;
        uniform float uRingOuter;
        uniform float uPlanetRadiusRender;
        uniform vec3 uCamRelativePos;

        out vec4 fragColor;

        $NOISE_GLSL
        $CLOUD_FIELD_GLSL

        vec4 sampleTriplanarClouds(vec3 p, float scale) {
            vec3 w = abs(p);
            w = w * w + vec3(1e-4);
            w /= (w.x + w.y + w.z);
            return texture(uPlanetCloudsTex, p.yz * scale) * w.x
                + texture(uPlanetCloudsTex, p.zx * scale) * w.y
                + texture(uPlanetCloudsTex, p.xy * scale) * w.z;
        }

        void main() {
            vec3 p = normalize(vObjNormal);
            float procDensity = planetaryCloudDensity(p, uTime, uSeed, uSurfaceDetail, uCamDistRatio);

            float density = procDensity;
            if (uHasTexAssets > 0.5) {
                float drift = uTime * 0.0022;
                float ca = cos(drift);
                float sa = sin(drift);
                vec3 pDrift = vec3(p.x * ca - p.z * sa, p.y, p.x * sa + p.z * ca);
                vec4 cloudTex = sampleTriplanarClouds(pDrift, 1.35);
                density = clamp(mix(procDensity, cloudTex.a * 1.12, 0.42), 0.0, 1.0);
            }
            if (density < 0.02) discard;

            vec3 N = normalize(vWorldNormal);
            vec3 V = normalize(-vFragFromCam);
            vec3 L = normalize(uSunDir);

            float ringShadow = 1.0;
            if (uHasRings > 0.5 && uPlanetRadiusRender > 1e-5) {
                vec3 posWorld = vFragFromCam - uCamRelativePos;
                float denom = dot(L, uRingNormal);
                if (abs(denom) > 0.01) {
                    float tHit = -dot(posWorld, uRingNormal) / denom;
                    if (tHit > 0.0) {
                        vec3 pRing = posWorld + L * tHit;
                        float rNorm = length(pRing) / uPlanetRadiusRender;
                        if (rNorm > uRingInner && rNorm < uRingOuter) {
                            float radT = clamp((rNorm - uRingInner) / max(uRingOuter - uRingInner, 0.01), 0.0, 1.0);
                            float ringDens = (uHasTexAssets > 0.5)
                                ? texture(uPlanetRingsTex, vec2(radT, 0.5)).a
                                : 0.6;
                            float edgeFade = smoothstep(0.0, 0.05, radT) * (1.0 - smoothstep(0.92, 1.0, radT));
                            ringShadow = 1.0 - clamp(ringDens * edgeFade * 0.78, 0.0, 0.82);
                        }
                    }
                }
            }

            float ndotl = dot(N, L);
            float day = smoothstep(-0.22, 0.28, ndotl) * ringShadow;
            float cs = (ndotl + 0.04) * 6.0;
            float sunset = exp(-(cs * cs)) * ringShadow;
            float silverLining = pow(max(dot(-V, L), 0.0001), 6.0) * 0.35 * (1.0 - density * 0.5) * ringShadow;

            vec3 cloudCol = mix(vec3(0.88, 0.92, 0.97), vec3(1.0, 0.99, 0.98), day);
            cloudCol = mix(cloudCol, vec3(1.0, 0.58, 0.34), sunset * 0.58);
            cloudCol += uAtmoColor * 0.14 * (1.0 - abs(dot(N, V)));
            cloudCol *= (0.04 + 0.98 * day + silverLining);

            float nightFade = mix(0.28, 0.86, day);
            float alpha = clamp(density * nightFade, 0.0, 0.88);
            fragColor = vec4(cloudCol, alpha);
        }
    """

    const val ATMO_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPosition;
        layout(location = 1) in vec3 aNormal;

        uniform mat4 uModelMatrix;
        uniform mat4 uViewProjMatrix;
        uniform vec3 uCamRelativePos;

        out vec3 vWorldNormal;
        out vec3 vFragFromCam;

        void main() {
            vec4 worldPos = uModelMatrix * vec4(aPosition, 1.0);
            vec3 fragCam = uCamRelativePos + worldPos.xyz;
            vWorldNormal = normalize(mat3(uModelMatrix) * aNormal);
            vFragFromCam = fragCam;
            gl_Position = uViewProjMatrix * vec4(fragCam, 1.0);
        }
    """

    const val ATMO_FRAG = """#version 300 es
        precision highp float;
        in vec3 vWorldNormal;
        in vec3 vFragFromCam;

        uniform vec3 uSunDir;
        uniform mediump vec3 uAtmoColor;
        uniform mediump float uDensity;
        uniform mediump float uAltitudeHaze; // 0 in deep space -> 1 inside atmosphere
        uniform mediump float uRimFalloff;
        uniform mediump float uAtmoIntensity;
        uniform int uQuality;
        uniform sampler2D uAtmoOpticalLut;
        uniform float uHasAtmoLut;

        out vec4 fragColor;

        void main() {
            vec3 N = normalize(vWorldNormal);
            vec3 V = normalize(-vFragFromCam);
            vec3 L = normalize(uSunDir);

            mediump float ndotv = abs(dot(N, V));
            mediump float outerFeather = smoothstep(0.0, 0.28, ndotv) * smoothstep(0.0, 0.15, ndotv);
            mediump float spaceLimb = pow(clamp(1.0 - ndotv, 0.0001, 1.0), max(uRimFalloff, 1.3)) * outerFeather;
            mediump float diskVeil = 0.032 * smoothstep(0.22, 0.95, ndotv);

            if (uHasAtmoLut > 0.5) {
                vec4 lutOpt = texture(uAtmoOpticalLut, vec2(clamp(uAltitudeHaze, 0.0, 1.0), clamp((ndotv + 1.0) * 0.5, 0.0, 1.0)));
                spaceLimb = mix(spaceLimb, clamp(lutOpt.a * 1.15, 0.0, 1.0) * outerFeather, 0.42);
            }

            mediump float innerSky = mix(0.88, 0.22, pow(max(ndotv, 0.0001), 0.65));
            mediump float scatterProfile = mix(spaceLimb * 0.86 + diskVeil, innerSky, uAltitudeHaze);

            mediump float ndotl = dot(N, L);
            mediump float day = smoothstep(-0.34, 0.34, ndotl);

            mediump float sb = (ndotl + 0.05) * 4.8;
            mediump float sunsetBand = exp(-(sb * sb));
            mediump float mie = (uQuality >= 2) ? pow(max(dot(-V, L), 0.0001), 10.0) * 0.52 : 0.0;

            mediump vec3 rayleighSky = mix(uAtmoColor * 0.74, uAtmoColor * 1.18, clamp(1.0 - ndotv, 0.0, 1.0));
            mediump vec3 sunsetGlow = vec3(1.0, 0.46, 0.18);
            mediump vec3 scatterCol = mix(rayleighSky, sunsetGlow, sunsetBand * 0.68);
            scatterCol += mix(uAtmoColor, vec3(1.0, 0.88, 0.72), 0.5) * mie;

            mediump float alpha = clamp((scatterProfile * 0.88 + mie * 0.28 * outerFeather) * day * uDensity * uAtmoIntensity, 0.0, 0.88);
            if (alpha < 0.004) discard;
            fragColor = vec4(scatterCol * (1.04 + mie * 0.48), alpha);
        }
    """

    const val RING_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPosition; // unit ring (cos, 0, sin)
        layout(location = 1) in float aRadialT; // 0..1 from inner to outer radius

        uniform mat4 uModelMatrix;
        uniform mat4 uViewProjMatrix;
        uniform vec3 uCamRelativePos;
        uniform float uRingInner;
        uniform float uRingOuter;

        out float vRadialT;
        out vec3 vLocalWorldPos;
        out vec3 vFragFromCam;

        void main() {
            float r = mix(uRingInner, uRingOuter, aRadialT);
            vec3 scaledPos = vec3(aPosition.x * r, 0.0, aPosition.z * r);
            vec4 worldPos = uModelMatrix * vec4(scaledPos, 1.0);
            vLocalWorldPos = worldPos.xyz;
            vRadialT = aRadialT;
            vFragFromCam = uCamRelativePos + worldPos.xyz;
            gl_Position = uViewProjMatrix * vec4(vFragFromCam, 1.0);
        }
    """

    const val RING_FRAG = """#version 300 es
        precision highp float;
        in float vRadialT;
        in vec3 vLocalWorldPos;
        in vec3 vFragFromCam;

        uniform mediump vec3 uRingColor;
        uniform vec3 uSunDir;
        uniform float uPlanetRadiusRender;
        uniform mediump float uRingOpacity;
        uniform sampler2D uPlanetRingsTex;
        uniform float uHasRingTex;

        out vec4 fragColor;

        void main() {
            float t = vRadialT;

            mediump float cRing = smoothstep(0.0, 0.25, t);
            mediump float macroZones = mix(0.24, 1.0, cRing) * (0.80 + 0.20 * cos(t * 17.5));
            mediump float packet = 0.65 + 0.35 * sin(t * 29.0);
            mediump float ringlets = 0.56
                + 0.16 * sin(t * 62.0)
                + 0.15 * sin(t * 190.0 + cos(t * 27.0) * 1.6) * packet
                + 0.11 * sin(t * 460.0);

            mediump float cassini = 1.0 - smoothstep(0.0, 0.042, abs(t - 0.625));
            mediump float encke = 1.0 - smoothstep(0.0, 0.012, abs(t - 0.875));
            mediump float maxwell = 1.0 - smoothstep(0.0, 0.009, abs(t - 0.185));
            mediump float fDist = (t - 0.968) * 68.0;
            mediump float fRing = exp(-(fDist * fDist)) * 0.45;
            mediump float edgeFade = smoothstep(0.0, 0.055, t) * (1.0 - smoothstep(0.91, 0.995, t));

            mediump float procDensity = (macroZones * ringlets * edgeFade + fRing) * (1.0 - cassini * 0.95) * (1.0 - encke * 0.82) * (1.0 - maxwell * 0.72);
            mediump float warmthMix = sin(t * 25.0 + cos(t * 80.0) * 0.6) * 0.5 + 0.5;
            mediump float scatterWeight = 0.40;

            if (uHasRingTex > 0.5) {
                float azim = fract(atan(vLocalWorldPos.z, vLocalWorldPos.x) * 0.15915494);
                vec4 rt = texture(uPlanetRingsTex, vec2(clamp(t, 0.001, 0.999), azim));
                procDensity = mix(procDensity, rt.a, 0.62);
                warmthMix = mix(warmthMix, rt.g, 0.65);
                scatterWeight = mix(0.32, 0.65, rt.b);
            }

            mediump float density = clamp(procDensity * uRingOpacity, 0.0, 0.95);
            if (density < 0.008) discard;

            vec3 L = normalize(uSunDir);
            float proj = dot(vLocalWorldPos, L);
            mediump float shadow = 1.0;
            if (proj < 0.0) {
                vec3 perp = vLocalWorldPos - L * proj;
                float distToAxis = length(perp);
                float penumbra = max(uPlanetRadiusRender * 0.022, (-proj) * 0.012);
                shadow = smoothstep(uPlanetRadiusRender * 0.98 - penumbra * 0.35, uPlanetRadiusRender * 1.005 + penumbra, distToAxis);
            }

            vec3 viewDir = normalize(vFragFromCam);
            mediump float forwardScatter = pow(max(dot(viewDir, L), 0.0001), 4.0) * scatterWeight;

            mediump vec3 warmIce = uRingColor * vec3(1.07, 1.01, 0.93);
            mediump vec3 coolIce = uRingColor * vec3(0.82, 0.89, 1.04);
            mediump vec3 tint = mix(coolIce, warmIce, warmthMix);
            mediump float lit = 0.04 + 0.96 * shadow * (1.0 + forwardScatter);

            fragColor = vec4(tint * lit, density);
        }
    """

    const val BLACKHOLE_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPosition;
        layout(location = 1) in vec3 aNormal;

        uniform mat4 uModelMatrix;
        uniform mat4 uViewProjMatrix;
        uniform vec3 uCamRelativePos;
        uniform float uBoundFactor;

        out vec3 vFragOffsetRs;
        out vec3 vFragFromCam;

        void main() {
            vec4 worldPos = uModelMatrix * vec4(aPosition, 1.0);
            vec3 fragCam = uCamRelativePos + worldPos.xyz;
            vFragOffsetRs = normalize(aPosition) * uBoundFactor;
            vFragFromCam = fragCam;
            gl_Position = uViewProjMatrix * vec4(fragCam, 1.0);
        }
    """

    const val BLACKHOLE_FRAG = """#version 300 es
        precision highp float;
        in vec3 vFragOffsetRs;
        in vec3 vFragFromCam;

        uniform float uTime;
        uniform float uRsRender;
        uniform float uBoundFactor;
        uniform vec3 uPrimaryColor;
        uniform vec3 uSecondaryColor;
        uniform vec3 uDiskNormal;
        uniform vec3 uDiskRight;
        uniform vec3 uDiskFwd;
        uniform mat4 uViewProjMatrix;
        uniform sampler2D uBgTex;
        uniform sampler2D uLensingLut;
        uniform float uHasBgTex;
        uniform float uHasLensingLut;
        uniform float uCamDistRs;
        uniform int uSteps;
        uniform int uDopplerEnabled;
        uniform int uVariant; // 0=QUIET_DARK, 1=BRIGHT_DISK, 2=SUPERMASSIVE_EHT, 3=QUASAR_JET

        out vec4 fragColor;

        $NOISE_GLSL

        vec3 sampleAccretionPlasma(vec3 pHit, float diskR, vec3 rayVel) {
            float outerR = (uVariant == 3) ? 8.6 : 8.2;
            float radialNorm = clamp((diskR - 2.15) / (outerR - 2.15), 0.0, 1.0);
            float innerMask = smoothstep(2.08, 2.52, diskR);
            float outerMask = 1.0 - smoothstep(5.4, outerR, diskR);
            float radialProfile = innerMask * outerMask;
            if (radialProfile < 0.005) return vec3(0.0);

            float px = dot(pHit, uDiskRight);
            float pz = dot(pHit, uDiskFwd);
            float phi = atan(pz, px);
            float spinRate = (uVariant == 2) ? 5.2 : 6.4;
            float keplerOmega = spinRate / pow(max(diskR, 1.2), 1.35) - uTime * 0.72;
            float shearAngle = phi + keplerOmega;
            vec3 cylCoord = vec3(cos(shearAngle) * 2.6, sin(shearAngle) * 2.6, diskR * 1.9 - uTime * 0.12);

            float filament = (uSteps >= 28)
                ? (0.55 + 0.45 * fbm2(cylCoord))
                : (0.55 + 0.45 * snoise(cylCoord));
            float rings = 0.72 + 0.28 * sin(diskR * 13.5 + filament * 3.8);
            float hotInner = exp(-(diskR - 2.25) * 1.15);

            vec3 orbVel = normalize(cross(uDiskNormal, pHit));
            float dopplerDot = dot(orbVel, -rayVel);
            float dopplerAmp = (uVariant == 2) ? 0.78 : 0.64;
            float doppler = (uDopplerEnabled > 0)
                ? clamp(1.0 + dopplerDot * dopplerAmp, 0.32, 2.25)
                : 1.0;

            vec3 innerCol = mix(uPrimaryColor, vec3(1.0, 0.97, 0.90), clamp(hotInner * 0.88, 0.0, 1.0));
            vec3 coolOuter = mix(uPrimaryColor * 0.72, vec3(0.75, 0.22, 0.08), radialNorm);
            vec3 baseCol = mix(innerCol, coolOuter, smoothstep(0.0, 0.85, radialNorm));
            if (uDopplerEnabled > 0) {
                baseCol = mix(baseCol, uSecondaryColor * 1.22, clamp((doppler - 1.05) * 0.80, 0.0, 0.72));
            }

            float variantGain = (uVariant == 0) ? 0.08 : (uVariant == 2) ? 1.32 : (uVariant == 3) ? 1.55 : 1.18;
            float brightness = radialProfile * filament * rings * doppler * (1.15 + hotInner * 1.55) * variantGain;
            return baseCol * brightness;
        }

        vec3 sampleRelativisticJet(vec3 pos) {
            if (uVariant != 3) return vec3(0.0);
            float h = dot(pos, uDiskNormal);
            float absH = abs(h);
            if (absH < 1.35 || absH > uBoundFactor) return vec3(0.0);
            vec3 radialVec = pos - uDiskNormal * h;
            float rPerp = length(radialVec);
            float jetRadius = 0.16 + absH * 0.085;
            if (rPerp > jetRadius * 2.2) return vec3(0.0);
            float coreBeam = exp(-(rPerp * rPerp) / max(jetRadius * jetRadius, 0.01));
            float axialFade = smoothstep(1.35, 2.2, absH) * (1.0 - smoothstep(uBoundFactor * 0.58, uBoundFactor, absH));
            float knot = 0.65 + 0.35 * sin(absH * 5.2 - uTime * 3.4);
            float turb = 0.6 + 0.4 * snoise(pos * 1.8 - uDiskNormal * sign(h) * uTime * 1.8);
            vec3 jetTint = mix(uSecondaryColor * 1.35, vec3(0.76, 0.90, 1.0), coreBeam * 0.65);
            return jetTint * coreBeam * axialFade * knot * turb * 0.82;
        }

        void main() {
            vec3 rayDir = normalize(vFragFromCam);
            float b = dot(vFragOffsetRs, rayDir);
            if (b <= 0.0) discard;

            float impactRs = length(vFragOffsetRs - rayDir * b);
            if (impactRs > uBoundFactor - 0.22) {
                if (uHasBgTex <= 0.5) discard;
                vec4 unlensedClip = uViewProjMatrix * vec4(rayDir * 100.0, 1.0);
                vec2 unlensedUv = clamp((unlensedClip.xy / max(unlensedClip.w, 0.001)) * 0.5 + 0.5, vec2(0.002), vec2(0.998));
                fragColor = vec4(texture(uBgTex, unlensedUv).rgb, 1.0);
                return;
            }

            float dToBackRs = length(vFragFromCam) / max(uRsRender, 1e-6);
            float tStart = max(-2.0 * b, -dToBackRs);
            vec3 pos = vFragOffsetRs + rayDir * tStart;
            vec3 vel = rayDir;

            float stepScale = 36.0 / float(max(uSteps, 12));

            vec3 accumCol = vec3(0.0);
            float transmittance = 1.0;
            float minR = length(pos);
            bool captured = false;

            for (int i = 0; i < 48; i++) {
                if (i >= uSteps) break;
                float r2 = dot(pos, pos);
                float r = sqrt(r2);
                minR = min(minR, r);

                if (r <= 1.02) {
                    captured = true;
                    break;
                }
                if (r > uBoundFactor + 0.35 && i > 2) {
                    break;
                }

                float dt = clamp(0.115 * r * stepScale, 0.045, 0.72 * stepScale);
                vec3 hVec = cross(pos, vel);
                float h2 = dot(hVec, hVec);
                vec3 acc = -1.5 * h2 * pos / max(r2 * r2 * r, 0.05);

                vec3 prevPos = pos;
                float prevY = dot(prevPos, uDiskNormal);

                vel = normalize(vel + acc * dt);
                pos += vel * dt;
                float currY = dot(pos, uDiskNormal);

                if (uVariant != 0) {
                    if (prevY * currY <= 0.0) {
                        float frac = abs(prevY) / max(abs(prevY) + abs(currY), 1e-5);
                        vec3 pHit = mix(prevPos, pos, frac);
                        float diskR = length(pHit - uDiskNormal * dot(pHit, uDiskNormal));
                        if (diskR > 2.08 && diskR < 8.60) {
                            vec3 plasmaCol = sampleAccretionPlasma(pHit, diskR, vel);
                            float diskOpacity = clamp(
                                smoothstep(2.08, 2.52, diskR) * (1.0 - smoothstep(5.8, 8.6, diskR)) * 0.86,
                                0.0,
                                0.90
                            );
                            accumCol += transmittance * plasmaCol * diskOpacity;
                            transmittance *= (1.0 - diskOpacity);
                        }
                    } else if (abs(currY) < 0.16) {
                        float diskR = length(pos - uDiskNormal * currY);
                        if (diskR > 2.15 && diskR < 8.4) {
                            float slab = exp(-(currY * currY) * 110.0) * 0.24;
                            vec3 plasmaCol = sampleAccretionPlasma(pos, diskR, vel);
                            accumCol += transmittance * plasmaCol * slab;
                            transmittance *= (1.0 - slab * 0.7);
                        }
                    }
                }

                if (uVariant == 3) {
                    vec3 jetGlow = sampleRelativisticJet(pos);
                    accumCol += transmittance * jetGlow * dt;
                }
            }

            float einsteinGain = 1.0;
            if (uHasLensingLut > 0.5) {
                float uLut = pow(clamp((impactRs - 0.95) / 8.05, 0.0, 1.0), 0.606);
                float vLut = sqrt(clamp((uCamDistRs - 3.0) / 57.0, 0.0, 1.0));
                vec4 lutSample = texture(uLensingLut, vec2(uLut, vLut));
                einsteinGain = clamp(lutSample.a, 1.0, 3.2);
                minR = mix(minR, lutSample.b, 0.22);
            }

            vec3 bgCol = vec3(0.0);
            float outAlpha = 1.0;
            if (!captured) {
                if (uHasBgTex > 0.5) {
                    vec4 lensedClip = uViewProjMatrix * vec4(vel * 100.0, 1.0);
                    vec4 unlensedClip = uViewProjMatrix * vec4(rayDir * 100.0, 1.0);
                    vec2 unlensedUv = (unlensedClip.xy / max(unlensedClip.w, 0.001)) * 0.5 + 0.5;
                    if (lensedClip.w > 0.05) {
                        vec2 lensedUv = (lensedClip.xy / lensedClip.w) * 0.5 + 0.5;
                        float edgeFade = smoothstep(uBoundFactor * 0.98, uBoundFactor * 0.62, impactRs);
                        vec2 uv = clamp(mix(unlensedUv, lensedUv, edgeFade), vec2(0.002), vec2(0.998));
                        float einsteinBoost = mix(1.0, einsteinGain, edgeFade);
                        bgCol = texture(uBgTex, uv).rgb * einsteinBoost;
                    }
                }
                float ringGain = (uVariant == 0) ? 0.55 : (uVariant == 2) ? 2.15 : 1.75;
                float photonRing = exp(-abs(minR - 1.52) * 15.0) * ringGain;
                vec3 photonCol = (uVariant == 0) ? vec3(0.82, 0.88, 1.0) : vec3(1.0, 0.92, 0.78);
                accumCol += transmittance * photonCol * photonRing;
                if (uHasBgTex <= 0.5) {
                    outAlpha = clamp((1.0 - transmittance) + photonRing, 0.0, 1.0);
                }
            } else {
                float innerRim = exp(-abs(minR - 1.45) * 22.0) * ((uVariant == 0) ? 0.16 : 0.45);
                accumCol += transmittance * vec3(1.0, 0.85, 0.65) * innerRim;
            }

            vec3 finalCol = accumCol + bgCol * transmittance;
            fragColor = vec4(finalCol, outAlpha);
        }
    """

    const val STAR_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPosition;
        layout(location = 1) in vec3 aColor;
        layout(location = 2) in float aSize;

        uniform mat4 uViewProjMatrix;
        uniform float uPixelScale;
        uniform float uStarBrightness;

        out vec3 vColor;
        out float vSize;
        out float vFlux;

        void main() {
            // Subtle natural saturation preservation while avoiding harsh neon primaries
            vColor = mix(vec3(1.0), aColor, 0.78);
            vSize = aSize;
            float rawPt = aSize * uPixelScale;
            // Clamp point size >= 1.8px to prevent sub-pixel shimmer/flicker, and encode faintness in vFlux
            float pt = clamp(rawPt, 1.8, 22.0);
            float faintAtten = clamp(aSize / 2.2, 0.18, 1.35);
            vFlux = faintAtten * uStarBrightness;
            gl_Position = uViewProjMatrix * vec4(aPosition, 1.0);
            gl_PointSize = pt;
        }
    """

    const val STAR_FRAG = """#version 300 es
        precision highp float;
        in vec3 vColor;
        in float vSize;
        in float vFlux;

        uniform float uBloomEnabled;
        out vec4 fragColor;

        void main() {
            vec2 c = gl_PointCoord - vec2(0.5);
            float d = length(c) * 2.0;
            if (d > 1.0) discard;

            float core = exp(-d * d * 8.5);
            float halo = (uBloomEnabled > 0.5 && vSize > 2.2) ? exp(-d * 3.8) * 0.28 : 0.0;
            // Restrained 4-point optical diffraction spikes only on brightest navigational/catalog stars
            float spike = (vSize > 3.9 && uBloomEnabled > 0.5)
                ? (exp(-abs(c.x) * 34.0) + exp(-abs(c.y) * 34.0)) * (1.0 - d) * 0.24
                : 0.0;

            float intensity = (core + halo + spike) * vFlux;
            vec3 col = mix(vColor, vec3(1.0), core * 0.58);
            fragColor = vec4(col * intensity, clamp(intensity, 0.0, 1.0));
        }
    """

    const val STAR_STREAK_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec2 aQuad;       // x across [-1..1], y along [0=head..1=tail]
        layout(location = 1) in vec3 aStarPos;
        layout(location = 2) in vec3 aStarColor;
        layout(location = 3) in float aStarSize;

        uniform mat4 uViewProjMatrix;
        uniform vec3 uWorldVelDir;
        uniform float uStreakAmount; // 0 = stationary Airy PSF, 1 = deep warp streak
        uniform vec2 uViewportSize;
        uniform float uPixelScale;
        uniform float uStarBrightness;

        out vec2 vUv;
        out vec3 vColor;
        out float vSize;
        out float vFlux;
        out float vStretch;

        void main() {
            vUv = aQuad;
            vColor = mix(vec3(1.0), aStarColor, 0.78);
            vSize = aStarSize;
            float faintAtten = clamp(aStarSize / 2.15, 0.22, 1.45);
            vFlux = faintAtten * uStarBrightness;

            vec4 clipHead = uViewProjMatrix * vec4(aStarPos, 1.0);
            if (clipHead.w <= 0.005) {
                gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
                vStretch = 0.0;
                return;
            }

            float skyR = max(length(aStarPos), 1e-4);
            vec3 starDir = aStarPos / skyR;
            vec3 tangVel = uWorldVelDir - starDir * dot(uWorldVelDir, starDir);
            float sinAng = length(tangVel);
            float maxAngle = uStreakAmount * 0.34;
            vec3 tailDir = (sinAng > 1e-4)
                ? normalize(starDir + normalize(tangVel) * (maxAngle * (0.25 + 0.75 * sinAng)))
                : starDir;

            vec4 clipTail = uViewProjMatrix * vec4(tailDir * skyR, 1.0);
            if (clipTail.w <= 0.05) {
                clipTail = mix(clipHead, clipTail, 0.2);
                if (clipTail.w <= 0.05) clipTail = clipHead;
            }

            vec2 ndcHead = clipHead.xy / clipHead.w;
            vec2 ndcTail = clipTail.xy / clipTail.w;
            vec2 pxHead = (ndcHead * 0.5 + 0.5) * uViewportSize;
            vec2 pxTail = (ndcTail * 0.5 + 0.5) * uViewportSize;
            vec2 pxDelta = pxTail - pxHead;
            float lenPx = length(pxDelta);

            float baseDiamPx = clamp(aStarSize * uPixelScale * 1.95, 3.2, 28.0);
            float stretchBlend = smoothstep(0.02, 0.16, uStreakAmount) * smoothstep(2.0, 10.0, lenPx);
            vStretch = stretchBlend;

            float halfWidthPx = baseDiamPx * mix(0.50, 0.22, stretchBlend);
            vec2 dirAlong = (lenPx > 0.5) ? (pxDelta / lenPx) : vec2(0.0, 1.0);
            vec2 dirAcross = vec2(-dirAlong.y, dirAlong.x);

            float alongStart = mix(-0.5 * baseDiamPx, -halfWidthPx, stretchBlend);
            float alongSpan = mix(baseDiamPx, lenPx + halfWidthPx * 2.0, stretchBlend);

            vec2 finalPx = pxHead
                + dirAcross * (aQuad.x * halfWidthPx)
                + dirAlong * (alongStart + aQuad.y * alongSpan);
            vec2 finalNdc = (finalPx / max(uViewportSize, vec2(1.0))) * 2.0 - 1.0;

            gl_Position = vec4(finalNdc * clipHead.w, clipHead.z, clipHead.w);
        }
    """

    const val STAR_STREAK_FRAG = """#version 300 es
        precision highp float;
        in vec2 vUv;
        in vec3 vColor;
        in float vSize;
        in float vFlux;
        in float vStretch;

        uniform sampler2D uStarCoronaTex;
        uniform float uHasStarTex;
        uniform float uBloomEnabled;

        out vec4 fragColor;

        void main() {
            if (vStretch < 0.20) {
                vec2 texUv = vec2(vUv.x * 0.5 + 0.5, vUv.y);
                vec2 c = texUv - vec2(0.5);
                float d = length(c) * 2.0;
                if (d > 1.0) discard;

                float core = exp(-d * d * 9.0);
                float halo = exp(-d * 3.8) * 0.26;
                float spike = 0.0;
                if (uHasStarTex > 0.5) {
                    vec4 psf = texture(uStarCoronaTex, texUv);
                    core = mix(core, psf.g, 0.62);
                    halo = psf.r * 0.34;
                    if (vSize > 3.7 && uBloomEnabled > 0.5) {
                        spike = psf.b * 0.38;
                    }
                } else if (vSize > 3.7 && uBloomEnabled > 0.5) {
                    spike = (exp(-abs(c.x) * 32.0) + exp(-abs(c.y) * 32.0)) * (1.0 - d) * 0.24;
                }
                float hdrGain = (vSize > 3.6 && uBloomEnabled > 0.5) ? 1.55 : 1.05;
                float intensity = (core + halo + spike) * vFlux * hdrGain;
                vec3 col = mix(vColor, vec3(1.0), core * 0.60);
                fragColor = vec4(col * intensity, clamp(intensity, 0.0, 1.0));
            } else {
                float across = abs(vUv.x);
                float along = clamp(vUv.y, 0.0, 1.0);
                float coreLine = exp(-across * across * 7.5);
                float tailFade = pow(1.0 - along, 1.35) * smoothstep(0.0, 0.05, along + 0.03);
                float headHotspot = exp(-along * along * 28.0 - across * across * 9.0) * 0.75;
                float hdrBoost = mix(1.05, 1.85, clamp(vSize / 5.0, 0.0, 1.0));
                float intensity = (coreLine * tailFade + headHotspot) * vFlux * hdrBoost;
                if (intensity < 0.005) discard;
                vec3 col = mix(vColor, vec3(0.82, 0.94, 1.0), headHotspot * 0.55);
                fragColor = vec4(col * intensity, clamp(intensity, 0.0, 1.0));
            }
        }
    """

    const val DEEP_SKY_VOL_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPosition;
        layout(location = 1) in vec3 aNormal;

        uniform mat4 uModelMatrix;
        uniform mat4 uViewProjMatrix;
        uniform vec3 uCamRelativePos;
        uniform float uRenderRadius;

        out vec3 vLocalExit;
        out vec3 vLocalCamPos;

        void main() {
            vec4 worldPos = uModelMatrix * vec4(aPosition, 1.0);
            vec3 fragCam = uCamRelativePos + worldPos.xyz;
            float scaleEst = max(uRenderRadius, 1e-6);
            mat3 rotOnly = mat3(uModelMatrix) / scaleEst;
            vLocalExit = normalize(aPosition);
            vLocalCamPos = transpose(rotOnly) * (-uCamRelativePos / scaleEst);
            gl_Position = uViewProjMatrix * vec4(fragCam, 1.0);
        }
    """

    const val DEEP_SKY_VOL_FRAG = """#version 300 es
        precision highp float;
        in vec3 vLocalExit;
        in vec3 vLocalCamPos;

        uniform int uDeepStyle; // 0=Spiral, 1=Barred, 2=Elliptical, 3=Irregular, 4=Emission/Reflection Neb, 5=Planetary Neb, 6=Supernova
        uniform int uVolSteps;
        uniform int uVolDetail; // 1=Fast 1-octave, 2=2-octave, 3=High
        uniform float uScreenCoverage;
        uniform float uSeed;
        uniform float uArmCount;
        uniform float uHasDustRing;
        uniform float uAlpha;
        uniform mediump vec3 uPrimaryColor;
        uniform mediump vec3 uSecondaryColor;
        uniform sampler2D uGalSpiralTex;
        uniform sampler2D uGalEllTex;
        uniform sampler2D uNebulaTex;
        uniform float uHasDeepTex;

        out vec4 fragColor;

        $NOISE_GLSL

        void main() {
            vec3 rayDir = normalize(vLocalExit - vLocalCamPos);
            float b = dot(vLocalExit, rayDir);
            if (b <= 0.0) discard;

            float dToExit = length(vLocalExit - vLocalCamPos);
            float tSpan = min(2.0 * b, dToExit);
            float stepsF = float(max(uVolSteps, 8));
            float dt = tSpan / stepsF;
            float dither = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453);
            vec3 pStart = vLocalExit - rayDir * max(tSpan - dither * dt * 0.85, 0.001);
            vec3 stepVec = rayDir * dt;
            vec3 sOff = vec3(uSeed * 0.43, uSeed * 0.91, uSeed * 0.27);
            bool useMultiOctave = (uVolDetail >= 2) && !(uScreenCoverage > 0.72 && uVolDetail < 3);

            vec3 accumRgb = vec3(0.0);
            float transmittance = 1.0;

            for (int i = 0; i < 28; i++) {
                if (i >= uVolSteps) break;
                vec3 p = pStart + stepVec * (float(i) + 0.5);
                float r2 = dot(p, p);
                if (r2 > 0.99) continue;

                float camFade = smoothstep(0.03, 0.22, length(p - vLocalCamPos));
                if (camFade < 0.01) continue;

                mediump vec3 emitCol = vec3(0.0);
                mediump float emitDens = 0.0;
                mediump float dustDens = 0.0;

                if (uDeepStyle == 0 || uDeepStyle == 1) {
                    if (abs(p.y) > 0.26 && r2 > 0.14) continue;
                    float rCyl = length(p.xz);
                    float rBulge = length(vec3(p.x, p.y * 1.95, p.z));
                    float bulge = exp(-rBulge * 7.0) * 1.55;

                    float diskThick = mix(0.052, 0.025, smoothstep(0.1, 0.8, rCyl));
                    float diskEnv = exp(-abs(p.y) / diskThick) * exp(-rCyl * 1.80) * (1.0 - smoothstep(0.72, 0.98, rCyl));

                    float phi = atan(p.z, p.x);
                    float twist = 3.20 * log(rCyl + 0.09);
                    float spiralPhase = uArmCount * (phi - twist) + snoise(p * 3.1 + sOff) * 0.88;
                    float armWave = pow(0.5 + 0.5 * cos(spiralPhase), 2.5);

                    float bar = 0.0;
                    if (uDeepStyle == 1) {
                        float barDist = length(vec3(p.x * 0.55, p.y * 2.2, p.z * 2.6));
                        bar = exp(-barDist * 7.5) * 0.95;
                    }

                    float clumping = useMultiOctave
                        ? (0.55 + 0.45 * fbm2(p * 5.8 + sOff))
                        : (0.55 + 0.45 * snoise(p * 5.8 + sOff));
                    float h2Knots = smoothstep(0.62, 0.90, armWave * clumping) * smoothstep(0.16, 0.44, rCyl);

                    float dustLanePhase = pow(0.5 + 0.5 * cos(spiralPhase + 0.62), 3.0);
                    float dustNoise = smoothstep(-0.22, 0.42, snoise(p * 7.4 + sOff * 1.4));
                    dustDens = exp(-abs(p.y) / 0.017) * (1.0 - smoothstep(0.66, 0.96, rCyl))
                        * (dustLanePhase * 0.92 + 0.16) * dustNoise * 4.4;

                    if (uHasDeepTex > 0.5) {
                        float rotSeed = uSeed * 0.017;
                        float ca = cos(rotSeed);
                        float sa = sin(rotSeed);
                        vec2 diskUv = vec2(p.x * ca - p.z * sa, p.x * sa + p.z * ca) * 0.5 + 0.5;
                        vec4 gTex = texture(uGalSpiralTex, clamp(diskUv, vec2(0.01), vec2(0.99)));
                        armWave = mix(armWave, gTex.r, 0.45);
                        dustDens += exp(-abs(p.y) / 0.019) * gTex.g * 2.4;
                        h2Knots = max(h2Knots, gTex.b * 0.85);
                    }

                    emitDens = (bulge + bar + diskEnv * (0.24 + armWave * 1.28) * clumping) * 1.75;
                    vec3 bulgeTint = vec3(1.0, 0.85, 0.60);
                    vec3 youngBlue = mix(vec3(0.48, 0.72, 1.0), uPrimaryColor, 0.55);
                    vec3 armTint = mix(uSecondaryColor, youngBlue, smoothstep(0.14, 0.68, rCyl));
                    vec3 h2Tint = vec3(1.0, 0.34, 0.66);
                    emitCol = mix(armTint, bulgeTint, clamp(bulge * 1.25 + bar * 0.75, 0.0, 1.0));
                    emitCol = mix(emitCol, h2Tint, clamp(h2Knots * 0.84, 0.0, 0.84));
                } else if (uDeepStyle == 2) {
                    float rEll = length(vec3(p.x, p.y * 1.35, p.z));
                    float spheroid = exp(-sqrt(max(rEll, 0.0)) * 4.0) * 1.42 * (1.0 - smoothstep(0.68, 0.98, rEll));
                    if (uHasDeepTex > 0.5) {
                        vec4 eTex = texture(uGalEllTex, clamp(p.xz * 0.5 + 0.5, vec2(0.01), vec2(0.99)));
                        spheroid = mix(spheroid, eTex.r * 1.45, 0.35);
                    }
                    emitDens = spheroid;
                    emitCol = mix(uSecondaryColor, uPrimaryColor, exp(-rEll * 3.0));
                    if (uHasDustRing > 0.5) {
                        float rCyl = length(p.xz);
                        float ringBand = exp(-pow((rCyl - 0.64) * 7.5, 2.0)) * exp(-abs(p.y) / 0.020);
                        dustDens = ringBand * (0.65 + 0.35 * snoise(p * 9.0)) * 5.6;
                    }
                } else if (uDeepStyle == 3) {
                    float r = sqrt(r2);
                    float n = useMultiOctave ? fbm2(p * 3.6 + sOff) : snoise(p * 3.6 + sOff);
                    float env = (1.0 - smoothstep(0.42, 0.95, r));
                    float texIrreg = (uHasDeepTex > 0.5) ? texture(uGalEllTex, clamp(p.xz * 0.5 + 0.5, vec2(0.01), vec2(0.99))).g : 0.5;
                    emitDens = smoothstep(-0.08, 0.45, n + (texIrreg - 0.5) * 0.25) * env * 1.32;
                    dustDens = smoothstep(0.26, 0.60, snoise(p * 6.5 - sOff)) * env * 1.65;
                    emitCol = mix(uPrimaryColor, uSecondaryColor, smoothstep(0.1, 0.6, n));
                } else if (uDeepStyle == 5) {
                    float r = sqrt(r2);
                    float shell = exp(-pow((r - 0.54) * 7.2, 2.0));
                    float polarLobe = exp(-pow((length(vec3(p.x * 1.4, p.y * 0.75, p.z * 1.4)) - 0.58) * 6.0, 2.0)) * 0.65;
                    float fil = 0.6 + 0.4 * snoise(p * 6.5 + sOff);
                    if (uHasDeepTex > 0.5) {
                        vec4 nTex = texture(uNebulaTex, fract(p.xy * 0.48 + 0.5));
                        fil = mix(fil, 0.45 + nTex.g * 0.75, 0.45);
                    }
                    emitDens = (shell + polarLobe) * fil * 1.58 + exp(-r * 8.5) * 0.78;
                    emitCol = mix(uPrimaryColor, uSecondaryColor, smoothstep(0.42, 0.70, r));
                } else if (uDeepStyle == 6) {
                    float r = sqrt(r2);
                    float shell = exp(-pow((r - 0.62) * 5.2, 2.0));
                    float fil = pow(1.0 - abs(snoise(p * 5.2 + sOff)), 2.5);
                    if (uHasDeepTex > 0.5) {
                        vec4 nTex = texture(uNebulaTex, fract((p.xy + p.yz * 0.4) * 0.5 + 0.5));
                        fil = max(fil, nTex.g * 0.92);
                    }
                    emitDens = shell * (0.25 + fil * 1.95) * (1.0 - smoothstep(0.75, 0.98, r));
                    emitCol = mix(uSecondaryColor, uPrimaryColor, fil);
                } else {
                    float r = sqrt(r2);
                    float env = 1.0 - smoothstep(0.42, 0.98, r);
                    vec3 warp = vec3(
                        snoise(p * 2.1 + sOff),
                        snoise(p * 2.1 + sOff + vec3(4.2)),
                        snoise(p * 2.1 + sOff + vec3(8.5))
                    );
                    float gas = useMultiOctave
                        ? fbm2(p * 2.9 + warp * 0.75 + sOff)
                        : snoise(p * 2.9 + warp * 0.75 + sOff);
                    float texEmission = 0.0;
                    float texDust = 0.0;
                    if (uHasDeepTex > 0.5) {
                        vec4 nTex = texture(uNebulaTex, fract((p.xy + p.zx * 0.5) * 0.45 + 0.5));
                        texEmission = (nTex.r - 0.4) * 0.45;
                        texDust = nTex.b * 1.15;
                    }
                    float coreIllum = exp(-r * 2.4) * 0.85 + 0.35;
                    emitDens = smoothstep(-0.14, 0.42, gas + texEmission) * env * coreIllum * 1.50;
                    float dustPillars = smoothstep(0.18, 0.54, snoise(p * 4.6 - warp * 0.45 + vec3(3.1)));
                    dustDens = (dustPillars * 2.4 + texDust) * env;
                    emitCol = mix(uSecondaryColor, uPrimaryColor, smoothstep(-0.1, 0.45, gas));
                }

                float totalExt = (emitDens * 0.28 + dustDens) * dt * camFade;
                accumRgb += transmittance * emitCol * emitDens * dt * camFade * uAlpha;
                transmittance *= exp(-totalExt);
                if (transmittance < 0.03) break;
            }

            float outAlpha = clamp(1.0 - transmittance, 0.0, 0.94);
            if (outAlpha < 0.004 && dot(accumRgb, vec3(1.0)) < 0.004) discard;
            fragColor = vec4(accumRgb, outAlpha);
        }
    """

    const val GALAXY_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPosition;
        layout(location = 1) in vec3 aColor;
        layout(location = 2) in float aSize;
        layout(location = 3) in float aKind;

        uniform mat4 uModelMatrix;
        uniform mat4 uViewProjMatrix;
        uniform vec3 uCamRelativePos;
        uniform float uPointScale;
        uniform float uMaxPointPx;

        out vec3 vColor;
        out float vKind;

        void main() {
            vColor = aColor;
            vKind = aKind;
            vec4 worldPos = uModelMatrix * vec4(aPosition, 1.0);
            vec3 camPos = uCamRelativePos + worldPos.xyz;
            vec4 clip = uViewProjMatrix * vec4(camPos, 1.0);
            gl_Position = clip;
            float dist = max(length(camPos), 0.1);
            gl_PointSize = clamp((aSize * uPointScale) / dist, 1.6, max(uMaxPointPx, 4.0));
        }
    """

    const val GALAXY_FRAG = """#version 300 es
        precision highp float;
        in vec3 vColor;
        in float vKind;
        uniform float uAlpha;
        out vec4 fragColor;

        void main() {
            vec2 c = gl_PointCoord - vec2(0.5);
            float d2 = dot(c, c) * 4.0;
            if (d2 > 1.0) discard;

            if (vKind > 0.5 && vKind < 1.5) {
                float core = exp(-d2 * 10.5);
                float halo = exp(-d2 * 2.8) * 0.30;
                vec3 col = mix(vColor, vec3(1.0), core * 0.55);
                float intensity = (core + halo) * uAlpha;
                fragColor = vec4(col * intensity, clamp(intensity, 0.0, 1.0));
            } else {
                float puff = exp(-d2 * 2.6) * (0.76 + 0.24 * cos(c.x * 7.0 + c.y * 5.0));
                fragColor = vec4(vColor * puff * 0.45, puff * uAlpha * 0.45);
            }
        }
    """

    const val GALAXY_INST_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec2 aQuad;
        layout(location = 1) in vec3 aLocalPos;
        layout(location = 2) in vec3 aColor;
        layout(location = 3) in float aScale;
        layout(location = 4) in float aKind;

        uniform mat4 uModelMatrix;
        uniform mat4 uViewProjMatrix;
        uniform vec3 uCamRelativePos;
        uniform float uRenderRadius;
        uniform vec3 uCamRight;
        uniform vec3 uCamUp;

        out vec2 vUv;
        out vec3 vColor;
        out float vKind;

        void main() {
            vUv = aQuad * 0.5 + 0.5;
            vColor = aColor;
            vKind = aKind;
            vec4 worldPos = uModelMatrix * vec4(aLocalPos, 1.0);
            float billboardR = aScale * uRenderRadius;
            vec3 camPos = uCamRelativePos + worldPos.xyz
                + uCamRight * (aQuad.x * billboardR)
                + uCamUp * (aQuad.y * billboardR);
            gl_Position = uViewProjMatrix * vec4(camPos, 1.0);
        }
    """

    const val GALAXY_INST_FRAG = """#version 300 es
        precision highp float;
        in vec2 vUv;
        in vec3 vColor;
        in float vKind;

        uniform sampler2D uStarCoronaTex;
        uniform float uHasStarTex;
        uniform float uAlpha;

        out vec4 fragColor;

        void main() {
            vec2 c = vUv - vec2(0.5);
            float d2 = dot(c, c) * 4.0;
            if (d2 > 1.0) discard;

            float glow = exp(-d2 * 6.5);
            float halo = exp(-d2 * 2.4) * 0.42;
            if (uHasStarTex > 0.5) {
                vec4 psf = texture(uStarCoronaTex, vUv);
                glow = mix(glow, psf.g, 0.55);
                halo = mix(halo, psf.r * 0.55, 0.55);
            }
            float gain = (vKind > 1.5) ? 1.15 : 0.92;
            vec3 col = mix(vColor, vec3(1.0), glow * 0.45);
            float alpha = clamp((glow + halo) * uAlpha * gain, 0.0, 1.0);
            fragColor = vec4(col * alpha * 1.25, alpha);
        }
    """

    const val LINE_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPosition;
        uniform mat4 uViewProjMatrix;
        void main() {
            gl_Position = uViewProjMatrix * vec4(aPosition, 1.0);
        }
    """

    const val LINE_FRAG = """#version 300 es
        precision highp float;
        uniform vec4 uColor;
        out vec4 fragColor;
        void main() {
            fragColor = uColor;
        }
    """

    const val BLOOM_QUAD_VERT = """#version 300 es
        precision mediump float;
        layout(location = 0) in vec2 aQuad;
        out vec2 vUv;
        void main() {
            vUv = aQuad * 0.5 + 0.5;
            gl_Position = vec4(aQuad, 0.0, 1.0);
        }
    """

    const val BLOOM_BRIGHT_FRAG = """#version 300 es
        precision mediump float;
        in vec2 vUv;
        uniform sampler2D uSceneTex;
        out vec4 fragColor;
        void main() {
            vec3 col = texture(uSceneTex, vUv).rgb;
            float luma = dot(col, vec3(0.2126, 0.7152, 0.0722));
            float excess = max(luma - 0.86, 0.0);
            float knee = smoothstep(0.84, 1.05, luma);
            vec3 bloomOut = col * (knee + excess * 0.45);
            fragColor = vec4(bloomOut, 1.0);
        }
    """

    const val BLOOM_BLUR_FRAG = """#version 300 es
        precision mediump float;
        in vec2 vUv;
        uniform sampler2D uSourceTex;
        uniform vec2 uTexelStep;
        out vec4 fragColor;
        void main() {
            vec3 sum = texture(uSourceTex, vUv).rgb * 0.227027;
            sum += texture(uSourceTex, vUv + uTexelStep * 1.0).rgb * 0.1945946;
            sum += texture(uSourceTex, vUv - uTexelStep * 1.0).rgb * 0.1945946;
            sum += texture(uSourceTex, vUv + uTexelStep * 2.0).rgb * 0.1216216;
            sum += texture(uSourceTex, vUv - uTexelStep * 2.0).rgb * 0.1216216;
            sum += texture(uSourceTex, vUv + uTexelStep * 3.0).rgb * 0.054054;
            sum += texture(uSourceTex, vUv - uTexelStep * 3.0).rgb * 0.054054;
            sum += texture(uSourceTex, vUv + uTexelStep * 4.0).rgb * 0.016216;
            sum += texture(uSourceTex, vUv - uTexelStep * 4.0).rgb * 0.016216;
            fragColor = vec4(sum, 1.0);
        }
    """

    const val BLOOM_COMPOSITE_FRAG = """#version 300 es
        precision mediump float;
        in vec2 vUv;
        uniform sampler2D uSceneTex;
        uniform sampler2D uBloomTex;
        uniform float uBloomStrength;
        out vec4 fragColor;

        vec3 acesFilmicToneMap(vec3 x) {
            return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
        }

        void main() {
            vec3 sceneCol = texture(uSceneTex, vUv).rgb;
            vec3 bloomCol = (uBloomStrength > 0.001) ? texture(uBloomTex, vUv).rgb * uBloomStrength : vec3(0.0);
            vec3 combined = (sceneCol + bloomCol) * 1.06;
            vec3 mapped = acesFilmicToneMap(combined);
            fragColor = vec4(mapped, 1.0);
        }
    """
}

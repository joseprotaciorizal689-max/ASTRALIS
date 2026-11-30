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
    """

    private const val CLOUD_FIELD_GLSL = """
        float planetaryCloudDensity(vec3 p, float time, float seed, int detail, float camDistRatio) {
            vec3 sOff = vec3(seed * 0.37, seed * 0.71, seed * 0.19);
            float zonalShear = time * (0.0024 + 0.0014 * cos(p.y * 3.14159));
            float ca = cos(zonalShear);
            float sa = sin(zonalShear);
            vec3 pr = vec3(p.x * ca - p.z * sa, p.y, p.x * sa + p.z * ca) + sOff * 0.02;

            vec3 warp = vec3(
                snoise(pr * 2.1 + vec3(1.7, 4.3, 2.1)),
                snoise(pr * 2.1 + vec3(6.2, 1.1, 8.4)),
                snoise(pr * 2.1 + vec3(3.9, 7.5, 0.8))
            );
            vec3 pw = normalize(pr + warp * 0.25);

            // Equatorial ITCZ convergence belt & mid-latitude baroclinic storm tracks
            float itcz = exp(-p.y * p.y * 17.0) * 0.16;
            float sb = abs(p.y) - 0.54;
            float stormBelt = exp(-(sb * sb) * 18.0) * 0.13;
            float subtropicDry = exp(-((abs(p.y) - 0.30) * (abs(p.y) - 0.30)) * 22.0) * 0.07;

            float macro = (detail >= 2 && camDistRatio < 18.0) ? fbm2(pw * 2.65) : snoise(pw * 2.65) * 0.65;
            float fine = (detail >= 2 && camDistRatio < 12.0) ? snoise(pw * 8.4 + warp * 0.65) * 0.30 : 0.0;
            float wisps = (detail >= 3 && camDistRatio < 4.5) ? snoise(pw * 22.0 + warp * 0.9) * 0.16 : 0.0;

            float d = macro + fine + wisps + itcz + stormBelt - subtropicDry;
            return smoothstep(0.08, 0.54, d);
        }
    """

    const val PLANET_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPosition;
        layout(location = 1) in vec3 aNormal;

        uniform mat4 uModelMatrix;
        uniform mat4 uViewProjMatrix;
        uniform vec3 uCamRelativePos;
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
        uniform int uBodyIdentity; // 0=generic, 1=Earth, 2=Moon, 3=Mars, 4=Jupiter, 5=Saturn, 6=Uranus, 7=Neptune, 8=Pluto, 9=Europa, 10=Io, 11=Titan, 12=Mercury, 13=Venus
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
        uniform sampler2D uPlanetGeoTex;
        uniform float uHasTexAssets;
        uniform float uHasGeoTex;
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

        // Seam-free equirectangular lookup across +/-180 deg meridian using minimum derivative gradient
        vec4 sampleEquirectSeamFree(sampler2D tex, vec3 p) {
            float az = (abs(p.x) + abs(p.z) > 1e-5) ? atan(p.z, p.x) : 0.0;
            float u = fract(-az * 0.15915494 + 0.5);
            float v = clamp(0.5 - asin(clamp(p.y, -0.9995, 0.9995)) * 0.31830989, 0.001, 0.999);
            float uAlt = fract(u + 0.5);
            float duX = dFdx(u);
            float duAltX = dFdx(uAlt);
            float duY = dFdy(u);
            float duAltY = dFdy(uAlt);
            vec2 gradX = vec2((abs(duX) < abs(duAltX)) ? duX : duAltX, dFdx(v));
            vec2 gradY = vec2((abs(duY) < abs(duAltY)) ? duY : duAltY, dFdy(v));
            return textureGrad(tex, vec2(u, v), gradX, gradY);
        }

        // Fast equirectangular elevation lookup without derivatives (for finite-difference bump normals)
        vec4 sampleEquirectLod0(sampler2D tex, vec3 p) {
            float az = (abs(p.x) + abs(p.z) > 1e-5) ? atan(p.z, p.x) : 0.0;
            float u = fract(-az * 0.15915494 + 0.5);
            float v = clamp(0.5 - asin(clamp(p.y, -0.9995, 0.9995)) * 0.31830989, 0.001, 0.999);
            return textureLod(tex, vec2(u, v), 0.0);
        }

        vec3 sampleBiomeLut(float u, float rowIndex) {
            float v = (rowIndex * 3.0 + 1.5) / 32.0;
            return texture(uBiomeLut, vec2(clamp(u, 0.01, 0.99), v)).rgb;
        }

        mediump float sampleReliefFast(vec3 p, vec3 pw, vec3 sOff, float landInterior, int lod) {
            float texGrain = (uHasTexAssets > 0.5) ? (sampleTriplanar(uPlanetDetailTex, p, 3.8).g * 0.12) : 0.0;
            if (uBodyIdentity == 1 && uHasGeoTex > 0.5) {
                float geoElev = sampleEquirectLod0(uPlanetGeoTex, p).r;
                float landH = max(geoElev - 0.50, 0.0) * 1.9;
                float fineRidge = (lod >= 3) ? ridgedFbm3(pw * 9.0) * 0.18 : snoise(p * 18.0) * 0.06;
                return landH * 0.65 + fineRidge * landInterior + texGrain * landInterior;
            } else if (uBodyIdentity == 2 && uHasGeoTex > 0.5) {
                vec4 m = sampleEquirectLod0(uPlanetGeoTex, p);
                float c1 = abs(snoise(p * 11.0 + sOff));
                float c2 = abs(snoise(p * 26.0 + sOff * 1.5));
                return m.r * 0.68 + smoothstep(0.0, 0.22, c1) * 0.22 + smoothstep(0.0, 0.20, c2) * 0.12 + texGrain;
            } else if (uBodyIdentity == 3 && uHasGeoTex > 0.5) {
                vec4 m = sampleEquirectLod0(uPlanetGeoTex, p);
                return m.r * 0.65 + m.b * 0.22 + fbm2(p * 10.0) * 0.15 + texGrain;
            } else if (uStyle == 0) {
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
            } else if (uStyle == 15) {
                float duneField = abs(sin(p.x * 16.0 + fbm2(p * 4.5 + sOff) * 4.0));
                float rift = 1.0 - smoothstep(0.0, 0.09, abs(snoise(p * 5.2 + sOff)));
                return duneField * 0.34 - rift * 0.24 + fbm2(p * 3.6 + sOff) * 0.28 + texGrain;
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

            // Style 10: Self-luminous Star Plasma (HDR radiance triggers natural bloom)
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
                coreCol = mix(uSecondaryColor * 0.90, coreCol * 1.62, limb);
                fragColor = vec4(coreCol, 1.0);
                return;
            }

            // Style 13: White Dwarf (ultra-hot electron-degenerate photosphere with fine micro-convection)
            if (uStyle == 13) {
                float microGran = (effectiveLod >= 2)
                    ? fbm3(p * 11.5 + vec3(uTime * 0.04, -uTime * 0.03, uTime * 0.02))
                    : fbm2(p * 11.5 + vec3(uTime * 0.04, -uTime * 0.03, uTime * 0.02));
                float magPatch = smoothstep(0.38, 0.68, snoise(p * 4.2 + seedOffset * 0.1 + vec3(uTime * 0.01)));
                float ndotv = max(dot(N, V), 0.0001);
                float limb = pow(ndotv, 0.32);
                float fresnelRim = pow(1.0 - ndotv, 3.0) * 0.48;
                vec3 wdCore = mix(uSecondaryColor, uPrimaryColor, clamp(0.62 + microGran * 0.45, 0.0, 1.0));
                wdCore = mix(wdCore, vec3(0.90, 0.97, 1.0), 0.35 + magPatch * 0.18);
                wdCore *= (1.0 - magPatch * 0.16);
                vec3 hdrCol = mix(uSecondaryColor * 1.15, wdCore * 1.85, limb) + uAtmoColor * fresnelRim * 1.35;
                fragColor = vec4(hdrCol, 1.0);
                return;
            }

            // Style 14: Pulsar / Magnetar (rapidly spinning oblique magnetic dipole, glowing polar caps & synchrotron beams)
            if (uStyle == 14) {
                float rotAngle = uTime * 3.8 + uSeed * 0.13;
                vec3 magAxis = normalize(vec3(sin(rotAngle) * 0.64, 0.76, cos(rotAngle) * 0.64));
                float poleAlign = abs(dot(p, magAxis));
                float polarCap = pow(poleAlign, 10.0);
                float fluxLines = pow(max(0.0, 1.0 - abs(sin(dot(p, magAxis) * 14.0 + snoise(p * 5.2 + seedOffset * 0.05) * 1.35))), 5.0);
                float crustGran = fbm2(p * 12.0 + seedOffset * 0.04);
                float ndotv = max(dot(N, V), 0.0001);
                float fresnelRim = pow(1.0 - ndotv, 2.4);

                vec3 crustCol = mix(uSecondaryColor * 0.65, uPrimaryColor, clamp(0.45 + crustGran * 0.5, 0.0, 1.0));
                vec3 capGlow = mix(uAtmoColor, vec3(0.88, 0.97, 1.0), 0.65) * polarCap * 3.4;
                vec3 fluxGlow = uAtmoColor * fluxLines * 0.72 * (1.0 - polarCap * 0.5);
                // Synchrotron emission cone peaking when magnetic axis sweeps near view vector
                float beamSweep = pow(abs(dot(normalize(V), magAxis)), 6.0);
                vec3 beamGlow = mix(uAtmoColor, vec3(0.75, 0.92, 1.0), 0.5) * (0.45 + beamSweep * 2.1) * fresnelRim;

                vec3 pulsarHdr = crustCol * (0.85 + 0.55 * pow(ndotv, 0.4)) + capGlow + fluxGlow + beamGlow;
                fragColor = vec4(pulsarHdr, 1.0);
                return;
            }

            float ndotl = dot(N, L);
            float dayFactor = smoothstep(-0.15, 0.24, ndotl);
            float tw = (ndotl + 0.03) * 7.5;
            float twilight = exp(-(tw * tw)) * 0.46;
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
            float limbDarkening = 1.0;

            if (uBodyIdentity == 1) {
                // =========================================================
                // EARTH: Recognizable Continents, Natural Biomes, Bathymetry,
                // Tangent-Space Ocean Glint, 3D Cloud Shadows & City Lights
                // =========================================================
                vec4 geo = (uHasGeoTex > 0.5) ? sampleEquirectSeamFree(uPlanetGeoTex, p) : vec4(0.46, 0.4, 0.4, 0.0);
                float lat = abs(p.y);
                float polarMask = smoothstep(0.76, 0.94, lat);
                float coastFractal = snoise(p * 17.5 + vec3(2.4)) * 0.032
                    + ((effectiveLod >= 2) ? snoise(p * 42.0) * 0.012 : 0.0);
                float elevRaw = (geo.r - 0.50) * 2.0 + coastFractal * (1.0 - polarMask * 0.85);
                float landBlend = smoothstep(-0.022, 0.022, elevRaw);
                float landInterior = smoothstep(0.015, 0.28, elevRaw);

                float iceNoise = snoise(p * 8.0) * 0.055;
                float iceMask = clamp(
                    max(geo.a * smoothstep(0.68, 0.82, lat), smoothstep(0.83, 0.94, lat + iceNoise + max(elevRaw, 0.0) * 0.14)),
                    0.0,
                    1.0
                );
                // Snow-capped high mountain ranges (Himalayas, Andes, Alps) & polar glaciation
                iceMask = max(iceMask, smoothstep(0.54, 0.80, elevRaw + geo.b * 0.24) * landBlend * 0.85);

                // Ocean bathymetry (geo.r in [0..0.50] maps deep abyss -> coastal shelf + tropical turquoise shoals)
                float shelf = clamp(geo.r / 0.50, 0.0, 1.0);
                vec3 oceanCol = (uHasTexAssets > 0.5)
                    ? sampleBiomeLut(shelf * shelf, 0.0)
                    : mix(vec3(0.016, 0.052, 0.14), vec3(0.08, 0.34, 0.44), shelf);
                float shoalMask = smoothstep(0.74, 0.98, shelf) * (1.0 - polarMask);
                oceanCol = mix(oceanCol, vec3(0.06, 0.44, 0.50), shoalMask * 0.42);

                // Tangent-space animated ocean micro-swell & physically plausible Fresnel + sun glint
                vec3 oceanN = N;
                if (effectiveLod >= 2 && landBlend < 0.98 && iceMask < 0.95) {
                    vec3 upRef = (abs(p.y) < 0.99) ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0);
                    vec3 T = normalize(cross(upRef, p));
                    vec3 B = cross(p, T);
                    float w1 = (uHasTexAssets > 0.5) ? (closeDetail.a - 0.5) * 1.4 : snoise(p * 95.0 + vec3(uTime * 0.10));
                    float w2 = snoise(p * 145.0 - vec3(uTime * 0.08, 0.0, uTime * 0.06));
                    float scaleEst = max(length(uModelMatrix[0].xyz), 1e-6);
                    mat3 rotOnly = mat3(uModelMatrix) / scaleEst;
                    float waveAmp = mix(0.008, 0.020, closeFactor);
                    oceanN = normalize(N + rotOnly * (T * (w1 * waveAmp) + B * (w2 * waveAmp)));
                }
                float fresnelWater = 0.02 + 0.98 * pow(max(1.0 - max(dot(oceanN, V), 0.0), 1e-4), 5.0);
                float sunGlint = pow(max(dot(oceanN, H), 1e-4), 110.0) * 0.96;
                float waterMask = (1.0 - smoothstep(0.02, 0.20, landBlend)) * (1.0 - iceMask);
                float oceanSpec = (sunGlint + fresnelWater * 0.16) * waterMask;

                // Realistic continental biomes: geo.g = humidity (0=arid..1=rainforest), geo.b = mountain relief
                float mtnRelief = geo.b;
                float elevNorm = clamp(max(elevRaw, 0.0) * 1.15 + mtnRelief * 0.35, 0.0, 1.0);
                float humidity = clamp(geo.g + snoise(p * 9.5) * 0.10, 0.0, 1.0);
                float aridity = clamp(1.0 - humidity * 1.12, 0.0, 1.0);
                float veg = smoothstep(0.44, 0.90, humidity + snoise(p * 12.0) * 0.08);
                vec3 humidLand = (uHasTexAssets > 0.5) ? sampleBiomeLut(elevNorm, 1.0) : vec3(0.16, 0.30, 0.16);
                vec3 aridLand = (uHasTexAssets > 0.5) ? sampleBiomeLut(elevNorm, 2.0) : vec3(0.58, 0.47, 0.32);
                vec3 deepForest = vec3(0.085, 0.21, 0.11);
                vec3 boreal = vec3(0.14, 0.21, 0.15);

                vec3 landCol = mix(humidLand, deepForest, veg * 0.62);
                landCol = mix(landCol, aridLand, smoothstep(0.28, 0.78, aridity));
                landCol = mix(landCol, boreal, smoothstep(0.52, 0.76, lat) * (1.0 - aridity * 0.45));
                if (closeFactor > 0.03 && landBlend > 0.05) {
                    float microGrain = (uHasTexAssets > 0.5)
                        ? (closeDetail.a - 0.5) * 0.20 * closeFactor
                        : snoise(p * 44.0) * 0.08 * closeFactor;
                    landCol *= (1.0 + microGrain);
                }

                albedo = mix(oceanCol, landCol, landBlend);
                albedo = mix(albedo, vec3(0.89, 0.92, 0.95), iceMask);
                specular = oceanSpec;

                if (effectiveLod >= 2 && landBlend > 0.04 && uCamDistRatio < 9.5) {
                    vec3 bumpN = computeFastBumpNormal(p, p, N, seedOffset, landInterior, 0.055 * landBlend * (1.0 - iceMask * 0.5), effectiveLod);
                    bumpNdotl = dot(bumpN, L);
                }

                if (uCloudsEnabled > 0.5 && effectiveLod >= 2 && ndotl > -0.12) {
                    vec3 pCloudShadow = normalize(p + vSunLocal * 0.011);
                    cloudShadow = planetaryCloudDensity(pCloudShadow, uTime, uSeed, effectiveLod, uCamDistRatio) * 0.55;
                }

                // Night-side city lights concentrated along coastal & habitable lowland belts
                float nightMask = smoothstep(0.05, -0.22, ndotl);
                if (nightMask > 0.005 && landBlend > 0.15) {
                    float urbanFine = smoothstep(0.05, 0.48, snoise(p * 38.0)) * smoothstep(0.05, 0.45, snoise(p * 86.0));
                    float coastEdge = (1.0 - smoothstep(0.01, 0.16, elevRaw)) * 0.80;
                    float fertileLowland = (1.0 - aridity * 0.85) * (1.0 - smoothstep(0.05, 0.40, elevRaw)) * 0.48;
                    float coastCorridor = clamp(max(coastEdge, fertileLowland), 0.0, 1.0);
                    float habitableLat = (1.0 - smoothstep(0.45, 0.72, lat)) * (1.0 - iceMask);
                    float cityDensity = coastCorridor * (0.28 + 0.72 * urbanFine) * habitableLat * landBlend;
                    float cloudAtten = (uCloudsEnabled > 0.5) ? (1.0 - cloudShadow * 1.18) : 1.0;
                    nightEmissive = vec3(1.0, 0.74, 0.38) * cityDensity * nightMask * clamp(cloudAtten, 0.18, 1.0) * 1.55;
                }
            } else if (uBodyIdentity == 2 || uBodyIdentity == 12) {
                // =========================================================
                // MOON (2) & MERCURY (12): Maria, Highlands, Impact Rays, Sharp Craters
                // =========================================================
                vec4 moonTex = (uBodyIdentity == 2 && uHasGeoTex > 0.5)
                    ? sampleEquirectSeamFree(uPlanetGeoTex, p)
                    : vec4(0.55, 0.50, 0.0, 0.5);
                float c1 = abs(snoise(p * 10.5 + seedOffset));
                float c2 = abs(snoise(p * 25.0 + seedOffset * 1.7));
                float rim = smoothstep(0.12, 0.22, c1) * (1.0 - smoothstep(0.22, 0.35, c1));
                float craters = smoothstep(0.0, 0.24, c1) * 0.26 + smoothstep(0.0, 0.20, c2) * 0.18 + rim * 0.14;
                float texCrater = (uHasTexAssets > 0.5) ? (texDetail.b * 0.34 + closeDetail.b * 0.16 * closeFactor) : 0.20;

                if (uBodyIdentity == 2 && uHasGeoTex > 0.5) {
                    vec3 mareDark = vec3(0.25, 0.26, 0.28);
                    vec3 highlandLight = vec3(0.68, 0.67, 0.64);
                    vec3 rayBright = vec3(0.88, 0.88, 0.86);
                    albedo = mix(mareDark, highlandLight, smoothstep(0.20, 0.86, moonTex.g));
                    albedo = mix(albedo, rayBright, clamp(moonTex.b * 0.72, 0.0, 0.72));
                    albedo *= (0.76 + craters * 0.36 + (moonTex.a - 0.5) * 0.22 + texCrater * 0.16);
                } else {
                    float baseNoise = (effectiveLod >= 2) ? fbm3(p * 3.5 + seedOffset) : fbm2(p * 3.5 + seedOffset);
                    float basin = smoothstep(-0.26, 0.22, baseNoise);
                    albedo = mix(uSecondaryColor, uPrimaryColor, basin) * (0.62 + craters * 0.58 + texCrater * 0.34);
                }
                if (effectiveLod >= 2 && uCamDistRatio < 9.5) {
                    bumpNdotl = dot(computeFastBumpNormal(p, p, N, seedOffset, 1.0, 0.068, effectiveLod), L);
                }
            } else if (uBodyIdentity == 3) {
                // =========================================================
                // MARS: Syrtis Major Basalt, Valles Marineris, Tharsis, Polar Caps
                // =========================================================
                vec4 marsTex = (uHasGeoTex > 0.5)
                    ? sampleEquirectSeamFree(uPlanetGeoTex, p)
                    : vec4(0.55, 0.55, 0.15, 0.5);
                float detail = (effectiveLod >= 2) ? fbm2(p * 11.5) : snoise(p * 10.0) * 0.5;
                float micro = (closeFactor > 0.04)
                    ? ((uHasTexAssets > 0.5) ? (closeDetail.a - 0.5) * 0.18 * closeFactor : snoise(p * 42.0) * 0.07 * closeFactor)
                    : 0.0;
                float marsIdx = clamp(marsTex.g * 0.78 + detail * 0.12 + (texDetail.r - 0.5) * 0.08, 0.0, 0.87);
                vec3 marsLut = (uHasTexAssets > 0.5) ? sampleBiomeLut(marsIdx, 3.0) : mix(vec3(0.32, 0.18, 0.14), vec3(0.76, 0.44, 0.26), marsIdx);
                vec3 scarpBasalt = vec3(0.28, 0.17, 0.14);
                albedo = mix(marsLut, scarpBasalt, clamp(marsTex.b * 0.28, 0.0, 0.28)) * (0.90 + marsTex.a * 0.20 + micro);
                float iceCap = smoothstep(0.89, 0.965, abs(p.y) + detail * 0.028 - (1.0 - marsTex.r) * 0.02);
                albedo = mix(albedo, vec3(0.92, 0.90, 0.88), iceCap);
                if (effectiveLod >= 2 && uCamDistRatio < 9.5) {
                    bumpNdotl = dot(computeFastBumpNormal(p, p, N, seedOffset, 1.0, 0.068, effectiveLod), L);
                }
            } else if (uBodyIdentity == 4) {
                // =========================================================
                // JUPITER: Physical Belts/Zones, Festoons & Great Red Spot
                // =========================================================
                float zonalFlow = uTime * 0.0038 * cos(p.y * 6.0);
                vec3 jetP = vec3(p.x * 2.2 + zonalFlow, p.y * 12.0, p.z * 2.2);
                float turb = (effectiveLod >= 2) ? fbm3(jetP) : fbm2(jetP);
                float festoon = (effectiveLod >= 2) ? fbm2(vec3(p.x * 4.5 - zonalFlow * 1.4, p.y * 22.0, p.z * 4.5) + vec3(turb * 1.6)) : turb * 0.4;
                float eddy = (effectiveLod >= 3 || closeFactor > 0.25) ? snoise(jetP * 5.8 + vec3(festoon * 2.0)) * 0.14 : 0.0;

                float lat = p.y;
                // Distinct Equatorial Zone (bright cream), NEB & SEB (rust-brown), Temperate zones, Polar hoods
                float eqZone = exp(-(lat * lat) * 65.0);
                float neb = exp(-((lat - 0.20) * (lat - 0.20)) * 130.0);
                float seb = exp(-((lat + 0.24) * (lat + 0.24)) * 120.0);
                float multiBand = 0.5 + 0.5 * cos(lat * 26.0 + turb * 2.4 + festoon * 1.4 + eddy + (texDetail.r - 0.5) * 0.35);

                float bandTone = clamp(multiBand * 0.58 + eqZone * 0.38 - neb * 0.42 - seb * 0.44 + 0.14, 0.04, 0.96);
                vec3 beltBrown = vec3(0.49, 0.32, 0.22);
                vec3 zoneCream = vec3(0.88, 0.82, 0.72);
                vec3 midOchre = vec3(0.72, 0.55, 0.40);
                albedo = mix(beltBrown, midOchre, smoothstep(0.08, 0.52, bandTone));
                albedo = mix(albedo, zoneCream, smoothstep(0.48, 0.92, bandTone));

                // Bluish-grey polar haze hoods above +/-60 deg latitude & EZ festoons
                float polarHood = smoothstep(0.68, 0.95, abs(lat));
                albedo = mix(albedo, vec3(0.44, 0.42, 0.40), polarHood * 0.72);
                float ezBorder = exp(-pow((lat - 0.11) * 15.0, 2.0));
                float pAz = (abs(p.x) + abs(p.z) > 1e-5) ? atan(p.z, p.x) : 0.0;
                float festoonPlume = smoothstep(0.28, 0.65, sin(pAz * 9.0 + turb * 2.5));
                albedo = mix(albedo, vec3(0.56, 0.62, 0.70), ezBorder * festoonPlume * 0.34);

                // Great Red Spot at ~22 deg south (p.y ~ -0.37) with cream collar & southern white ovals
                vec3 grsCenter = normalize(vec3(0.80, -0.37, 0.46));
                vec3 grsDelta = p - grsCenter;
                float dGrs = length(vec3(grsDelta.x, grsDelta.y * 1.85, grsDelta.z));
                float grsCollar = exp(-pow((dGrs - 0.19) * 16.0, 2.0));
                albedo = mix(albedo, vec3(0.90, 0.85, 0.76), grsCollar * 0.45);
                float grsOuter = 1.0 - smoothstep(0.08, 0.19, dGrs + turb * 0.015);
                float grsRing = exp(-pow((dGrs - 0.105) * 26.0, 2.0));
                float grsCore = 1.0 - smoothstep(0.02, 0.075, dGrs);
                float grsAz = (abs(grsDelta.x) + abs(grsDelta.y) > 1e-5) ? atan(grsDelta.y, grsDelta.x) : 0.0;
                float grsSwirl = 0.5 + 0.5 * sin(dGrs * 82.0 + grsAz * 2.0);
                vec3 grsCol = mix(vec3(0.75, 0.33, 0.20), vec3(0.87, 0.49, 0.31), grsRing * 0.55 + grsSwirl * 0.20);
                grsCol = mix(grsCol, vec3(0.68, 0.26, 0.16), grsCore * 0.48);
                albedo = mix(albedo, grsCol, grsOuter * 0.94);

                float ovalBA = exp(-pow(length((p - normalize(vec3(-0.62, -0.51, 0.59))) * vec3(1.0, 1.8, 1.0)) * 16.0, 2.0));
                albedo = mix(albedo, vec3(0.92, 0.88, 0.80), ovalBA * 0.65);

                limbDarkening = mix(0.70, 1.04, pow(max(dot(N, V), 1e-4), 0.24));
            } else if (uBodyIdentity == 5) {
                // =========================================================
                // SATURN: Silky Golden-Butterscotch Bands & North Polar Hexagon
                // =========================================================
                float flow = uTime * 0.0028;
                vec3 jetP = vec3(p.x * 1.8 + flow, p.y * 14.0, p.z * 1.8);
                float turb = (effectiveLod >= 2) ? fbm2(jetP) : snoise(jetP) * 0.5;
                float bandVal = 0.5 + 0.5 * sin(p.y * 22.0 + turb * 1.25 + (texDetail.r - 0.5) * 0.22);
                float eqBright = exp(-(p.y * p.y) * 28.0) * 0.22;
                float idx = clamp(bandVal * 0.65 + eqBright + 0.15, 0.05, 0.95);
                albedo = (uHasTexAssets > 0.5)
                    ? sampleBiomeLut(idx, 6.0)
                    : mix(vec3(0.64, 0.56, 0.40), vec3(0.88, 0.82, 0.66), idx);
                float rPolar = length(p.xz);
                float pAz = (rPolar > 1e-5) ? atan(p.z, p.x) : 0.0;
                float hexWave = sin(pAz * 6.0 + snoise(p * 11.0) * 0.16) * 0.028;
                float hexInterior = (p.y > 0.86) ? (1.0 - smoothstep(0.32, 0.39, rPolar + hexWave)) : 0.0;
                float hexEdge = (p.y > 0.86) ? exp(-pow((rPolar + hexWave - 0.36) * 28.0, 2.0)) : 0.0;
                float polarHood = smoothstep(0.72, 0.94, abs(p.y));
                albedo = mix(albedo, vec3(0.46, 0.50, 0.45), polarHood * 0.58);
                albedo = mix(albedo, vec3(0.34, 0.40, 0.36), hexInterior * 0.72);
                albedo = mix(albedo, vec3(0.60, 0.64, 0.54), hexEdge * 0.45);
                limbDarkening = mix(0.74, 1.03, pow(max(dot(N, V), 1e-4), 0.22));
            } else if (uBodyIdentity == 6) {
                // =========================================================
                // URANUS: Pale Cyan / Aquamarine Methane Globe (Subtle Hood)
                // =========================================================
                float band = 0.5 + 0.5 * cos(p.y * 10.0 + snoise(p * 3.0) * 0.35);
                float polarHood = smoothstep(0.55, 0.92, abs(p.y));
                vec3 baseCyan = vec3(0.52, 0.78, 0.82);
                vec3 deepCyan = vec3(0.43, 0.70, 0.76);
                albedo = mix(deepCyan, baseCyan, band * 0.55 + 0.25);
                albedo = mix(albedo, vec3(0.72, 0.87, 0.89), polarHood * 0.52);
                limbDarkening = mix(0.76, 1.03, pow(max(dot(N, V), 1e-4), 0.20));
            } else if (uBodyIdentity == 7) {
                // =========================================================
                // NEPTUNE: Deep Cobalt Atmosphere, Dark Spot & Methane Cirrus
                // =========================================================
                float flow = uTime * 0.005;
                vec3 jetP = vec3(p.x * 2.4 + flow, p.y * 11.0, p.z * 2.4);
                float turb = (effectiveLod >= 2) ? fbm3(jetP) : fbm2(jetP);
                float band = smoothstep(0.18, 0.85, 0.5 + 0.5 * sin(p.y * 16.0 + turb * 2.1));
                vec3 deepCobalt = vec3(0.13, 0.28, 0.68);
                vec3 azureBelt = vec3(0.24, 0.47, 0.84);
                albedo = mix(deepCobalt, azureBelt, band);

                vec3 gdsCenter = normalize(vec3(0.74, -0.34, 0.58));
                float dGds = length((p - gdsCenter) * vec3(1.0, 1.85, 1.0));
                float gds = 1.0 - smoothstep(0.055, 0.16, dGds + turb * 0.012);
                albedo = mix(albedo, vec3(0.07, 0.14, 0.42), gds * 0.84);

                float companionCirrus = exp(-pow(length((p - normalize(gdsCenter + vec3(-0.04, 0.09, 0.03))) * vec3(1.1, 2.8, 1.0)) * 13.0, 2.0));
                float cirrus = smoothstep(0.32, 0.56, fbm2(vec3(p.x * 2.8 + flow * 1.3, p.y * 18.0, p.z * 2.8) + vec3(turb * 0.7)));
                albedo = mix(albedo, vec3(0.86, 0.93, 1.0), clamp(cirrus * 0.52 + companionCirrus * 0.72, 0.0, 0.85));
                limbDarkening = mix(0.72, 1.04, pow(max(dot(N, V), 1e-4), 0.24));
            } else if (uBodyIdentity == 8) {
                // =========================================================
                // PLUTO: Bilobed Tombaugh Regio (Sputnik Planitia) & Cthulhu Macula
                // =========================================================
                float n = fbm2(p * 3.8 + seedOffset);
                vec3 sputnikWest = normalize(vec3(0.84, 0.15, 0.52));
                vec3 tombaughEast = normalize(vec3(0.72, 0.20, 0.66));
                float dWest = length((p - sputnikWest) * vec3(1.0, 1.25, 1.15));
                float dEast = length((p - tombaughEast) * vec3(1.25, 1.15, 1.0));
                float sputnikMask = 1.0 - smoothstep(0.18, 0.30, dWest + snoise(p * 5.0) * 0.04);
                float eastLobe = 1.0 - smoothstep(0.16, 0.32, dEast + snoise(p * 6.5) * 0.06);
                float cthulhuBand = exp(-pow((p.y + 0.16) * 4.8, 2.0)) * smoothstep(-0.15, 0.35, snoise(p * 3.0 + seedOffset)) * (1.0 - sputnikMask);
                vec3 tholin = mix(vec3(0.34, 0.22, 0.17), vec3(0.65, 0.52, 0.44), smoothstep(-0.2, 0.45, n));
                tholin = mix(tholin, vec3(0.20, 0.10, 0.08), cthulhuBand * 0.78);
                albedo = mix(tholin, vec3(0.82, 0.78, 0.72), eastLobe * 0.82);
                albedo = mix(albedo, vec3(0.92, 0.89, 0.84), sputnikMask);
                if (effectiveLod >= 2 && uCamDistRatio < 8.5) {
                    bumpNdotl = dot(computeFastBumpNormal(p, p, N, seedOffset, 1.0 - sputnikMask * 0.7, 0.048, effectiveLod), L);
                }
            } else if (uBodyIdentity == 9) {
                // =========================================================
                // EUROPA: Fractured Water-Ice Shell, Double-Ridge Lineae & Chaos
                // =========================================================
                float chaos = fbm2(p * 4.4 + seedOffset);
                float chaosPatch = smoothstep(0.28, 0.56, chaos);
                float lineae1 = 1.0 - smoothstep(0.0, 0.038, abs(snoise(p * 12.0 + vec3(chaos * 0.6))));
                float lineae2 = 1.0 - smoothstep(0.0, 0.034, abs(snoise(p * 20.0 - seedOffset)));
                float lineae3 = 1.0 - smoothstep(0.0, 0.028, abs(snoise(p * 29.0 + seedOffset * 0.5)));
                vec3 iceShell = mix(vec3(0.76, 0.75, 0.72), vec3(0.90, 0.89, 0.86), smoothstep(-0.2, 0.4, chaos));
                albedo = mix(iceShell, vec3(0.64, 0.48, 0.37), chaosPatch * 0.42);
                albedo = mix(albedo, vec3(0.55, 0.34, 0.23), clamp(lineae1 * 0.55 + lineae2 * 0.42 + lineae3 * 0.28, 0.0, 0.78));
                specular = pow(max(dot(N, H), 1e-4), 36.0) * 0.16 * (1.0 - chaosPatch * 0.6);
                if (effectiveLod >= 2 && uCamDistRatio < 8.5) {
                    bumpNdotl = dot(computeFastBumpNormal(p, p, N, seedOffset, 1.0, 0.044, effectiveLod), L);
                }
            } else if (uBodyIdentity == 10) {
                // =========================================================
                // IO: Sulfurous Plains, Pele Red Ring, Calderas & Lava Hotspots
                // =========================================================
                float sulfur = fbm3(p * 4.0 + seedOffset);
                float caldera = smoothstep(0.48, 0.72, snoise(p * 9.5 + seedOffset));
                float hotspot = smoothstep(0.70, 0.84, snoise(p * 16.0 - seedOffset));
                vec3 peleCenter = normalize(vec3(0.66, -0.31, 0.68));
                float dPele = length(p - peleCenter);
                float peleRing = exp(-pow((dPele - 0.16) * 20.0, 2.0));
                vec3 yellowPlains = mix(vec3(0.84, 0.70, 0.26), vec3(0.93, 0.87, 0.54), smoothstep(-0.2, 0.4, sulfur));
                albedo = mix(yellowPlains, vec3(0.68, 0.34, 0.16), smoothstep(0.25, 0.55, sulfur) * 0.48);
                albedo = mix(albedo, vec3(0.74, 0.24, 0.12), peleRing * 0.70);
                albedo = mix(albedo, vec3(0.14, 0.11, 0.10), caldera * 0.76);
                nightEmissive = vec3(1.30, 0.44, 0.06) * hotspot * caldera * 1.45;
            } else if (uBodyIdentity == 11 || uBodyIdentity == 13) {
                // =========================================================
                // TITAN (11) & VENUS (13): Thick Haze & Super-Rotating Chevrons
                // =========================================================
                float swirl = (effectiveLod >= 2)
                    ? fbm3(vec3(p.x * 2.2 + uTime * 0.005, p.y * 4.8, p.z * 2.2))
                    : fbm2(vec3(p.x * 2.2 + uTime * 0.005, p.y * 4.8, p.z * 2.2));
                float chevron = sin(p.y * 9.5 + abs(p.y) * 3.0 + swirl * 2.8);
                float tBand = clamp(0.5 + 0.5 * chevron, 0.0, 1.0);
                if (uBodyIdentity == 11) {
                    albedo = mix(vec3(0.68, 0.48, 0.22), vec3(0.82, 0.64, 0.34), tBand * 0.72 + swirl * 0.20);
                } else {
                    vec3 venusLut = (uHasTexAssets > 0.5) ? sampleBiomeLut(tBand, 4.0) : mix(uSecondaryColor, uPrimaryColor, tBand);
                    albedo = mix(vec3(0.82, 0.74, 0.58), venusLut, 0.55);
                }
            } else if (uStyle == 0) {
                vec3 plateWarp = vec3(
                    fbm2(p * 1.45 + vec3(4.1, 1.7, 2.9)),
                    fbm2(p * 1.45 + vec3(9.3, 5.2, 1.1)),
                    fbm2(p * 1.45 + vec3(2.4, 8.6, 6.7))
                );
                vec3 pw = normalize(p + plateWarp * 0.36);
                float contBase = (effectiveLod >= 2) ? fbm(pw * 1.65 + seedOffset * 0.01) : fbm2(pw * 1.65 + seedOffset * 0.01);
                float coastalDetail = (effectiveLod >= 2) ? fbm2(p * 9.5 + vec3(3.2)) * 0.16 : snoise(p * 8.0) * 0.12;
                float landInterior = smoothstep(0.015, 0.25, contBase);
                float ridge = (effectiveLod >= 2 && landInterior > 0.02) ? ridgedFbm3(pw * 4.2 + seedOffset * 0.02) : 0.20;
                float elevation = contBase + coastalDetail + ridge * 0.26 * landInterior + (texDetail.g - 0.3) * 0.08 * landInterior;

                float lat = abs(p.y);
                float iceMask = smoothstep(0.75, 0.90, lat + snoise(p * 6.5) * 0.06 + max(elevation, 0.0) * 0.14);
                float landBlend = smoothstep(-0.018, 0.022, elevation);

                float shelf = smoothstep(-0.24, 0.0, elevation);
                vec3 oceanCol = (uHasTexAssets > 0.5)
                    ? sampleBiomeLut(shelf, 0.0)
                    : mix(vec3(0.015, 0.065, 0.21), vec3(0.06, 0.38, 0.54), shelf);

                float fresnelWater = 0.02 + 0.98 * pow(max(1.0 - max(dot(N, V), 0.0), 1e-4), 5.0);
                float sunGlint = pow(max(dot(N, H), 1e-4), 76.0) * 0.90;
                float oceanSpec = (sunGlint + fresnelWater * 0.20) * (1.0 - landBlend) * (1.0 - iceMask);

                float moisture = (landBlend > 0.01) ? fbm2(pw * 2.8 + vec3(11.4, 2.2, 7.8)) : 0.0;
                float stb = (lat - 0.30) * 4.4;
                float aridMask = clamp(exp(-(stb * stb)) * 0.85 + smoothstep(0.05, 0.45, -moisture) * 0.55, 0.0, 1.0);
                float elevNorm = clamp(elevation * 1.55, 0.0, 1.0);
                vec3 humidLand = (uHasTexAssets > 0.5) ? sampleBiomeLut(elevNorm, 1.0) : vec3(0.14, 0.31, 0.14);
                vec3 aridLand = (uHasTexAssets > 0.5) ? sampleBiomeLut(elevNorm, 2.0) : vec3(0.64, 0.52, 0.34);
                vec3 landCol = mix(humidLand, aridLand, smoothstep(0.28, 0.82, aridMask));
                albedo = mix(oceanCol, landCol, landBlend);
                albedo = mix(albedo, vec3(0.90, 0.94, 0.97), iceMask);
                specular = oceanSpec;

                if (effectiveLod >= 2 && landBlend > 0.04 && uCamDistRatio < 8.5) {
                    bumpNdotl = dot(computeFastBumpNormal(p, pw, N, seedOffset, landInterior, 0.068 * landBlend, effectiveLod), L);
                }
                if (uCloudsEnabled > 0.5 && effectiveLod >= 2 && ndotl > -0.10) {
                    cloudShadow = planetaryCloudDensity(normalize(p + vSunLocal * 0.011), uTime, uSeed, effectiveLod, uCamDistRatio) * 0.55;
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
                float bands = clamp(0.5 + 0.5 * sin(p.y * 11.5 + swirl * 3.6), 0.0, 1.0);
                vec3 lutHaze = (uHasTexAssets > 0.5) ? sampleBiomeLut(bands, 4.0) : mix(uSecondaryColor, uPrimaryColor, bands);
                albedo = mix(mix(uSecondaryColor, uPrimaryColor, bands * 0.76 + swirl * 0.24), lutHaze, 0.45);
            } else if (uStyle == 3) {
                float terrain = (effectiveLod >= 2) ? fbm3(p * 3.2 + seedOffset) : fbm2(p * 3.2 + seedOffset);
                float fine = (effectiveLod >= 2) ? fbm2(p * 13.5) : 0.0;
                float rift = 1.0 - smoothstep(0.0, 0.075, abs(snoise(p * 4.5 + seedOffset)));
                float ice = smoothstep(0.84, 0.94, abs(p.y) + terrain * 0.04);
                float marsT = smoothstep(-0.24, 0.30, terrain + fine * 0.22 + (texDetail.r - 0.5) * 0.16);
                vec3 marsPalette = (uHasTexAssets > 0.5) ? sampleBiomeLut(marsT, 3.0) : mix(uSecondaryColor, uPrimaryColor, marsT);
                albedo = mix(mix(uSecondaryColor, uPrimaryColor, marsT), marsPalette, 0.48);
                albedo = mix(albedo, uSecondaryColor * 0.72, rift * 0.48);
                albedo = mix(albedo, vec3(0.92, 0.90, 0.88), ice);
                if (effectiveLod >= 2 && uCamDistRatio < 8.5) {
                    bumpNdotl = dot(computeFastBumpNormal(p, p, N, seedOffset, 1.0, 0.064, effectiveLod), L);
                }
            } else if (uStyle == 4 || uStyle == 5 || uStyle == 6 || uStyle == 7) {
                float zonalDrift = uTime * 0.004 * cos(p.y * 5.0);
                vec3 jetP = vec3(p.x * 2.1 + zonalDrift, p.y * 10.5, p.z * 2.1) + seedOffset;
                float turb = (effectiveLod >= 2) ? fbm3(jetP) : fbm2(jetP);
                float shearWarp = (effectiveLod >= 2) ? fbm2(jetP * 2.3 + vec3(turb * 1.8, 0.0, turb * 1.4)) : turb * 0.5;
                float freq = (uStyle == 4) ? 24.0 : (uStyle == 5) ? 18.0 : 12.0;
                float rawBand = 0.5 + 0.5 * sin(p.y * freq + turb * 2.8 + shearWarp * 1.6 + (texDetail.r - 0.5) * 0.45);
                float crispBand = smoothstep(0.18, 0.84, rawBand);
                limbDarkening = mix(0.76, 1.04, pow(max(dot(N, V), 1e-4), 0.18));
                float lutRow = (uStyle == 4) ? 5.0 : (uStyle == 5) ? 6.0 : 7.0;
                vec3 lutCol = (uHasTexAssets > 0.5) ? sampleBiomeLut(crispBand, lutRow) : mix(uSecondaryColor, uPrimaryColor, crispBand);
                albedo = mix(mix(uSecondaryColor, uPrimaryColor, crispBand), lutCol, 0.42);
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
                    specular = pow(max(dot(N, H), 1e-4), 48.0) * 0.58 * (1.0 - landBlend);
                    if (uCloudsEnabled > 0.5 && effectiveLod >= 2 && ndotl > -0.10) {
                        cloudShadow = planetaryCloudDensity(normalize(p + vSunLocal * 0.01), uTime, uSeed, effectiveLod, uCamDistRatio) * 0.48;
                    }
                } else if (uStyle == 11) {
                    float fissure = 1.0 - smoothstep(0.0, 0.10, abs(snoise(p * 6.5 + seedOffset)));
                    float lavaT = smoothstep(-0.2, 0.4, h);
                    albedo = (uHasTexAssets > 0.5) ? sampleBiomeLut(lavaT * 0.55, 9.0) : mix(vec3(0.11, 0.09, 0.09), uSecondaryColor, lavaT);
                    nightEmissive = vec3(1.15, 0.38, 0.05) * fissure * 2.05;
                } else if (uStyle == 15) {
                    float duneField = abs(sin(p.x * 16.0 + fbm2(p * 4.5 + seedOffset) * 4.0));
                    float canyonRift = 1.0 - smoothstep(0.0, 0.09, abs(snoise(p * 5.2 + seedOffset)));
                    float basinT = smoothstep(-0.28, 0.42, h + (texDetail.r - 0.5) * 0.14);
                    vec3 duneCol = mix(uSecondaryColor, uPrimaryColor, clamp(basinT * 0.72 + duneField * 0.35, 0.0, 1.0));
                    vec3 desertLut = (uHasTexAssets > 0.5) ? sampleBiomeLut(basinT, 3.0) : duneCol;
                    albedo = mix(duneCol, desertLut, 0.30) * (1.0 - canyonRift * 0.34);
                    albedo *= (1.0 + (closeDetail.r - 0.5) * 0.18 * closeFactor);
                    if (effectiveLod >= 2 && uCamDistRatio < 8.5) {
                        bumpNdotl = dot(computeFastBumpNormal(p, p, N, seedOffset, 1.0, 0.052, effectiveLod), L);
                    }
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
                            float cassiniGap = 1.0 - smoothstep(0.0, 0.042, abs(radT - 0.625));
                            float edgeFade = smoothstep(0.0, 0.05, radT) * (1.0 - smoothstep(0.92, 1.0, radT));
                            ringShadow = 1.0 - clamp(ringDens * edgeFade * (1.0 - cassiniGap * 0.92) * 0.80, 0.0, 0.84);
                        }
                    }
                }
            }

            mediump float rawNdotL = mix(ndotl, bumpNdotl, 0.68);
            mediump float terrainDay = smoothstep(-0.15, 0.25, rawNdotL);
            mediump float isRegolith = (uBodyIdentity == 2 || uBodyIdentity == 12 || uBodyIdentity == 8 || uStyle == 1) ? 1.0 : 0.0;
            if (isRegolith > 0.5) {
                mediump float ndv = max(dot(N, V), 0.05);
                mediump float posNdl = max(rawNdotL, 0.0);
                mediump float lommel = clamp((posNdl / max(posNdl + ndv, 0.14)) * 1.38, 0.0, 1.15);
                mediump float oppSurge = 1.0 + 0.16 * pow(max(dot(V, L), 0.0), 6.0);
                terrainDay = mix(terrainDay, clamp(lommel * smoothstep(-0.12, 0.14, rawNdotL) * oppSurge, 0.0, 1.12), 0.56);
            }
            mediump float sunlit = terrainDay * (1.0 - cloudShadow) * ringShadow;
            mediump float fresnelLimb = pow(max(1.0 - max(dot(N, V), 0.0), 1e-4), 3.6);

            mediump vec3 sunLightColor = mix(vec3(1.0, 0.98, 0.95), vec3(1.0, 0.62, 0.36), twilight * 0.82);
            mediump vec3 litColor = (albedo * limbDarkening) * (sunlit * sunLightColor + 0.018);
            litColor += vec3(specular * dayFactor * (1.0 - cloudShadow) * ringShadow);
            litColor += uAtmoColor * fresnelLimb * (dayFactor * 0.36 + twilight * 0.40) * mix(0.45, 1.0, ringShadow);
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
            float day = smoothstep(-0.20, 0.30, ndotl) * ringShadow;
            float cs = (ndotl + 0.04) * 6.0;
            float sunset = exp(-(cs * cs)) * ringShadow;
            float silverLining = pow(max(dot(-V, L), 1e-4), 6.0) * 0.34 * (1.0 - density * 0.5) * ringShadow;
            float cloudRelief = 0.86 + 0.22 * smoothstep(0.18, 0.78, density);

            vec3 cloudCol = mix(vec3(0.86, 0.90, 0.96), vec3(1.0, 0.99, 0.98), day) * cloudRelief;
            cloudCol = mix(cloudCol, vec3(1.0, 0.58, 0.34), sunset * 0.58);
            cloudCol += uAtmoColor * 0.14 * (1.0 - abs(dot(N, V)));
            cloudCol *= (0.025 + 0.98 * day + silverLining);

            float nightFade = mix(0.22, 0.86, day);
            float alpha = clamp(density * nightFade, 0.0, 0.86);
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
        uniform mediump float uAltitudeHaze;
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
            mediump float spaceLimb = pow(clamp(1.0 - ndotv, 1e-4, 1.0), max(uRimFalloff, 1.4)) * outerFeather;
            mediump float diskVeil = 0.024 * smoothstep(0.24, 0.95, ndotv);

            if (uHasAtmoLut > 0.5) {
                vec4 lutOpt = texture(uAtmoOpticalLut, vec2(clamp(uAltitudeHaze, 0.0, 1.0), clamp((ndotv + 1.0) * 0.5, 0.0, 1.0)));
                spaceLimb = mix(spaceLimb, clamp(lutOpt.a * 1.12, 0.0, 1.0) * outerFeather, 0.42);
            }

            mediump float innerSky = mix(0.86, 0.20, pow(max(ndotv, 1e-4), 0.65));
            mediump float scatterProfile = mix(spaceLimb * 0.82 + diskVeil, innerSky, uAltitudeHaze);

            mediump float ndotl = dot(N, L);
            mediump float day = smoothstep(-0.32, 0.34, ndotl);

            mediump float sb = (ndotl + 0.05) * 4.8;
            mediump float sunsetBand = exp(-(sb * sb));
            mediump float mie = (uQuality >= 2) ? pow(max(dot(-V, L), 1e-4), 10.0) * 0.48 : 0.0;

            mediump vec3 rayleighSky = mix(uAtmoColor * 0.74, uAtmoColor * 1.15, clamp(1.0 - ndotv, 0.0, 1.0));
            mediump vec3 sunsetGlow = vec3(1.0, 0.46, 0.18);
            mediump vec3 scatterCol = mix(rayleighSky, sunsetGlow, sunsetBand * 0.68);
            scatterCol += mix(uAtmoColor, vec3(1.0, 0.88, 0.72), 0.5) * mie;

            mediump float alpha = clamp((scatterProfile * 0.84 + mie * 0.26 * outerFeather) * day * uDensity * uAtmoIntensity, 0.0, 0.84);
            if (alpha < 0.004) discard;
            fragColor = vec4(scatterCol * (1.02 + mie * 0.45), alpha);
        }
    """

    const val RING_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPosition;
        layout(location = 1) in float aRadialT;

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
            mediump float macroZones = mix(0.22, 1.0, cRing) * (0.80 + 0.20 * cos(t * 17.5));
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
            if (uRingOpacity < 0.48) {
                mediump float narrowBands = smoothstep(0.48, 0.90, 0.5 + 0.5 * sin(t * 280.0 + cos(t * 42.0) * 1.4));
                procDensity *= mix(0.30, 1.35, narrowBands);
            }
            mediump float warmthMix = sin(t * 25.0 + cos(t * 80.0) * 0.6) * 0.5 + 0.5;
            mediump float scatterWeight = 0.40;

            if (uHasRingTex > 0.5) {
                float ringAz = (abs(vLocalWorldPos.x) + abs(vLocalWorldPos.z) > 1e-5) ? atan(vLocalWorldPos.z, vLocalWorldPos.x) : 0.0;
                float azim = fract(ringAz * 0.15915494);
                vec4 rt = texture(uPlanetRingsTex, vec2(clamp(t, 0.001, 0.999), azim));
                procDensity = mix(procDensity, rt.a, (uRingOpacity < 0.48) ? 0.35 : 0.62);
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
            mediump float forwardScatter = pow(max(dot(viewDir, L), 1e-4), 5.0) * scatterWeight * 1.12;
            mediump float backScatter = pow(max(dot(-viewDir, L), 1e-4), 4.0) * 0.22;

            mediump vec3 warmIce = uRingColor * vec3(1.06, 1.00, 0.92);
            mediump vec3 coolIce = uRingColor * vec3(0.84, 0.90, 1.03);
            mediump vec3 tint = mix(coolIce, warmIce, warmthMix);
            mediump float lit = 0.035 + 0.965 * shadow * (1.0 + forwardScatter + backScatter);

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
        uniform int uVariant;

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
            float phi = (abs(px) + abs(pz) > 1e-5) ? atan(pz, px) : 0.0;
            float spinRate = (uVariant == 2) ? 5.2 : 6.4;
            float keplerOmega = spinRate / pow(max(diskR, 1.2), 1.35) - uTime * 0.72;
            float shearAngle = phi + keplerOmega;
            vec3 cylCoord = vec3(cos(shearAngle) * 2.6, sin(shearAngle) * 2.6, diskR * 1.9 - uTime * 0.12);

            float filament = (uSteps >= 28)
                ? (0.55 + 0.45 * fbm2(cylCoord))
                : (0.55 + 0.45 * snoise(cylCoord));
            float rings = 0.72 + 0.28 * sin(diskR * 13.5 + filament * 3.8);
            float hotInner = exp(-(diskR - 2.25) * 1.15);

            vec3 orbCross = cross(uDiskNormal, pHit);
            vec3 orbVel = (dot(orbCross, orbCross) > 1e-6) ? normalize(orbCross) : uDiskRight;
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
            float rimFeather = smoothstep(uBoundFactor, uBoundFactor - 0.36, impactRs);
            if (rimFeather <= 0.002) {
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
                float uLut = pow(max(clamp((impactRs - 0.95) / 8.05, 0.0, 1.0), 1e-4), 0.606);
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
                    } else {
                        bgCol = texture(uBgTex, clamp(unlensedUv, vec2(0.002), vec2(0.998))).rgb;
                    }
                }
                float ringGain = (uVariant == 0) ? 0.58 : (uVariant == 2) ? 2.25 : 1.85;
                float photonRing = exp(-abs(minR - 1.50) * 18.5) * ringGain;
                float beamBias = 1.0;
                if (uVariant != 0 && uDopplerEnabled > 0) {
                    vec3 safePosDir = (dot(pos, pos) > 1e-6) ? normalize(pos) : uDiskRight;
                    vec3 orbApprox = cross(uDiskNormal, safePosDir);
                    float bDot = dot(orbApprox, -rayDir);
                    beamBias = clamp(1.0 + bDot * 0.42, 0.65, 1.48);
                }
                vec3 photonCol = (uVariant == 0)
                    ? vec3(0.82, 0.88, 1.0)
                    : mix(vec3(1.0, 0.90, 0.72), vec3(0.96, 0.98, 1.0), clamp((beamBias - 0.95) * 1.2, 0.0, 0.7));
                accumCol += transmittance * photonCol * photonRing * beamBias * rimFeather;
                if (uHasBgTex <= 0.5) {
                    outAlpha = clamp(((1.0 - transmittance) + photonRing) * rimFeather, 0.0, 1.0);
                }
            } else {
                float innerRim = exp(-abs(minR - 1.44) * 24.0) * ((uVariant == 0) ? 0.14 : 0.42);
                accumCol += transmittance * vec3(1.0, 0.86, 0.66) * innerRim;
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
            vColor = mix(vec3(1.0), aColor, 0.78);
            vSize = aSize;
            float rawPt = aSize * uPixelScale;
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
            float spike = (vSize > 3.9 && uBloomEnabled > 0.5)
                ? (exp(-abs(c.x) * 34.0) + exp(-abs(c.y) * 34.0)) * (1.0 - d) * 0.24
                : 0.0;

            float intensity = (core + halo + spike) * vFlux;
            vec3 col = mix(vColor, vec3(1.0), core * 0.58);
            fragColor = vec4(col * intensity, clamp(intensity, 0.0, 1.0));
        }
    """

    /**
     * Overhauled analytical view-space optical-flow star streak vertex shader:
     * Uses exact perspective Jacobian on the sky unit sphere so streaks align accurately
     * in all 6-DOF motion directions (forward, reverse, strafe, fast travel) with zero behind-camera snaps.
     */
    const val STAR_STREAK_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec2 aQuad;       // x across [-1..1], y along [0..1]
        layout(location = 1) in vec3 aStarPos;
        layout(location = 2) in vec3 aStarColor;
        layout(location = 3) in float aStarSize;

        uniform mat4 uViewProjMatrix;
        uniform mat3 uViewRotMatrix;
        uniform float uProjScaleX;
        uniform float uProjScaleY;
        uniform vec3 uWorldVelDir;
        uniform float uStreakAmount; // 0 = stationary Airy PSF, 1 = deep warp streak
        uniform vec2 uViewportSize;
        uniform float uPixelScale;
        uniform float uStarBrightness;

        out vec2 vLocalPx;
        out vec3 vColor;
        out float vSize;
        out float vFlux;
        out float vRadiusPx;
        out float vStreakLenPx;
        out float vStretch;
        out vec2 vTexUv;

        void main() {
            vColor = mix(vec3(1.0), aStarColor, 0.88);
            vSize = aStarSize;
            float faintAtten = clamp(aStarSize / 2.15, 0.20, 1.40);
            vFlux = faintAtten * uStarBrightness;
            vTexUv = vec2(aQuad.x * 0.5 + 0.5, aQuad.y);

            vec4 clipHead = uViewProjMatrix * vec4(aStarPos, 1.0);
            if (clipHead.w <= 0.02) {
                gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
                vLocalPx = vec2(999.0);
                vRadiusPx = 1.0;
                vStreakLenPx = 0.0;
                vStretch = 0.0;
                return;
            }

            vec3 pView = uViewRotMatrix * aStarPos;
            vec3 pUnit = pView / max(length(pView), 1e-4);
            float zUnit = max(-pUnit.z, 0.12);
            float grazingFade = smoothstep(0.05, 0.26, -pUnit.z);
            vec3 vUnit = uViewRotMatrix * uWorldVelDir;

            // Analytical perspective optical-flow derivative in NDC/px
            vec2 flowNdc = vec2(
                -vUnit.x * zUnit - pUnit.x * vUnit.z,
                -vUnit.y * zUnit - pUnit.y * vUnit.z
            ) * vec2(uProjScaleX, uProjScaleY) / (zUnit * zUnit);

            // Trailing tail points opposite to optical flow velocity
            vec2 rawTailPx = -flowNdc * (uViewportSize * 0.5) * (uStreakAmount * 0.20) * grazingFade;
            float maxCapPx = min(uViewportSize.x, uViewportSize.y) * 0.20 * uStreakAmount;
            float rawLenPx = length(rawTailPx);
            float streakLenPx = (uStreakAmount > 0.002 && rawLenPx > 0.1)
                ? min(rawLenPx, maxCapPx)
                : 0.0;

            float radiusPx = clamp(aStarSize * uPixelScale * 0.82, 1.35, 10.5);
            float stretch = smoothstep(0.02, 0.15, uStreakAmount) * smoothstep(0.6, 8.0, streakLenPx);
            // Tight sleek optical needle cross-section at high speed
            float halfWidthPx = radiusPx * mix(1.0, 0.54, stretch);
            float padPx = halfWidthPx * 1.28;

            vec2 dirAlong = (rawLenPx > 1e-3) ? (rawTailPx / rawLenPx) : vec2(0.0, 1.0);
            vec2 dirAcross = vec2(-dirAlong.y, dirAlong.x);

            float alongStart = -padPx;
            float alongEnd = streakLenPx + padPx;
            float alongPx = mix(alongStart, alongEnd, aQuad.y);
            float acrossPx = aQuad.x * padPx;

            vec2 ndcHead = clipHead.xy / clipHead.w;
            vec2 pxHead = (ndcHead * 0.5 + 0.5) * uViewportSize;
            vec2 finalPx = pxHead + dirAcross * acrossPx + dirAlong * alongPx;
            vec2 finalNdc = (finalPx / max(uViewportSize, vec2(1.0))) * 2.0 - 1.0;

            vLocalPx = vec2(alongPx, acrossPx);
            vRadiusPx = halfWidthPx;
            vStreakLenPx = streakLenPx;
            vStretch = stretch;

            gl_Position = vec4(finalNdc * clipHead.w, clipHead.z, clipHead.w);
        }
    """

    const val STAR_STREAK_FRAG = """#version 300 es
        precision highp float;
        in vec2 vLocalPx;
        in vec3 vColor;
        in float vSize;
        in float vFlux;
        in float vRadiusPx;
        in float vStreakLenPx;
        in float vStretch;
        in vec2 vTexUv;

        uniform sampler2D uStarCoronaTex;
        uniform float uHasStarTex;
        uniform float uBloomEnabled;

        out vec4 fragColor;

        void main() {
            float t = (vStreakLenPx > 0.05) ? clamp(vLocalPx.x / vStreakLenPx, 0.0, 1.0) : 0.0;
            float segX = t * vStreakLenPx;
            float distPx = length(vLocalPx - vec2(segX, 0.0));
            float localRad = max(vRadiusPx * mix(1.0, mix(1.0, 0.34, t), vStretch), 0.32);
            float d = distPx / localRad;
            if (d > 1.25) discard;
            float edgeFeather = smoothstep(1.25, 0.70, d);

            float psfCore = exp(-d * d * 4.4) * edgeFeather;
            float psfHalo = exp(-d * 2.8) * 0.22 * edgeFeather;
            float spike = 0.0;
            if (vStretch < 0.85 && vSize > 3.7 && uBloomEnabled > 0.5) {
                if (uHasStarTex > 0.5) {
                    vec4 psf = texture(uStarCoronaTex, vTexUv);
                    psfCore = mix(psfCore, psf.g * edgeFeather, 0.52 * (1.0 - vStretch));
                    spike = psf.b * 0.34 * (1.0 - vStretch) * edgeFeather;
                } else {
                    vec2 c = vTexUv - vec2(0.5);
                    spike = (exp(-abs(c.x) * 32.0) + exp(-abs(c.y) * 32.0)) * max(1.0 - d, 0.0) * 0.22 * (1.0 - vStretch);
                }
            }

            // Smooth Gaussian-feathered tail envelope & authentic Planckian star color preservation
            float tailEnvelope = mix(1.0, pow(max(1.0 - t, 0.0), 1.35) * smoothstep(1.02, 0.82, t), vStretch);
            float headHotspot = exp(-(vLocalPx.x * vLocalPx.x) / max(localRad * localRad * 2.2, 0.5) - d * d * 4.2) * 0.48 * vStretch * edgeFeather;
            float energyNorm = 1.0 / (1.0 + vStreakLenPx * 0.045);

            float hdrGain = (vSize > 3.6 && uBloomEnabled > 0.5) ? 1.44 : 1.04;
            float intensity = ((psfCore + psfHalo + spike) * tailEnvelope + headHotspot) * vFlux * hdrGain * mix(1.0, energyNorm, vStretch * 0.78);
            if (intensity < 0.004) discard;

            vec3 warpTint = mix(vColor, vec3(0.88, 0.94, 1.0), vStretch * 0.09);
            vec3 col = mix(warpTint, vec3(1.0), clamp(psfCore * 0.34 + headHotspot * 0.35, 0.0, 0.72));
            fragColor = vec4(col * intensity, clamp(intensity, 0.0, 1.0));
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

        uniform int uDeepStyle;
        uniform int uVolSteps;
        uniform int uVolDetail;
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
                    float bulge = exp(-rBulge * 7.0) * 1.50;

                    float diskThick = mix(0.052, 0.025, smoothstep(0.1, 0.8, rCyl));
                    float diskEnv = exp(-abs(p.y) / diskThick) * exp(-rCyl * 1.80) * (1.0 - smoothstep(0.72, 0.98, rCyl));

                    float phi = (rCyl > 1e-5) ? atan(p.z, p.x) : 0.0;
                    float twist = 3.20 * log(rCyl + 0.09);
                    float spiralPhase = uArmCount * (phi - twist) + snoise(p * 3.1 + sOff) * 0.88;
                    float armWave = pow(max(0.5 + 0.5 * cos(spiralPhase), 1e-4), 2.5);

                    float bar = 0.0;
                    if (uDeepStyle == 1) {
                        float barDist = length(vec3(p.x * 0.55, p.y * 2.2, p.z * 2.6));
                        bar = exp(-barDist * 7.5) * 0.95;
                    }

                    float clumping = useMultiOctave
                        ? (0.55 + 0.45 * fbm2(p * 5.8 + sOff))
                        : (0.55 + 0.45 * snoise(p * 5.8 + sOff));
                    float h2Knots = smoothstep(0.62, 0.90, armWave * clumping) * smoothstep(0.16, 0.44, rCyl);

                    float dustLanePhase = pow(max(0.5 + 0.5 * cos(spiralPhase + 0.62), 1e-4), 3.0);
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

                    emitDens = (bulge + bar + diskEnv * (0.24 + armWave * 1.28) * clumping) * 1.70;
                    vec3 bulgeTint = vec3(1.0, 0.85, 0.60);
                    vec3 youngBlue = mix(vec3(0.48, 0.72, 1.0), uPrimaryColor, 0.55);
                    vec3 armTint = mix(uSecondaryColor, youngBlue, smoothstep(0.14, 0.68, rCyl));
                    vec3 h2Tint = vec3(1.0, 0.34, 0.66);
                    emitCol = mix(armTint, bulgeTint, clamp(bulge * 1.25 + bar * 0.75, 0.0, 1.0));
                    emitCol = mix(emitCol, h2Tint, clamp(h2Knots * 0.84, 0.0, 0.84));
                } else if (uDeepStyle == 2) {
                    float rEll = length(vec3(p.x, p.y * 1.35, p.z));
                    float spheroid = exp(-sqrt(max(rEll, 0.0)) * 4.0) * 1.38 * (1.0 - smoothstep(0.68, 0.98, rEll));
                    if (uHasDeepTex > 0.5) {
                        vec4 eTex = texture(uGalEllTex, clamp(p.xz * 0.5 + 0.5, vec2(0.01), vec2(0.99)));
                        spheroid = mix(spheroid, eTex.r * 1.40, 0.35);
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
                    emitDens = (shell + polarLobe) * fil * 1.55 + exp(-r * 8.5) * 0.76;
                    emitCol = mix(uPrimaryColor, uSecondaryColor, smoothstep(0.42, 0.70, r));
                } else if (uDeepStyle == 6) {
                    float r = sqrt(r2);
                    float shell = exp(-pow((r - 0.62) * 5.2, 2.0));
                    float fil = pow(max(1.0 - abs(snoise(p * 5.2 + sOff)), 1e-4), 2.5);
                    if (uHasDeepTex > 0.5) {
                        vec4 nTex = texture(uNebulaTex, fract((p.xy + p.yz * 0.4) * 0.5 + 0.5));
                        fil = max(fil, nTex.g * 0.92);
                    }
                    emitDens = shell * (0.25 + fil * 1.90) * (1.0 - smoothstep(0.75, 0.98, r));
                    emitCol = mix(uSecondaryColor, uPrimaryColor, fil);
                } else if (uDeepStyle == 7) {
                    // Style 7: Lenticular (S0) Galaxy - prominent warm bulge + smooth dust-poor stellar disk
                    if (abs(p.y) > 0.34 && r2 > 0.16) continue;
                    float rCyl = length(p.xz);
                    float rBulge = length(vec3(p.x, p.y * 1.75, p.z));
                    float bulge = exp(-rBulge * 6.8) * 1.55;
                    float diskThick = mix(0.068, 0.032, smoothstep(0.1, 0.85, rCyl));
                    float diskEnv = exp(-abs(p.y) / diskThick) * exp(-rCyl * 2.15) * (1.0 - smoothstep(0.70, 0.97, rCyl));
                    float subtleShell = 0.88 + 0.12 * cos(rCyl * 22.0);
                    if (uHasDeepTex > 0.5) {
                        vec4 eTex = texture(uGalEllTex, clamp(p.xz * 0.5 + 0.5, vec2(0.01), vec2(0.99)));
                        diskEnv = mix(diskEnv, diskEnv * (0.75 + eTex.r * 0.6), 0.35);
                    }
                    emitDens = (bulge + diskEnv * 0.85 * subtleShell) * 1.45;
                    emitCol = mix(uSecondaryColor, uPrimaryColor, clamp(bulge * 0.95, 0.0, 1.0));
                    if (uHasDustRing > 0.5) {
                        float warpY = sin(p.x * 3.8 + p.z * 2.4) * 0.025;
                        float ringBand = exp(-pow((rCyl - 0.42) * 4.5, 2.0)) * exp(-abs(p.y - warpY) / 0.024);
                        dustDens = ringBand * (0.65 + 0.35 * snoise(p * 8.5 + sOff)) * 6.2;
                    }
                } else if (uDeepStyle == 8) {
                    // Style 8: Ring Galaxy (Hoag's Object / Cartwheel) - isolated yellow core + luminous blue/H-II outer ring + spokes
                    if (abs(p.y) > 0.28 && r2 > 0.14) continue;
                    float rCyl = length(p.xz);
                    float rBulge = length(vec3(p.x, p.y * 1.6, p.z));
                    float bulge = exp(-rBulge * 7.6) * 1.52;
                    float ringProfile = exp(-pow((rCyl - 0.62) * 8.6, 2.0)) * exp(-abs(p.y) / 0.030);
                    float phi = (rCyl > 1e-5) ? atan(p.z, p.x) : 0.0;
                    float spokes = pow(max(0.5 + 0.5 * cos(phi * 7.0 + snoise(p * 3.4 + sOff) * 1.1), 1e-4), 3.0)
                        * smoothstep(0.18, 0.34, rCyl) * (1.0 - smoothstep(0.56, 0.66, rCyl)) * exp(-abs(p.y) / 0.026);
                    float clump = useMultiOctave ? (0.60 + 0.40 * fbm2(p * 6.5 + sOff)) : (0.60 + 0.40 * snoise(p * 6.5 + sOff));
                    float h2Knots = smoothstep(0.65, 0.92, ringProfile * clump);
                    dustDens = ringProfile * smoothstep(0.20, 0.55, snoise(p * 8.0 - sOff)) * 3.2;
                    emitDens = (bulge + ringProfile * clump * 1.75 + spokes * 0.42) * 1.50;
                    vec3 coreGold = mix(vec3(1.0, 0.84, 0.55), uSecondaryColor, 0.35);
                    vec3 ringBlue = mix(vec3(0.45, 0.72, 1.0), uPrimaryColor, 0.55);
                    vec3 h2Tint = vec3(1.0, 0.34, 0.66);
                    emitCol = mix(ringBlue, coreGold, clamp(bulge * 1.25, 0.0, 1.0));
                    emitCol = mix(emitCol, h2Tint, clamp(h2Knots * 0.82, 0.0, 0.82));
                } else if (uDeepStyle == 9) {
                    // Style 9: Interacting / Merging Galaxies (Antennae / Mice) - dual cores + tidal bridge + curved tidal tails
                    vec3 cA = vec3(-0.22, 0.04, -0.10);
                    vec3 cB = vec3(0.24, -0.04, 0.12);
                    float coreA = exp(-length(p - cA) * 7.4) * 1.48;
                    float coreB = exp(-length(p - cB) * 7.8) * 1.42;
                    float bridgeDist = length(vec3(p.x * 0.65, p.y * 2.2, (p.z - p.x * 0.46) * 2.5));
                    float bridge = exp(-bridgeDist * 6.5) * 0.95;
                    float tailCurve = abs(p.z - sin(p.x * 3.1 + 0.4) * 0.36);
                    float tailEnv = exp(-tailCurve * 7.2) * exp(-abs(p.y) / 0.065) * smoothstep(0.15, 0.45, length(p.xz)) * (1.0 - smoothstep(0.75, 0.98, length(p)));
                    float clump = useMultiOctave ? (0.55 + 0.45 * fbm2(p * 5.2 + sOff)) : (0.55 + 0.45 * snoise(p * 5.2 + sOff));
                    float h2Knots = smoothstep(0.62, 0.88, (bridge + tailEnv) * clump);
                    dustDens = (bridge + tailEnv) * smoothstep(0.18, 0.58, snoise(p * 7.2 + sOff)) * 3.8;
                    emitDens = (coreA + coreB + (bridge + tailEnv * 1.35) * clump) * 1.48;
                    vec3 coreWarm = vec3(1.0, 0.85, 0.62);
                    vec3 tailBlue = mix(uPrimaryColor, uSecondaryColor, 0.35);
                    vec3 h2Tint = vec3(1.0, 0.34, 0.66);
                    emitCol = mix(tailBlue, coreWarm, clamp((coreA + coreB) * 0.95, 0.0, 1.0));
                    emitCol = mix(emitCol, h2Tint, clamp(h2Knots * 0.85, 0.0, 0.85));
                } else if (uDeepStyle == 10) {
                    // Style 10: Cosmic Web Filament / Supercluster Sheet & Virialized NFW Cluster Halo
                    float r = sqrt(r2);
                    float sheetEnv = exp(-abs(p.y) * 2.4) * 0.72 + 0.28;
                    float env = (1.0 - smoothstep(0.55, 0.98, r)) * sheetEnv;
                    float web1 = ridgedFbm3(p * 2.4 + sOff);
                    float web2 = useMultiOctave ? ridgedFbm3(p * 4.8 - sOff * 0.7) : web1;
                    float filaments = pow(clamp(web1 * 0.68 + web2 * 0.32, 0.0, 1.0), 2.2);
                    float clusterHalo = exp(-r * 3.8) * 0.55;
                    emitDens = (filaments * 0.85 + clusterHalo) * env * 0.42;
                    dustDens = 0.0;
                    emitCol = mix(uPrimaryColor, uSecondaryColor, clamp(clusterHalo * 1.4, 0.0, 1.0));
                } else if (uDeepStyle == 11) {
                    // Style 11: Cosmic Void Underdensity (empty interior cavity framed by faint boundary walls)
                    float r = sqrt(r2);
                    float voidInterior = smoothstep(0.58, 0.82, r);
                    float wallBand = exp(-pow((r - 0.86) * 8.0, 2.0)) * (1.0 - smoothstep(0.92, 0.99, r));
                    float wallFilaments = 0.35 + 0.65 * ridgedFbm3(p * 3.2 + sOff);
                    emitDens = wallBand * wallFilaments * voidInterior * 0.30;
                    dustDens = 0.0;
                    emitCol = mix(uPrimaryColor * 0.55, uSecondaryColor, wallFilaments * 0.75);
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
                    emitDens = smoothstep(-0.14, 0.42, gas + texEmission) * env * coreIllum * 1.48;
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
            fragColor = vec4(min(accumRgb, vec3(12.0)), outAlpha);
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
        out float vDistFade;

        void main() {
            vColor = aColor;
            vKind = aKind;
            vec4 worldPos = uModelMatrix * vec4(aPosition, 1.0);
            vec3 camPos = uCamRelativePos + worldPos.xyz;
            vec4 clip = uViewProjMatrix * vec4(camPos, 1.0);
            if (clip.w <= 0.02) {
                gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
                gl_PointSize = 1.0;
                vDistFade = 0.0;
                return;
            }
            gl_Position = clip;
            float dist = max(length(camPos), 0.08);
            vDistFade = smoothstep(0.05, 0.35, dist);
            gl_PointSize = clamp((aSize * uPointScale) / dist, 1.5, min(max(uMaxPointPx, 4.0), 40.0));
        }
    """

    const val GALAXY_FRAG = """#version 300 es
        precision highp float;
        in vec3 vColor;
        in float vKind;
        in float vDistFade;
        uniform float uAlpha;
        out vec4 fragColor;

        void main() {
            vec2 c = gl_PointCoord - vec2(0.5);
            float d2 = dot(c, c) * 4.0;
            if (d2 >= 1.0) discard;
            float edgeFeather = smoothstep(1.0, 0.62, d2);

            if (vKind > 0.5 && vKind < 1.5) {
                float core = exp(-d2 * 10.5);
                float halo = exp(-d2 * 3.1) * 0.26;
                vec3 col = mix(vColor, vec3(1.0), core * 0.55);
                float intensity = (core + halo) * uAlpha * edgeFeather * vDistFade;
                fragColor = vec4(min(col * intensity, vec3(5.0)), clamp(intensity, 0.0, 1.0));
            } else {
                float puff = exp(-d2 * 2.8) * (0.76 + 0.24 * cos(c.x * 7.0 + c.y * 5.0)) * edgeFeather;
                fragColor = vec4(min(vColor * puff * 0.40 * vDistFade, vec3(4.0)), puff * uAlpha * 0.40 * vDistFade);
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
        out float vDistFade;

        void main() {
            vUv = aQuad * 0.5 + 0.5;
            vColor = aColor;
            vKind = aKind;
            vec4 worldPos = uModelMatrix * vec4(aLocalPos, 1.0);
            vec3 centerCam = uCamRelativePos + worldPos.xyz;
            float dist = max(length(centerCam), 0.05);
            vDistFade = smoothstep(0.06, 0.40, dist / max(uRenderRadius, 1e-4));
            float billboardR = min(aScale * uRenderRadius, dist * 0.22);
            vec3 camPos = centerCam
                + uCamRight * (aQuad.x * billboardR)
                + uCamUp * (aQuad.y * billboardR);
            vec4 clip = uViewProjMatrix * vec4(camPos, 1.0);
            if (clip.w <= 0.02) {
                gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
                vDistFade = 0.0;
                return;
            }
            gl_Position = clip;
        }
    """

    const val GALAXY_INST_FRAG = """#version 300 es
        precision highp float;
        in vec2 vUv;
        in vec3 vColor;
        in float vKind;
        in float vDistFade;

        uniform sampler2D uStarCoronaTex;
        uniform float uHasStarTex;
        uniform float uAlpha;

        out vec4 fragColor;

        void main() {
            vec2 c = vUv - vec2(0.5);
            float d2 = dot(c, c) * 4.0;
            if (d2 >= 1.0) discard;
            float edgeFeather = smoothstep(1.0, 0.62, d2);

            float glow = exp(-d2 * 6.8);
            float halo = exp(-d2 * 2.7) * 0.34;
            if (uHasStarTex > 0.5) {
                vec4 psf = texture(uStarCoronaTex, vUv);
                glow = mix(glow, psf.g, 0.55);
                halo = mix(halo, psf.r * 0.50, 0.55);
            }
            float gain = (vKind > 1.5) ? 0.95 : 0.85;
            vec3 col = mix(vColor, vec3(1.0), glow * 0.42);
            float alpha = clamp((glow + halo) * uAlpha * gain * edgeFeather * vDistFade, 0.0, 1.0);
            fragColor = vec4(min(col * alpha * 1.15, vec3(5.0)), alpha);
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
        precision highp float;
        layout(location = 0) in vec2 aQuad;
        out vec2 vUv;
        void main() {
            vUv = aQuad * 0.5 + 0.5;
            gl_Position = vec4(aQuad, 0.0, 1.0);
        }
    """

    const val BLOOM_BRIGHT_FRAG = """#version 300 es
        precision highp float;
        in vec2 vUv;
        uniform sampler2D uSceneTex;
        uniform float uExposure;
        out vec4 fragColor;
        void main() {
            vec3 col = texture(uSceneTex, vUv).rgb;
            if (any(isnan(col)) || any(isinf(col))) col = vec3(0.0);
            col = clamp(col, vec3(0.0), vec3(32.0));
            vec3 exposed = col * max(uExposure, 0.05);
            float luma = dot(exposed, vec3(0.2126, 0.7152, 0.0722));
            float excess = max(luma - 0.98, 0.0);
            float knee = smoothstep(0.94, 1.22, luma);
            vec3 bloomOut = exposed * (knee + excess * 0.40);
            fragColor = vec4(min(bloomOut, vec3(12.0)), 1.0);
        }
    """

    const val BLOOM_BLUR_FRAG = """#version 300 es
        precision highp float;
        in vec2 vUv;
        uniform sampler2D uSourceTex;
        uniform vec2 uTexelStep;
        out vec4 fragColor;
        vec3 safeSample(vec2 uv) {
            vec3 c = texture(uSourceTex, uv).rgb;
            if (any(isnan(c)) || any(isinf(c))) return vec3(0.0);
            return clamp(c, vec3(0.0), vec3(16.0));
        }
        void main() {
            vec3 sum = safeSample(vUv) * 0.227027;
            sum += safeSample(vUv + uTexelStep * 1.0) * 0.1945946;
            sum += safeSample(vUv - uTexelStep * 1.0) * 0.1945946;
            sum += safeSample(vUv + uTexelStep * 2.0) * 0.1216216;
            sum += safeSample(vUv - uTexelStep * 2.0) * 0.1216216;
            sum += safeSample(vUv + uTexelStep * 3.0) * 0.054054;
            sum += safeSample(vUv - uTexelStep * 3.0) * 0.054054;
            sum += safeSample(vUv + uTexelStep * 4.0) * 0.016216;
            sum += safeSample(vUv - uTexelStep * 4.0) * 0.016216;
            fragColor = vec4(sum, 1.0);
        }
    """

    const val BLOOM_COMPOSITE_FRAG = """#version 300 es
        precision highp float;
        in vec2 vUv;
        uniform sampler2D uSceneTex;
        uniform sampler2D uBloomTex;
        uniform float uBloomStrength;
        uniform float uExposure;
        out vec4 fragColor;

        vec3 acesFilmicToneMap(vec3 x) {
            return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
        }

        void main() {
            vec3 sceneCol = texture(uSceneTex, vUv).rgb;
            if (any(isnan(sceneCol)) || any(isinf(sceneCol))) sceneCol = vec3(0.0);
            sceneCol = clamp(sceneCol, vec3(0.0), vec3(32.0));

            vec3 bloomCol = vec3(0.0);
            if (uBloomStrength > 0.001) {
                bloomCol = texture(uBloomTex, vUv).rgb * uBloomStrength;
                if (any(isnan(bloomCol)) || any(isinf(bloomCol))) bloomCol = vec3(0.0);
                bloomCol = clamp(bloomCol, vec3(0.0), vec3(16.0));
            }

            vec3 combined = sceneCol * max(uExposure, 0.05) + bloomCol;
            vec3 mapped = acesFilmicToneMap(combined);
            fragColor = vec4(mapped, 1.0);
        }
    """

    /**
     * Downsamples full HDR scene texture to a 16x16 RGBA8 log-luminance map using a 4x4 stratified
     * kernel per cell. Extreme star/specular peaks are soft-capped so pinpoint stars don't crush space.
     * Log2 luminance is encoded across [-7.5 .. +4.5] in the R channel.
     */
    const val LUMINANCE_LOG_FRAG = """#version 300 es
        precision highp float;
        in vec2 vUv;
        uniform sampler2D uSceneTex;
        uniform vec2 uTexelSize;
        out vec4 fragColor;

        void main() {
            float logSum = 0.0;
            float brightFrac = 0.0;
            vec2 baseUv = vUv - uTexelSize * 1.5;
            for (int y = 0; y < 4; y++) {
                for (int x = 0; x < 4; x++) {
                    vec2 uv = clamp(baseUv + vec2(float(x), float(y)) * uTexelSize, vec2(0.001), vec2(0.999));
                    vec3 c = texture(uSceneTex, uv).rgb;
                    if (any(isnan(c)) || any(isinf(c))) c = vec3(0.0);
                    float luma = clamp(dot(c, vec3(0.2126, 0.7152, 0.0722)), 0.0, 3.2);
                    brightFrac += step(0.85, luma);
                    float logL = log2(max(luma, 0.0055));
                    logSum += logL;
                }
            }
            float avgLog = logSum / 16.0;
            float normLog = clamp((avgLog - (-7.5)) / (4.5 - (-7.5)), 0.0, 1.0);
            fragColor = vec4(normLog, brightFrac / 16.0, 0.0, 1.0);
        }
    """

    /**
     * Averages a 4x4 block of the 16x16 log-luminance texture into a 4x4 RGBA8 readback target.
     */
    const val LUMINANCE_DOWN_FRAG = """#version 300 es
        precision highp float;
        in vec2 vUv;
        uniform sampler2D uSourceTex;
        uniform vec2 uTexelSize;
        out vec4 fragColor;

        void main() {
            vec2 baseUv = vUv - uTexelSize * 1.5;
            vec4 sum = vec4(0.0);
            for (int y = 0; y < 4; y++) {
                for (int x = 0; x < 4; x++) {
                    vec2 uv = clamp(baseUv + vec2(float(x), float(y)) * uTexelSize, vec2(0.001), vec2(0.999));
                    sum += texture(uSourceTex, uv);
                }
            }
            fragColor = sum / 16.0;
        }
    """
}

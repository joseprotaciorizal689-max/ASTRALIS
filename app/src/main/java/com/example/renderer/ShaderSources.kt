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
    """

    const val PLANET_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPosition;
        layout(location = 1) in vec3 aNormal;

        uniform mat4 uModelMatrix;
        uniform mat4 uViewProjMatrix;
        uniform vec3 uCamRelativePos; // object center relative to camera in render units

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

    const val PLANET_FRAG = """#version 300 es
        precision highp float;
        in vec3 vObjNormal;
        in vec3 vWorldNormal;
        in vec3 vFragFromCam;

        uniform int uStyle;
        uniform float uTime;
        uniform float uSeed;
        uniform float uCloudsEnabled;
        uniform vec3 uSunDir;
        uniform vec3 uPrimaryColor;
        uniform vec3 uSecondaryColor;
        uniform vec3 uAtmoColor;

        out vec4 fragColor;

        $NOISE_GLSL

        void main() {
            vec3 N = normalize(vWorldNormal);
            vec3 V = normalize(-vFragFromCam);
            vec3 L = normalize(uSunDir);
            vec3 p = normalize(vObjNormal);
            vec3 seedOffset = vec3(uSeed * 1.37, uSeed * 2.91, uSeed * 0.73);

            // Style 10: Self-luminous Star Plasma
            if (uStyle == 10) {
                float gran = fbm(p * 7.5 + vec3(uTime * 0.08, -uTime * 0.05, uTime * 0.06));
                float spot = smoothstep(0.42, 0.62, snoise(p * 3.8 + vec3(uTime * 0.02)));
                float ndotv = max(dot(N, V), 0.0);
                float limb = pow(ndotv, 0.42);
                vec3 coreCol = mix(uSecondaryColor, uPrimaryColor, clamp(0.55 + gran * 0.55, 0.0, 1.0));
                coreCol *= (1.0 - spot * 0.45);
                coreCol = mix(uSecondaryColor * 0.85, coreCol * 1.35, limb);
                fragColor = vec4(coreCol, 1.0);
                return;
            }

            float ndotl = dot(N, L);
            float dayFactor = smoothstep(-0.14, 0.22, ndotl);
            float twilight = exp(-abs(ndotl) * 10.0) * 0.45;
            vec3 H = normalize(L + V);

            // Micro-relief bump normal perturbation for crisp terrain close-ups
            float h0 = fbm(p * 18.0 + seedOffset * 0.05);
            float hx = fbm((p + vec3(0.004, 0.0, 0.0)) * 18.0 + seedOffset * 0.05);
            float hy = fbm((p + vec3(0.0, 0.004, 0.0)) * 18.0 + seedOffset * 0.05);
            vec3 grad = vec3(hx - h0, hy - h0, 0.0) * 14.0;
            vec3 bumpN = normalize(N - grad);
            float bumpNdotl = dot(bumpN, L);
            float terrainDay = smoothstep(-0.14, 0.25, mix(ndotl, bumpNdotl, 0.45));

            vec3 albedo = uPrimaryColor;
            float specular = 0.0;
            vec3 nightEmissive = vec3(0.0);
            float useBump = 0.0;

            if (uStyle == 0) {
                // EARTH: continents, bathymetry oceans, polar ice, clouds & night city lights
                float cont = fbm(p * 2.15 + seedOffset * 0.01);
                float detail = fbm(p * 9.5 + vec3(3.2));
                float height = cont + detail * 0.24;
                float lat = abs(p.y);
                float iceMask = smoothstep(0.76, 0.90, lat + cont * 0.08);

                if (height < 0.03) {
                    // Ocean with coastal shallows
                    float shallow = smoothstep(-0.22, 0.03, height);
                    vec3 deepOcean = vec3(0.02, 0.09, 0.28);
                    vec3 coastal = vec3(0.05, 0.34, 0.52);
                    albedo = mix(deepOcean, coastal, shallow);
                    float specMask = 1.0 - iceMask;
                    specular = pow(max(dot(N, H), 0.0), 42.0) * 0.55 * specMask;
                } else {
                    useBump = 1.0;
                    // Land biomes: lush coastal, arid belts, alpine peaks
                    float arid = smoothstep(0.15, 0.45, 1.0 - abs(lat - 0.32) * 3.0) * smoothstep(-0.1, 0.4, snoise(p * 4.0));
                    vec3 forest = vec3(0.09, 0.29, 0.13);
                    vec3 desert = vec3(0.62, 0.51, 0.33);
                    vec3 mountain = vec3(0.42, 0.39, 0.36);
                    albedo = mix(forest, desert, arid);
                    albedo = mix(albedo, mountain, smoothstep(0.28, 0.55, height));
                    albedo = mix(albedo, vec3(0.92, 0.95, 0.98), smoothstep(0.55, 0.72, height));

                    // City lights along populated coastal & temperate lowlands on the night side!
                    float cityNoise = snoise(p * 28.0) * snoise(p * 62.0);
                    float coastalBelt = 1.0 - smoothstep(0.03, 0.26, height);
                    float tempLat = 1.0 - smoothstep(0.48, 0.75, lat);
                    float cities = smoothstep(0.14, 0.34, cityNoise) * coastalBelt * tempLat;
                    float nightMask = smoothstep(0.08, -0.22, ndotl);
                    nightEmissive = vec3(1.0, 0.72, 0.32) * cities * nightMask * 1.45;
                }
                albedo = mix(albedo, vec3(0.92, 0.96, 1.0), iceMask);

                // Animated swirling weather clouds
                if (uCloudsEnabled > 0.5) {
                    vec3 cloudPos = p * 3.2 + vec3(uTime * 0.008, 0.0, uTime * 0.004);
                    float warp = fbm(cloudPos + vec3(fbm(cloudPos * 1.4)));
                    float cloud = smoothstep(0.08, 0.48, warp);
                    albedo = mix(albedo, vec3(0.95, 0.97, 1.0), cloud * 0.85);
                    specular *= (1.0 - cloud * 0.9);
                    nightEmissive *= (1.0 - cloud * 0.75);
                }
            } else if (uStyle == 1) {
                // MERCURY / MOON: heavily cratered regolith
                float baseNoise = fbm(p * 3.5 + seedOffset);
                float c1 = abs(snoise(p * 9.0 + seedOffset));
                float c2 = abs(snoise(p * 22.0 + seedOffset * 1.7));
                float craters = smoothstep(0.0, 0.25, c1) * 0.35 + smoothstep(0.0, 0.22, c2) * 0.25;
                float maria = smoothstep(-0.25, 0.2, baseNoise);
                albedo = mix(uSecondaryColor, uPrimaryColor, maria) * (0.65 + craters * 0.65);
            } else if (uStyle == 2) {
                // VENUS / TITAN: thick super-rotating cloud chevrons
                float swirl = fbm(vec3(p.x * 2.2 + uTime * 0.015, p.y * 5.0, p.z * 2.2));
                float bands = 0.5 + 0.5 * sin(p.y * 12.0 + swirl * 3.5);
                albedo = mix(uSecondaryColor, uPrimaryColor, bands * 0.8 + swirl * 0.2);
            } else if (uStyle == 3) {
                // MARS: rusty highlands, dark basaltic lowlands, polar CO2 ice caps
                float terrain = fbm(p * 3.2 + seedOffset);
                float fine = fbm(p * 12.0);
                float ice = smoothstep(0.84, 0.94, abs(p.y) + terrain * 0.04);
                albedo = mix(uSecondaryColor, uPrimaryColor, smoothstep(-0.25, 0.32, terrain + fine * 0.2));
                albedo = mix(albedo, vec3(0.94, 0.92, 0.90), ice);
            } else if (uStyle == 4 || uStyle == 5 || uStyle == 6 || uStyle == 7) {
                // GAS & ICE GIANTS: zonal jet bands + storms
                float turb = fbm(vec3(p.x * 3.0 + uTime * 0.012, p.y * 11.0, p.z * 3.0) + seedOffset);
                float freq = (uStyle == 4) ? 24.0 : (uStyle == 5) ? 18.0 : 12.0;
                float band = 0.5 + 0.5 * sin(p.y * freq + turb * 2.6);
                albedo = mix(uSecondaryColor, uPrimaryColor, band);
                if (uStyle == 4) {
                    // Great Red Spot
                    vec3 spotCenter = normalize(vec3(0.82, -0.35, 0.45));
                    float dSpot = length((p - spotCenter) * vec3(1.0, 1.8, 1.0));
                    float grs = 1.0 - smoothstep(0.08, 0.21, dSpot + turb * 0.02);
                    albedo = mix(albedo, vec3(0.82, 0.30, 0.18), grs * 0.88);
                } else if (uStyle == 7) {
                    // High-altitude white methane cirrus streaks on Neptune
                    float cirrus = smoothstep(0.32, 0.52, fbm(vec3(p.x * 2.0, p.y * 14.0, p.z * 2.0)));
                    albedo = mix(albedo, vec3(0.82, 0.92, 1.0), cirrus * 0.45);
                }
            } else if (uStyle == 8) {
                // ICE DWARF / EUROPA / PLUTO
                float n = fbm(p * 3.8 + seedOffset);
                float cracks = 1.0 - smoothstep(0.0, 0.07, abs(snoise(p * 11.0 + seedOffset)));
                albedo = mix(uPrimaryColor, uSecondaryColor, smoothstep(0.0, 0.45, n));
                albedo = mix(albedo, uSecondaryColor * 0.75, cracks * 0.5);
            } else {
                // PROCEDURAL EXOPLANETS (Ocean / Lava / Desert)
                float h = fbm(p * 2.8 + seedOffset);
                if (uStyle == 9) {
                    // Ocean world
                    if (h < 0.05) {
                        albedo = mix(vec3(0.03, 0.14, 0.38), uPrimaryColor, smoothstep(-0.3, 0.05, h));
                        specular = pow(max(dot(N, H), 0.0), 36.0) * 0.5;
                    } else {
                        albedo = mix(vec3(0.16, 0.38, 0.24), uSecondaryColor, smoothstep(0.05, 0.45, h));
                    }
                } else if (uStyle == 11) {
                    // Molten lava world with glowing tectonic magma rivers on night side
                    float fissure = 1.0 - smoothstep(0.0, 0.10, abs(snoise(p * 6.5 + seedOffset)));
                    albedo = mix(vec3(0.12, 0.10, 0.10), uSecondaryColor, smoothstep(-0.2, 0.4, h));
                    nightEmissive = vec3(1.0, 0.35, 0.05) * fissure * 1.8;
                } else {
                    // Arid exoplanet
                    albedo = mix(uSecondaryColor, uPrimaryColor, smoothstep(-0.3, 0.4, h));
                }
            }

            // Atmospheric horizon scattering tint near limb
            float effectiveDay = mix(dayFactor, terrainDay, useBump);
            float fresnel = pow(1.0 - max(dot(N, V), 0.0), 3.2);
            vec3 litColor = albedo * (effectiveDay + 0.045) + vec3(specular * dayFactor);
            litColor += uAtmoColor * fresnel * (dayFactor * 0.65 + twilight);
            litColor += nightEmissive;

            fragColor = vec4(litColor, 1.0);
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
        uniform vec3 uAtmoColor;
        uniform float uDensity;
        uniform float uAltitudeHaze; // 0 in deep space -> 1 inside atmosphere
        uniform int uQuality;

        out vec4 fragColor;

        void main() {
            vec3 N = normalize(vWorldNormal);
            vec3 V = normalize(-vFragFromCam);
            vec3 L = normalize(uSunDir);

            // Outer limb Rayleigh glow from orbit, shifting to smooth overhead sky dome when inside atmosphere
            float ndotv = abs(dot(N, V));
            float outerRim = pow(clamp(1.0 - ndotv, 0.0, 1.0), 3.2);
            float innerSky = mix(0.32, 0.78, clamp(1.0 - ndotv, 0.0, 1.0));
            float scatterProfile = mix(outerRim, innerSky, uAltitudeHaze);

            float ndotl = dot(N, L);
            float day = smoothstep(-0.32, 0.35, ndotl);

            // Mie forward scattering halo + sunset terminator warmth
            float mie = (uQuality >= 2) ? pow(max(dot(-V, L), 0.0), 5.0) * 0.45 : 0.0;
            float sunset = exp(-abs(ndotl) * 5.5) * 0.55;
            vec3 scatterCol = mix(uAtmoColor, vec3(1.0, 0.52, 0.24), sunset * 0.65);

            float alpha = clamp((scatterProfile * 0.85 + mie * 0.3) * day * uDensity, 0.0, 0.90);
            fragColor = vec4(scatterCol * (1.1 + mie), alpha);
        }
    """

    const val RING_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPosition; // local ring space (y=0)
        layout(location = 1) in float aRadialT; // 0..1 from inner to outer radius

        uniform mat4 uModelMatrix;
        uniform mat4 uViewProjMatrix;
        uniform vec3 uCamRelativePos;

        out float vRadialT;
        out vec3 vLocalWorldPos;

        void main() {
            vec4 worldPos = uModelMatrix * vec4(aPosition, 1.0);
            vLocalWorldPos = worldPos.xyz;
            vRadialT = aRadialT;
            gl_Position = uViewProjMatrix * vec4(uCamRelativePos + worldPos.xyz, 1.0);
        }
    """

    const val RING_FRAG = """#version 300 es
        precision highp float;
        in float vRadialT;
        in vec3 vLocalWorldPos;

        uniform vec3 uRingColor;
        uniform vec3 uSunDir;
        uniform float uPlanetRadiusRender;

        out vec4 fragColor;

        void main() {
            float t = vRadialT;
            // Multi-band ring structure + sharp Cassini Division around 0.63
            float bands = 0.65 + 0.35 * sin(t * 95.0) * cos(t * 27.0);
            float cassini = 1.0 - smoothstep(0.0, 0.045, abs(t - 0.63));
            float encke = 1.0 - smoothstep(0.0, 0.015, abs(t - 0.88));
            float edgeFade = smoothstep(0.0, 0.07, t) * (1.0 - smoothstep(0.92, 1.0, t));
            float density = clamp((bands * 0.72 + 0.22) * edgeFade * (1.0 - cassini * 0.92) * (1.0 - encke * 0.7), 0.0, 0.92);

            // Analytical planet shadow cast onto ring plane
            vec3 L = normalize(uSunDir);
            float proj = dot(vLocalWorldPos, L);
            float shadow = 1.0;
            if (proj < 0.0) {
                vec3 perp = vLocalWorldPos - L * proj;
                float distToAxis = length(perp);
                shadow = smoothstep(uPlanetRadiusRender * 0.97, uPlanetRadiusRender * 1.04, distToAxis);
            }

            vec3 tint = mix(uRingColor * 0.75, uRingColor * 1.15, sin(t * 14.0) * 0.5 + 0.5);
            fragColor = vec4(tint * (0.06 + 0.94 * shadow), density);
        }
    """

    const val BLACKHOLE_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec2 aQuad; // -1..1

        uniform mat4 uViewProjMatrix;
        uniform vec3 uCamRelativePos;
        uniform vec3 uCamRight;
        uniform vec3 uCamUp;
        uniform float uBillboardRadius;

        out vec2 vUv;
        out vec3 vRayOffset;

        void main() {
            vUv = aQuad;
            vec3 offset = (uCamRight * aQuad.x + uCamUp * aQuad.y) * uBillboardRadius;
            vRayOffset = uCamRelativePos + offset;
            gl_Position = uViewProjMatrix * vec4(vRayOffset, 1.0);
        }
    """

    const val BLACKHOLE_FRAG = """#version 300 es
        precision highp float;
        in vec2 vUv;

        uniform float uTime;
        uniform vec3 uPrimaryColor;
        uniform vec3 uSecondaryColor;
        uniform float uDiskTilt;
        uniform int uQuality;

        out vec4 fragColor;

        $NOISE_GLSL

        void main() {
            // Impact parameter in normalized event horizon units (horizon at r = 0.23)
            vec2 p = vUv;
            float r = length(p);
            if (r > 1.0) discard;

            float horizonR = 0.21;
            float photonR = 0.235;

            // Gravitational deflection bends outer rays around the Schwarzschild photon sphere
            vec2 dir = (r > 0.0001) ? p / r : vec2(1.0, 0.0);
            float bend = 0.075 / max(r - horizonR * 0.75, 0.05);

            // Primary tilted equatorial accretion disk
            vec2 diskP = vec2(p.x, p.y / max(0.18, abs(uDiskTilt)));
            float diskR = length(diskP);

            // Gravitationally lensed upper & lower Einstein arches of the far disk!
            float lensedArch = length(vec2(p.x * 0.92, (abs(p.y) - 0.05) * 1.05));

            float swirlAngle = atan(diskP.y, diskP.x) + 3.2 / max(diskR, 0.15) - uTime * 1.4;
            float plasma = 0.55 + 0.45 * snoise(vec3(cos(swirlAngle) * 3.0, sin(swirlAngle) * 3.0, diskR * 10.0 - uTime * 0.4));

            float mainDisk = smoothstep(0.22, 0.30, diskR) * (1.0 - smoothstep(0.55, 0.92, diskR));
            float archGlow = smoothstep(0.22, 0.26, lensedArch) * (1.0 - smoothstep(0.29, 0.48, lensedArch)) * 0.85;

            // Relativistic Doppler beaming: left/approaching side boosted & blue-shifted
            float doppler = (uQuality >= 2) ? clamp(1.0 - p.x * 1.15, 0.35, 1.85) : 1.0;
            vec3 hotCol = mix(uPrimaryColor, uSecondaryColor, clamp((doppler - 0.85) * 0.8, 0.0, 1.0));

            // Photon ring & accretion glow
            float photonRing = exp(-abs(r - photonR) * 42.0) * 1.6;
            float einsteinHalo = exp(-abs(r - 0.34) * 10.0) * 0.22;

            // Relativistic polar jets along Y
            float jetMask = exp(-abs(p.x) * 28.0) * smoothstep(0.20, 0.45, abs(p.y)) * (1.0 - smoothstep(0.55, 0.98, abs(p.y)));
            vec3 jetCol = uSecondaryColor * jetMask * 0.55;

            vec3 col = hotCol * (mainDisk * plasma * doppler * 1.45 + archGlow * plasma * 0.95)
                     + vec3(1.0, 0.92, 0.78) * photonRing
                     + uSecondaryColor * einsteinHalo
                     + jetCol;

            // Event horizon core occlusion (strict black inside photon sphere)
            float shadowMask = smoothstep(horizonR * 0.94, photonR * 1.01, r);
            col *= shadowMask;

            float alpha = clamp(max(max(mainDisk, archGlow), max(photonRing, jetMask)) + (1.0 - shadowMask), 0.0, 1.0);
            if (alpha < 0.01) discard;
            fragColor = vec4(col, alpha);
        }
    """

    const val STAR_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPosition;
        layout(location = 1) in vec3 aColor;
        layout(location = 2) in float aSize;

        uniform mat4 uViewProjMatrix;
        uniform float uPixelScale;

        out vec3 vColor;
        out float vSize;

        void main() {
            vColor = aColor;
            vSize = aSize;
            gl_Position = uViewProjMatrix * vec4(aPosition, 1.0);
            gl_PointSize = clamp(aSize * uPixelScale, 1.5, 42.0);
        }
    """

    const val STAR_FRAG = """#version 300 es
        precision highp float;
        in vec3 vColor;
        in float vSize;

        uniform float uBloomEnabled;
        out vec4 fragColor;

        void main() {
            vec2 c = gl_PointCoord - vec2(0.5);
            float d = length(c) * 2.0;
            if (d > 1.0) discard;

            float core = exp(-d * d * 7.5);
            float halo = (uBloomEnabled > 0.5) ? exp(-d * 3.2) * 0.42 : 0.0;
            // Subtle 4-point diffraction spikes on luminous stars
            float spike = (vSize > 3.5 && uBloomEnabled > 0.5)
                ? (exp(-abs(c.x) * 26.0) + exp(-abs(c.y) * 26.0)) * (1.0 - d) * 0.35
                : 0.0;

            float intensity = core + halo + spike;
            vec3 col = mix(vColor, vec3(1.0), core * 0.55);
            fragColor = vec4(col * intensity, clamp(intensity, 0.0, 1.0));
        }
    """

    const val GALAXY_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPosition;
        layout(location = 1) in vec3 aColor;
        layout(location = 2) in float aSize;

        uniform mat4 uModelMatrix;
        uniform mat4 uViewProjMatrix;
        uniform vec3 uCamRelativePos;
        uniform float uPointScale;

        out vec3 vColor;

        void main() {
            vColor = aColor;
            vec4 worldPos = uModelMatrix * vec4(aPosition, 1.0);
            vec3 camPos = uCamRelativePos + worldPos.xyz;
            vec4 clip = uViewProjMatrix * vec4(camPos, 1.0);
            gl_Position = clip;
            float dist = max(length(camPos), 0.1);
            gl_PointSize = clamp((aSize * uPointScale) / dist, 2.0, 120.0);
        }
    """

    const val GALAXY_FRAG = """#version 300 es
        precision highp float;
        in vec3 vColor;
        uniform float uAlpha;
        out vec4 fragColor;

        void main() {
            vec2 c = gl_PointCoord - vec2(0.5);
            float d2 = dot(c, c) * 4.0;
            if (d2 > 1.0) discard;
            float glow = exp(-d2 * 3.2);
            fragColor = vec4(vColor * glow, glow * uAlpha);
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
}

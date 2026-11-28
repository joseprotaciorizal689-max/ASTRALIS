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
        float planetaryCloudDensity(vec3 p, float time, float seed, int detail) {
            vec3 sOff = vec3(seed * 0.37, seed * 0.71, seed * 0.19);
            // Slow time-based Coriolis zonal drift (never framerate-coupled)
            float zonalShear = time * (0.0026 + 0.0014 * cos(p.y * 3.14159));
            float ca = cos(zonalShear);
            float sa = sin(zonalShear);
            vec3 pr = vec3(p.x * ca - p.z * sa, p.y, p.x * sa + p.z * ca) + sOff * 0.02;

            // Synoptic cyclone domain warp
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
            float macro = fbm3(pw * 2.6);
            float fine = (detail >= 2) ? snoise(pw * 7.8 + warp * 0.65) * 0.30 : 0.0;
            float wisps = (detail >= 3) ? snoise(pw * 16.5) * 0.12 : 0.0;

            float d = macro + fine + wisps + itcz + stormBelt;
            return smoothstep(0.06, 0.54, d);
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
        uniform vec3 uSunDir;
        uniform vec3 uPrimaryColor;
        uniform vec3 uSecondaryColor;
        uniform vec3 uAtmoColor;

        out vec4 fragColor;

        $NOISE_GLSL
        $CLOUD_FIELD_GLSL

        float sampleTerrainHeight(vec3 p, vec3 sOff) {
            if (uStyle == 0) {
                vec3 warp = vec3(
                    fbm3(p * 1.45 + vec3(4.1, 1.7, 2.9)),
                    fbm3(p * 1.45 + vec3(9.3, 5.2, 1.1)),
                    fbm3(p * 1.45 + vec3(2.4, 8.6, 6.7))
                );
                vec3 pw = normalize(p + warp * 0.36);
                float base = fbm(pw * 1.65 + sOff * 0.01);
                float ridge = ridgedFbm(pw * 4.2 + sOff * 0.02);
                float land = smoothstep(0.0, 0.25, base);
                return base + ridge * 0.28 * land + snoise(p * 14.0) * 0.04;
            } else if (uStyle == 1) {
                float c1 = abs(snoise(p * 8.5 + sOff));
                float c2 = abs(snoise(p * 20.0 + sOff * 1.5));
                return fbm3(p * 3.5 + sOff) * 0.5 + smoothstep(0.0, 0.24, c1) * 0.3 + smoothstep(0.0, 0.20, c2) * 0.18;
            } else if (uStyle == 3) {
                return fbm(p * 3.0 + sOff) + ridgedFbm(p * 5.5 + sOff) * 0.22;
            } else {
                return fbm3(p * 3.5 + sOff);
            }
        }

        vec3 computeWorldBumpNormal(vec3 p, vec3 N, vec3 sOff, float strength) {
            float eps = 0.004;
            float h0 = sampleTerrainHeight(p, sOff);
            float hx = sampleTerrainHeight(normalize(p + vec3(eps, 0.0, 0.0)), sOff);
            float hy = sampleTerrainHeight(normalize(p + vec3(0.0, eps, 0.0)), sOff);
            float hz = sampleTerrainHeight(normalize(p + vec3(0.0, 0.0, eps)), sOff);
            vec3 dH = vec3(hx - h0, hy - h0, hz - h0) / eps;
            // Project gradient onto sphere tangent plane -> zero pole/axis artifacts
            vec3 tangentGrad = (dH - p * dot(dH, p)) * strength;
            float scaleEst = max(length(uModelMatrix[0].xyz), 1e-6);
            mat3 rotOnly = mat3(uModelMatrix) / scaleEst;
            vec3 worldGrad = rotOnly * tangentGrad;
            return normalize(N - worldGrad);
        }

        void main() {
            vec3 N = normalize(vWorldNormal);
            vec3 V = normalize(-vFragFromCam);
            vec3 L = normalize(uSunDir);
            vec3 p = normalize(vObjNormal);
            vec3 seedOffset = vec3(uSeed * 1.37, uSeed * 2.91, uSeed * 0.73);

            // Style 10: Self-luminous Star Plasma
            if (uStyle == 10) {
                float gran = fbm(p * 7.8 + vec3(uTime * 0.06, -uTime * 0.04, uTime * 0.05));
                float spot = smoothstep(0.44, 0.64, snoise(p * 3.6 + vec3(uTime * 0.015)));
                float ndotv = max(dot(N, V), 0.0001);
                float limb = pow(ndotv, 0.45);
                vec3 coreCol = mix(uSecondaryColor, uPrimaryColor, clamp(0.55 + gran * 0.55, 0.0, 1.0));
                coreCol *= (1.0 - spot * 0.45);
                coreCol = mix(uSecondaryColor * 0.85, coreCol * 1.32, limb);
                fragColor = vec4(coreCol, 1.0);
                return;
            }

            float ndotl = dot(N, L);
            float dayFactor = smoothstep(-0.16, 0.24, ndotl);
            float tw = (ndotl + 0.03) * 7.5;
            float twilight = exp(-(tw * tw)) * 0.48;
            vec3 H = normalize(L + V);

            vec3 albedo = uPrimaryColor;
            float specular = 0.0;
            vec3 nightEmissive = vec3(0.0);
            float bumpNdotl = ndotl;
            float cloudShadow = 0.0;

            if (uStyle == 0) {
                // EARTH: Domain-warped tectonic plates, mountain cordilleras, coherent climate biomes & coastal bathymetry
                vec3 plateWarp = vec3(
                    fbm3(p * 1.45 + vec3(4.1, 1.7, 2.9)),
                    fbm3(p * 1.45 + vec3(9.3, 5.2, 1.1)),
                    fbm3(p * 1.45 + vec3(2.4, 8.6, 6.7))
                );
                vec3 pw = normalize(p + plateWarp * 0.36);
                float contBase = fbm(pw * 1.65 + seedOffset * 0.01);
                float coastalDetail = (uSurfaceDetail >= 2) ? fbm3(p * 9.5 + vec3(3.2)) * 0.16 : snoise(p * 8.0) * 0.12;
                float ridge = (uSurfaceDetail >= 2) ? ridgedFbm(pw * 4.2 + seedOffset * 0.02) : 0.25;
                float landInterior = smoothstep(0.02, 0.26, contBase);
                float elevation = contBase + coastalDetail + ridge * 0.26 * landInterior;

                float lat = abs(p.y);
                float polarNoise = snoise(p * 6.5) * 0.06;
                float iceMask = smoothstep(0.75, 0.90, lat + polarNoise + max(elevation, 0.0) * 0.14);

                // Smooth coastal transition (no jagged step between ocean and land!)
                float landBlend = smoothstep(-0.018, 0.022, elevation);

                // Ocean bathymetry palette
                float shelf = smoothstep(-0.24, 0.0, elevation);
                vec3 abyssal = vec3(0.015, 0.065, 0.21);
                vec3 pelagic = vec3(0.03, 0.14, 0.36);
                vec3 coastalShelf = vec3(0.06, 0.38, 0.54);
                vec3 oceanCol = mix(abyssal, pelagic, smoothstep(0.0, 0.65, shelf));
                oceanCol = mix(oceanCol, coastalShelf, smoothstep(0.62, 1.0, shelf));

                // Ocean wave micro-specular + Fresnel sky reflection
                vec3 oceanN = N;
                if (uSurfaceDetail >= 3) {
                    float wave = snoise(p * 130.0 + vec3(uTime * 0.12));
                    oceanN = normalize(N + vec3(wave * 0.012, 0.0, -wave * 0.012));
                }
                float fresnelWater = 0.02 + 0.98 * pow(max(1.0 - max(dot(oceanN, V), 0.0), 0.0001), 5.0);
                float sunGlint = pow(max(dot(oceanN, H), 0.0001), 72.0) * 0.85;
                float oceanSpec = (sunGlint + fresnelWater * 0.18) * (1.0 - landBlend) * (1.0 - iceMask);

                // Coherent Earth land biomes (rainforest, temperate, desert belt, boreal, alpine)
                float moisture = fbm3(pw * 2.8 + vec3(11.4, 2.2, 7.8));
                float stb = (lat - 0.30) * 4.4;
                float subtropicBelt = exp(-(stb * stb));
                float aridMask = clamp(subtropicBelt * 0.85 + smoothstep(0.05, 0.45, -moisture) * 0.55, 0.0, 1.0);
                float tropicalMask = smoothstep(0.32, 0.05, lat) * smoothstep(-0.15, 0.28, moisture);
                float borealMask = smoothstep(0.50, 0.72, lat);

                vec3 rainforest = vec3(0.055, 0.23, 0.095);
                vec3 temperate = vec3(0.14, 0.31, 0.14);
                vec3 savanna = vec3(0.36, 0.39, 0.19);
                vec3 desert = vec3(0.64, 0.52, 0.34);
                vec3 boreal = vec3(0.11, 0.20, 0.13);
                vec3 alpineRock = vec3(0.42, 0.38, 0.34);
                vec3 coastSand = vec3(0.56, 0.52, 0.40);

                vec3 landCol = mix(temperate, rainforest, tropicalMask);
                landCol = mix(landCol, savanna, smoothstep(0.25, 0.55, aridMask) * 0.6);
                landCol = mix(landCol, desert, smoothstep(0.45, 0.85, aridMask));
                landCol = mix(landCol, boreal, borealMask * (1.0 - aridMask * 0.4));
                landCol = mix(coastSand, landCol, smoothstep(0.0, 0.045, elevation));
                landCol = mix(landCol, alpineRock, smoothstep(0.26, 0.48, elevation));
                landCol = mix(landCol, vec3(0.90, 0.94, 0.98), smoothstep(0.46, 0.64, elevation));

                albedo = mix(oceanCol, landCol, landBlend);
                albedo = mix(albedo, vec3(0.91, 0.95, 0.99), iceMask);
                specular = oceanSpec;

                if (uSurfaceDetail >= 2) {
                    vec3 bumpN = computeWorldBumpNormal(p, N, seedOffset, 0.055 * landBlend * (1.0 - iceMask * 0.6));
                    bumpNdotl = dot(bumpN, L);
                }

                // Moving cloud shadows cast onto Earth's oceans and terrain
                if (uCloudsEnabled > 0.5 && uSurfaceDetail >= 2) {
                    vec3 pCloudShadow = normalize(p + vSunLocal * 0.011);
                    cloudShadow = planetaryCloudDensity(pCloudShadow, uTime, uSeed, uSurfaceDetail) * 0.58;
                }

                // Refined night-side city light clusters along habitable coasts & temperate lowlands
                float nightMask = smoothstep(0.06, -0.22, ndotl);
                if (nightMask > 0.005) {
                    float metro = smoothstep(0.18, 0.52, snoise(p * 12.0 + vec3(2.1)));
                    float urban = smoothstep(0.05, 0.45, snoise(p * 34.0)) * smoothstep(0.10, 0.45, snoise(p * 74.0));
                    float coastalBelt = 1.0 - smoothstep(0.02, 0.25, elevation);
                    float habitableLat = (1.0 - smoothstep(0.42, 0.70, lat)) * (1.0 - iceMask);
                    float cityDensity = metro * urban * coastalBelt * habitableLat * landBlend;
                    float cloudAtten = (uCloudsEnabled > 0.5) ? (1.0 - cloudShadow * 1.15) : 1.0;
                    nightEmissive = vec3(1.0, 0.72, 0.36) * cityDensity * nightMask * clamp(cloudAtten, 0.2, 1.0) * 1.6;
                }
            } else if (uStyle == 1) {
                // MERCURY / MOON: cratered highlands, basalt maria & 3D relief
                float baseNoise = fbm(p * 3.5 + seedOffset);
                float c1 = abs(snoise(p * 9.0 + seedOffset));
                float c2 = abs(snoise(p * 22.0 + seedOffset * 1.7));
                float craters = smoothstep(0.0, 0.25, c1) * 0.35 + smoothstep(0.0, 0.22, c2) * 0.25;
                float maria = smoothstep(-0.25, 0.22, baseNoise);
                albedo = mix(uSecondaryColor, uPrimaryColor, maria) * (0.64 + craters * 0.66);
                if (uSurfaceDetail >= 2) {
                    bumpNdotl = dot(computeWorldBumpNormal(p, N, seedOffset, 0.045), L);
                }
            } else if (uStyle == 2) {
                // VENUS / TITAN: thick super-rotating cloud chevrons
                float swirl = fbm(vec3(p.x * 2.2 + uTime * 0.006, p.y * 5.0, p.z * 2.2));
                float bands = 0.5 + 0.5 * sin(p.y * 11.0 + swirl * 3.4);
                albedo = mix(uSecondaryColor, uPrimaryColor, bands * 0.78 + swirl * 0.22);
            } else if (uStyle == 3) {
                // MARS: rusty highlands, canyon rifts, dark basalt lowlands, polar ice caps
                float terrain = fbm(p * 3.2 + seedOffset);
                float fine = fbm3(p * 12.0);
                float ice = smoothstep(0.84, 0.94, abs(p.y) + terrain * 0.04);
                albedo = mix(uSecondaryColor, uPrimaryColor, smoothstep(-0.25, 0.32, terrain + fine * 0.2));
                albedo = mix(albedo, vec3(0.94, 0.92, 0.90), ice);
                if (uSurfaceDetail >= 2) {
                    bumpNdotl = dot(computeWorldBumpNormal(p, N, seedOffset, 0.050), L);
                }
            } else if (uStyle == 4 || uStyle == 5 || uStyle == 6 || uStyle == 7) {
                // GAS & ICE GIANTS: zonal jet bands, eddies & storms
                float turb = fbm(vec3(p.x * 3.0 + uTime * 0.004, p.y * 11.0, p.z * 3.0) + seedOffset);
                float freq = (uStyle == 4) ? 24.0 : (uStyle == 5) ? 18.0 : 12.0;
                float band = 0.5 + 0.5 * sin(p.y * freq + turb * 2.6);
                albedo = mix(uSecondaryColor, uPrimaryColor, band);
                if (uStyle == 4) {
                    vec3 spotCenter = normalize(vec3(0.82, -0.35, 0.45));
                    float dSpot = length((p - spotCenter) * vec3(1.0, 1.8, 1.0));
                    float grs = 1.0 - smoothstep(0.08, 0.21, dSpot + turb * 0.02);
                    albedo = mix(albedo, vec3(0.82, 0.30, 0.18), grs * 0.88);
                } else if (uStyle == 7) {
                    float cirrus = smoothstep(0.32, 0.52, fbm3(vec3(p.x * 2.0, p.y * 14.0, p.z * 2.0)));
                    albedo = mix(albedo, vec3(0.82, 0.92, 1.0), cirrus * 0.45);
                }
            } else if (uStyle == 8) {
                // ICE DWARF / EUROPA / PLUTO: cryogenic plains + tectonic ice lineae
                float n = fbm(p * 3.8 + seedOffset);
                float cracks = 1.0 - smoothstep(0.0, 0.07, abs(snoise(p * 11.0 + seedOffset)));
                albedo = mix(uPrimaryColor, uSecondaryColor, smoothstep(0.0, 0.45, n));
                albedo = mix(albedo, uSecondaryColor * 0.72, cracks * 0.52);
                if (uSurfaceDetail >= 2) {
                    bumpNdotl = dot(computeWorldBumpNormal(p, N, seedOffset, 0.032), L);
                }
            } else {
                // PROCEDURAL EXOPLANETS (Ocean / Lava / Desert)
                float h = fbm(p * 2.8 + seedOffset);
                if (uStyle == 9) {
                    float landBlend = smoothstep(-0.02, 0.03, h);
                    vec3 sea = mix(vec3(0.02, 0.11, 0.34), uPrimaryColor, smoothstep(-0.3, 0.02, h));
                    vec3 land = mix(vec3(0.14, 0.35, 0.22), uSecondaryColor, smoothstep(0.03, 0.45, h));
                    albedo = mix(sea, land, landBlend);
                    specular = pow(max(dot(N, H), 0.0001), 48.0) * 0.55 * (1.0 - landBlend);
                    if (uCloudsEnabled > 0.5 && uSurfaceDetail >= 2) {
                        cloudShadow = planetaryCloudDensity(normalize(p + vSunLocal * 0.01), uTime, uSeed, uSurfaceDetail) * 0.48;
                    }
                } else if (uStyle == 11) {
                    float fissure = 1.0 - smoothstep(0.0, 0.10, abs(snoise(p * 6.5 + seedOffset)));
                    albedo = mix(vec3(0.11, 0.09, 0.09), uSecondaryColor, smoothstep(-0.2, 0.4, h));
                    nightEmissive = vec3(1.0, 0.34, 0.04) * fissure * 1.85;
                } else {
                    albedo = mix(uSecondaryColor, uPrimaryColor, smoothstep(-0.3, 0.4, h));
                    if (uSurfaceDetail >= 2) {
                        bumpNdotl = dot(computeWorldBumpNormal(p, N, seedOffset, 0.045), L);
                    }
                }
            }

            float terrainDay = smoothstep(-0.16, 0.26, mix(ndotl, bumpNdotl, 0.65));
            float sunlit = terrainDay * (1.0 - cloudShadow);
            float fresnelLimb = pow(max(1.0 - max(dot(N, V), 0.0), 0.0001), 3.4);

            // Subtle warm sunset tint near terminator + blue Rayleigh surface limb haze
            vec3 sunLightColor = mix(vec3(1.0, 0.98, 0.95), vec3(1.0, 0.62, 0.36), twilight * 0.85);
            vec3 litColor = albedo * (sunlit * sunLightColor + 0.022);
            litColor += vec3(specular * dayFactor * (1.0 - cloudShadow));
            litColor += uAtmoColor * fresnelLimb * (dayFactor * 0.42 + twilight * 0.45);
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
        uniform vec3 uSunDir;
        uniform vec3 uAtmoColor;

        out vec4 fragColor;

        $NOISE_GLSL
        $CLOUD_FIELD_GLSL

        void main() {
            vec3 p = normalize(vObjNormal);
            float density = planetaryCloudDensity(p, uTime, uSeed, uSurfaceDetail);
            if (density < 0.02) discard;

            vec3 N = normalize(vWorldNormal);
            vec3 V = normalize(-vFragFromCam);
            vec3 L = normalize(uSunDir);

            float ndotl = dot(N, L);
            float day = smoothstep(-0.22, 0.28, ndotl);
            float cs = (ndotl + 0.04) * 6.0;
            float sunset = exp(-(cs * cs));
            // Forward Mie silver lining when clouds lie near the solar glare angle
            float silverLining = pow(max(dot(-V, L), 0.0001), 6.0) * 0.35 * (1.0 - density * 0.5);

            vec3 cloudCol = mix(vec3(0.88, 0.92, 0.97), vec3(1.0, 0.99, 0.98), day);
            cloudCol = mix(cloudCol, vec3(1.0, 0.58, 0.34), sunset * 0.58);
            cloudCol += uAtmoColor * 0.14 * (1.0 - abs(dot(N, V)));
            cloudCol *= (0.04 + 0.98 * day + silverLining);

            // Soft feathered cloud opacity; lower alpha on deep night side so city lights shine through breaks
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
        uniform vec3 uAtmoColor;
        uniform float uDensity;
        uniform float uAltitudeHaze; // 0 in deep space -> 1 inside atmosphere
        uniform int uQuality;

        out vec4 fragColor;

        void main() {
            vec3 N = normalize(vWorldNormal);
            vec3 V = normalize(-vFragFromCam);
            vec3 L = normalize(uSunDir);

            // Outer space view: peak optical airmass along planet horizon (ndotv ~ 0.30),
            // feathering cleanly to 0.0 at outer atmosphere edge (ndotv -> 0.0) to eliminate hard halo rings!
            float ndotv = abs(dot(N, V));
            float outerFeather = smoothstep(0.0, 0.27, ndotv);
            float spaceLimb = pow(clamp(1.0 - ndotv, 0.0001, 1.0), 2.75) * outerFeather;
            // Subtle thin atmospheric veil across center disk
            float diskVeil = 0.06 * smoothstep(0.20, 0.95, ndotv);

            // Inside atmosphere sky dome: deep zenith blue overhead (ndotv -> 1) -> luminous horizon haze (ndotv -> 0)
            float innerSky = mix(0.86, 0.22, pow(max(ndotv, 0.0001), 0.65));
            float scatterProfile = mix(spaceLimb + diskVeil, innerSky, uAltitudeHaze);

            float ndotl = dot(N, L);
            float day = smoothstep(-0.34, 0.38, ndotl);

            // Physically inspired Rayleigh sunset extinction + Mie forward solar aureole
            float sb = (ndotl + 0.05) * 4.8;
            float sunsetBand = exp(-(sb * sb));
            float mie = (uQuality >= 2) ? pow(max(dot(-V, L), 0.0001), 9.0) * 0.55 : 0.0;

            vec3 rayleighSky = mix(uAtmoColor * 0.72, uAtmoColor * 1.18, clamp(1.0 - ndotv, 0.0, 1.0));
            vec3 sunsetGlow = vec3(1.0, 0.46, 0.18);
            vec3 scatterCol = mix(rayleighSky, sunsetGlow, sunsetBand * 0.68);
            scatterCol += mix(uAtmoColor, vec3(1.0, 0.88, 0.72), 0.5) * mie;

            float alpha = clamp((scatterProfile * 0.92 + mie * 0.28 * outerFeather) * day * uDensity, 0.0, 0.88);
            if (alpha < 0.004) discard;
            fragColor = vec4(scatterCol * (1.05 + mie * 0.5), alpha);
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

package com.example.player

/**
 * GLSL ES 2.0 shader sources and video-output enums for Viaura's GPU Xe shader pipeline:
 * OES texture ingest, edge-adaptive deinterlacing, HDR->SDR tone mapping (ITU-R BT.2390,
 * Mobius, Hable + BT.2020->BT.709 gamut compression), Anime4K restoration, CAS sharpen,
 * multi-tap thresholded debanding, ColorMatrix adjustments, and VSync Smooth Motion blending.
 * Feature: Media3 Xe Engine Video Output. Entry point: XeAnime4kGlView (player/xe/XeAnime4kGlView.kt).
 * Documented in: brain/categories/player-xe-engine.md.
 */

internal enum class HdrTransferKind(val code: Int) {
    SDR(0),
    PQ(1),
    HLG(2)
}

internal enum class HdrToneMapCurve(val id: String, val label: String, val shaderCode: Int) {
    OFF("OFF", "Off", 0),
    AUTO("AUTO", "Auto", 1),
    BT2390("BT2390", "BT.2390", 1),
    MOBIUS("MOBIUS", "Mobius", 2),
    HABLE("HABLE", "Hable", 3);

    companion object {
        fun fromId(id: String?): HdrToneMapCurve = when (id?.trim()?.uppercase()) {
            "OFF" -> OFF
            "BT2390", "BT.2390" -> BT2390
            "MOBIUS" -> MOBIUS
            "HABLE" -> HABLE
            else -> AUTO
        }
    }
}

internal enum class DeinterlaceModeOpt(val id: String, val label: String) {
    AUTO("AUTO", "Auto"),
    ON("ON", "On"),
    OFF("OFF", "Off");

    companion object {
        fun fromId(id: String?): DeinterlaceModeOpt = when (id?.trim()?.uppercase()) {
            "ON" -> ON
            "OFF" -> OFF
            else -> AUTO
        }
    }
}

internal object XeGlShaderPrograms {

    const val VS_OES = """
        attribute vec2 aPos;
        attribute vec2 aTexCoord;
        uniform mat4 uTexMatrix;
        varying vec2 vTexCoord;
        void main() {
            gl_Position = vec4(aPos, 0.0, 1.0);
            vTexCoord = (uTexMatrix * vec4(aTexCoord, 0.0, 1.0)).xy;
        }
    """

    const val FS_OES = """
        #extension GL_OES_EGL_image_external : require
        precision mediump float;
        uniform samplerExternalOES uOesTex;
        varying vec2 vTexCoord;
        void main() {
            gl_FragColor = texture2D(uOesTex, vTexCoord);
        }
    """

    const val VS_QUAD = """
        attribute vec2 aPos;
        attribute vec2 aTexCoord;
        varying vec2 vTexCoord;
        void main() {
            gl_Position = vec4(aPos, 0.0, 1.0);
            vTexCoord = aTexCoord;
        }
    """

    // Pass 2: Edge-adaptive deinterlace + bilateral denoise + Anime4K restoration + HDR->SDR tone mapping
    const val FS_ANIME4K_RESTORE = """
        precision highp float;
        uniform sampler2D uTex;
        uniform vec2 uTexel;
        uniform float uLineStrength;
        uniform float uDenoise;
        uniform float uDeinterlace;
        uniform float uHdrKind;
        uniform float uToneMapMode;
        uniform float uIsBt2020;
        uniform float uHdrPeakNits;
        varying vec2 vTexCoord;

        float getLuma(vec3 c) {
            return dot(c, vec3(0.299, 0.587, 0.114));
        }

        vec3 pqToLinear(vec3 e) {
            vec3 p = pow(max(e, vec3(0.0)), vec3(1.0 / 78.84375));
            vec3 num = max(p - vec3(0.8359375), vec3(0.0));
            vec3 den = max(vec3(18.8515625) - vec3(18.6875) * p, vec3(0.00001));
            return pow(num / den, vec3(1.0 / 0.1593017578));
        }

        float pqFromLinear(float l) {
            float lp = pow(max(l, 0.0), 0.1593017578);
            return pow((0.8359375 + 18.8515625 * lp) / (1.0 + 18.6875 * lp), 78.84375);
        }

        vec3 hlgToLinear(vec3 e) {
            vec3 a = vec3(0.17883277);
            vec3 b = vec3(0.28466892);
            vec3 c = vec3(0.55991073);
            vec3 low = (e * e) / 3.0;
            vec3 high = (exp((e - c) / a) + b) / 12.0;
            vec3 scene = mix(high, low, step(e, vec3(0.5)));
            float ys = max(dot(scene, vec3(0.2627, 0.6780, 0.0593)), 0.00001);
            return scene * pow(ys, 0.2) * 0.1;
        }

        vec3 linearToSrgb(vec3 l) {
            vec3 clamped = clamp(l, 0.0, 1.0);
            vec3 low = clamped * 12.92;
            vec3 high = 1.055 * pow(clamped, vec3(1.0 / 2.4)) - 0.055;
            return mix(high, low, step(clamped, vec3(0.0031308)));
        }

        float bt2390Curve(float xNorm, float srcPeak, float dstPeak) {
            float eSrc = pqFromLinear(clamp(srcPeak / 10000.0, 0.01, 1.0));
            float eDst = pqFromLinear(clamp(dstPeak / 10000.0, 0.005, 1.0));
            float maxLum = eDst / max(eSrc, 0.001);
            float e1 = pqFromLinear(clamp((xNorm * dstPeak) / 10000.0, 0.0, 1.0)) / max(eSrc, 0.001);
            float ks = 1.5 * maxLum - 0.5;
            float e2 = e1;
            if (e1 > ks && maxLum < 0.999) {
                float t = clamp((e1 - ks) / max(1.0 - ks, 0.001), 0.0, 1.0);
                float t2 = t * t;
                float t3 = t2 * t;
                float h00 = 2.0 * t3 - 3.0 * t2 + 1.0;
                float h10 = t3 - 2.0 * t2 + t;
                float h01 = -2.0 * t3 + 3.0 * t2;
                e2 = h00 * ks + h10 * (1.0 - ks) + h01 * maxLum;
            }
            vec3 lOut = pqToLinear(vec3(e2 * eSrc));
            return clamp((lOut.x * 10000.0) / max(dstPeak, 1.0), 0.0, 1.0);
        }

        float hablePartial(float x) {
            float A = 0.15; float B = 0.50; float C = 0.10;
            float D = 0.20; float E = 0.02; float F = 0.30;
            return ((x * (A * x + C * B) + D * E) / (x * (A * x + B) + D * F)) - E / F;
        }

        vec3 applyHdrToneMap(vec3 sig) {
            vec3 lin01 = (uHdrKind > 1.5) ? hlgToLinear(sig) : pqToLinear(sig);
            float srcPeak = max(uHdrPeakNits, 400.0);
            float dstPeak = 203.0;
            vec3 hdr = lin01 * (10000.0 / dstPeak);
            float luma = max(dot(hdr, (uIsBt2020 > 0.5) ? vec3(0.2627, 0.6780, 0.0593) : vec3(0.2126, 0.7152, 0.0722)), 0.00001);
            float peakRatio = srcPeak / dstPeak;
            float mappedLuma = luma;
            if (uToneMapMode < 1.5) {
                mappedLuma = bt2390Curve(luma, srcPeak, dstPeak);
            } else if (uToneMapMode < 2.5) {
                float j = 0.7;
                if (luma > j) {
                    float a = -j * j * (peakRatio - 1.0) / max(j * j - 2.0 * j + peakRatio, 0.001);
                    float b = (j * j - 2.0 * j * peakRatio + peakRatio) / max(peakRatio - 1.0, 0.001);
                    mappedLuma = (b * b + 2.0 * b * j + j * j) / max(b - a, 0.001) * (luma + a) / (luma + b);
                }
                mappedLuma = clamp(mappedLuma, 0.0, 1.0);
            } else {
                mappedLuma = clamp(hablePartial(luma * 1.45) / max(hablePartial(peakRatio * 1.45), 0.001), 0.0, 1.0);
            }
            vec3 mapped = hdr * (mappedLuma / luma);
            if (uIsBt2020 > 0.5) {
                mat3 m2020to709 = mat3(
                    vec3( 1.6605, -0.1246, -0.0182),
                    vec3(-0.5876,  1.1329, -0.1006),
                    vec3(-0.0728, -0.0083,  1.1187)
                );
                mapped = m2020to709 * mapped;
                float outLuma = clamp(dot(mapped, vec3(0.2126, 0.7152, 0.0722)), 0.0, 1.0);
                float minC = min(mapped.r, min(mapped.g, mapped.b));
                if (minC < 0.0) {
                    mapped = mix(vec3(outLuma), mapped, outLuma / max(outLuma - minC, 0.001));
                }
            }
            return linearToSrgb(mapped);
        }

        void main() {
            vec3 tl = texture2D(uTex, vTexCoord + vec2(-uTexel.x, -uTexel.y)).rgb;
            vec3 tc = texture2D(uTex, vTexCoord + vec2(0.0, -uTexel.y)).rgb;
            vec3 tr = texture2D(uTex, vTexCoord + vec2(uTexel.x, -uTexel.y)).rgb;
            vec3 ml = texture2D(uTex, vTexCoord + vec2(-uTexel.x, 0.0)).rgb;
            vec4 center = texture2D(uTex, vTexCoord);
            vec3 mc = center.rgb;
            vec3 mr = texture2D(uTex, vTexCoord + vec2(uTexel.x, 0.0)).rgb;
            vec3 bl = texture2D(uTex, vTexCoord + vec2(-uTexel.x, uTexel.y)).rgb;
            vec3 bc = texture2D(uTex, vTexCoord + vec2(0.0, uTexel.y)).rgb;
            vec3 br = texture2D(uTex, vTexCoord + vec2(uTexel.x, uTexel.y)).rgb;

            if (uDeinterlace > 0.5) {
                float lMc = getLuma(mc);
                float lTc = getLuma(tc);
                float lBc = getLuma(bc);
                float lAvgV = 0.5 * (lTc + lBc);
                float vComb = abs(lMc - lAvgV);
                float vFieldDiff = abs(lTc - lBc);
                float hSmooth = 1.0 - clamp(abs(getLuma(ml) - getLuma(mr)) * 3.0, 0.0, 0.65);
                float d1 = abs(getLuma(tl) - getLuma(br));
                float d2 = abs(getLuma(tr) - getLuma(bl));
                float dVert = abs(lTc - lBc);
                vec3 interp = 0.5 * (tc + bc);
                if (d1 + 0.04 < dVert && d1 < d2) {
                    interp = 0.5 * (tl + br);
                } else if (d2 + 0.04 < dVert && d2 < d1) {
                    interp = 0.5 * (tr + bl);
                }
                float combWeight = smoothstep(0.025, 0.14, vComb - 0.35 * vFieldDiff) * hSmooth;
                mc = mix(mc, interp, clamp(combWeight * 1.15, 0.0, 1.0));
            }

            vec3 base = mc;
            if (uDenoise > 0.01) {
                float invSigma = mix(180.0, 28.0, uDenoise);
                vec3 sum = mc;
                float wSum = 1.0;
                vec3 d; float w;
                d = tc - mc; w = exp(-dot(d, d) * invSigma); sum += tc * w; wSum += w;
                d = bc - mc; w = exp(-dot(d, d) * invSigma); sum += bc * w; wSum += w;
                d = ml - mc; w = exp(-dot(d, d) * invSigma); sum += ml * w; wSum += w;
                d = mr - mc; w = exp(-dot(d, d) * invSigma); sum += mr * w; wSum += w;
                d = tl - mc; w = 0.7 * exp(-dot(d, d) * invSigma); sum += tl * w; wSum += w;
                d = tr - mc; w = 0.7 * exp(-dot(d, d) * invSigma); sum += tr * w; wSum += w;
                d = bl - mc; w = 0.7 * exp(-dot(d, d) * invSigma); sum += bl * w; wSum += w;
                d = br - mc; w = 0.7 * exp(-dot(d, d) * invSigma); sum += br * w; wSum += w;
                base = mix(mc, sum / wSum, clamp(uDenoise * 1.15, 0.0, 1.0));
            }

            vec3 restored = base;
            if (uLineStrength > 0.01) {
                float ltl = getLuma(tl); float ltc = getLuma(tc); float ltr = getLuma(tr);
                float lml = getLuma(ml); float lmr = getLuma(mr);
                float lbl = getLuma(bl); float lbc = getLuma(bc); float lbr = getLuma(br);
                float gx = (ltr + 2.0 * lmr + lbr) - (ltl + 2.0 * lml + lbl);
                float gy = (lbl + 2.0 * lbc + lbr) - (ltl + 2.0 * ltc + ltr);
                float gMag = sqrt(gx * gx + gy * gy);
                if (gMag > 0.03) {
                    vec2 dir = vec2(gx, gy) / gMag;
                    vec3 cPlus = texture2D(uTex, vTexCoord + dir * uTexel * 0.9).rgb;
                    vec3 cMinus = texture2D(uTex, vTexCoord - dir * uTexel * 0.9).rgb;
                    float lPlus = getLuma(cPlus);
                    float lMinus = getLuma(cMinus);
                    vec3 target = (lMinus < lPlus) ? cMinus : cPlus;
                    float edgeWeight = clamp(gMag * 2.4, 0.0, 1.0) * uLineStrength * 0.52;
                    restored = mix(base, target, edgeWeight);
                }
                vec3 minN = min(min(min(tl, tc), min(tr, ml)), min(min(mc, mr), min(bl, min(bc, br))));
                vec3 maxN = max(max(max(tl, tc), max(tr, ml)), max(max(mc, mr), max(bl, max(bc, br))));
                restored = clamp(restored, minN - 0.015, maxN + 0.015);
            }

            if (uHdrKind > 0.5 && uToneMapMode > 0.5) {
                restored = applyHdrToneMap(restored);
            }
            gl_FragColor = vec4(restored, center.a);
        }
    """

    // Pass 3: Contrast-Adaptive Sharpened Upscale + Multi-tap Thresholded Deband + ColorMatrix
    const val FS_ANIME4K_COMPOSITE = """
        precision highp float;
        uniform sampler2D uTex;
        uniform vec2 uTexel;
        uniform float uSharp;
        uniform float uDeband;
        uniform float uHasColorMat;
        uniform mat4 uColorMat;
        uniform vec4 uColorOffset;
        varying vec2 vTexCoord;

        void main() {
            vec4 center = texture2D(uTex, vTexCoord);
            vec3 c = center.rgb;

            if (uSharp > 0.01) {
                vec3 n = texture2D(uTex, vTexCoord + vec2(0.0, -uTexel.y)).rgb;
                vec3 s = texture2D(uTex, vTexCoord + vec2(0.0, uTexel.y)).rgb;
                vec3 w = texture2D(uTex, vTexCoord + vec2(-uTexel.x, 0.0)).rgb;
                vec3 e = texture2D(uTex, vTexCoord + vec2(uTexel.x, 0.0)).rgb;
                vec3 minRGB = min(c, min(min(n, s), min(w, e)));
                vec3 maxRGB = max(c, max(max(n, s), max(w, e)));
                vec3 amp = clamp(min(minRGB, 1.0 - maxRGB) / max(maxRGB, vec3(0.001)), 0.0, 1.0);
                amp = sqrt(amp);
                vec3 weight = amp * (-0.16 * uSharp);
                c = clamp((c + (n + s + w + e) * weight) / (1.0 + 4.0 * weight), minRGB, maxRGB);
            }

            if (uDeband > 0.5) {
                vec2 o1 = vec2(uTexel.x * 11.0, uTexel.y * 5.0);
                vec2 o2 = vec2(-uTexel.x * 5.0, uTexel.y * 11.0);
                vec3 s1 = texture2D(uTex, vTexCoord + o1).rgb;
                vec3 s2 = texture2D(uTex, vTexCoord - o1).rgb;
                vec3 s3 = texture2D(uTex, vTexCoord + o2).rgb;
                vec3 s4 = texture2D(uTex, vTexCoord - o2).rgb;
                vec3 avg = 0.25 * (s1 + s2 + s3 + s4);
                vec3 diff = max(abs(c - avg), max(abs(s1 - s2), abs(s3 - s4)) * 0.5);
                float maxDiff = max(diff.r, max(diff.g, diff.b));
                float blendAmt = 1.0 - smoothstep(0.018, 0.052, maxDiff);
                c = mix(c, avg, blendAmt * 0.72);
                vec2 p = mod(gl_FragCoord.xy, 4.0);
                float dither = (fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453) - 0.5) / 255.0;
                c = clamp(c + dither, 0.0, 1.0);
            }

            vec4 outColor = vec4(c, center.a);
            if (uHasColorMat > 0.5) {
                outColor = clamp(uColorMat * outColor + uColorOffset, 0.0, 1.0);
            }
            gl_FragColor = outColor;
        }
    """

    // Optional Smooth Motion blend between previous and current rendered frames with hard scene-cut guard
    const val FS_SMOOTH_MOTION = """
        precision highp float;
        uniform sampler2D uPrevTex;
        uniform sampler2D uCurrTex;
        uniform float uBlend;
        varying vec2 vTexCoord;

        float getLuma(vec3 c) {
            return dot(c, vec3(0.299, 0.587, 0.114));
        }

        void main() {
            vec4 prevC = texture2D(uPrevTex, vTexCoord);
            vec4 currC = texture2D(uCurrTex, vTexCoord);
            float diff = abs(getLuma(currC.rgb) - getLuma(prevC.rgb));
            float cutGuard = 1.0 - smoothstep(0.38, 0.58, diff);
            float alpha = mix(1.0, clamp(uBlend, 0.0, 1.0), cutGuard);
            gl_FragColor = mix(prevC, currC, alpha);
        }
    """
}

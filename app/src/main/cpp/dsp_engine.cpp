#include <jni.h>
#include <cmath>
#include <algorithm>

namespace {
    inline float fastTanh(float x) {
        if (x < -3.0f) return -1.0f;
        if (x > 3.0f) return 1.0f;
        float x2 = x * x;
        return x * (27.0f + x2) / (27.0f + 9.0f * x2);
    }

    // State for 24dB/oct Linkwitz-Riley Subsonic HPF (2 cascaded 2nd-order Butterworths)
    struct BiquadState {
        float x1 = 0.0f, x2 = 0.0f, y1 = 0.0f, y2 = 0.0f;
        float process(float in, float b0, float b1, float b2, float a1, float a2) {
            float out = b0 * in + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
            x2 = x1; x1 = in;
            y2 = y1; y1 = out;
            return out;
        }
    };

    BiquadState gHpfL1, gHpfL2, gHpfR1, gHpfR2;
    float gLimiterEnv = 1.0f;
}

extern "C" JNIEXPORT void JNICALL
Java_com_proaudio_rackultra_dsp_NativeDspBridge_nativeProcessSubAndLimit(
    JNIEnv* env,
    jobject /* thiz */,
    jfloatArray interleavedSamples,
    jint sampleCount,
    jint channels,
    jfloat sampleRate,
    jboolean enableHpf,
    jfloat hpfFreqHz,
    jboolean enableLimiter,
    jfloat ceilingLinear
) {
    if (sampleCount <= 0 || channels <= 0) return;

    jfloat* buf = env->GetFloatArrayElements(interleavedSamples, nullptr);
    if (!buf) return;

    // Compute 2nd-order Butterworth HPF coefficients
    const float w0 = 2.0f * 3.14159265f * std::max(15.0f, std::min(hpfFreqHz, 45.0f)) / sampleRate;
    const float cosW0 = std::cos(w0);
    const float alpha = std::sin(w0) / (2.0f * 0.70710678f);
    const float a0 = 1.0f + alpha;
    const float b0 = ((1.0f + cosW0) * 0.5f) / a0;
    const float b1 = (-(1.0f + cosW0)) / a0;
    const float b2 = b0;
    const float a1 = (-2.0f * cosW0) / a0;
    const float a2 = (1.0f - alpha) / a0;

    const int frames = sampleCount / channels;
    const float releaseCoeff = std::exp(-1.0f / (0.045f * sampleRate));

    for (int i = 0; i < frames; ++i) {
        int idx = i * channels;
        float l = buf[idx];
        float r = (channels > 1) ? buf[idx + 1] : l;

        if (enableHpf) {
            l = gHpfL2.process(gHpfL1.process(l, b0, b1, b2, a1, a2), b0, b1, b2, a1, a2);
            if (channels > 1) {
                r = gHpfR2.process(gHpfR1.process(r, b0, b1, b2, a1, a2), b0, b1, b2, a1, a2);
            }
        }

        if (enableLimiter) {
            float peak = std::max(std::fabs(l), std::fabs(r));
            float desiredGain = (peak > ceilingLinear && peak > 1e-6f) ? (ceilingLinear / peak) : 1.0f;
            if (desiredGain < gLimiterEnv) {
                gLimiterEnv = desiredGain;
            } else {
                gLimiterEnv = gLimiterEnv * releaseCoeff + desiredGain * (1.0f - releaseCoeff);
            }
            l = fastTanh(l * gLimiterEnv);
            r = fastTanh(r * gLimiterEnv);
            // Hard safety clamp at ceilingLinear (-0.3 dBFS)
            l = std::max(-ceilingLinear, std::min(ceilingLinear, l));
            r = std::max(-ceilingLinear, std::min(ceilingLinear, r));
        }

        buf[idx] = l;
        if (channels > 1) {
            buf[idx + 1] = r;
        }
    }

    env->ReleaseFloatArrayElements(interleavedSamples, buf, 0);
}

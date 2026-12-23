//
// OpenMusix (2026)
// GPL-3.0 License | Contributors: see git history
//
// JNI bridge of the karaoke engine. Kotlin host: moe.rukamori.archivetune.playback.karaoke.KaraokeNative.
// Every buffer is direct and in native byte order.
//

#include <jni.h>

#include <cmath>
#include <cstdint>
#include <cstring>
#include <new>
#include <vector>

#include "karaoke/karaoke_engine.h"

namespace {

// Values shared with KaraokeNative.kt.
enum PcmKind : jint { kPcm16 = 0, kPcm24 = 1, kPcm32 = 2, kPcmFloat = 3 };

struct Session {
    KkStore *store = nullptr;
    KkAnalyzer *analyzer = nullptr;
    KkRenderer *renderer = nullptr;
    std::vector<float> scratch;

    ~Session() {
        if (renderer) kk_renderer_destroy(renderer);
        if (analyzer) kk_analyzer_destroy(analyzer);
        if (store) kk_store_destroy(store);
    }
};

Session *sessionOf(jlong handle) { return reinterpret_cast<Session *>(static_cast<intptr_t>(handle)); }

template <typename T>
T *addressOf(JNIEnv *env, jobject buffer) {
    return static_cast<T *>(env->GetDirectBufferAddress(buffer));
}

int bytesOf(jint kind) { return kind == kPcm16 ? 2 : (kind == kPcm24 ? 3 : 4); }

float decode(const uint8_t *in, jint kind) {
    switch (kind) {
        case kPcm16: {
            int16_t v;
            std::memcpy(&v, in, 2);
            return float(v) / 32768.f;
        }
        case kPcm24: {
            const int32_t v = int32_t((uint32_t(in[0]) << 8) | (uint32_t(in[1]) << 16) | (uint32_t(in[2]) << 24));
            return float(v) / 2147483648.f;
        }
        case kPcm32: {
            int32_t v;
            std::memcpy(&v, in, 4);
            return float(v) / 2147483648.f;
        }
        default: {
            float v;
            std::memcpy(&v, in, 4);
            return v;
        }
    }
}

void encode(float x, uint8_t *out, jint kind) {
    if (kind == kPcmFloat) {
        std::memcpy(out, &x, 4);
        return;
    }
    const double c = x > 1.f ? 1.0 : (x < -1.f ? -1.0 : double(x));
    if (kind == kPcm16) {
        const long v = std::lrint(c * 32768.0);
        const int16_t s = int16_t(v > 32767 ? 32767 : v);
        std::memcpy(out, &s, 2);
    } else if (kind == kPcm24) {
        long v = std::lrint(c * 8388608.0);
        if (v > 8388607) v = 8388607;
        const uint32_t u = uint32_t(int32_t(v));
        out[0] = uint8_t(u);
        out[1] = uint8_t(u >> 8);
        out[2] = uint8_t(u >> 16);
    } else {
        const double v = c * 2147483648.0;
        const int32_t s = v >= 2147483647.0 ? INT32_MAX : int32_t(v);
        std::memcpy(out, &s, 4);
    }
}

}  // namespace

#define KARAOKE(name) Java_moe_rukamori_archivetune_playback_karaoke_KaraokeNative_##name

extern "C" {

JNIEXPORT jlong JNICALL KARAOKE(nativeCreate)(JNIEnv *, jclass, jint sampleRate, jdouble storeSeconds) {
    if (sampleRate < 8000) return 0;
    Session *session = nullptr;
    try {
        session = new Session();
        session->store = kk_store_create(storeSeconds);
        session->analyzer = kk_analyzer_create(session->store, sampleRate, 0.0);
        session->renderer = kk_renderer_create(session->store, sampleRate, 0.0);
        return static_cast<jlong>(reinterpret_cast<intptr_t>(session));
    } catch (const std::bad_alloc &) {
        delete session;
        return 0;
    }
}

JNIEXPORT void JNICALL KARAOKE(nativeDestroy)(JNIEnv *, jclass, jlong handle) { delete sessionOf(handle); }

JNIEXPORT jboolean JNICALL KARAOKE(nativeWrite)(
        JNIEnv *env, jclass, jlong handle, jobject buffer, jint offset, jint frames, jint channels, jint kind) {
    Session *session = sessionOf(handle);
    const auto *in = addressOf<const uint8_t>(env, buffer);
    if (!session || !in || frames <= 0) return JNI_FALSE;
    try {
        session->scratch.resize(size_t(frames) * 2);
        const int bytes = bytesOf(kind);
        in += offset;
        for (jint i = 0; i < frames; i++) {
            const float left = decode(in, kind);
            in += bytes;
            float right = left;
            if (channels == 2) {
                right = decode(in, kind);
                in += bytes;
            }
            session->scratch[size_t(i) * 2] = left;
            session->scratch[size_t(i) * 2 + 1] = right;
        }
        kk_analyzer_write(session->analyzer, session->scratch.data(), frames);
        kk_renderer_write(session->renderer, session->scratch.data(), frames);
        return JNI_TRUE;
    } catch (const std::bad_alloc &) {
        return JNI_FALSE;
    }
}

JNIEXPORT void JNICALL KARAOKE(nativeEnd)(JNIEnv *, jclass, jlong handle) {
    Session *session = sessionOf(handle);
    if (!session) return;
    kk_analyzer_end(session->analyzer);
    kk_renderer_end(session->renderer);
}

JNIEXPORT jint JNICALL KARAOKE(nativeAvailable)(JNIEnv *, jclass, jlong handle) {
    Session *session = sessionOf(handle);
    return session ? kk_renderer_available(session->renderer) : 0;
}

JNIEXPORT jint JNICALL KARAOKE(nativeBuffered)(JNIEnv *, jclass, jlong handle) {
    Session *session = sessionOf(handle);
    return session ? kk_renderer_buffered(session->renderer) : 0;
}

JNIEXPORT jint JNICALL KARAOKE(nativeRead)(JNIEnv *env, jclass, jlong handle, jobject out, jint maxFrames) {
    Session *session = sessionOf(handle);
    auto *stereo = addressOf<float>(env, out);
    if (!session || !stereo) return 0;
    return kk_renderer_read(session->renderer, stereo, maxFrames);
}

JNIEXPORT void JNICALL KARAOKE(nativeEncode)(
        JNIEnv *env, jclass, jobject stereo, jobject out, jint frames, jint channels, jint kind) {
    const auto *in = addressOf<const float>(env, stereo);
    auto *bytes = addressOf<uint8_t>(env, out);
    if (!in || !bytes) return;
    const int size = bytesOf(kind);
    for (jint i = 0; i < frames; i++) {
        const float left = in[2 * i];
        const float right = in[2 * i + 1];
        if (channels == 2) {
            encode(left, bytes, kind);
            encode(right, bytes + size, kind);
            bytes += 2 * size;
        } else {
            encode(0.5f * (left + right), bytes, kind);
            bytes += size;
        }
    }
}

JNIEXPORT void JNICALL KARAOKE(nativeSetVocalLevel)(JNIEnv *, jclass, jlong handle, jfloat level) {
    Session *session = sessionOf(handle);
    if (session) kk_renderer_set_vocal_level(session->renderer, level);
}

JNIEXPORT jdouble JNICALL KARAOKE(nativeCoveredUntil)(JNIEnv *, jclass, jlong handle, jdouble from) {
    Session *session = sessionOf(handle);
    return session ? kk_store_covered_until(session->store, from) : from;
}

JNIEXPORT jint JNICALL KARAOKE(nativeModelFloats)(JNIEnv *, jclass, jint model) { return kk_model_floats(model); }

JNIEXPORT jdouble JNICALL KARAOKE(nativeStepSeconds)(JNIEnv *, jclass, jint model) {
    return kk_model_step_seconds(model);
}

JNIEXPORT jboolean JNICALL KARAOKE(nativeNext)(
        JNIEnv *env, jclass, jlong handle, jint model, jdouble from, jdouble keepFrom, jobject input) {
    Session *session = sessionOf(handle);
    auto *floats = addressOf<float>(env, input);
    if (!session || !floats) return JNI_FALSE;
    try {
        return kk_analyzer_next(session->analyzer, model, from, keepFrom, floats) ? JNI_TRUE : JNI_FALSE;
    } catch (const std::bad_alloc &) {
        return JNI_FALSE;
    }
}

JNIEXPORT void JNICALL KARAOKE(nativeFinish)(JNIEnv *env, jclass, jlong handle, jobject first, jobject second) {
    Session *session = sessionOf(handle);
    auto *a = addressOf<const float>(env, first);
    auto *b = second ? addressOf<const float>(env, second) : nullptr;
    if (session && a) kk_analyzer_finish(session->analyzer, a, b ? b : a);
}

}  // extern "C"

//
// OpenMusix (2026)
// GPL-3.0 License | Contributors: see git history
//
// Kotlin host: moe.rukamori.archivetune.playback.VocalFilterNative.
// Buffers are direct, in native byte order, and hold interleaved stereo floats.
//

#include <jni.h>

#include <cstdint>

#include "vocal/vocal_filter.h"

namespace {

VocalFilter *filterOf(jlong handle) { return reinterpret_cast<VocalFilter *>(static_cast<intptr_t>(handle)); }

float *samplesOf(JNIEnv *env, jobject buffer) { return static_cast<float *>(env->GetDirectBufferAddress(buffer)); }

}  // namespace

#define VOCAL_JNI(type, name) \
    extern "C" JNIEXPORT type JNICALL Java_moe_rukamori_archivetune_playback_VocalFilterNative_##name

VOCAL_JNI(jlong, create)(JNIEnv *, jobject, jint sampleRate) {
    return static_cast<jlong>(reinterpret_cast<intptr_t>(vocal_filter_create(sampleRate)));
}

VOCAL_JNI(void, destroy)(JNIEnv *, jobject, jlong handle) { vocal_filter_destroy(filterOf(handle)); }

VOCAL_JNI(void, setAmount)(JNIEnv *, jobject, jlong handle, jfloat amount) {
    vocal_filter_set_amount(filterOf(handle), amount);
}

VOCAL_JNI(void, write)(JNIEnv *env, jobject, jlong handle, jobject buffer, jint frames) {
    if (const float *samples = samplesOf(env, buffer)) vocal_filter_write(filterOf(handle), samples, frames);
}

VOCAL_JNI(void, end)(JNIEnv *, jobject, jlong handle) { vocal_filter_end(filterOf(handle)); }

VOCAL_JNI(jint, available)(JNIEnv *, jobject, jlong handle) { return vocal_filter_available(filterOf(handle)); }

VOCAL_JNI(jint, read)(JNIEnv *env, jobject, jlong handle, jobject buffer, jint maxFrames) {
    float *samples = samplesOf(env, buffer);
    return samples ? vocal_filter_read(filterOf(handle), samples, maxFrames) : 0;
}

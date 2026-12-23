//
// OpenMusix (2026)
// GPL-3.0 License | Contributors: see git history
//
// Key change for iOS. Android uses its own StretchAudioProcessor, on the same vocoder.
//

#pragma once

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef struct KkPitch KkPitch;

KkPitch *kk_pitch_create(int32_t sample_rate);
void kk_pitch_destroy(KkPitch *pitch);
void kk_pitch_set_semitones(KkPitch *pitch, float semitones);
// In place, one buffer per channel. The sound comes out about 0.12 s later.
void kk_pitch_process(KkPitch *pitch, float *left, float *right, int32_t frames);

#ifdef __cplusplus
}
#endif

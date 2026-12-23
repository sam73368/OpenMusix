//
// OpenMusix (2026)
// GPL-3.0 License | Contributors: see git history
//
// Lowers the lead vocal of a stereo song. Plain signal processing, shared by Android (JNI) and iOS.
//
// The lead vocal is almost always the same in both channels. The filter cuts the song into short
// overlapping spectra and removes, note by note, only what both channels share. Bass, drum hits and
// everything that sits to the sides stay.
//
// Audio is interleaved stereo float, any scale.
//

#pragma once

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef struct VocalFilter VocalFilter;

VocalFilter *vocal_filter_create(int32_t sample_rate);
void vocal_filter_destroy(VocalFilter *filter);
// 1 removes the vocal, 0 leaves the song as it is. Changes fade in over a few hundredths of a second.
void vocal_filter_set_amount(VocalFilter *filter, float amount);
// Frames that must go in before the first one comes out.
int32_t vocal_filter_delay(const VocalFilter *filter);
void vocal_filter_write(VocalFilter *filter, const float *stereo, int32_t frames);
// After this the last frames come out without waiting for more input.
void vocal_filter_end(VocalFilter *filter);
// Every written frame comes out exactly once, in order.
int32_t vocal_filter_available(const VocalFilter *filter);
int32_t vocal_filter_read(VocalFilter *filter, float *stereo, int32_t max_frames);

#ifdef __cplusplus
}
#endif

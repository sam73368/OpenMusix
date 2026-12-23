//
// OpenMusix (2026)
// GPL-3.0 License | Contributors: see git history
//
// Vocal reduction engine shared by Android (JNI) and iOS (bridging header).
//
//   KkStore     what share of each time/frequency cell is NOT lead vocal, written by the analyzer
//   KkAnalyzer  turns the audio ahead of the playhead into neural network inputs, and the network's
//               answers into the store. The host runs the network itself (ONNX Runtime).
//   KkRenderer  applies the store to the audio being played. Where the store has no answer yet it
//               falls back to a stereo-image filter, so playback never waits for the network.
//
// Audio is interleaved stereo float, nominal range [-1, 1]. Times are seconds on a timeline chosen by
// the host; the analyzer and the renderer of one song must use the same one.
//

#pragma once

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef struct KkStore KkStore;
typedef struct KkAnalyzer KkAnalyzer;
typedef struct KkRenderer KkRenderer;

enum {
    // Deezer Spleeter, 2 stems. Input [2, 1, 512, 1024] magnitudes; outputs vocals, accompaniment.
    KK_MODEL_FAST = 1,
    // UVR MDX-Net Karaoke 2. Input and output [1, 4, 2048, 256] complex spectra; the output is the
    // song without its lead vocal (backing vocals stay).
    KK_MODEL_HIGH = 2,
};

// Floats in the network input (and in each output) of a model.
int32_t kk_model_floats(int32_t model);
// Seconds of audio one job covers, and seconds of audio that must follow the job's start.
double kk_model_step_seconds(int32_t model);
double kk_model_window_seconds(int32_t model);

KkStore *kk_store_create(double seconds);
void kk_store_destroy(KkStore *store);
void kk_store_clear(KkStore *store);
// End of the stretch without holes that starts at `from` (returns `from` when it is not covered).
double kk_store_covered_until(KkStore *store, double from);

KkAnalyzer *kk_analyzer_create(KkStore *store, int32_t sample_rate, double start_seconds);
void kk_analyzer_destroy(KkAnalyzer *analyzer);
void kk_analyzer_write(KkAnalyzer *analyzer, const float *stereo, int32_t frames);
void kk_analyzer_end(KkAnalyzer *analyzer);
// Prepares the next job of `model` for audio at or after `from`. Returns 1 and fills `input` when the
// audio is there, 0 otherwise. Audio more than two seconds before `keep_from` is forgotten.
int32_t kk_analyzer_next(KkAnalyzer *analyzer, int32_t model, double from, double keep_from, float *input);
// Stores the answer to the last job. `second` is only used by KK_MODEL_FAST.
void kk_analyzer_finish(KkAnalyzer *analyzer, const float *first, const float *second);

KkRenderer *kk_renderer_create(KkStore *store, int32_t sample_rate, double start_seconds);
void kk_renderer_destroy(KkRenderer *renderer);
// 0 removes the lead vocal, 1 leaves the song as it is.
void kk_renderer_set_vocal_level(KkRenderer *renderer, float level);
void kk_renderer_write(KkRenderer *renderer, const float *stereo, int32_t frames);
// After this the last frames come out without waiting for more input.
void kk_renderer_end(KkRenderer *renderer);
// Frames kk_renderer_read can deliver now. Every written frame comes out exactly once, in order.
int32_t kk_renderer_available(KkRenderer *renderer);
int32_t kk_renderer_read(KkRenderer *renderer, float *stereo, int32_t max_frames);
// Written but not read yet.
int32_t kk_renderer_buffered(KkRenderer *renderer);

#ifdef __cplusplus
}
#endif

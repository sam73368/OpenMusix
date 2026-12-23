//
// OpenMusix (2026)
// GPL-3.0 License | Contributors: see git history
//

#include "karaoke_pitch.h"

#include <algorithm>
#include <vector>

#include "signalsmith-stretch.h"

struct KkPitch {
    static constexpr int kMaxBlock = 8192;

    explicit KkPitch(int sampleRate) : left(kMaxBlock), right(kMaxBlock), tonality(8000.f / float(sampleRate)) {
        stretch.presetCheaper(2, float(sampleRate));
    }

    void process(float *l, float *r, int frames) {
        while (frames > 0) {
            const int count = std::min(frames, kMaxBlock);
            std::copy(l, l + count, left.begin());
            std::copy(r, r + count, right.begin());
            const float *inputs[2] = {left.data(), right.data()};
            float *outputs[2] = {l, r};
            stretch.process(inputs, count, outputs, count);
            l += count;
            r += count;
            frames -= count;
        }
    }

    signalsmith::stretch::SignalsmithStretch<float> stretch;
    std::vector<float> left;
    std::vector<float> right;
    float tonality;
};

KkPitch *kk_pitch_create(int32_t sample_rate) { return new KkPitch(sample_rate); }

void kk_pitch_destroy(KkPitch *pitch) { delete pitch; }

void kk_pitch_set_semitones(KkPitch *pitch, float semitones) {
    pitch->stretch.setTransposeSemitones(semitones, pitch->tonality);
}

void kk_pitch_process(KkPitch *pitch, float *left, float *right, int32_t frames) {
    pitch->process(left, right, frames);
}

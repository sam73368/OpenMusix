//
// OpenMusix (2026)
// GPL-3.0 License | Contributors: see git history
//
// Runs on the build machine (see .github/workflows/build_ios.yml).
//

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <functional>
#include <vector>

#include "../vocal_filter.h"

namespace {

int failures = 0;

void check(bool ok, const char *what) {
    std::printf("%s  %s\n", ok ? "ok    " : "FAILED", what);
    if (!ok) failures++;
}

using Wave = std::function<float(double seconds)>;

Wave tone(double hz) {
    return [hz](double t) { return float(0.3 * std::sin(2 * 3.14159265358979 * hz * t)); };
}

const Wave kSilence = [](double) { return 0.f; };

std::vector<float> song(int rate, int frames, const Wave &left, const Wave &right) {
    std::vector<float> out;
    for (int i = 0; i < frames; i++) {
        out.push_back(left(double(i) / rate));
        out.push_back(right(double(i) / rate));
    }
    return out;
}

// Streams the song in chunks, checking that no more than the announced delay is held back.
std::vector<float> filtered(const std::vector<float> &in, int rate, float amount, int chunk) {
    VocalFilter *filter = vocal_filter_create(rate);
    vocal_filter_set_amount(filter, amount);
    const int frames = int(in.size() / 2);
    std::vector<float> out(in.size() + 2);
    int done = 0;
    bool late = false;
    for (int at = 0; at < frames; at += chunk) {
        const int count = std::min(chunk, frames - at);
        vocal_filter_write(filter, in.data() + size_t(at) * 2, count);
        done += vocal_filter_read(filter, out.data() + size_t(done) * 2, frames - done);
        late |= at + count - done >= vocal_filter_delay(filter);
    }
    vocal_filter_end(filter);
    if (vocal_filter_available(filter) != frames - done) check(false, "the end gives back exactly what was held");
    done += vocal_filter_read(filter, out.data() + size_t(done) * 2, frames - done + 1);
    if (done != frames || late) check(false, "every frame comes out once, within the delay");
    vocal_filter_destroy(filter);
    out.resize(size_t(done) * 2);
    return out;
}

// Level of the left channel compared with the original, away from the ends.
double kept(const Wave &left, const Wave &right) {
    const int rate = 44100;
    const std::vector<float> in = song(rate, rate, left, right);
    const std::vector<float> out = filtered(in, rate, 1.f, 1000);
    double before = 0, after = 0;
    for (size_t i = size_t(rate) / 2; i < size_t(rate) * 3 / 2; i += 2) {
        before += in[i] * in[i];
        after += out[i] * out[i];
    }
    return std::sqrt(after / before);
}

// Quietest tenth of a second of the left channel compared with the loudest one, with the voice
// itself taken out of the result (the instrument on the left plays at 3000 Hz, the voice 30 Hz away).
double steadiness(const Wave &side, const Wave &centre) {
    const int rate = 44100, part = rate / 10;
    const std::vector<float> in =
        song(rate, rate * 2, [&](double t) { return side(t) + centre(t); }, [&](double t) { return centre(t); });
    const std::vector<float> out = filtered(in, rate, 1.f, 1000);
    double low = 1e9, high = 0;
    for (int at = rate / 2; at + part <= rate * 3 / 2; at += part) {
        double re = 0, im = 0;
        for (int i = at; i < at + part; i++) {
            const double angle = 2 * 3.14159265358979 * 3000 * i / rate;
            re += out[size_t(i) * 2] * std::cos(angle);
            im += out[size_t(i) * 2] * std::sin(angle);
        }
        const double level = std::hypot(re, im);
        low = std::min(low, level);
        high = std::max(high, level);
    }
    return low / high;
}

}  // namespace

int main() {
    for (int rate : {22050, 44100, 48000, 96000, 192000}) {
        for (int chunk : {1, 480, 1152, 9000}) {
            const std::vector<float> in = song(rate, 30011, tone(440), tone(1330));
            const std::vector<float> out = filtered(in, rate, 0.f, chunk);
            float worst = 0;
            for (size_t i = 0; i < in.size(); i++) worst = std::max(worst, std::fabs(in[i] - out[i]));
            if (worst > 1e-5f) check(false, "switched off, the song is unchanged");
        }
    }
    for (int frames : {1, 100, 3000}) filtered(song(44100, frames, tone(440), tone(440)), 44100, 1.f, 512);

    const Wave voice = tone(1000), guitar = tone(3000);
    const Wave both = [&](double t) { return voice(t) + guitar(t); };
    check(kept(voice, kSilence) > 0.95, "an instrument on one side is left alone");
    check(kept(voice, [&](double t) { return -voice(t); }) > 0.95, "opposite phase is left alone");
    check(kept(tone(60), tone(60)) > 0.95, "bass in the centre is left alone");
    check(kept(tone(12000), tone(12000)) > 0.95, "cymbals in the centre are left alone");
    // The voice comes and goes in the centre; what is left of the guitar beside it must not follow.
    const Wave close = tone(3030);
    const Wave singing = [&](double t) { return std::fmod(t, 0.5) < 0.25 ? 3.f * close(t) : 0.f; };
    check(steadiness(guitar, singing) > 0.9, "the guitar stays steady while the voice comes and goes");
    // Next to a guitar on the left, the centre voice goes and the guitar stays: its level is 0.707 of the mix.
    check(std::fabs(kept(both, voice) - 0.707) < 0.05, "the centre voice is removed from under a guitar");
    if (failures == 0) std::printf("all good\n");
    return failures == 0 ? 0 : 1;
}

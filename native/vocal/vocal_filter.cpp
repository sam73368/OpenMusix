//
// OpenMusix (2026)
// GPL-3.0 License | Contributors: see git history
//

#include "vocal_filter.h"

#include <algorithm>
#include <cmath>
#include <complex>
#include <cstring>
#include <utility>
#include <vector>

namespace {

using Complex = std::complex<float>;

constexpr double kPi = 3.14159265358979323846;

class Fft {
public:
    explicit Fft(int size) : size_(size), twiddles_(size / 2), reversed_(size) {
        for (int i = 0; i < size / 2; i++) {
            const double angle = -2.0 * kPi * i / size;
            twiddles_[i] = Complex(float(std::cos(angle)), float(std::sin(angle)));
        }
        int bits = 0;
        while ((1 << bits) < size) bits++;
        for (int i = 0; i < size; i++) {
            int r = 0;
            for (int b = 0; b < bits; b++) {
                if (i & (1 << b)) r |= 1 << (bits - 1 - b);
            }
            reversed_[i] = r;
        }
    }

    int size() const { return size_; }

    void forward(Complex *data) const { run(data, false); }

    // Not scaled: forward followed by inverse multiplies by size().
    void inverse(Complex *data) const { run(data, true); }

private:
    void run(Complex *data, bool inverse) const {
        for (int i = 0; i < size_; i++) {
            if (reversed_[i] > i) std::swap(data[i], data[reversed_[i]]);
        }
        for (int half = 1; half < size_; half *= 2) {
            const int stride = size_ / (2 * half);
            for (int start = 0; start < size_; start += 2 * half) {
                for (int k = 0; k < half; k++) {
                    const Complex w = twiddles_[k * stride];
                    const float wr = w.real();
                    const float wi = inverse ? -w.imag() : w.imag();
                    Complex &a = data[start + k];
                    Complex &b = data[start + k + half];
                    const float br = b.real() * wr - b.imag() * wi;
                    const float bi = b.real() * wi + b.imag() * wr;
                    b = Complex(a.real() - br, a.imag() - bi);
                    a = Complex(a.real() + br, a.imag() + bi);
                }
            }
        }
    }

    int size_;
    std::vector<Complex> twiddles_;
    std::vector<int> reversed_;
};

// Left and right go through one complex transform (left real, right imaginary); this separates them.
inline void splitStereo(const Complex *packed, int size, int bin, Complex &left, Complex &right) {
    const Complex a = packed[bin];
    const Complex b = std::conj(packed[(size - bin) & (size - 1)]);
    left = 0.5f * (a + b);
    const Complex d = 0.5f * (a - b);
    right = Complex(d.imag(), -d.real());
}

inline float smoothStep(float from, float to, float x) {
    const float t = std::min(1.f, std::max(0.f, (x - from) / (to - from)));
    return t * t * (3.f - 2.f * t);
}

// Spectra looked at after the one being played, to decide what is shared by both channels.
constexpr int kAhead = 2;
constexpr int kSpan = 2 * kAhead + 1;

}  // namespace

struct VocalFilter {
    explicit VocalFilter(int rate)
        : size(rate <= 50000 ? 2048 : (rate <= 100000 ? 4096 : 8192)),
          hop(size / 4),
          bins(size / 2 + 1),
          fft(size),
          window(size),
          band(bins),
          scratch(size),
          overlap(size_t(size) * 2, 0.f),
          block(size_t(hop) * 2),
          sumPower(bins),
          sumCross(bins),
          before(bins) {
        for (int i = 0; i < size; i++) window[i] = float(std::sin(kPi * i / size));
        for (int b = 0; b < bins; b++) {
            const float hz = float(double(b) * rate / size);
            band[b] = smoothStep(110.f, 210.f, hz) * (1.f - 0.15f * smoothStep(7000.f, 14000.f, hz));
        }
        for (Frame &frame : frames) {
            frame.spectrum.resize(size);
            frame.power.resize(bins);
            frame.cross.resize(bins);
        }
        // The first window ends one hop into the song.
        input.assign(size_t(size - hop) * 2, 0.f);
    }

    void write(const float *stereo, int32_t count) {
        if (ended || count <= 0) return;
        if (head > size_t(size) * 4) {
            input.erase(input.begin(), input.begin() + std::ptrdiff_t(head * 2));
            head = 0;
        }
        input.insert(input.end(), stereo, stereo + size_t(count) * 2);
        written += count;
    }

    void end() {
        if (ended) return;
        ended = true;
        input.insert(input.end(), size_t(size + (kAhead + 1) * hop) * 2, 0.f);
    }

    // Blocks that come out before the first one that holds a frame of the song.
    static constexpr int64_t kLead = 3 + kAhead;

    int32_t available() const {
        const int64_t held = int64_t(input.size() / 2) - int64_t(head);
        const int64_t blocks = held < size ? 0 : (held - size) / hop + 1;
        const int64_t ready = (blocksDone + blocks - kLead) * hop;
        return int32_t(std::max<int64_t>(0, std::min(ready, written) - readFrames));
    }

    int32_t read(float *stereo, int32_t maxFrames) {
        const int32_t total = std::min(available(), maxFrames);
        int32_t done = 0;
        while (done < total) {
            if (blockLeft == 0) {
                step();
                continue;
            }
            const int32_t take = std::min(total - done, blockLeft);
            std::memcpy(stereo + size_t(done) * 2, block.data() + size_t(hop - blockLeft) * 2,
                        size_t(take) * 2 * sizeof(float));
            blockLeft -= take;
            done += take;
            readFrames += take;
        }
        return done;
    }

    struct Frame {
        std::vector<Complex> spectrum;
        std::vector<float> power;
        std::vector<float> cross;
        float hit = 0;
    };

    // Takes one window in, and gives out the block of the window kAhead steps earlier.
    void step() {
        analyze(frames[blocksDone % kSpan]);
        blocksDone++;
        if (blocksDone > kAhead) synthesize(frames[(blocksDone - 1 - kAhead) % kSpan]);
        blockLeft = blocksDone > kLead ? hop : 0;
    }

    void analyze(Frame &frame) {
        const float *in = input.data() + head * 2;
        for (int i = 0; i < size; i++) {
            frame.spectrum[i] = Complex(in[2 * i] * window[i], in[2 * i + 1] * window[i]);
        }
        head += hop;
        fft.forward(frame.spectrum.data());

        float total = 0;
        for (int b = 0; b < bins; b++) {
            Complex left, right;
            splitStereo(frame.spectrum.data(), size, b, left, right);
            frame.power[b] = std::norm(left) + std::norm(right);
            frame.cross[b] = 2.f * (left.real() * right.real() + left.imag() * right.imag());
            total += frame.power[b];
        }
        // Many notes rising together is a drum hit, which usually sits in the centre like the voice.
        const float quiet = 1e-6f * total;
        int loud = 0, rising = 0;
        for (int b = 0; b < bins; b++) {
            if (band[b] > 0.3f && frame.power[b] > quiet) {
                loud++;
                if (frame.power[b] > 5.f * before[b]) rising++;
            }
            before[b] = 0.55f * before[b] + 0.45f * frame.power[b];
        }
        frame.hit = loud > 32 ? smoothStep(0.25f, 0.6f, float(rising) / float(loud)) : 0.f;
    }

    void synthesize(const Frame &frame) {
        // About 60 ms to follow the switch, without a click.
        shown += std::min(0.2f, std::max(-0.2f, amount - shown));
        transient = std::max(frame.hit, transient * 0.6f);

        std::fill(sumPower.begin(), sumPower.end(), 0.f);
        std::fill(sumCross.begin(), sumCross.end(), 0.f);
        double same = 0, all = 0;
        for (const Frame &near : frames) {
            for (int b = 0; b < bins; b++) {
                sumPower[b] += near.power[b];
                sumCross[b] += near.cross[b];
            }
        }
        for (int b = 0; b < bins; b++) {
            same += sumCross[b];
            all += sumPower[b];
        }
        if (all > 0) mono += 0.01f * (float(same / all) - mono);
        // In a mono recording everything is shared: removing it all would mute the song.
        const float strength = shown * (1.f - 0.4f * transient) * (1.f - 0.4f * smoothStep(0.995f, 0.9995f, mono));

        for (int b = 0; b < bins; b++) {
            const int mirror = (size - b) & (size - 1);
            Complex left, right;
            splitStereo(frame.spectrum.data(), size, b, left, right);
            const float shared = sumPower[b] > 0 ? sumCross[b] / sumPower[b] : 0.f;
            const Complex vocal = 0.5f * strength * band[b] * smoothStep(0.3f, 0.8f, shared) * (left + right);
            left -= vocal;
            right -= vocal;
            // Both spectra packed as left + i * right.
            scratch[b] = Complex(left.real() - right.imag(), left.imag() + right.real());
            if (mirror != b) scratch[mirror] = Complex(left.real() + right.imag(), right.real() - left.imag());
        }
        fft.inverse(scratch.data());
        const float scale = 0.5f / float(size);
        for (int i = 0; i < size; i++) {
            overlap[2 * i] += scratch[i].real() * window[i] * scale;
            overlap[2 * i + 1] += scratch[i].imag() * window[i] * scale;
        }
        const size_t out = size_t(hop) * 2;
        std::copy(overlap.begin(), overlap.begin() + std::ptrdiff_t(out), block.begin());
        std::memmove(overlap.data(), overlap.data() + out, (overlap.size() - out) * sizeof(float));
        std::fill(overlap.end() - std::ptrdiff_t(out), overlap.end(), 0.f);
    }

    const int size;
    const int hop;
    const int bins;
    Fft fft;
    std::vector<float> window;
    std::vector<float> band;
    std::vector<Complex> scratch;
    std::vector<float> overlap;
    std::vector<float> block;
    std::vector<float> sumPower, sumCross;
    std::vector<float> before;
    Frame frames[kSpan];

    std::vector<float> input;
    size_t head = 0;
    int32_t blockLeft = 0;
    int64_t blocksDone = 0;
    int64_t written = 0;
    int64_t readFrames = 0;
    bool ended = false;

    float amount = 1.f;
    float shown = 0.f;
    float transient = 0.f;
    float mono = 0.8f;
};

VocalFilter *vocal_filter_create(int32_t sample_rate) { return new VocalFilter(sample_rate); }

void vocal_filter_destroy(VocalFilter *filter) { delete filter; }

void vocal_filter_set_amount(VocalFilter *filter, float amount) {
    filter->amount = std::min(1.f, std::max(0.f, amount));
}

int32_t vocal_filter_delay(const VocalFilter *filter) {
    return int32_t(VocalFilter::kLead + 1) * filter->hop;
}

void vocal_filter_write(VocalFilter *filter, const float *stereo, int32_t frames) { filter->write(stereo, frames); }

void vocal_filter_end(VocalFilter *filter) { filter->end(); }

int32_t vocal_filter_available(const VocalFilter *filter) { return filter->available(); }

int32_t vocal_filter_read(VocalFilter *filter, float *stereo, int32_t max_frames) {
    return filter->read(stereo, max_frames);
}

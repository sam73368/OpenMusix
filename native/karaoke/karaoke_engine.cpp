//
// OpenMusix (2026)
// GPL-3.0 License | Contributors: see git history
//

#include "karaoke_engine.h"

#include <algorithm>
#include <atomic>
#include <cmath>
#include <complex>
#include <cstring>
#include <mutex>
#include <vector>

namespace {

using Complex = std::complex<float>;

constexpr double kPi = 3.14159265358979323846;
constexpr int kModelRate = 44100;
constexpr int kModelFft = 4096;
constexpr int kModelHop = 1024;
constexpr int kStoreBins = 2048;
constexpr double kFrameSeconds = double(kModelHop) / kModelRate;

struct ModelShape {
    int frames;
    int bins;
    int trim;
    int step() const { return frames - 2 * trim; }
};

ModelShape shapeOf(int32_t model) {
    return model == KK_MODEL_HIGH ? ModelShape{256, 2048, 16} : ModelShape{512, 1024, 64};
}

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

inline float clamp01(float x) { return x < 0.f ? 0.f : (x > 1.f ? 1.f : x); }

inline float smoothStep(float from, float to, float x) {
    const float t = clamp01((x - from) / (to - from));
    return t * t * (3.f - 2.f * t);
}

}  // namespace

struct KkStore {
    explicit KkStore(double seconds)
        : capacity(std::max(64, int(std::ceil(seconds / kFrameSeconds)))),
          tags(capacity, kEmpty),
          kinds(capacity, 0),
          cells(size_t(capacity) * 2 * kStoreBins) {}

    static constexpr int64_t kEmpty = INT64_MIN;

    int slotOf(int64_t frame) const {
        const int64_t m = frame % capacity;
        return int(m < 0 ? m + capacity : m);
    }

    bool has(int64_t frame) const { return tags[slotOf(frame)] == frame; }

    uint8_t *at(int64_t frame, int channel) {
        return cells.data() + (size_t(slotOf(frame)) * 2 + channel) * kStoreBins;
    }

    std::mutex mutex;
    int capacity;
    std::vector<int64_t> tags;
    std::vector<uint8_t> kinds;
    // Share of the cell that is kept when the vocal is removed, 0..255.
    std::vector<uint8_t> cells;
};

struct KkAnalyzer {
    KkAnalyzer(KkStore *s, int32_t rate, double start)
        : store(s), sampleRate(rate), fft(kModelFft), window(kModelFft), scratch(kModelFft) {
        for (int i = 0; i < kModelFft; i++) {
            window[i] = float(0.5 - 0.5 * std::cos(2.0 * kPi * i / kModelFft));
        }
        firstSample = int64_t(std::llround(start * kModelRate));
        startSample = firstSample;
        if (sampleRate != kModelRate) {
            ratio = double(sampleRate) / kModelRate;
            const double cutoff = std::min(1.0, 1.0 / ratio) * 0.96;
            reach = int(std::ceil(kZeroCrossings / cutoff));
            table.resize(size_t(kPhases + 1) * (2 * reach));
            for (int p = 0; p <= kPhases; p++) {
                double sum = 0;
                float *row = table.data() + size_t(p) * 2 * reach;
                for (int t = 0; t < 2 * reach; t++) {
                    const double x = (t - reach + 1) - double(p) / kPhases;
                    const double y = x * cutoff;
                    const double sinc = std::fabs(y) < 1e-9 ? 1.0 : std::sin(kPi * y) / (kPi * y);
                    const double edge = std::fabs(x) / reach;
                    const double taper = edge >= 1 ? 0 : 0.5 + 0.5 * std::cos(kPi * edge);
                    row[t] = float(sinc * taper);
                    sum += row[t];
                }
                for (int t = 0; t < 2 * reach; t++) row[t] = float(row[t] / sum);
            }
            source.assign(size_t(reach) * 2, 0.f);
            sourceFirst = -reach;
        }
    }

    static constexpr int kPhases = 256;
    static constexpr int kZeroCrossings = 16;

    int64_t endSample() const { return firstSample + int64_t(samples.size() / 2); }

    void write(const float *stereo, int32_t frames) {
        std::lock_guard<std::mutex> lock(mutex);
        if (sampleRate == kModelRate) {
            samples.insert(samples.end(), stereo, stereo + size_t(frames) * 2);
            return;
        }
        source.insert(source.end(), stereo, stereo + size_t(frames) * 2);
        resample();
    }

    void end() {
        std::lock_guard<std::mutex> lock(mutex);
        if (ended) return;
        if (sampleRate != kModelRate) {
            source.insert(source.end(), size_t(reach) * 2, 0.f);
            resample();
        }
        ended = true;
    }

    // Reads `source` (host rate) and appends to `samples` (44.1 kHz). Called with the lock held.
    void resample() {
        const int64_t sourceEnd = sourceFirst + int64_t(source.size() / 2);
        for (;;) {
            const double position = double(produced) * ratio;
            const int64_t base = int64_t(std::floor(position));
            if (base + reach >= sourceEnd) break;
            const double phase = (position - double(base)) * kPhases;
            const int row = int(phase);
            const float blend = float(phase - row);
            const float *a = table.data() + size_t(row) * 2 * reach;
            const float *b = a + 2 * reach;
            const float *in = source.data() + (base - reach + 1 - sourceFirst) * 2;
            float left = 0, right = 0;
            for (int t = 0; t < 2 * reach; t++) {
                const float c = a[t] + blend * (b[t] - a[t]);
                left += c * in[2 * t];
                right += c * in[2 * t + 1];
            }
            samples.push_back(left);
            samples.push_back(right);
            produced++;
        }
        const int64_t keep = int64_t(std::floor(double(produced) * ratio)) - reach;
        if (keep > sourceFirst) {
            source.erase(source.begin(), source.begin() + (keep - sourceFirst) * 2);
            sourceFirst = keep;
        }
    }

    bool next(int32_t requested, double from, double keepFrom, float *input) {
        const ModelShape shape = shapeOf(requested);
        std::vector<float> audio(size_t((shape.frames - 1) * kModelHop + kModelFft) * 2, 0.f);
        int64_t first;
        {
            std::lock_guard<std::mutex> lock(mutex);
            const int64_t forget = int64_t((keepFrom - 2.0) * kModelRate) - kModelFft;
            if (forget > firstSample + kModelRate) {
                const int64_t drop = std::min(forget, endSample()) - firstSample;
                samples.erase(samples.begin(), samples.begin() + drop * 2);
                firstSample += drop;
            }
            int64_t &covered = requested == KK_MODEL_HIGH ? coveredHigh : coveredFast;
            first = int64_t(std::floor(std::max(from, double(startSample) / kModelRate) / kFrameSeconds));
            first = std::max(first, covered);
            const int64_t lastNeeded = (first + shape.step() + shape.trim - 1) * kModelHop + kModelFft / 2;
            if (endSample() < lastNeeded && !ended) return false;
            if (first * kModelHop - kModelFft / 2 >= endSample()) return false;
            const int64_t begin = (first - shape.trim) * kModelHop - kModelFft / 2;
            const int64_t copyFrom = std::max(begin, firstSample);
            const int64_t copyTo = std::min(begin + int64_t(audio.size() / 2), endSample());
            if (copyTo > copyFrom) {
                std::memcpy(audio.data() + (copyFrom - begin) * 2, samples.data() + (copyFrom - firstSample) * 2,
                            size_t(copyTo - copyFrom) * 2 * sizeof(float));
            }
            covered = first + shape.step();
        }

        model = requested;
        jobFirst = first;
        spectra.resize(size_t(shape.frames) * shape.bins * 2);
        for (int f = 0; f < shape.frames; f++) {
            const float *in = audio.data() + size_t(f) * kModelHop * 2;
            for (int i = 0; i < kModelFft; i++) {
                scratch[i] = Complex(in[2 * i] * window[i], in[2 * i + 1] * window[i]);
            }
            fft.forward(scratch.data());
            Complex *out = spectra.data() + size_t(f) * shape.bins * 2;
            for (int b = 0; b < shape.bins; b++) {
                splitStereo(scratch.data(), kModelFft, b, out[2 * b], out[2 * b + 1]);
            }
        }

        if (model == KK_MODEL_HIGH) {
            const size_t plane = size_t(shape.bins) * shape.frames;
            for (int b = 0; b < shape.bins; b++) {
                for (int f = 0; f < shape.frames; f++) {
                    const size_t cell = size_t(b) * shape.frames + f;
                    const Complex *c = spectra.data() + (size_t(f) * shape.bins + b) * 2;
                    // The network was trained with the lowest three bins silenced.
                    const float gate = b < 3 ? 0.f : 1.f;
                    input[cell] = gate * c[0].real();
                    input[plane + cell] = gate * c[0].imag();
                    input[2 * plane + cell] = gate * c[1].real();
                    input[3 * plane + cell] = gate * c[1].imag();
                }
            }
        } else {
            const size_t plane = size_t(shape.bins) * shape.frames;
            for (size_t i = 0; i < plane; i++) {
                input[i] = std::abs(spectra[2 * i]);
                input[plane + i] = std::abs(spectra[2 * i + 1]);
            }
        }
        return true;
    }

    void finish(const float *a, const float *b) {
        if (model == 0) return;
        const ModelShape shape = shapeOf(model);
        const size_t plane = size_t(shape.bins) * shape.frames;
        std::vector<uint8_t> kept(size_t(2) * kStoreBins);
        for (int f = shape.trim; f < shape.frames - shape.trim; f++) {
            for (int channel = 0; channel < 2; channel++) {
                uint8_t *out = kept.data() + size_t(channel) * kStoreBins;
                if (model == KK_MODEL_HIGH) {
                    for (int bin = 0; bin < shape.bins; bin++) {
                        const size_t cell = size_t(bin) * shape.frames + f;
                        const Complex x = spectra[(size_t(f) * shape.bins + bin) * 2 + channel];
                        const float re = a[size_t(channel * 2) * plane + cell];
                        const float im = a[size_t(channel * 2 + 1) * plane + cell];
                        const float power = std::norm(x);
                        // The part of the answer that is in phase with the song: the best single gain.
                        const float gain = (re * x.real() + im * x.imag()) / (power + 1e-9f);
                        out[bin] = bin < 3 ? 255 : toCell(gain);
                    }
                } else {
                    float top = 0;
                    for (int bin = 0; bin < shape.bins; bin++) {
                        const size_t cell = size_t(channel) * plane + size_t(f) * shape.bins + bin;
                        const float vocals = a[cell] * a[cell];
                        const float rest = b[cell] * b[cell];
                        const float gain = (rest + 5e-11f) / (vocals + rest + 1e-10f);
                        out[bin] = toCell(gain);
                        if (bin >= shape.bins - 256) top += gain;
                    }
                    // This network stops at 11 kHz: carry its last octave's average up.
                    std::memset(out + shape.bins, toCell(top / 256.f), size_t(kStoreBins - shape.bins));
                }
            }
            const int64_t frame = jobFirst + f - shape.trim;
            std::lock_guard<std::mutex> lock(store->mutex);
            const int slot = store->slotOf(frame);
            if (store->tags[slot] == frame && store->kinds[slot] > model) continue;
            store->tags[slot] = frame;
            store->kinds[slot] = uint8_t(model);
            std::memcpy(store->at(frame, 0), kept.data(), kept.size());
        }
        model = 0;
    }

    // NaN fails both comparisons and keeps the song untouched.
    static uint8_t toCell(float gain) {
        if (gain <= 0.f) return 0;
        if (gain < 1.f) return uint8_t(gain * 255.f + 0.5f);
        return 255;
    }

    KkStore *store;
    int32_t sampleRate;
    Fft fft;
    std::vector<float> window;
    std::vector<Complex> scratch;

    std::mutex mutex;
    std::vector<float> samples;
    int64_t firstSample = 0;
    int64_t startSample = 0;
    bool ended = false;
    int64_t coveredFast = INT64_MIN;
    int64_t coveredHigh = INT64_MIN;

    double ratio = 1;
    int reach = 0;
    std::vector<float> table;
    std::vector<float> source;
    int64_t sourceFirst = 0;
    int64_t produced = 0;

    int32_t model = 0;
    int64_t jobFirst = 0;
    std::vector<Complex> spectra;
};

struct KkRenderer {
    KkRenderer(KkStore *s, int32_t rate, double start)
        : store(s),
          sampleRate(rate),
          startSeconds(start),
          size(rate <= 50000 ? 4096 : (rate <= 100000 ? 8192 : 16384)),
          hop(size / 4),
          bins(size / 2 + 1),
          fft(size),
          window(size),
          scratch(size),
          overlap(size_t(size) * 2, 0.f),
          powerLeft(bins, 0.f),
          powerRight(bins, 0.f),
          cross(bins, 0.f),
          band(bins),
          gains(size_t(bins) * 2, 1.f),
          cellIndex(bins),
          cellBlend(bins),
          cellsNow(size_t(4) * kStoreBins) {
        for (int i = 0; i < size; i++) {
            window[i] = float(std::sin(kPi * i / size));
        }
        for (int b = 0; b < bins; b++) {
            const float hz = float(double(b) * rate / size);
            band[b] = smoothStep(110.f, 220.f, hz) * (1.f - 0.6f * smoothStep(7000.f, 14000.f, hz));
            const double cell = std::min(double(kStoreBins - 1), double(hz) * kModelFft / kModelRate);
            cellIndex[b] = std::min(kStoreBins - 2, int(cell));
            cellBlend[b] = float(cell - cellIndex[b]);
        }
        // The first window ends one hop into the song.
        input.assign(size_t(size - hop) * 2, 0.f);
    }

    void write(const float *stereo, int32_t frames) {
        compact();
        input.insert(input.end(), stereo, stereo + size_t(frames) * 2);
        written += frames;
    }

    void end() {
        if (ended) return;
        ended = true;
        input.insert(input.end(), size_t(size + hop) * 2, 0.f);
    }

    int64_t renderable() const {
        const int64_t held = int64_t(input.size() / 2) - int64_t(inputHead);
        const int64_t blocks = held < size ? 0 : (held - size) / hop + 1;
        // The first window that covers a block is size - hop early, so size/hop - 1 blocks are lead-in.
        const int64_t ready = (blocksDone + blocks - leadBlocks()) * hop;
        return std::max<int64_t>(0, std::min(ready, written) - readFrames);
    }

    int64_t leadBlocks() const { return size / hop - 1; }

    int32_t read(float *stereo, int32_t maxFrames) {
        int32_t done = 0;
        const int32_t total = int32_t(std::min<int64_t>(renderable(), maxFrames));
        while (done < total) {
            if (blockLeft == 0) {
                renderBlock();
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

    void renderBlock() {
        const float *in = input.data() + inputHead * 2;
        for (int i = 0; i < size; i++) {
            scratch[i] = Complex(in[2 * i] * window[i], in[2 * i + 1] * window[i]);
        }
        fft.forward(scratch.data());
        computeGains();
        // Real gains per channel: rebuild both spectra packed as left + i * right.
        for (int b = 0; b < bins; b++) {
            const int mirror = (size - b) & (size - 1);
            Complex left, right;
            splitStereo(scratch.data(), size, b, left, right);
            left *= gains[size_t(b) * 2];
            right *= gains[size_t(b) * 2 + 1];
            const Complex up(left.real() - right.imag(), left.imag() + right.real());
            const Complex down(left.real() + right.imag(), right.real() - left.imag());
            scratch[b] = up;
            if (mirror != b) scratch[mirror] = down;
        }
        fft.inverse(scratch.data());
        const float scale = 0.5f / float(size);
        for (int i = 0; i < size; i++) {
            overlap[2 * i] += scratch[i].real() * window[i] * scale;
            overlap[2 * i + 1] += scratch[i].imag() * window[i] * scale;
        }
        block.assign(overlap.begin(), overlap.begin() + size_t(hop) * 2);
        std::memmove(overlap.data(), overlap.data() + size_t(hop) * 2, size_t(size - hop) * 2 * sizeof(float));
        std::fill(overlap.end() - size_t(hop) * 2, overlap.end(), 0.f);
        inputHead += hop;
        blocksDone++;
        blockLeft = blocksDone > leadBlocks() ? hop : 0;
    }

    void computeGains() {
        const float target = vocalLevel.load(std::memory_order_relaxed);
        // About 60 ms to follow the slider, without steps.
        level += (target - level) * 0.4f;
        if (std::fabs(target - level) < 0.002f) level = target;

        updateStereoImage();

        const double centre =
            startSeconds + (double(blocksDone) * hop - (size - hop) + size * 0.5) / sampleRate;
        const double position = centre / kFrameSeconds;
        const int64_t frame = int64_t(std::floor(position));
        const float blend = float(position - double(frame));
        bool known;
        {
            std::lock_guard<std::mutex> lock(store->mutex);
            const bool now = store->has(frame);
            const bool next = store->has(frame + 1);
            known = now || next;
            if (known) {
                const int64_t a = now ? frame : frame + 1;
                const int64_t b = next ? frame + 1 : frame;
                std::memcpy(cellsNow.data(), store->at(a, 0), size_t(2) * kStoreBins);
                std::memcpy(cellsNow.data() + size_t(2) * kStoreBins, store->at(b, 0), size_t(2) * kStoreBins);
            }
        }
        if (known) {
            trust = blocksDone == 0 ? 1.f : std::min(1.f, trust + 0.125f);
        } else {
            trust = 0.f;
        }

        const float cut = 1.f - level;
        for (int b = 0; b < bins; b++) {
            const float image = trust < 1.f ? imageGain(b) : 1.f;
            for (int channel = 0; channel < 2; channel++) {
                float kept = image;
                if (known) {
                    const uint8_t *c = cellsNow.data() + size_t(channel) * kStoreBins + cellIndex[b];
                    const uint8_t *n = c + size_t(2) * kStoreBins;
                    const float early = c[0] + cellBlend[b] * (float(c[1]) - c[0]);
                    const float late = n[0] + cellBlend[b] * (float(n[1]) - n[0]);
                    const float network = (early + blend * (late - early)) / 255.f;
                    kept = image + trust * (network - image);
                }
                gains[size_t(b) * 2 + channel] = 1.f - cut * (1.f - kept);
            }
        }
    }

    // Running left/right powers and correlation, the base of the fallback filter.
    void updateStereoImage() {
        constexpr float kHold = 0.55f;
        double same = 0, all = 0;
        int rising = 0, loud = 0;
        for (int b = 0; b < bins; b++) {
            Complex left, right;
            splitStereo(scratch.data(), size, b, left, right);
            const float pl = std::norm(left);
            const float pr = std::norm(right);
            const float before = powerLeft[b] + powerRight[b];
            if (band[b] > 0.3f && pl + pr > 1e-3f) {
                loud++;
                if (pl + pr > 5.f * before) rising++;
            }
            powerLeft[b] = kHold * powerLeft[b] + (1.f - kHold) * pl;
            powerRight[b] = kHold * powerRight[b] + (1.f - kHold) * pr;
            cross[b] = kHold * cross[b] + (1.f - kHold) * (left.real() * right.real() + left.imag() * right.imag());
            same += cross[b];
            all += 0.5 * (powerLeft[b] + powerRight[b]);
        }
        // Many bins rising together is a drum hit, which usually sits in the centre like the voice.
        const float hit = loud > 32 ? smoothStep(0.25f, 0.6f, float(rising) / float(loud)) : 0.f;
        transient = std::max(hit, transient * 0.5f);
        if (all > 1e-6) mono += 0.02f * (float(same / all) - mono);
        // On a (nearly) mono recording everything is "centre": removing it would mute the song.
        strength = (1.f - 0.6f * transient) * (1.f - 0.65f * smoothStep(0.97f, 0.995f, mono));
    }

    float imageGain(int b) const {
        const float sum = powerLeft[b] + powerRight[b];
        if (sum < 1e-9f) return 1.f;
        const float centred = std::max(0.f, 2.f * cross[b] / sum);
        return 1.f - band[b] * strength * smoothStep(0.55f, 0.95f, centred);
    }

    void compact() {
        if (inputHead > size_t(size) * 4) {
            input.erase(input.begin(), input.begin() + inputHead * 2);
            inputHead = 0;
        }
    }

    KkStore *store;
    int32_t sampleRate;
    double startSeconds;
    int size;
    int hop;
    int bins;
    Fft fft;
    std::vector<float> window;
    std::vector<Complex> scratch;
    std::vector<float> overlap;
    std::vector<float> powerLeft, powerRight, cross;
    std::vector<float> band;
    std::vector<float> gains;
    std::vector<int> cellIndex;
    std::vector<float> cellBlend;
    std::vector<uint8_t> cellsNow;

    std::vector<float> input;
    size_t inputHead = 0;
    std::vector<float> block;
    int32_t blockLeft = 0;
    int64_t blocksDone = 0;
    int64_t written = 0;
    int64_t readFrames = 0;
    bool ended = false;

    std::atomic<float> vocalLevel{0.f};
    float level = 1.f;
    float trust = 0.f;
    float transient = 0.f;
    float mono = 0.8f;
    float strength = 1.f;
};

extern "C" {

int32_t kk_model_floats(int32_t model) {
    const ModelShape shape = shapeOf(model);
    return shape.frames * shape.bins * (model == KK_MODEL_HIGH ? 4 : 2);
}

double kk_model_step_seconds(int32_t model) { return shapeOf(model).step() * kFrameSeconds; }

double kk_model_window_seconds(int32_t model) {
    const ModelShape shape = shapeOf(model);
    return (shape.step() + shape.trim) * kFrameSeconds + double(kModelFft / 2) / kModelRate;
}

KkStore *kk_store_create(double seconds) { return new KkStore(seconds); }

void kk_store_destroy(KkStore *store) { delete store; }

void kk_store_clear(KkStore *store) {
    std::lock_guard<std::mutex> lock(store->mutex);
    std::fill(store->tags.begin(), store->tags.end(), KkStore::kEmpty);
}

double kk_store_covered_until(KkStore *store, double from) {
    std::lock_guard<std::mutex> lock(store->mutex);
    const int64_t first = int64_t(std::floor(from / kFrameSeconds));
    int64_t frame = first;
    while (frame - first < store->capacity && store->has(frame)) frame++;
    return frame == first ? from : double(frame) * kFrameSeconds;
}

KkAnalyzer *kk_analyzer_create(KkStore *store, int32_t sample_rate, double start_seconds) {
    return new KkAnalyzer(store, sample_rate, start_seconds);
}

void kk_analyzer_destroy(KkAnalyzer *analyzer) { delete analyzer; }

void kk_analyzer_write(KkAnalyzer *analyzer, const float *stereo, int32_t frames) {
    analyzer->write(stereo, frames);
}

void kk_analyzer_end(KkAnalyzer *analyzer) { analyzer->end(); }

int32_t kk_analyzer_next(KkAnalyzer *analyzer, int32_t model, double from, double keep_from, float *input) {
    return analyzer->next(model, from, keep_from, input) ? 1 : 0;
}

void kk_analyzer_finish(KkAnalyzer *analyzer, const float *first, const float *second) {
    analyzer->finish(first, second);
}

KkRenderer *kk_renderer_create(KkStore *store, int32_t sample_rate, double start_seconds) {
    return new KkRenderer(store, sample_rate, start_seconds);
}

void kk_renderer_destroy(KkRenderer *renderer) { delete renderer; }

void kk_renderer_set_vocal_level(KkRenderer *renderer, float level) {
    renderer->vocalLevel.store(clamp01(level), std::memory_order_relaxed);
}

void kk_renderer_write(KkRenderer *renderer, const float *stereo, int32_t frames) {
    renderer->write(stereo, frames);
}

void kk_renderer_end(KkRenderer *renderer) { renderer->end(); }

int32_t kk_renderer_available(KkRenderer *renderer) { return int32_t(renderer->renderable()); }

int32_t kk_renderer_read(KkRenderer *renderer, float *stereo, int32_t max_frames) {
    return renderer->read(stereo, max_frames);
}

int32_t kk_renderer_buffered(KkRenderer *renderer) {
    return int32_t(renderer->written - renderer->readFrames);
}

}  // extern "C"

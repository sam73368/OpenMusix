//
// OpenMusix (2026)
// GPL-3.0 License | Contributors: see git history
//

#include "karaoke_network.h"

#include <memory>
#include <string>
#include <vector>

#include "karaoke_engine.h"

#if __has_include(<onnxruntime/onnxruntime_c_api.h>)
#include <onnxruntime/onnxruntime_c_api.h>
#else
#include <onnxruntime_c_api.h>
#endif

namespace {

const OrtApi *api() {
    static const OrtApi *value = OrtGetApiBase()->GetApi(ORT_API_VERSION);
    return value;
}

bool ok(OrtStatus *status) {
    if (status == nullptr) return true;
    api()->ReleaseStatus(status);
    return false;
}

OrtEnv *environment() {
    static OrtEnv *value = [] {
        OrtEnv *created = nullptr;
        return ok(api()->CreateEnv(ORT_LOGGING_LEVEL_ERROR, "karaoke", &created)) ? created : nullptr;
    }();
    return value;
}

struct Part {
    OrtSession *session = nullptr;
    std::string input;
    std::string output;
    std::vector<float> data;
    OrtValue *value = nullptr;

    ~Part() {
        if (value) api()->ReleaseValue(value);
        if (session) api()->ReleaseSession(session);
    }
};

}  // namespace

struct KkNetwork {
    std::vector<int64_t> shape;
    std::vector<float> input;
    OrtValue *inputValue = nullptr;
    OrtMemoryInfo *memory = nullptr;
    std::vector<std::unique_ptr<Part>> parts;

    ~KkNetwork() {
        parts.clear();
        if (inputValue) api()->ReleaseValue(inputValue);
        if (memory) api()->ReleaseMemoryInfo(memory);
    }

    bool tensor(std::vector<float> &data, OrtValue **value) const {
        return ok(api()->CreateTensorWithDataAsOrtValue(memory, data.data(), data.size() * sizeof(float), shape.data(),
                                                        shape.size(), ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT, value));
    }

    bool add(const char *path, const OrtSessionOptions *options) {
        auto part = std::make_unique<Part>();
        if (!ok(api()->CreateSession(environment(), path, options, &part->session))) return false;
        OrtAllocator *allocator = nullptr;
        if (!ok(api()->GetAllocatorWithDefaultOptions(&allocator))) return false;
        char *name = nullptr;
        if (!ok(api()->SessionGetInputName(part->session, 0, allocator, &name))) return false;
        part->input = name;
        ok(api()->AllocatorFree(allocator, name));
        if (!ok(api()->SessionGetOutputName(part->session, 0, allocator, &name))) return false;
        part->output = name;
        ok(api()->AllocatorFree(allocator, name));
        part->data.resize(input.size());
        if (!tensor(part->data, &part->value)) return false;
        parts.push_back(std::move(part));
        return true;
    }

    bool load(int model, const char *first, const char *second, int threads) {
        if (api() == nullptr || environment() == nullptr) return false;
        shape = model == KK_MODEL_HIGH ? std::vector<int64_t>{1, 4, 2048, 256} : std::vector<int64_t>{2, 1, 512, 1024};
        input.resize(size_t(kk_model_floats(model)));
        if (!ok(api()->CreateCpuMemoryInfo(OrtArenaAllocator, OrtMemTypeDefault, &memory))) return false;
        if (!tensor(input, &inputValue)) return false;
        OrtSessionOptions *options = nullptr;
        if (!ok(api()->CreateSessionOptions(&options))) return false;
        // The arena would keep the peak (hundreds of MB) between two jobs.
        const bool loaded = ok(api()->SetIntraOpNumThreads(options, threads)) &&
                            ok(api()->SetInterOpNumThreads(options, 1)) && ok(api()->DisableCpuMemArena(options)) &&
                            ok(api()->DisableMemPattern(options)) &&
                            ok(api()->AddSessionConfigEntry(options, "session.intra_op.allow_spinning", "0")) &&
                            add(first, options) && (second == nullptr || add(second, options));
        api()->ReleaseSessionOptions(options);
        return loaded;
    }

    bool run() {
        for (auto &part : parts) {
            const char *inputs[] = {part->input.c_str()};
            const char *outputs[] = {part->output.c_str()};
            const OrtValue *from[] = {inputValue};
            if (!ok(api()->Run(part->session, nullptr, inputs, from, 1, outputs, 1, &part->value))) return false;
        }
        return true;
    }
};

KkNetwork *kk_network_create(int32_t model, const char *first, const char *second, int32_t threads) {
    auto network = std::make_unique<KkNetwork>();
    return network->load(model, first, second, threads) ? network.release() : nullptr;
}

void kk_network_destroy(KkNetwork *network) { delete network; }

float *kk_network_input(KkNetwork *network) { return network->input.data(); }

int32_t kk_network_run(KkNetwork *network) { return network->run() ? 1 : 0; }

const float *kk_network_output(KkNetwork *network, int32_t index) {
    return index >= 0 && size_t(index) < network->parts.size() ? network->parts[size_t(index)]->data.data() : nullptr;
}

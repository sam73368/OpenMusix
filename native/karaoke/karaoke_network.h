//
// OpenMusix (2026)
// GPL-3.0 License | Contributors: see git history
//
// Runs the voice removal networks with ONNX Runtime on iOS. Android uses the Java API.
//

#pragma once

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef struct KkNetwork KkNetwork;

// `model` is a KK_MODEL_*. KK_MODEL_FAST has two files, vocals then accompaniment; KK_MODEL_HIGH has
// one and `second` is NULL. Returns NULL when the network cannot be loaded.
KkNetwork *kk_network_create(int32_t model, const char *first, const char *second, int32_t threads);
void kk_network_destroy(KkNetwork *network);
float *kk_network_input(KkNetwork *network);
// Returns 1 when the outputs are ready, 0 when the network failed.
int32_t kk_network_run(KkNetwork *network);
// NULL when the model has no such output.
const float *kk_network_output(KkNetwork *network, int32_t index);

#ifdef __cplusplus
}
#endif

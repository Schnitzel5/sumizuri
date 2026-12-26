#ifndef SUMIZURI_ONNX_BRIDGE_H
#define SUMIZURI_ONNX_BRIDGE_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#if !defined(__clang__)
#define _Nonnull
#define _Nullable
#endif

typedef struct OrtRunner OrtRunner;

// Picks the next letter id from one step's scores, or returns a negative number to stop.
typedef int32_t (*OrtLetterChooser)(const float *_Nonnull scores, size_t count, void *_Nullable ctx);

OrtRunner *_Nullable ort_runner_create(int32_t threads, char *_Nullable *_Nullable error_out);
void ort_runner_destroy(OrtRunner *_Nullable runner);

// Runs a single-input, single-output model and returns a newly allocated float buffer freed with ort_free.
float *_Nullable ort_runner_answer(
    OrtRunner *_Nonnull runner,
    const char *_Nonnull model_path,
    const float *_Nonnull input,
    int32_t width,
    int32_t height,
    size_t *_Nonnull count_out,
    char *_Nullable *_Nullable error_out
);

// Runs an autoregressive vision-encoder plus prefill/step decoder model, calling choose at each step.
bool ort_runner_write(
    OrtRunner *_Nonnull runner,
    const char *_Nonnull eye_path,
    const char *_Nonnull opener_path,
    const char *_Nonnull writer_path,
    const float *_Nonnull input,
    int32_t width,
    int32_t height,
    int32_t first,
    OrtLetterChooser _Nonnull choose,
    void *_Nullable ctx,
    char *_Nullable *_Nullable error_out
);

void ort_free(void *_Nullable ptr);

#endif

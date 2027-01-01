#pragma once
#include <stddef.h>
#include <stdint.h>
// A small door to ONNX Runtime: open a model, run it, read what came out. Errors are texts to free().
typedef struct arvio_onnx arvio_onnx;
typedef struct arvio_onnx_run arvio_onnx_run;
typedef struct { const char *name; const int64_t *shape; size_t dims; int whole; const void *data; size_t bytes; } arvio_onnx_in;
arvio_onnx *arvio_onnx_open(const char *path, int threads, char **error);
void arvio_onnx_close(arvio_onnx *m);
/// Calls `each` for every pair of the model's own notes.
void arvio_onnx_notes(arvio_onnx *m, void *ctx, void (*each)(void *ctx, const char *key, const char *value));
arvio_onnx_run *arvio_onnx_go(arvio_onnx *m, const arvio_onnx_in *in, size_t ins, const char *const *out, size_t outs, char **error);
/// Result i: its shape (freed with the run), whether it holds whole numbers, and its data.
int arvio_onnx_result(arvio_onnx_run *r, size_t i, const int64_t **shape, size_t *dims, int *whole, const void **data, size_t *bytes);
void arvio_onnx_done(arvio_onnx_run *r);

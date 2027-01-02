#include "OnnxC.h"
#include <onnxruntime/onnxruntime_c_api.h>
#include <stdlib.h>
#include <string.h>

static const OrtApi *A;
static OrtEnv *env;
struct arvio_onnx { OrtSession *s; OrtMemoryInfo *mem; };
struct arvio_onnx_run { size_t n; OrtValue **v; int64_t **shape; };

static int bad(OrtStatus *s, char **e) {
    if (!s) return 0;
    if (e && !*e) *e = strdup(A->GetErrorMessage(s));
    A->ReleaseStatus(s);
    return 1;
}

arvio_onnx *arvio_onnx_open(const char *path, int threads, char **error) {
    if (!A) A = OrtGetApiBase()->GetApi(ORT_API_VERSION);
    if (!A) { if (error) *error = strdup("ONNX Runtime has another version"); return NULL; }
    if (!env && bad(A->CreateEnv(ORT_LOGGING_LEVEL_ERROR, "arvio", &env), error)) return NULL;
    arvio_onnx *m = calloc(1, sizeof *m);
    OrtSessionOptions *o = NULL;
    int f = bad(A->CreateSessionOptions(&o), error)
        || bad(A->SetIntraOpNumThreads(o, threads), error)
        || bad(A->SetInterOpNumThreads(o, 1), error)
        || bad(A->CreateSession(env, path, o, &m->s), error)
        || bad(A->CreateCpuMemoryInfo(OrtArenaAllocator, OrtMemTypeDefault, &m->mem), error);
    if (o) A->ReleaseSessionOptions(o);
    if (f) { arvio_onnx_close(m); return NULL; }
    return m;
}

void arvio_onnx_close(arvio_onnx *m) {
    if (!m) return;
    if (m->s) A->ReleaseSession(m->s);
    if (m->mem) A->ReleaseMemoryInfo(m->mem);
    free(m);
}

void arvio_onnx_notes(arvio_onnx *m, void *ctx, void (*each)(void *, const char *, const char *)) {
    OrtModelMetadata *d = NULL; OrtAllocator *al = NULL; char **keys = NULL; int64_t n = 0;
    if (bad(A->SessionGetModelMetadata(m->s, &d), NULL)) return;
    if (!bad(A->GetAllocatorWithDefaultOptions(&al), NULL) && !bad(A->ModelMetadataGetCustomMetadataMapKeys(d, al, &keys, &n), NULL)) {
        for (int64_t i = 0; i < n; i++) {
            char *v = NULL;
            if (!bad(A->ModelMetadataLookupCustomMetadataMap(d, al, keys[i], &v), NULL) && v) { each(ctx, keys[i], v); bad(A->AllocatorFree(al, v), NULL); }
            bad(A->AllocatorFree(al, keys[i]), NULL);
        }
        if (keys) bad(A->AllocatorFree(al, keys), NULL);
    }
    A->ReleaseModelMetadata(d);
}

arvio_onnx_run *arvio_onnx_go(arvio_onnx *m, const arvio_onnx_in *in, size_t ins, const char *const *out, size_t outs, char **error) {
    const char **names = calloc(ins + 1, sizeof *names);
    OrtValue **v = calloc(ins + 1, sizeof *v);
    arvio_onnx_run *r = calloc(1, sizeof *r);
    r->n = outs; r->v = calloc(outs + 1, sizeof *r->v); r->shape = calloc(outs + 1, sizeof *r->shape);
    int f = 0;
    for (size_t i = 0; i < ins && !f; i++) {
        names[i] = in[i].name;
        f = bad(A->CreateTensorWithDataAsOrtValue(m->mem, (void *)in[i].data, in[i].bytes, in[i].shape, in[i].dims,
                in[i].whole ? ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64 : ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT, &v[i]), error);
    }
    if (!f) f = bad(A->Run(m->s, NULL, names, (const OrtValue *const *)v, ins, out, outs, r->v), error);
    for (size_t i = 0; i < ins; i++) if (v[i]) A->ReleaseValue(v[i]);
    free(names); free(v);
    if (f) { arvio_onnx_done(r); return NULL; }
    return r;
}

int arvio_onnx_result(arvio_onnx_run *r, size_t i, const int64_t **shape, size_t *dims, int *whole, const void **data, size_t *bytes) {
    OrtTensorTypeAndShapeInfo *t = NULL; size_t n = 0; ONNXTensorElementDataType k; void *p = NULL;
    if (i >= r->n || !r->v[i] || bad(A->GetTensorTypeAndShape(r->v[i], &t), NULL)) return 0;
    int f = bad(A->GetDimensionsCount(t, dims), NULL) || bad(A->GetTensorShapeElementCount(t, &n), NULL) || bad(A->GetTensorElementType(t, &k), NULL);
    if (!f) { r->shape[i] = calloc(*dims + 1, sizeof(int64_t)); f = bad(A->GetDimensions(t, r->shape[i], *dims), NULL) || bad(A->GetTensorMutableData(r->v[i], &p), NULL); }
    A->ReleaseTensorTypeAndShapeInfo(t);
    if (f || (k != ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT && k != ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64)) return 0;
    *shape = r->shape[i]; *whole = k == ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64; *data = p; *bytes = n * (*whole ? 8 : 4);
    return 1;
}

void arvio_onnx_done(arvio_onnx_run *r) {
    if (!r) return;
    for (size_t i = 0; i < r->n; i++) { if (r->v[i]) A->ReleaseValue(r->v[i]); free(r->shape[i]); }
    free(r->v); free(r->shape); free(r);
}

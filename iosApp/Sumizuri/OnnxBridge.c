#include "OnnxBridge.h"
#include "onnxruntime_c_api.h"

#include <pthread.h>
#include <stdlib.h>
#include <string.h>

// One OrtEnv lives for the whole process, matching the single environment ONNX Runtime expects.
static pthread_once_t g_env_once = PTHREAD_ONCE_INIT;
static const OrtApi *g_api = NULL;
static OrtEnv *g_env = NULL;
static char *g_env_error = NULL;

typedef struct {
    char *path;
    OrtSession *session;
    char **input_names;
    size_t input_count;
    char **output_names;
    size_t output_count;
} CachedSession;

struct OrtRunner {
    const OrtApi *api;
    OrtEnv *env;
    OrtMemoryInfo *memory_info;
    int32_t threads;
    CachedSession *sessions;
    size_t session_count;
    size_t session_cap;
};

static char *copy_string(const char *src) {
    if (!src) return NULL;
    size_t len = strlen(src) + 1;
    char *out = (char *)malloc(len);
    if (out) memcpy(out, src, len);
    return out;
}

static void set_error(char **error_out, const char *message) {
    if (!error_out || *error_out) return;
    *error_out = copy_string(message ? message : "ONNX Runtime error");
}

static bool check_status(const OrtApi *api, OrtStatus *status, char **error_out) {
    if (!status) return true;
    set_error(error_out, api->GetErrorMessage(status));
    api->ReleaseStatus(status);
    return false;
}

static void init_env(void) {
    const OrtApiBase *base = OrtGetApiBase();
    if (!base) {
        g_env_error = copy_string("ONNX Runtime API base is unavailable");
        return;
    }
    g_api = base->GetApi(ORT_API_VERSION);
    if (!g_api) {
        g_env_error = copy_string("ONNX Runtime API version is unsupported");
        return;
    }
    OrtStatus *status = g_api->CreateEnv(ORT_LOGGING_LEVEL_WARNING, "sumizuri", &g_env);
    if (!check_status(g_api, status, &g_env_error)) {
        g_env = NULL;
        return;
    }
    // Told not to note anything about its use with the system.
    OrtStatus *telemetry = g_api->DisableTelemetryEvents(g_env);
    if (telemetry) g_api->ReleaseStatus(telemetry);
}

static void free_string_array(char **items, size_t count) {
    if (!items) return;
    for (size_t i = 0; i < count; i++) free(items[i]);
    free(items);
}

static void free_cached_session(const OrtApi *api, CachedSession *entry) {
    free(entry->path);
    free_string_array(entry->input_names, entry->input_count);
    free_string_array(entry->output_names, entry->output_count);
    if (entry->session) api->ReleaseSession(entry->session);
}

static void release_values(const OrtApi *api, OrtValue **values, size_t count) {
    if (!values) return;
    for (size_t i = 0; i < count; i++) {
        if (values[i]) api->ReleaseValue(values[i]);
    }
    free(values);
}

static bool read_names(
    const OrtApi *api,
    const OrtSession *session,
    bool inputs,
    char ***names_out,
    size_t *count_out,
    char **error_out
) {
    size_t count = 0;
    OrtStatus *status = inputs
        ? api->SessionGetInputCount(session, &count)
        : api->SessionGetOutputCount(session, &count);
    if (!check_status(api, status, error_out)) return false;

    OrtAllocator *allocator = NULL;
    if (!check_status(api, api->GetAllocatorWithDefaultOptions(&allocator), error_out)) return false;

    char **names = count > 0 ? (char **)calloc(count, sizeof(char *)) : NULL;
    if (count > 0 && !names) {
        set_error(error_out, "Out of memory");
        return false;
    }
    for (size_t i = 0; i < count; i++) {
        char *raw = NULL;
        status = inputs
            ? api->SessionGetInputName(session, i, allocator, &raw)
            : api->SessionGetOutputName(session, i, allocator, &raw);
        if (!check_status(api, status, error_out)) {
            free_string_array(names, count);
            return false;
        }
        names[i] = copy_string(raw);
        OrtStatus *free_status = api->AllocatorFree(allocator, raw);
        if (free_status) api->ReleaseStatus(free_status);
        if (!names[i]) {
            free_string_array(names, count);
            set_error(error_out, "Out of memory");
            return false;
        }
    }
    *names_out = names;
    *count_out = count;
    return true;
}

static CachedSession *load_session(OrtRunner *runner, const char *model_path, char **error_out) {
    for (size_t i = 0; i < runner->session_count; i++) {
        if (strcmp(runner->sessions[i].path, model_path) == 0) return &runner->sessions[i];
    }

    const OrtApi *api = runner->api;
    OrtSessionOptions *options = NULL;
    if (!check_status(api, api->CreateSessionOptions(&options), error_out)) return NULL;

    // Half of the processor at most, so the pages keep turning smoothly, and its threads rest between runs.
    if (!check_status(api, api->SetIntraOpNumThreads(options, runner->threads), error_out) ||
        !check_status(api, api->AddSessionConfigEntry(options, "session.intra_op.allow_spinning", "0"), error_out)) {
        api->ReleaseSessionOptions(options);
        return NULL;
    }

    OrtSession *session = NULL;
    OrtStatus *status = api->CreateSession(runner->env, model_path, options, &session);
    api->ReleaseSessionOptions(options);
    if (!check_status(api, status, error_out)) return NULL;

    CachedSession entry;
    memset(&entry, 0, sizeof(entry));
    entry.session = session;
    entry.path = copy_string(model_path);
    if (!entry.path ||
        !read_names(api, session, true, &entry.input_names, &entry.input_count, error_out) ||
        !read_names(api, session, false, &entry.output_names, &entry.output_count, error_out)) {
        free_cached_session(api, &entry);
        return NULL;
    }

    if (runner->session_count == runner->session_cap) {
        size_t next_cap = runner->session_cap == 0 ? 8 : runner->session_cap * 2;
        CachedSession *grown = (CachedSession *)realloc(runner->sessions, next_cap * sizeof(CachedSession));
        if (!grown) {
            free_cached_session(api, &entry);
            set_error(error_out, "Out of memory");
            return NULL;
        }
        runner->sessions = grown;
        runner->session_cap = next_cap;
    }
    runner->sessions[runner->session_count] = entry;
    return &runner->sessions[runner->session_count++];
}

static OrtValue *make_picture_tensor(
    OrtRunner *runner,
    const float *input,
    int32_t width,
    int32_t height,
    char **error_out
) {
    int64_t shape[4] = {1, 3, (int64_t)height, (int64_t)width};
    size_t bytes = (size_t)3 * (size_t)width * (size_t)height * sizeof(float);
    OrtValue *tensor = NULL;
    OrtStatus *status = runner->api->CreateTensorWithDataAsOrtValue(
        runner->memory_info,
        (void *)input,
        bytes,
        shape,
        4,
        ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT,
        &tensor
    );
    return check_status(runner->api, status, error_out) ? tensor : NULL;
}

static OrtValue *make_scalar_int64(OrtRunner *runner, int64_t *storage, char **error_out) {
    int64_t shape[2] = {1, 1};
    OrtValue *tensor = NULL;
    OrtStatus *status = runner->api->CreateTensorWithDataAsOrtValue(
        runner->memory_info,
        storage,
        sizeof(int64_t),
        shape,
        2,
        ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64,
        &tensor
    );
    return check_status(runner->api, status, error_out) ? tensor : NULL;
}

static bool tensor_last_scores(
    const OrtApi *api,
    OrtValue *tensor,
    const float **scores_out,
    size_t *count_out,
    char **error_out
) {
    OrtTensorTypeAndShapeInfo *info = NULL;
    if (!check_status(api, api->GetTensorTypeAndShape(tensor, &info), error_out)) return false;

    size_t ndims = 0;
    size_t total = 0;
    bool ok = check_status(api, api->GetDimensionsCount(info, &ndims), error_out) &&
        check_status(api, api->GetTensorShapeElementCount(info, &total), error_out);
    if (!ok || ndims == 0) {
        api->ReleaseTensorTypeAndShapeInfo(info);
        if (ok) set_error(error_out, "Unexpected empty tensor shape");
        return false;
    }

    int64_t *dims = (int64_t *)malloc(ndims * sizeof(int64_t));
    if (!dims) {
        api->ReleaseTensorTypeAndShapeInfo(info);
        set_error(error_out, "Out of memory");
        return false;
    }
    ok = check_status(api, api->GetDimensions(info, dims, ndims), error_out);
    api->ReleaseTensorTypeAndShapeInfo(info);
    size_t letters = ok && dims[ndims - 1] > 0 ? (size_t)dims[ndims - 1] : 0;
    free(dims);
    if (!ok) return false;
    if (letters == 0 || letters > total) {
        set_error(error_out, "Unexpected score tensor shape");
        return false;
    }

    void *raw = NULL;
    if (!check_status(api, api->GetTensorMutableData(tensor, &raw), error_out)) return false;
    *scores_out = ((const float *)raw) + (total - letters);
    *count_out = letters;
    return true;
}

OrtRunner *ort_runner_create(int32_t threads, char **error_out) {
    pthread_once(&g_env_once, init_env);
    if (!g_api || !g_env) {
        set_error(error_out, g_env_error ? g_env_error : "ONNX Runtime environment failed to start");
        return NULL;
    }
    OrtMemoryInfo *memory_info = NULL;
    if (!check_status(g_api, g_api->CreateCpuMemoryInfo(OrtArenaAllocator, OrtMemTypeDefault, &memory_info), error_out)) {
        return NULL;
    }
    OrtRunner *runner = (OrtRunner *)calloc(1, sizeof(OrtRunner));
    if (!runner) {
        g_api->ReleaseMemoryInfo(memory_info);
        set_error(error_out, "Out of memory");
        return NULL;
    }
    runner->api = g_api;
    runner->env = g_env;
    runner->memory_info = memory_info;
    runner->threads = threads < 1 ? 1 : threads;
    return runner;
}

void ort_runner_destroy(OrtRunner *runner) {
    if (!runner) return;
    for (size_t i = 0; i < runner->session_count; i++) {
        free_cached_session(runner->api, &runner->sessions[i]);
    }
    free(runner->sessions);
    if (runner->memory_info) runner->api->ReleaseMemoryInfo(runner->memory_info);
    free(runner);
}

float *ort_runner_answer(
    OrtRunner *runner,
    const char *model_path,
    const float *input,
    int32_t width,
    int32_t height,
    size_t *count_out,
    char **error_out
) {
    *count_out = 0;
    CachedSession *session = load_session(runner, model_path, error_out);
    if (!session) return NULL;
    if (session->input_count == 0 || session->output_count == 0) {
        set_error(error_out, "Model has no inputs or outputs");
        return NULL;
    }

    OrtValue *in_tensor = make_picture_tensor(runner, input, width, height, error_out);
    if (!in_tensor) return NULL;

    const char *in_names[1] = {session->input_names[0]};
    const OrtValue *in_values[1] = {in_tensor};
    const char *out_names[1] = {session->output_names[0]};
    OrtValue *out_values[1] = {NULL};

    const OrtApi *api = runner->api;
    OrtStatus *status = api->Run(session->session, NULL, in_names, in_values, 1, out_names, 1, out_values);
    api->ReleaseValue(in_tensor);
    if (!check_status(api, status, error_out)) return NULL;

    OrtTensorTypeAndShapeInfo *info = NULL;
    size_t count = 0;
    void *raw = NULL;
    bool ok = check_status(api, api->GetTensorTypeAndShape(out_values[0], &info), error_out) &&
        check_status(api, api->GetTensorShapeElementCount(info, &count), error_out) &&
        check_status(api, api->GetTensorMutableData(out_values[0], &raw), error_out);
    if (info) api->ReleaseTensorTypeAndShapeInfo(info);

    float *result = NULL;
    if (ok) {
        result = (float *)malloc((count > 0 ? count : 1) * sizeof(float));
        if (!result) {
            set_error(error_out, "Out of memory");
        } else {
            if (count > 0) memcpy(result, raw, count * sizeof(float));
            *count_out = count;
        }
    }
    api->ReleaseValue(out_values[0]);
    return result;
}

bool ort_runner_write(
    OrtRunner *runner,
    const char *eye_path,
    const char *opener_path,
    const char *writer_path,
    const float *input,
    int32_t width,
    int32_t height,
    int32_t first,
    OrtLetterChooser choose,
    void *ctx,
    char **error_out
) {
    const OrtApi *api = runner->api;
    CachedSession *eye = load_session(runner, eye_path, error_out);
    if (!eye || eye->output_count == 0) {
        if (eye) set_error(error_out, "Vision model has no outputs");
        return false;
    }

    OrtValue *picture = make_picture_tensor(runner, input, width, height, error_out);
    if (!picture) return false;

    const char *eye_in_names[1] = {"pixel_values"};
    const OrtValue *eye_in_values[1] = {picture};
    const char *eye_out_names[1] = {eye->output_names[0]};
    OrtValue *view = NULL;
    OrtStatus *status = api->Run(eye->session, NULL, eye_in_names, eye_in_values, 1, eye_out_names, 1, &view);
    api->ReleaseValue(picture);
    if (!check_status(api, status, error_out)) return false;

    OrtTensorTypeAndShapeInfo *view_info = NULL;
    size_t view_ndims = 0;
    bool ok = check_status(api, api->GetTensorTypeAndShape(view, &view_info), error_out) &&
        check_status(api, api->GetDimensionsCount(view_info, &view_ndims), error_out);
    if (!ok || view_ndims < 2) {
        if (view_info) api->ReleaseTensorTypeAndShapeInfo(view_info);
        api->ReleaseValue(view);
        if (ok) set_error(error_out, "Unexpected vision output shape");
        return false;
    }
    int64_t *view_dims = (int64_t *)malloc(view_ndims * sizeof(int64_t));
    if (!view_dims) {
        api->ReleaseTensorTypeAndShapeInfo(view_info);
        api->ReleaseValue(view);
        set_error(error_out, "Out of memory");
        return false;
    }
    ok = check_status(api, api->GetDimensions(view_info, view_dims, view_ndims), error_out);
    api->ReleaseTensorTypeAndShapeInfo(view_info);
    int64_t place = ok ? view_dims[1] + 1 : 0;
    free(view_dims);
    if (!ok) {
        api->ReleaseValue(view);
        return false;
    }

    CachedSession *opener = load_session(runner, opener_path, error_out);
    if (!opener || opener->output_count == 0) {
        api->ReleaseValue(view);
        if (opener) set_error(error_out, "Opener model has no outputs");
        return false;
    }

    int64_t first_val = (int64_t)first;
    OrtValue *start = make_scalar_int64(runner, &first_val, error_out);
    if (!start) {
        api->ReleaseValue(view);
        return false;
    }

    size_t memory_count = opener->output_count;
    OrtValue **memory = (OrtValue **)calloc(memory_count, sizeof(OrtValue *));
    if (!memory) {
        api->ReleaseValue(start);
        api->ReleaseValue(view);
        set_error(error_out, "Out of memory");
        return false;
    }
    const char *open_in_names[2] = {"vision_embeds", "input_ids"};
    const OrtValue *open_in_values[2] = {view, start};
    status = api->Run(
        opener->session,
        NULL,
        open_in_names,
        open_in_values,
        2,
        (const char *const *)opener->output_names,
        memory_count,
        memory
    );
    api->ReleaseValue(start);
    api->ReleaseValue(view);
    if (!check_status(api, status, error_out)) {
        release_values(api, memory, memory_count);
        return false;
    }

    const float *scores = NULL;
    size_t score_count = 0;
    if (!tensor_last_scores(api, memory[0], &scores, &score_count, error_out)) {
        release_values(api, memory, memory_count);
        return false;
    }
    int32_t letter = choose(scores, score_count, ctx);

    // What the model remembers of the letters so far is handed from each round to the next.
    while (letter >= 0) {
        CachedSession *writer = load_session(runner, writer_path, error_out);
        if (!writer || writer->output_count == 0) {
            release_values(api, memory, memory_count);
            if (writer) set_error(error_out, "Writer model has no outputs");
            return false;
        }

        int64_t letter_val = (int64_t)letter;
        int64_t place_val = place;
        OrtValue *word = make_scalar_int64(runner, &letter_val, error_out);
        OrtValue *at = word ? make_scalar_int64(runner, &place_val, error_out) : NULL;
        if (!word || !at) {
            if (word) api->ReleaseValue(word);
            if (at) api->ReleaseValue(at);
            release_values(api, memory, memory_count);
            return false;
        }

        size_t past_count = 0;
        for (size_t i = 0; i < writer->input_count; i++) {
            if (strncmp(writer->input_names[i], "past_", 5) == 0) past_count++;
        }
        if (past_count + 1 > memory_count) {
            api->ReleaseValue(at);
            api->ReleaseValue(word);
            release_values(api, memory, memory_count);
            set_error(error_out, "Decoder memory does not match writer inputs");
            return false;
        }

        size_t step_in_count = 2 + past_count;
        const char **step_in_names = (const char **)malloc(step_in_count * sizeof(char *));
        const OrtValue **step_in_values = (const OrtValue **)malloc(step_in_count * sizeof(OrtValue *));
        OrtValue **next_memory = (OrtValue **)calloc(writer->output_count, sizeof(OrtValue *));
        if (!step_in_names || !step_in_values || !next_memory) {
            free(step_in_names);
            free(step_in_values);
            free(next_memory);
            api->ReleaseValue(at);
            api->ReleaseValue(word);
            release_values(api, memory, memory_count);
            set_error(error_out, "Out of memory");
            return false;
        }

        step_in_names[0] = "input_ids";
        step_in_values[0] = word;
        step_in_names[1] = "position_ids";
        step_in_values[1] = at;
        size_t kept = 0;
        for (size_t i = 0; i < writer->input_count; i++) {
            if (strncmp(writer->input_names[i], "past_", 5) == 0) {
                step_in_names[2 + kept] = writer->input_names[i];
                step_in_values[2 + kept] = memory[kept + 1];
                kept++;
            }
        }

        status = api->Run(
            writer->session,
            NULL,
            step_in_names,
            step_in_values,
            step_in_count,
            (const char *const *)writer->output_names,
            writer->output_count,
            next_memory
        );
        free(step_in_names);
        free(step_in_values);
        api->ReleaseValue(at);
        api->ReleaseValue(word);
        release_values(api, memory, memory_count);

        if (!check_status(api, status, error_out)) {
            release_values(api, next_memory, writer->output_count);
            return false;
        }

        memory = next_memory;
        memory_count = writer->output_count;
        place++;

        if (!tensor_last_scores(api, memory[0], &scores, &score_count, error_out)) {
            release_values(api, memory, memory_count);
            return false;
        }
        letter = choose(scores, score_count, ctx);
    }

    release_values(api, memory, memory_count);
    return true;
}

void ort_free(void *ptr) {
    free(ptr);
}

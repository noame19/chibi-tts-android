#include <jni.h>
#include <pthread.h>
#include <stdatomic.h>
#include <stdint.h>
#include <stdlib.h>
#ifdef __ANDROID__
#include <malloc.h>
#endif
#include <string.h>

#include "neutts.h"

static pthread_mutex_t g_lock = PTHREAD_MUTEX_INITIALIZER;
static neutts_model *g_model = NULL;
static neutts_voice *g_voice = NULL;
static atomic_int g_cancel = 0;

typedef struct {
    JNIEnv *env;
    jobject callback;
    jmethodID on_chunk;
    double step;
    int failed;
} synth_ctx;

static jint load_status(neutts_status st) {
    return st == NEUTTS_OK ? 0 : -(jint)st;
}

JNIEXPORT jint JNICALL Java_jp_poi_chibitts_NeuttsTts_nativeLoad(
    JNIEnv *env, jclass cls, jstring backbone, jstring decoder, jstring data_dir, jint threads) {
    (void)cls;
    pthread_mutex_lock(&g_lock);
    if (g_model != NULL) {
        pthread_mutex_unlock(&g_lock);
        return 0;
    }
    const char *b = (*env)->GetStringUTFChars(env, backbone, NULL);
    const char *d = (*env)->GetStringUTFChars(env, decoder, NULL);
    const char *dd = (*env)->GetStringUTFChars(env, data_dir, NULL);
    if (!b || !d || !dd) {
        if (b) (*env)->ReleaseStringUTFChars(env, backbone, b);
        if (d) (*env)->ReleaseStringUTFChars(env, decoder, d);
        if (dd) (*env)->ReleaseStringUTFChars(env, data_dir, dd);
        pthread_mutex_unlock(&g_lock);
        return -100;
    }
    neutts_options opt = neutts_options_default();
    opt.data_dir = dd;
    opt.n_threads = threads;
    opt.telemetry = 0;
    opt.neural_engine = NEUTTS_NEURAL_ENGINE_OFF;
    neutts_model *model = NULL;
    neutts_status st = neutts_model_open(b, d, &opt, &model);
    (*env)->ReleaseStringUTFChars(env, backbone, b);
    (*env)->ReleaseStringUTFChars(env, decoder, d);
    (*env)->ReleaseStringUTFChars(env, data_dir, dd);
    if (st == NEUTTS_OK) {
        g_model = model;
    }
    pthread_mutex_unlock(&g_lock);
    return load_status(st);
}

JNIEXPORT jstring JNICALL Java_jp_poi_chibitts_NeuttsTts_nativeLastError(JNIEnv *env, jclass cls) {
    (void)cls;
    const char *e = neutts_last_error();
    if (!e) e = "";
    return (*env)->NewStringUTF(env, e);
}

JNIEXPORT jint JNICALL Java_jp_poi_chibitts_NeuttsTts_nativeOpenVoice(
    JNIEnv *env, jclass cls, jstring voice_path, jstring transcript, jstring language) {
    (void)cls;
    pthread_mutex_lock(&g_lock);
    if (g_model == NULL) {
        pthread_mutex_unlock(&g_lock);
        return -101;
    }
    if (g_voice != NULL) {
        neutts_voice_close(g_voice);
        g_voice = NULL;
    }
    const char *vp = (*env)->GetStringUTFChars(env, voice_path, NULL);
    const char *tr = (*env)->GetStringUTFChars(env, transcript, NULL);
    const char *lang = (*env)->GetStringUTFChars(env, language, NULL);
    if (!vp || !tr || !lang) {
        if (vp) (*env)->ReleaseStringUTFChars(env, voice_path, vp);
        if (tr) (*env)->ReleaseStringUTFChars(env, transcript, tr);
        if (lang) (*env)->ReleaseStringUTFChars(env, language, lang);
        pthread_mutex_unlock(&g_lock);
        return -102;
    }
    neutts_voice *voice = NULL;
    neutts_status st = neutts_voice_open(g_model, vp, tr, lang, &voice);
    (*env)->ReleaseStringUTFChars(env, voice_path, vp);
    (*env)->ReleaseStringUTFChars(env, transcript, tr);
    (*env)->ReleaseStringUTFChars(env, language, lang);
    if (st == NEUTTS_OK) {
        g_voice = voice;
    }
    pthread_mutex_unlock(&g_lock);
    return load_status(st);
}

static int emit_pcm(JNIEnv *env, jobject callback, jmethodID mid, const float *src, size_t n, double step, int failed) {
    if (failed || n == 0) return failed;
    size_t out_n;
    if (step <= 0.0001 || (step > 0.9999 && step < 1.0001)) {
        out_n = n;
    } else if (step > 1.0) {
        out_n = (size_t)((double)n / step) + 1;
    } else {
        out_n = (size_t)((double)n / step) + 1;
    }
    if (out_n == 0) return failed;
    jbyteArray arr = (*env)->NewByteArray(env, (jsize)(out_n * 2));
    if (!arr) return 1;
    int16_t stackbuf[2048];
    int16_t *pcm = stackbuf;
    if (out_n > 2048) {
        pcm = (int16_t *)malloc(out_n * sizeof(int16_t));
        if (!pcm) {
            (*env)->DeleteLocalRef(env, arr);
            return 1;
        }
    }
    if (step > 0.9999 && step < 1.0001) {
        for (size_t i = 0; i < n; i++) {
            float v = src[i];
            if (v > 1.0f) v = 1.0f;
            if (v < -1.0f) v = -1.0f;
            pcm[i] = (int16_t)(v * 32767.0f);
        }
    } else {
        for (size_t j = 0; j < out_n; j++) {
            double pos = (double)j * step;
            if (pos >= (double)(n - 1)) {
                out_n = j;
                break;
            }
            size_t i0 = (size_t)pos;
            double frac = pos - (double)i0;
            float v = (float)((1.0 - frac) * src[i0] + frac * src[i0 + 1]);
            if (v > 1.0f) v = 1.0f;
            if (v < -1.0f) v = -1.0f;
            pcm[j] = (int16_t)(v * 32767.0f);
        }
    }
    (*env)->SetByteArrayRegion(env, arr, 0, (jsize)(out_n * 2), (const jbyte *)pcm);
    if (pcm != stackbuf) free(pcm);
    (*env)->CallVoidMethod(env, callback, mid, arr);
    (*env)->DeleteLocalRef(env, arr);
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionClear(env);
        return 1;
    }
    return 0;
}

static int on_audio(const float *samples, size_t n_samples, void *user) {
    synth_ctx *ctx = (synth_ctx *)user;
    if (atomic_load(&g_cancel)) return 0;
    ctx->failed = emit_pcm(ctx->env, ctx->callback, ctx->on_chunk, samples, n_samples, ctx->step, ctx->failed);
    if (ctx->failed || atomic_load(&g_cancel)) return 0;
    return 1;
}

JNIEXPORT jint JNICALL Java_jp_poi_chibitts_NeuttsTts_nativeSynthesize(
    JNIEnv *env, jclass cls, jstring text, jstring language, jlong seed, jfloat speed, jfloat pitch, jobject callback) {
    (void)cls;
    atomic_store(&g_cancel, 0);
    pthread_mutex_lock(&g_lock);
    if (g_model == NULL || g_voice == NULL) {
        pthread_mutex_unlock(&g_lock);
        return -103;
    }
    const char *tx = (*env)->GetStringUTFChars(env, text, NULL);
    const char *lang = (*env)->GetStringUTFChars(env, language, NULL);
    if (!tx || !lang) {
        if (tx) (*env)->ReleaseStringUTFChars(env, text, tx);
        if (lang) (*env)->ReleaseStringUTFChars(env, language, lang);
        pthread_mutex_unlock(&g_lock);
        return -104;
    }
    jclass cb_cls = (*env)->GetObjectClass(env, callback);
    jmethodID mid = (*env)->GetMethodID(env, cb_cls, "onAudioChunk", "([B)V");
    if (!mid) {
        (*env)->ReleaseStringUTFChars(env, text, tx);
        (*env)->ReleaseStringUTFChars(env, language, lang);
        pthread_mutex_unlock(&g_lock);
        return -105;
    }
    double sp = speed < 0.25f ? 0.25 : (speed > 4.0f ? 4.0 : (double)speed);
    double pt = pitch < 0.5f ? 0.5 : (pitch > 2.0f ? 2.0 : (double)pitch);
    synth_ctx ctx;
    ctx.env = env;
    ctx.callback = callback;
    ctx.on_chunk = mid;
    ctx.step = sp * pt;
    ctx.failed = 0;
    neutts_stream_options opts = neutts_stream_options_default();
    opts.sentences = 1;
    neutts_status st = neutts_synthesize_stream_ex(
        g_model, g_voice, tx, lang, (uint64_t)seed, &opts, on_audio, NULL, NULL, &ctx, NULL);
    (*env)->ReleaseStringUTFChars(env, text, tx);
    (*env)->ReleaseStringUTFChars(env, language, lang);
    pthread_mutex_unlock(&g_lock);
    if (atomic_load(&g_cancel)) return 1;
    if (st != NEUTTS_OK) return load_status(st);
    return ctx.failed ? -106 : 0;
}

JNIEXPORT void JNICALL Java_jp_poi_chibitts_NeuttsTts_nativeCancel(JNIEnv *env, jclass cls) {
    (void)env;
    (void)cls;
    atomic_store(&g_cancel, 1);
}

JNIEXPORT void JNICALL Java_jp_poi_chibitts_NeuttsTts_nativeRelease(JNIEnv *env, jclass cls) {
    (void)env;
    (void)cls;
    atomic_store(&g_cancel, 1);
    pthread_mutex_lock(&g_lock);
    if (g_voice != NULL) {
        neutts_voice_close(g_voice);
        g_voice = NULL;
    }
    if (g_model != NULL) {
        neutts_model_close(g_model);
        g_model = NULL;
    }
    pthread_mutex_unlock(&g_lock);
#ifdef __ANDROID__
    mallopt(M_PURGE, 0);
    mallopt(M_PURGE_ALL, 0);
#endif
}

JNIEXPORT jint JNICALL Java_jp_poi_chibitts_NeuttsTts_nativeSampleRate(JNIEnv *env, jclass cls) {
    (void)env;
    (void)cls;
    return NEUTTS_SAMPLE_RATE;
}

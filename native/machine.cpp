// The bridge between the application's Machine class and the translation
// engine: open a model, turn a batch of lines, close it, say what went wrong.
// Every call blocks; the application keeps them off its window's thread.

#include <jni.h>

#include <mutex>
#include <string>
#include <vector>

#include "translate_kit/translate_kit.h"

namespace {

std::mutex lock;
tk_context* context = nullptr;
std::string last;

std::string text(JNIEnv* env, jstring s) {
    if (s == nullptr) return std::string();
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string out(c == nullptr ? "" : c);
    if (c != nullptr) env->ReleaseStringUTFChars(s, c);
    return out;
}

// Modified UTF-8 cannot carry letters beyond the basic plane, so the words go
// back through a byte array and the platform's own decoder.
jstring words(JNIEnv* env, const char* utf8) {
    const char* s = utf8 == nullptr ? "" : utf8;
    size_t n = std::char_traits<char>::length(s);
    jbyteArray bytes = env->NewByteArray(static_cast<jsize>(n));
    env->SetByteArrayRegion(bytes, 0, static_cast<jsize>(n), reinterpret_cast<const jbyte*>(s));
    jclass string = env->FindClass("java/lang/String");
    jmethodID make = env->GetMethodID(string, "<init>", "([BLjava/lang/String;)V");
    jstring charset = env->NewStringUTF("UTF-8");
    auto out = static_cast<jstring>(env->NewObject(string, make, bytes, charset));
    env->DeleteLocalRef(bytes);
    env->DeleteLocalRef(charset);
    env->DeleteLocalRef(string);
    return out;
}

std::string bytes(JNIEnv* env, jstring s) {
    if (s == nullptr) return std::string();
    jclass string = env->FindClass("java/lang/String");
    jmethodID get = env->GetMethodID(string, "getBytes", "(Ljava/lang/String;)[B");
    jstring charset = env->NewStringUTF("UTF-8");
    auto arr = static_cast<jbyteArray>(env->CallObjectMethod(s, get, charset));
    jsize n = env->GetArrayLength(arr);
    std::string out(static_cast<size_t>(n), '\0');
    env->GetByteArrayRegion(arr, 0, n, reinterpret_cast<jbyte*>(&out[0]));
    env->DeleteLocalRef(arr);
    env->DeleteLocalRef(charset);
    env->DeleteLocalRef(string);
    return out;
}

void fail(const char* where) {
    last = std::string(where) + ": " + tk_last_error();
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_io_github_shumtugle_magpie_Machine_open(JNIEnv* env, jclass, jstring from, jstring into,
                                              jstring model, jstring vocab, jstring shortlist,
                                              jint workers) {
    std::lock_guard<std::mutex> hold(lock);
    if (context == nullptr && tk_init(&context) != TK_OK) {
        fail("init");
        context = nullptr;
        return 0;
    }
    std::string f = text(env, from), t = text(env, into), m = text(env, model),
                v = text(env, vocab), s = text(env, shortlist);
    const char* vocabs[] = {v.c_str()};
    tk_model_spec spec = {};
    spec.source_lang = f.c_str();
    spec.target_lang = t.c_str();
    spec.model_path = m.c_str();
    spec.vocab_paths = vocabs;
    spec.vocab_count = 1;
    spec.shortlist_path = s.empty() ? nullptr : s.c_str();
    spec.config_path = nullptr;
    spec.num_workers = workers < 1 ? 1 : workers;
    tk_model* out = nullptr;
    if (tk_load_model(context, &spec, &out) != TK_OK) {
        fail("load");
        return 0;
    }
    return reinterpret_cast<jlong>(out);
}

JNIEXPORT jobjectArray JNICALL
Java_io_github_shumtugle_magpie_Machine_turn(JNIEnv* env, jclass, jlong handle, jobjectArray lines) {
    std::lock_guard<std::mutex> hold(lock);
    auto* model = reinterpret_cast<tk_model*>(handle);
    if (model == nullptr || lines == nullptr) {
        last = "turn: no model";
        return nullptr;
    }
    jsize n = env->GetArrayLength(lines);
    std::vector<std::string> in(static_cast<size_t>(n));
    std::vector<const char*> ptrs(static_cast<size_t>(n));
    for (jsize i = 0; i < n; ++i) {
        auto s = static_cast<jstring>(env->GetObjectArrayElement(lines, i));
        in[i] = bytes(env, s);
        ptrs[i] = in[i].c_str();
        env->DeleteLocalRef(s);
    }
    std::vector<tk_translation_result> out(static_cast<size_t>(n));
    if (n > 0 && tk_translate_batch(model, ptrs.data(), static_cast<size_t>(n), 0, out.data()) != TK_OK) {
        fail("turn");
        return nullptr;
    }
    jclass string = env->FindClass("java/lang/String");
    jobjectArray result = env->NewObjectArray(n, string, nullptr);
    for (jsize i = 0; i < n; ++i) {
        jstring w = words(env, out[i].text);
        env->SetObjectArrayElement(result, i, w);
        env->DeleteLocalRef(w);
        tk_translation_result_free(&out[i]);
    }
    env->DeleteLocalRef(string);
    return result;
}

JNIEXPORT void JNICALL
Java_io_github_shumtugle_magpie_Machine_close(JNIEnv*, jclass, jlong handle) {
    std::lock_guard<std::mutex> hold(lock);
    tk_model_close(reinterpret_cast<tk_model*>(handle));
}

JNIEXPORT jstring JNICALL
Java_io_github_shumtugle_magpie_Machine_error(JNIEnv* env, jclass) {
    std::lock_guard<std::mutex> hold(lock);
    return words(env, last.c_str());
}

}  // extern "C"

#include <jni.h>
#include <android/log.h>

#include <atomic>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <new>
#include <string>
#include <vector>

#include "whisper.h"
#include "ggml.h"

namespace {

constexpr int ERR_INVALID = -1;
constexpr int ERR_TRANSCRIBE = -3;
constexpr int ERR_CANCELLED = -4;
constexpr int MAX_SAMPLES = 16000 * 600; // ten minutes, defensive JNI bound

struct WhisperHandle {
  whisper_context * ctx = nullptr;
  std::mutex mutex;
  std::atomic<bool> cancel{false};
  std::atomic<int> progress{0};
  int n_threads = 2;
};

void android_log_callback(enum ggml_log_level level, const char * text, void * user_data) {
  (void) user_data;
  if (text == nullptr) {
    return;
  }
  if (level == GGML_LOG_LEVEL_ERROR) {
    __android_log_print(ANDROID_LOG_ERROR, "WhisperCpp", "%s", text);
  } else if (level == GGML_LOG_LEVEL_WARN) {
    __android_log_print(ANDROID_LOG_WARN, "WhisperCpp", "%s", text);
  }
}

bool abort_callback(void * user_data) {
  WhisperHandle * handle = static_cast<WhisperHandle *>(user_data);
  return handle != nullptr && handle->cancel.load(std::memory_order_relaxed);
}

bool encoder_begin_callback(whisper_context * ctx, whisper_state * state, void * user_data) {
  (void) ctx;
  (void) state;
  return !abort_callback(user_data);
}

void progress_callback(whisper_context * ctx, whisper_state * state,
    int progress, void * user_data) {
  (void) ctx;
  (void) state;
  WhisperHandle * handle = static_cast<WhisperHandle *>(user_data);
  if (handle == nullptr) {
    return;
  }
  if (progress < 0) {
    progress = 0;
  } else if (progress > 100) {
    progress = 100;
  }
  handle->progress.store(progress, std::memory_order_relaxed);
}

WhisperHandle * handle_of(jlong value) {
  return reinterpret_cast<WhisperHandle *>(static_cast<uintptr_t>(value));
}

jstring jstring_from_utf8(JNIEnv * env, const char * text) {
  if (text == nullptr) {
    return nullptr;
  }

  std::vector<jchar> out;
  const unsigned char * p = reinterpret_cast<const unsigned char *>(text);
  while (*p != 0) {
    uint32_t cp = 0;
    int extra = 0;
    const unsigned char c = *p++;
    if (c < 0x80) {
      cp = c;
    } else if ((c & 0xE0) == 0xC0) {
      cp = c & 0x1F;
      extra = 1;
    } else if ((c & 0xF0) == 0xE0) {
      cp = c & 0x0F;
      extra = 2;
    } else if ((c & 0xF8) == 0xF0) {
      cp = c & 0x07;
      extra = 3;
    } else {
      out.push_back(0xFFFD);
      continue;
    }

    bool valid = true;
    for (int i = 0; i < extra; ++i) {
      if ((*p & 0xC0) != 0x80) {
        valid = false;
        break;
      }
      cp = (cp << 6) | (*p++ & 0x3F);
    }
    if (!valid || (extra == 1 && cp < 0x80) || (extra == 2 && cp < 0x800)
        || (extra == 3 && cp < 0x10000) || cp > 0x10FFFF
        || (cp >= 0xD800 && cp <= 0xDFFF)) {
      out.push_back(0xFFFD);
      continue;
    }

    if (cp <= 0xFFFF) {
      out.push_back(static_cast<jchar>(cp));
    } else {
      cp -= 0x10000;
      out.push_back(static_cast<jchar>(0xD800 + (cp >> 10)));
      out.push_back(static_cast<jchar>(0xDC00 + (cp & 0x3FF)));
    }
  }

  static const jchar empty = 0;
  return env->NewString(out.empty() ? &empty : out.data(),
      static_cast<jsize>(out.size()));
}

} // namespace

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM * vm, void * reserved) {
  (void) vm;
  (void) reserved;
  whisper_log_set(android_log_callback, nullptr);
  return JNI_VERSION_1_6;
}

extern "C" JNIEXPORT jlong JNICALL
Java_juloo_keyboard2_voice_WhisperNative_init(
    JNIEnv * env, jclass cls, jstring model_path, jint threads) {
  (void) cls;
  if (model_path == nullptr) {
    return 0;
  }

  try {
    const char * path_chars = env->GetStringUTFChars(model_path, nullptr);
    if (path_chars == nullptr) {
      return 0;
    }
    std::string model_path_str(path_chars);
    env->ReleaseStringUTFChars(model_path, path_chars);

    WhisperHandle * handle = new (std::nothrow) WhisperHandle();
    if (handle == nullptr) {
      return 0;
    }

    handle->n_threads = static_cast<int>(threads);
    if (handle->n_threads < 1) {
      handle->n_threads = 1;
    } else if (handle->n_threads > 8) {
      handle->n_threads = 8;
    }

    whisper_context_params params = whisper_context_default_params();
    params.use_gpu = false;
    params.flash_attn = false;
    handle->ctx = whisper_init_from_file_with_params(model_path_str.c_str(), params);
    if (handle->ctx == nullptr) {
      delete handle;
      return 0;
    }
    return static_cast<jlong>(reinterpret_cast<uintptr_t>(handle));
  } catch (...) {
    return 0;
  }
}

extern "C" JNIEXPORT void JNICALL
Java_juloo_keyboard2_voice_WhisperNative_free(
    JNIEnv * env, jclass cls, jlong handle_ptr) {
  (void) env;
  (void) cls;
  WhisperHandle * handle = handle_of(handle_ptr);
  if (handle == nullptr) {
    return;
  }
  {
    std::lock_guard<std::mutex> lock(handle->mutex);
    if (handle->ctx != nullptr) {
      whisper_free(handle->ctx);
      handle->ctx = nullptr;
    }
  }
  delete handle;
}

extern "C" JNIEXPORT jint JNICALL
Java_juloo_keyboard2_voice_WhisperNative_transcribe(
    JNIEnv * env, jclass cls, jlong handle_ptr, jfloatArray pcm,
    jstring language, jboolean translate, jboolean timestamps) {
  (void) cls;
  WhisperHandle * handle = handle_of(handle_ptr);
  if (handle == nullptr || pcm == nullptr) {
    return ERR_INVALID;
  }

  jsize n_samples = env->GetArrayLength(pcm);
  if (n_samples <= 0 || n_samples > MAX_SAMPLES) {
    return -5;
  }

  jfloat * samples = env->GetFloatArrayElements(pcm, nullptr);
  if (samples == nullptr) {
    return ERR_TRANSCRIBE;
  }

  int result = ERR_TRANSCRIBE;
  try {
    std::string lang;
    if (language != nullptr) {
      const char * lang_chars = env->GetStringUTFChars(language, nullptr);
      if (lang_chars != nullptr) {
        lang.assign(lang_chars);
        env->ReleaseStringUTFChars(language, lang_chars);
      }
    }

    std::lock_guard<std::mutex> lock(handle->mutex);
    if (handle->ctx == nullptr) {
      result = ERR_INVALID;
    } else {
      handle->cancel.store(false, std::memory_order_relaxed);
      handle->progress.store(0, std::memory_order_relaxed);

      const char * lang_ptr = nullptr;
      if (!lang.empty() && lang != "auto") {
        lang_ptr = lang.c_str();
      }
      if (lang_ptr == nullptr && whisper_is_multilingual(handle->ctx) == 0) {
        lang_ptr = "en";
      }

      whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
      params.n_threads = handle->n_threads;
      params.language = lang_ptr;
      params.translate = translate != JNI_FALSE;
      params.no_context = true;
      params.single_segment = false;
      params.no_timestamps = timestamps == JNI_FALSE;
      params.print_special = false;
      params.print_progress = false;
      params.print_realtime = false;
      params.print_timestamps = false;
      params.token_timestamps = false;
      params.vad = false;
      params.temperature_inc = 0.0f;
      params.greedy.best_of = 1;
      params.abort_callback = abort_callback;
      params.abort_callback_user_data = handle;
      params.encoder_begin_callback = encoder_begin_callback;
      params.encoder_begin_callback_user_data = handle;
      params.progress_callback = progress_callback;
      params.progress_callback_user_data = handle;

      const int ret = whisper_full(handle->ctx, params, samples, static_cast<int>(n_samples));
      if (handle->cancel.load(std::memory_order_relaxed)) {
        result = ERR_CANCELLED;
      } else if (ret != 0) {
        result = ERR_TRANSCRIBE;
      } else {
        handle->progress.store(100, std::memory_order_relaxed);
        result = 0;
      }
    }
  } catch (...) {
    result = ERR_TRANSCRIBE;
  }

  env->ReleaseFloatArrayElements(pcm, samples, JNI_ABORT);
  return result;
}

extern "C" JNIEXPORT void JNICALL
Java_juloo_keyboard2_voice_WhisperNative_cancel(
    JNIEnv * env, jclass cls, jlong handle_ptr) {
  (void) env;
  (void) cls;
  WhisperHandle * handle = handle_of(handle_ptr);
  if (handle != nullptr) {
    handle->cancel.store(true, std::memory_order_relaxed);
  }
}

extern "C" JNIEXPORT jint JNICALL
Java_juloo_keyboard2_voice_WhisperNative_progress(
    JNIEnv * env, jclass cls, jlong handle_ptr) {
  (void) env;
  (void) cls;
  WhisperHandle * handle = handle_of(handle_ptr);
  if (handle == nullptr) {
    return 0;
  }
  int value = handle->progress.load(std::memory_order_relaxed);
  if (value < 0) {
    return 0;
  }
  return value > 100 ? 100 : value;
}

extern "C" JNIEXPORT jint JNICALL
Java_juloo_keyboard2_voice_WhisperNative_segmentCount(
    JNIEnv * env, jclass cls, jlong handle_ptr) {
  (void) env;
  (void) cls;
  WhisperHandle * handle = handle_of(handle_ptr);
  if (handle == nullptr) {
    return 0;
  }
  std::lock_guard<std::mutex> lock(handle->mutex);
  if (handle->ctx == nullptr) {
    return 0;
  }
  const int count = whisper_full_n_segments(handle->ctx);
  return count > 0 ? count : 0;
}

extern "C" JNIEXPORT jstring JNICALL
Java_juloo_keyboard2_voice_WhisperNative_segmentText(
    JNIEnv * env, jclass cls, jlong handle_ptr, jint index) {
  (void) cls;
  WhisperHandle * handle = handle_of(handle_ptr);
  if (handle == nullptr || index < 0) {
    return nullptr;
  }
  std::string text;
  {
    std::lock_guard<std::mutex> lock(handle->mutex);
    if (handle->ctx == nullptr) {
      return nullptr;
    }
    const int count = whisper_full_n_segments(handle->ctx);
    if (index >= count) {
      return nullptr;
    }
    const char * segment = whisper_full_get_segment_text(handle->ctx, index);
    if (segment == nullptr) {
      return nullptr;
    }
    text = segment;
  }
  return jstring_from_utf8(env, text.c_str());
}

extern "C" JNIEXPORT jlong JNICALL
Java_juloo_keyboard2_voice_WhisperNative_segmentT0Ms(
    JNIEnv * env, jclass cls, jlong handle_ptr, jint index) {
  (void) env;
  (void) cls;
  WhisperHandle * handle = handle_of(handle_ptr);
  if (handle == nullptr || index < 0) {
    return -1;
  }
  std::lock_guard<std::mutex> lock(handle->mutex);
  if (handle->ctx == nullptr || index >= whisper_full_n_segments(handle->ctx)) {
    return -1;
  }
  return static_cast<jlong>(whisper_full_get_segment_t0(handle->ctx, index) * 10);
}

extern "C" JNIEXPORT jlong JNICALL
Java_juloo_keyboard2_voice_WhisperNative_segmentT1Ms(
    JNIEnv * env, jclass cls, jlong handle_ptr, jint index) {
  (void) env;
  (void) cls;
  WhisperHandle * handle = handle_of(handle_ptr);
  if (handle == nullptr || index < 0) {
    return -1;
  }
  std::lock_guard<std::mutex> lock(handle->mutex);
  if (handle->ctx == nullptr || index >= whisper_full_n_segments(handle->ctx)) {
    return -1;
  }
  return static_cast<jlong>(whisper_full_get_segment_t1(handle->ctx, index) * 10);
}

extern "C" JNIEXPORT jstring JNICALL
Java_juloo_keyboard2_voice_WhisperNative_detectedLanguage(
    JNIEnv * env, jclass cls, jlong handle_ptr) {
  (void) cls;
  WhisperHandle * handle = handle_of(handle_ptr);
  if (handle == nullptr) {
    return nullptr;
  }
  const char * code = nullptr;
  {
    std::lock_guard<std::mutex> lock(handle->mutex);
    if (handle->ctx == nullptr) {
      return nullptr;
    }
    const int lang_id = whisper_full_lang_id(handle->ctx);
    if (lang_id < 0) {
      return nullptr;
    }
    code = whisper_lang_str(lang_id);
  }
  return code == nullptr ? nullptr : env->NewStringUTF(code);
}

extern "C" JNIEXPORT jstring JNICALL
Java_juloo_keyboard2_voice_WhisperNative_version(
    JNIEnv * env, jclass cls) {
  (void) cls;
  return env->NewStringUTF(whisper_version());
}

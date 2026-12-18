package juloo.keyboard2.voice;

/** Thin JNI bridge to whisper.cpp. Callers must handle LinkageError in case
    the native library is unavailable for the current ABI. Native methods are
    not thread-safe for one handle; serialize transcribe/free calls in Java. */
public final class WhisperNative
{
  static
  {
    System.loadLibrary("whisper_jni");
  }

  private WhisperNative() {}

  /** Load a ggml model file and create a context. Returns 0 on failure. */
  public static native long init(String modelPath, int threads);

  public static native void free(long handle);

  /**
   * Transcribe 16 kHz mono float PCM in [-1, 1].
   * language: null, "" or "auto" auto-detects; .en models should pass "en".
   * Returns 0 on success, negative on error (-4 = cancelled).
   */
  public static native int transcribe(long handle, float[] pcm16kMono,
      String language, boolean translate, boolean timestamps);

  /** Request cancellation of an in-flight transcribe call. Thread-safe. */
  public static native void cancel(long handle);

  /** Current inference progress, 0..100. */
  public static native int progress(long handle);

  public static native int segmentCount(long handle);

  public static native String segmentText(long handle, int index);

  public static native long segmentT0Ms(long handle, int index);

  public static native long segmentT1Ms(long handle, int index);

  public static native String detectedLanguage(long handle);

  public static native String version();
}

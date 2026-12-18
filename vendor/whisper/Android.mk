# whisper.cpp v1.9.6 CPU-only static build for ndk-build.
# The upstream source is pinned in vendor/whisper.cpp; all JNI adapter code
# lives in vendor/whisper/.

LOCAL_PATH := $(call my-dir)

WHISPER_DIR := $(LOCAL_PATH)/../whisper.cpp

WHISPER_INCLUDES := \
  $(LOCAL_PATH)/generated \
  $(WHISPER_DIR)/include \
  $(WHISPER_DIR)/src \
  $(WHISPER_DIR)/ggml/include \
  $(WHISPER_DIR)/ggml/src \
  $(WHISPER_DIR)/ggml/src/ggml-cpu

WHISPER_COMMON_CFLAGS := \
  -DGGML_USE_CPU \
  -DGGML_SCHED_MAX_COPIES=4 \
  -D_GNU_SOURCE \
  -D_XOPEN_SOURCE=600 \
  -DNDEBUG \
  -O3 \
  -ffunction-sections \
  -fdata-sections \
  -fvisibility=hidden

WHISPER_COMMON_CPPFLAGS := \
  $(WHISPER_COMMON_CFLAGS) \
  -std=c++17 \
  -fexceptions \
  -frtti \
  -fvisibility-inlines-hidden

WHISPER_CPU_ARCH_SOURCES :=
WHISPER_CPU_ARCH_CFLAGS :=

ifeq ($(TARGET_ARCH_ABI),armeabi-v7a)
  WHISPER_CPU_ARCH_SOURCES := \
    ../whisper.cpp/ggml/src/ggml-cpu/arch/arm/quants.c \
    ../whisper.cpp/ggml/src/ggml-cpu/arch/arm/repack.cpp
  WHISPER_CPU_ARCH_CFLAGS := -march=armv7-a -mfpu=neon -mfloat-abi=softfp
else ifeq ($(TARGET_ARCH_ABI),arm64-v8a)
  WHISPER_CPU_ARCH_SOURCES := \
    ../whisper.cpp/ggml/src/ggml-cpu/arch/arm/quants.c \
    ../whisper.cpp/ggml/src/ggml-cpu/arch/arm/repack.cpp
else ifeq ($(TARGET_ARCH_ABI),x86)
  WHISPER_CPU_ARCH_SOURCES := \
    ../whisper.cpp/ggml/src/ggml-cpu/arch/x86/quants.c \
    ../whisper.cpp/ggml/src/ggml-cpu/arch/x86/repack.cpp
else ifeq ($(TARGET_ARCH_ABI),x86_64)
  WHISPER_CPU_ARCH_SOURCES := \
    ../whisper.cpp/ggml/src/ggml-cpu/arch/x86/quants.c \
    ../whisper.cpp/ggml/src/ggml-cpu/arch/x86/repack.cpp
endif

# Core ggml implementation.
include $(CLEAR_VARS)
LOCAL_MODULE := ggml-base
LOCAL_SRC_FILES := \
  ../whisper.cpp/ggml/src/ggml.c \
  ../whisper.cpp/ggml/src/ggml-alloc.c \
  ../whisper.cpp/ggml/src/ggml-backend.cpp \
  ../whisper.cpp/ggml/src/ggml-backend-meta.cpp \
  ../whisper.cpp/ggml/src/ggml-opt.cpp \
  ../whisper.cpp/ggml/src/ggml-threading.cpp \
  ../whisper.cpp/ggml/src/ggml-quants.c \
  ../whisper.cpp/ggml/src/gguf.cpp
LOCAL_C_INCLUDES := $(WHISPER_INCLUDES)
LOCAL_CFLAGS := $(WHISPER_COMMON_CFLAGS) -std=c11
LOCAL_CPPFLAGS := $(WHISPER_COMMON_CPPFLAGS)
LOCAL_EXPORT_C_INCLUDES := $(WHISPER_INCLUDES)
include $(BUILD_STATIC_LIBRARY)

# Backend registry/dynamic-loader plumbing. GGML_BACKEND_DL is not enabled;
# the CPU backend is linked directly.
include $(CLEAR_VARS)
LOCAL_MODULE := ggml
LOCAL_SRC_FILES := \
  ../whisper.cpp/ggml/src/ggml.cpp \
  ../whisper.cpp/ggml/src/ggml-backend-dl.cpp \
  ../whisper.cpp/ggml/src/ggml-backend-reg.cpp \
  ../whisper.cpp/ggml/src/ggml-cpu/ggml-cpu.cpp
LOCAL_C_INCLUDES := $(WHISPER_INCLUDES)
LOCAL_CFLAGS := $(WHISPER_COMMON_CFLAGS) -std=c11
LOCAL_CPPFLAGS := $(WHISPER_COMMON_CPPFLAGS)
LOCAL_EXPORT_C_INCLUDES := $(WHISPER_INCLUDES)
include $(BUILD_STATIC_LIBRARY)

# CPU backend. Repack kernels are not registered (GGML_USE_CPU_REPACK is not
# defined), keeping the build smaller and avoiding extra initialization.
include $(CLEAR_VARS)
LOCAL_MODULE := ggml-cpu
LOCAL_SRC_FILES := \
  ../whisper.cpp/ggml/src/ggml-cpu/ggml-cpu.c \
  ../whisper.cpp/ggml/src/ggml-cpu/repack.cpp \
  ../whisper.cpp/ggml/src/ggml-cpu/hbm.cpp \
  ../whisper.cpp/ggml/src/ggml-cpu/quants.c \
  ../whisper.cpp/ggml/src/ggml-cpu/traits.cpp \
  ../whisper.cpp/ggml/src/ggml-cpu/amx/amx.cpp \
  ../whisper.cpp/ggml/src/ggml-cpu/amx/mmq.cpp \
  ../whisper.cpp/ggml/src/ggml-cpu/tiled/tiled.cpp \
  ../whisper.cpp/ggml/src/ggml-cpu/tiled/tiled-kernel.cpp \
  ../whisper.cpp/ggml/src/ggml-cpu/binary-ops.cpp \
  ../whisper.cpp/ggml/src/ggml-cpu/unary-ops.cpp \
  ../whisper.cpp/ggml/src/ggml-cpu/vec.cpp \
  ../whisper.cpp/ggml/src/ggml-cpu/ops.cpp \
  $(WHISPER_CPU_ARCH_SOURCES)
LOCAL_C_INCLUDES := $(WHISPER_INCLUDES)
LOCAL_CFLAGS := $(WHISPER_COMMON_CFLAGS) -std=c11 $(WHISPER_CPU_ARCH_CFLAGS)
LOCAL_CPPFLAGS := $(WHISPER_COMMON_CPPFLAGS) $(WHISPER_CPU_ARCH_CFLAGS)
LOCAL_EXPORT_C_INCLUDES := $(WHISPER_INCLUDES)
include $(BUILD_STATIC_LIBRARY)

# whisper.cpp core.
include $(CLEAR_VARS)
LOCAL_MODULE := whisper
LOCAL_SRC_FILES := \
  ../whisper.cpp/src/whisper.cpp \
  ../whisper.cpp/src/aneforge/whisper-aneforge.cpp
LOCAL_C_INCLUDES := $(WHISPER_INCLUDES)
LOCAL_CFLAGS := $(WHISPER_COMMON_CFLAGS) -std=c11
LOCAL_CPPFLAGS := $(WHISPER_COMMON_CPPFLAGS) -DWHISPER_VERSION=\"1.9.6\"
LOCAL_EXPORT_C_INCLUDES := $(WHISPER_INCLUDES)
include $(BUILD_STATIC_LIBRARY)

# JNI wrapper shared library packaged into the app.
include $(CLEAR_VARS)
LOCAL_MODULE := whisper_jni
LOCAL_SRC_FILES := jni/whisper_jni.cpp
LOCAL_C_INCLUDES := $(WHISPER_INCLUDES)
LOCAL_CFLAGS := $(WHISPER_COMMON_CFLAGS) -std=c11
LOCAL_CPPFLAGS := $(WHISPER_COMMON_CPPFLAGS)
LOCAL_STATIC_LIBRARIES := whisper ggml ggml-cpu ggml-base
LOCAL_LDLIBS := -llog -lm -ldl
LOCAL_LDFLAGS += -Wl,--gc-sections
LOCAL_LDFLAGS += -Wl,--exclude-libs,ALL
LOCAL_LDFLAGS += -Wl,-z,max-page-size=16384
LOCAL_LDFLAGS += -Wl,--build-id=none
LOCAL_SDK_VERSION := 21
include $(BUILD_SHARED_LIBRARY)

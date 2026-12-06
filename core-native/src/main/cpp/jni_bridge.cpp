#include <jni.h>
#include <cstdint>
#include <string>
#include <vector>
#include "layout_analyzer.hpp"
#include "ocr_engine.hpp"
#include "text_cleaner.hpp"

namespace {

std::string to_std_string(JNIEnv* env, jbyteArray array) {
    if (array == nullptr) return std::string();
    const jsize length = env->GetArrayLength(array);
    std::string result(static_cast<size_t>(length), '\0');
    if (length > 0) {
        env->GetByteArrayRegion(array, 0, length, reinterpret_cast<jbyte*>(&result[0]));
    }
    return result;
}

jbyteArray to_jbytes(JNIEnv* env, const std::string& value) {
    jbyteArray out = env->NewByteArray(static_cast<jsize>(value.size()));
    if (out != nullptr && !value.empty()) {
        env->SetByteArrayRegion(out, 0, static_cast<jsize>(value.size()), reinterpret_cast<const jbyte*>(value.data()));
    }
    return out;
}

std::string jstring_to_std(JNIEnv* env, jstring value) {
    if (value == nullptr) return std::string();
    const char* chars = env->GetStringUTFChars(value, nullptr);
    std::string result(chars != nullptr ? chars : "");
    if (chars != nullptr) env->ReleaseStringUTFChars(value, chars);
    return result;
}

} // namespace

extern "C" {

JNIEXPORT jbyteArray JNICALL
Java_com_jurnalcore_nativebridge_NativeBridge_nativeCleanTranscript(JNIEnv* env, jobject, jbyteArray input) {
    const std::string cleaned = jurnalcore::clean_transcript(to_std_string(env, input));
    return to_jbytes(env, cleaned);
}

JNIEXPORT jintArray JNICALL
Java_com_jurnalcore_nativebridge_NativeBridge_nativeOrderBlocks(JNIEnv* env, jobject, jfloatArray blocks, jfloat page_width) {
    std::vector<jint> out;
    if (blocks == nullptr) {
        out.push_back(1);
    } else {
        const jsize length = env->GetArrayLength(blocks);
        const int count = static_cast<int>(length / 4);
        std::vector<jfloat> buffer(static_cast<size_t>(length));
        if (length > 0) env->GetFloatArrayRegion(blocks, 0, length, buffer.data());

        std::vector<jurnalcore::Block> list;
        list.reserve(static_cast<size_t>(count));
        for (int i = 0; i < count; ++i) {
            list.push_back({buffer[4 * i], buffer[4 * i + 1], buffer[4 * i + 2], buffer[4 * i + 3], i});
        }
        const jurnalcore::LayoutResult result = jurnalcore::order_blocks(list, page_width);
        out.push_back(result.columns);
        for (int index : result.order) out.push_back(index);
    }
    jintArray array = env->NewIntArray(static_cast<jsize>(out.size()));
    if (array != nullptr) env->SetIntArrayRegion(array, 0, static_cast<jsize>(out.size()), out.data());
    return array;
}

JNIEXPORT jboolean JNICALL
Java_com_jurnalcore_nativebridge_NativeBridge_nativeOcrAvailable(JNIEnv*, jobject) {
    return jurnalcore::ocr_available() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jbyteArray JNICALL
Java_com_jurnalcore_nativebridge_NativeBridge_nativeOcrGray(
    JNIEnv* env, jobject, jbyteArray gray, jint width, jint height, jstring data_dir, jstring lang
) {
    if (gray == nullptr || width <= 0 || height <= 0) return to_jbytes(env, std::string());
    const jsize length = env->GetArrayLength(gray);
    if (static_cast<long long>(length) < static_cast<long long>(width) * height) {
        return to_jbytes(env, std::string());
    }
    std::vector<uint8_t> pixels(static_cast<size_t>(length));
    env->GetByteArrayRegion(gray, 0, length, reinterpret_cast<jbyte*>(pixels.data()));
    const std::string text = jurnalcore::run_ocr(
        pixels.data(), width, height, jstring_to_std(env, data_dir), jstring_to_std(env, lang)
    );
    return to_jbytes(env, text);
}

JNIEXPORT void JNICALL
Java_com_jurnalcore_nativebridge_NativeBridge_nativeReleaseOcr(JNIEnv*, jobject) {
    jurnalcore::release_ocr();
}

} // extern "C"

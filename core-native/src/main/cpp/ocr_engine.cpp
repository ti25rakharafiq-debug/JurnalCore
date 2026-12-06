#include "ocr_engine.hpp"
#include <memory>
#include <mutex>

#ifdef JURNALCORE_HAS_TESSERACT
#include <leptonica/allheaders.h>
#include <tesseract/baseapi.h>
#endif

namespace jurnalcore {

#ifdef JURNALCORE_HAS_TESSERACT
namespace {
std::mutex g_mutex;
std::unique_ptr<tesseract::TessBaseAPI> g_api;
std::string g_loaded_key;
} // namespace

bool ocr_available() {
    return true;
}

std::string run_ocr(const uint8_t* gray, int width, int height, const std::string& data_dir, const std::string& lang) {
    std::lock_guard<std::mutex> lock(g_mutex);
    const std::string key = data_dir + "|" + lang;
    if (!g_api || g_loaded_key != key) {
        if (g_api) g_api->End();
        g_api.reset(new tesseract::TessBaseAPI());
        if (g_api->Init(data_dir.c_str(), lang.c_str(), tesseract::OEM_LSTM_ONLY) != 0) {
            g_api.reset();
            g_loaded_key.clear();
            return std::string();
        }
        g_api->SetPageSegMode(tesseract::PSM_AUTO);
        g_loaded_key = key;
    }
    g_api->SetImage(gray, width, height, 1, width);
    char* text = g_api->GetUTF8Text();
    std::string result(text ? text : "");
    delete[] text;
    g_api->Clear();
    return result;
}

void release_ocr() {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_api) {
        g_api->End();
        g_api.reset();
    }
    g_loaded_key.clear();
}
#else
bool ocr_available() {
    return false;
}

std::string run_ocr(const uint8_t*, int, int, const std::string&, const std::string&) {
    return std::string();
}

void release_ocr() {}
#endif

} // namespace jurnalcore

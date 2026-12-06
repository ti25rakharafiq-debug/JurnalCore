#pragma once
#include <cstdint>
#include <string>

namespace jurnalcore {

bool ocr_available();

// gray: 8-bit grayscale, row-major, width*height bytes. data_dir must contain a "tessdata" folder.
std::string run_ocr(const uint8_t* gray, int width, int height, const std::string& data_dir, const std::string& lang);

void release_ocr();

} // namespace jurnalcore

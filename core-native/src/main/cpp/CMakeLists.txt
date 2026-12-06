cmake_minimum_required(VERSION 3.22.1)
project(jurnalcore_native LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(jurnalcore_native SHARED
    jni_bridge.cpp
    layout_analyzer.cpp
    text_cleaner.cpp
    ocr_engine.cpp
)

target_link_options(jurnalcore_native PRIVATE -Wl,-z,max-page-size=16384)

# Optional Tesseract: drop prebuilt static libs + headers for arm64-v8a into
# third_party/tesseract/arm64-v8a/{include,lib}/*.a to enable OCR at build time.
set(TESS_ROOT ${CMAKE_CURRENT_SOURCE_DIR}/third_party/tesseract/${ANDROID_ABI})
if(EXISTS ${TESS_ROOT}/lib/libtesseract.a AND EXISTS ${TESS_ROOT}/lib/libleptonica.a)
    message(STATUS "Tesseract found at ${TESS_ROOT} - OCR enabled")
    file(GLOB TESS_LIBS "${TESS_ROOT}/lib/*.a")
    target_compile_definitions(jurnalcore_native PRIVATE JURNALCORE_HAS_TESSERACT=1)
    target_include_directories(jurnalcore_native PRIVATE ${TESS_ROOT}/include)
    target_link_libraries(jurnalcore_native -Wl,--start-group ${TESS_LIBS} -Wl,--end-group)
else()
    message(STATUS "Tesseract not found - OCR disabled (layout and text cleaning still available)")
endif()

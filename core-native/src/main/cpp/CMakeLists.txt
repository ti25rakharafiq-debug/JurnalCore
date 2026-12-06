cmake_minimum_required(VERSION 3.22.1)
project(jurnalcore_native LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

if(NOT ANDROID_ABI STREQUAL "arm64-v8a")
  message(FATAL_ERROR "core-native supports arm64-v8a only (got ${ANDROID_ABI}).")
endif()

set(JC_PREBUILT_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}")
set(JC_THIRD_PARTY "${CMAKE_CURRENT_SOURCE_DIR}/third_party")

function(jc_import NAME BASENAME SUBDIR)
  set(_so "${JC_PREBUILT_DIR}/lib${BASENAME}.so")
  set(_a "${JC_THIRD_PARTY}/${SUBDIR}/lib/${ANDROID_ABI}/lib${BASENAME}.a")
  if(EXISTS "${_so}")
    add_library(${NAME} SHARED IMPORTED)
    set_target_properties(${NAME} PROPERTIES IMPORTED_LOCATION "${_so}")
  elseif(EXISTS "${_a}")
    add_library(${NAME} STATIC IMPORTED)
    set_target_properties(${NAME} PROPERTIES IMPORTED_LOCATION "${_a}")
  else()
    message(FATAL_ERROR
      "Missing prebuilt '${BASENAME}'. Expected ${_so} or ${_a}. "
      "Run core-native/scripts/fetch_assets.sh (PDFium) and add arm64-v8a builds of Tesseract and Leptonica.")
  endif()
endfunction()

jc_import(jc_pdfium pdfium pdfium)
jc_import(jc_tesseract tesseract tesseract)
jc_import(jc_lept lept leptonica)

find_library(log-lib log)

add_library(jurnalcore_native SHARED
  jni_bridge.cpp
  jc_pipeline.cpp
  jc_pdf.cpp
  jc_ocr.cpp
  jc_layout.cpp
  jc_post.cpp)

target_include_directories(jurnalcore_native PRIVATE
  ${CMAKE_CURRENT_SOURCE_DIR}
  ${JC_THIRD_PARTY}/pdfium/include
  ${JC_THIRD_PARTY}/tesseract/include
  ${JC_THIRD_PARTY}/leptonica/include)

target_compile_options(jurnalcore_native PRIVATE
  -O3 -fvectorize -fslp-vectorize -funroll-loops -ffp-contract=fast -fno-math-errno
  -ffunction-sections -fdata-sections -fvisibility=hidden
  -Wall -Wno-unused-parameter)

target_compile_definitions(jurnalcore_native PRIVATE NDEBUG=1 JC_ARM64=1)

target_link_options(jurnalcore_native PRIVATE
  -Wl,--gc-sections -Wl,--exclude-libs,ALL -Wl,-z,max-page-size=16384)

target_link_libraries(jurnalcore_native
  jc_tesseract
  jc_lept
  jc_pdfium
  ${log-lib}
  z
  m)

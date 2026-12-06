#pragma once
#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <exception>
#include <string>
#include <vector>

namespace jc {

constexpr int kStageOpened = 0;
constexpr int kStageVector = 1;
constexpr int kStageOcr = 2;
constexpr int kStagePost = 3;
constexpr int kStageDone = 4;

constexpr int kModeAuto = 0;
constexpr int kModeForceOcr = 1;
constexpr int kModeVectorOnly = 2;

struct Box {
  float x0 = 1e30f, y0 = 1e30f, x1 = -1e30f, y1 = -1e30f;
  Box() = default;
  Box(float a, float b, float c, float d) : x0(a), y0(b), x1(c), y1(d) {}
  bool empty() const { return x1 < x0 || y1 < y0; }
  float w() const { return x1 - x0; }
  float h() const { return y1 - y0; }
  float cx() const { return 0.5f * (x0 + x1); }
  float cy() const { return 0.5f * (y0 + y1); }
  void merge(const Box& o) {
    x0 = std::min(x0, o.x0);
    y0 = std::min(y0, o.y0);
    x1 = std::max(x1, o.x1);
    y1 = std::max(y1, o.y1);
  }
  bool sane() const {
    return std::isfinite(x0) && std::isfinite(y0) && std::isfinite(x1) && std::isfinite(y1) &&
           x1 > x0 && y1 > y0 && x1 < 1e8f && y1 < 1e8f;
  }
};

struct Word {
  Box box;
  std::string text;
  float conf = 1.f;   // 0..1
  float size = 0.f;   // font size (vector) or line height (OCR)
};

enum class PageLayout : int {
  SINGLE_COLUMN = 0,
  DOUBLE_COLUMN = 1,
  HYBRID_ABSTRACT_TOP_TWO_COL_BOTTOM = 2
};

enum class BlockType : int { HEADING = 0, BODY = 1, CAPTION = 2, HEADER_FOOTER = 3, REFERENCE = 4 };

struct LineRec {
  Box box;
  std::string text;
  float conf = 1.f;
  float size = 0.f;
  int wordCount = 0;
  int region = 0;
  int column = 0;
  bool fullWidth = false;
  float regionLeft = 0.f;
  float regionRight = 0.f;
  bool bandTop = false;
  bool bandBottom = false;
  bool stripped = false;
  bool isHeaderFooter = false;
};

struct PageRec {
  int pageNumber = 0;
  float width = 0.f;
  float height = 0.f;
  PageLayout layout = PageLayout::SINGLE_COLUMN;
  bool ocr = false;
  float bodySize = 0.f;
  float typicalGap = 0.f;
  std::string error;
  std::vector<LineRec> lines;
};

struct BlockOut {
  int page = 0;
  int column = 0;
  BlockType type = BlockType::BODY;
  std::string text;
  float conf = 1.f;
};

struct Session {
  std::atomic<bool> cancelled{false};
};

class CancelledException : public std::exception {
 public:
  const char* what() const noexcept override { return "cancelled"; }
};

}  // namespace jc

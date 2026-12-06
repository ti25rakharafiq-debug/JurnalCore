#pragma once
#include "jc_types.h"

namespace jc {

struct LayoutOptions {
  float gutterMinWidthFrac = 0.012f;   // minimum gutter width as fraction of page width
  float gutterMinHeightFrac = 0.40f;   // gutter must span > 40% of page height (classification)
  float hybridTopMinFrac = 0.08f;      // full-width block above columns => hybrid page
};

// Recursive X-Y cut + bounding-box clustering. Consumes `words` (cleared), fills page.lines
// in strict reading order (column 0 top-to-bottom, then column 1), and page.layout.
class LayoutAnalyzer {
 public:
  static void analyze(std::vector<Word>& words, PageRec& page,
                      const LayoutOptions& opt = LayoutOptions());
};

}  // namespace jc

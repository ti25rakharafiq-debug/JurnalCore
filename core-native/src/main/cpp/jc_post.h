#pragma once
#include "jc_types.h"

namespace jc {

struct PostConfig {
  bool includeHeaderFooter = false;  // emit stripped running headers/footers as HEADER_FOOTER blocks
};

class DocumentProcessor {
 public:
  // Strips running headers/footers/page numbers/watermarks, groups lines into typed blocks,
  // rejoins hyphenated words, and returns blocks in final reading order.
  static std::vector<BlockOut> build(std::vector<PageRec>& pages, const PostConfig& cfg);
};

}  // namespace jc

#pragma once
#include <vector>

namespace jurnalcore {

struct Block {
    float x;
    float y;
    float w;
    float h;
    int index;
};

struct LayoutResult {
    std::vector<int> order;
    int columns;
};

// Returns block indices in human reading order (multi-column aware).
LayoutResult order_blocks(const std::vector<Block>& blocks, float page_width);

} // namespace jurnalcore

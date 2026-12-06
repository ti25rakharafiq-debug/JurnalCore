#include "layout_analyzer.hpp"
#include <algorithm>
#include <cmath>

namespace jurnalcore {
namespace {

bool spans_page(const Block& b, float page_width) {
    return b.w >= 0.6f * page_width;
}

std::vector<float> find_gutters(const std::vector<const Block*>& body, float page_width) {
    const int bins = 200;
    std::vector<int> coverage(bins, 0);
    for (const Block* b : body) {
        int lo = static_cast<int>(std::floor(b->x / page_width * bins));
        int hi = static_cast<int>(std::ceil((b->x + b->w) / page_width * bins));
        lo = std::max(0, std::min(bins - 1, lo));
        hi = std::max(lo, std::min(bins, hi));
        for (int i = lo; i < hi; ++i) coverage[i]++;
    }
    const int n = static_cast<int>(body.size());
    const int threshold = n >= 50 ? n / 50 : 0;
    int first = -1;
    int last = -1;
    for (int i = 0; i < bins; ++i) {
        if (coverage[i] > threshold) {
            if (first < 0) first = i;
            last = i;
        }
    }
    std::vector<float> gutters;
    if (first < 0) return gutters;
    int run_start = -1;
    for (int i = first; i <= last; ++i) {
        if (coverage[i] <= threshold) {
            if (run_start < 0) run_start = i;
        } else if (run_start >= 0) {
            const int len = i - run_start;
            if (len >= 4 && gutters.size() < 3) {
                gutters.push_back((static_cast<float>(run_start + i) / 2.0f) / bins * page_width);
            }
            run_start = -1;
        }
    }
    return gutters;
}

int column_of(const Block& b, const std::vector<float>& gutters) {
    const float center = b.x + b.w / 2.0f;
    int col = 0;
    for (float g : gutters) {
        if (center > g) ++col;
    }
    return col;
}

bool by_position(const Block* a, const Block* b) {
    if (std::fabs(a->y - b->y) > 0.0001f) return a->y < b->y;
    return a->x < b->x;
}

} // namespace

LayoutResult order_blocks(const std::vector<Block>& blocks, float page_width) {
    LayoutResult result;
    result.columns = 1;
    if (blocks.empty() || page_width <= 0.0f) {
        for (const Block& b : blocks) result.order.push_back(b.index);
        return result;
    }

    std::vector<const Block*> body;
    for (const Block& b : blocks) {
        if (!spans_page(b, page_width)) body.push_back(&b);
    }

    std::vector<float> gutters = find_gutters(body, page_width);
    if (!gutters.empty()) {
        std::vector<int> counts(gutters.size() + 1, 0);
        for (const Block* b : body) counts[column_of(*b, gutters)]++;
        const int min_blocks = std::max(2, static_cast<int>(body.size()) / 10);
        for (int c : counts) {
            if (c < min_blocks) {
                gutters.clear();
                break;
            }
        }
    }

    result.columns = static_cast<int>(gutters.size()) + 1;
    std::vector<const Block*> sorted;
    sorted.reserve(blocks.size());
    for (const Block& b : blocks) sorted.push_back(&b);
    std::stable_sort(sorted.begin(), sorted.end(), by_position);

    std::vector<std::vector<const Block*>> columns(result.columns);
    auto flush = [&]() {
        for (auto& col : columns) {
            std::stable_sort(col.begin(), col.end(), by_position);
            for (const Block* b : col) result.order.push_back(b->index);
            col.clear();
        }
    };

    for (const Block* b : sorted) {
        if (spans_page(*b, page_width)) {
            flush();
            result.order.push_back(b->index);
        } else {
            columns[column_of(*b, gutters)].push_back(b);
        }
    }
    flush();
    return result;
}

} // namespace jurnalcore

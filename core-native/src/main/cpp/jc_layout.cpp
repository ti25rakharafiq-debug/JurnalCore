#include "jc_layout.h"

#include <cstring>
#include <map>
#include <numeric>

namespace jc {
namespace {

inline int clampi(int v, int lo, int hi) { return v < lo ? lo : (v > hi ? hi : v); }

float medianOf(std::vector<float> v) {
  if (v.empty()) return 0.f;
  std::nth_element(v.begin(), v.begin() + v.size() / 2, v.end());
  return v[v.size() / 2];
}

float percentileOf(std::vector<float> v, float p) {
  if (v.empty()) return 0.f;
  std::sort(v.begin(), v.end());
  size_t i = (size_t)std::lround(p * (float)(v.size() - 1));
  return v[std::min(i, v.size() - 1)];
}

struct Gutter {
  bool found = false;
  float xa = 0, xb = 0, ya = 0, yb = 0, extent = 0;
};

struct Run {
  int first = -1, last = -1, count = 0;
  int extent() const { return first < 0 ? 0 : last - first + 1; }
};

Run bestRun(const std::vector<uint8_t>& blocked, const std::vector<uint8_t>& rowInk) {
  Run best, cur;
  const int ny = (int)rowInk.size();
  for (int r = 0; r < ny; ++r) {
    if (!rowInk[r]) continue;  // blank rows are neutral
    if (blocked[r]) {
      if (cur.extent() > best.extent()) best = cur;
      cur = Run();
    } else {
      if (cur.first < 0) cur.first = r;
      cur.last = r;
      ++cur.count;
    }
  }
  if (cur.extent() > best.extent()) best = cur;
  return best;
}

struct Ctx {
  const std::vector<Word>* W = nullptr;
  LayoutOptions opt;
  float pageW = 1, pageH = 1, medH = 10;
  std::vector<Gutter> gutters;
  std::vector<std::vector<int>> leaves;
  bool d0Found = false;
  float d0Extent = 0, d0TopSpan = 0;
};

Box unionBox(const std::vector<Word>& W, const std::vector<int>& ids) {
  Box b;
  for (int id : ids) b.merge(W[id].box);
  return b;
}

Gutter findGutter(const Ctx& c, const std::vector<int>& ids, const Box& bb) {
  Gutter out;
  const auto& W = *c.W;
  const float cellW = std::max(c.pageW / 480.f, 0.5f);
  const float cellH = std::max(c.pageH / 512.f, 0.5f);
  int nx = (int)std::ceil(bb.w() / cellW);
  int ny = (int)std::ceil(bb.h() / cellH);
  if (nx < 16 || ny < 8) return out;
  nx = std::min(nx, 640);
  ny = std::min(ny, 640);
  const float cw = bb.w() / (float)nx, ch = bb.h() / (float)ny;

  std::vector<uint8_t> ink((size_t)nx * ny, 0), rowInk(ny, 0);
  for (int id : ids) {
    const Box& b = W[id].box;
    const int cx0 = clampi((int)std::floor((b.x0 - bb.x0) / cw), 0, nx - 1);
    const int cx1 = clampi((int)std::ceil((b.x1 - bb.x0) / cw) - 1, cx0, nx - 1);
    const int ry0 = clampi((int)std::floor((b.y0 - bb.y0) / ch), 0, ny - 1);
    const int ry1 = clampi((int)std::ceil((b.y1 - bb.y0) / ch) - 1, ry0, ny - 1);
    for (int r = ry0; r <= ry1; ++r) {
      std::memset(&ink[(size_t)r * nx + cx0], 1, (size_t)(cx1 - cx0 + 1));
      rowInk[r] = 1;
    }
  }

  const float minRunY = std::max(0.10f * c.pageH, std::min(0.40f * c.pageH, 0.60f * bb.h()));
  const int minRunRows = std::max(1, (int)std::ceil(minRunY / ch));
  const float minGutterW = std::max(c.opt.gutterMinWidthFrac * c.pageW, 0.6f * c.medH);
  const int minCells = std::max(2, (int)std::ceil(minGutterW / cw));
  const int cLo = (int)std::ceil(0.2f * nx);
  const int cHi = (int)std::floor(0.8f * nx) - 1;
  if (cHi - cLo + 1 < minCells) return out;

  std::vector<uint8_t> tmp(ny, 0), strip(ny, 0);
  std::vector<int> colExt(nx, 0);
  for (int cc = cLo; cc <= cHi; ++cc) {
    for (int r = 0; r < ny; ++r) tmp[r] = ink[(size_t)r * nx + cc];
    colExt[cc] = bestRun(tmp, rowInk).extent();
  }

  int bestExtent = 0;
  int c0 = cLo;
  while (c0 <= cHi) {
    if (colExt[c0] < minRunRows) { ++c0; continue; }
    int c1 = c0;
    while (c1 + 1 <= cHi && colExt[c1 + 1] >= minRunRows) ++c1;
    int ca = c0, cb = c1;
    while (cb - ca + 1 >= minCells) {
      std::fill(strip.begin(), strip.end(), 0);
      for (int cc = ca; cc <= cb; ++cc)
        for (int r = 0; r < ny; ++r) strip[r] |= ink[(size_t)r * nx + cc];
      const Run run = bestRun(strip, rowInk);
      if (run.extent() >= minRunRows) {
        int leftRows = 0, rightRows = 0;
        for (int r = run.first; r <= run.last; ++r) {
          if (!rowInk[r]) continue;
          const uint8_t* row = &ink[(size_t)r * nx];
          bool l = false, rr = false;
          for (int k = 0; k < ca && !l; ++k) l = row[k] != 0;
          for (int k = cb + 1; k < nx && !rr; ++k) rr = row[k] != 0;
          leftRows += l ? 1 : 0;
          rightRows += rr ? 1 : 0;
        }
        const float ya = bb.y0 + run.first * ch, yb = bb.y0 + (run.last + 1) * ch;
        const float xa = bb.x0 + ca * cw, xb = bb.x0 + (cb + 1) * cw;
        int lw = 0, rw = 0;
        const float gx = 0.5f * (xa + xb);
        for (int id : ids) {
          const Box& b = W[id].box;
          if (b.cy() < ya || b.cy() > yb) continue;
          if (b.cx() < gx) ++lw; else ++rw;
        }
        const int need = std::max(3, (int)(0.06f * (float)run.count));
        if (leftRows >= need && rightRows >= need && lw >= 6 && rw >= 6 && run.extent() > bestExtent) {
          bestExtent = run.extent();
          out.found = true;
          out.xa = xa; out.xb = xb; out.ya = ya; out.yb = yb;
          out.extent = yb - ya;
        }
        break;
      }
      if (colExt[ca] <= colExt[cb]) ++ca; else --cb;
    }
    c0 = c1 + 1;
  }
  return out;
}

void segment(Ctx& c, std::vector<int> ids, int depth) {
  if (ids.empty()) return;
  const auto& W = *c.W;
  if (depth < 16 && ids.size() >= 16) {
    const Box bb = unionBox(W, ids);
    const Gutter g = findGutter(c, ids, bb);
    if (g.found) {
      std::vector<int> top, left, right, bottom;
      const float gx = 0.5f * (g.xa + g.xb);
      for (int id : ids) {
        const float cy = W[id].box.cy();
        if (cy < g.ya) top.push_back(id);
        else if (cy > g.yb) bottom.push_back(id);
        else if (W[id].box.cx() < gx) left.push_back(id);
        else right.push_back(id);
      }
      if (left.size() >= 3 && right.size() >= 3) {
        if (depth == 0) {
          c.d0Found = true;
          c.d0Extent = g.extent;
          c.d0TopSpan = g.ya - bb.y0;
        }
        c.gutters.push_back(g);
        segment(c, std::move(top), depth + 1);
        segment(c, std::move(left), depth + 1);
        segment(c, std::move(right), depth + 1);
        segment(c, std::move(bottom), depth + 1);
        return;
      }
    }
    // Horizontal cut at the widest empty y-gap.
    std::vector<int> order = ids;
    std::sort(order.begin(), order.end(), [&](int a, int b) { return W[a].box.y0 < W[b].box.y0; });
    float curEnd = W[order[0]].box.y1, bestGap = 0;
    size_t cutIdx = 0;
    for (size_t k = 1; k < order.size(); ++k) {
      const Box& b = W[order[k]].box;
      const float gap = b.y0 - curEnd;
      if (gap > bestGap) { bestGap = gap; cutIdx = k; }
      curEnd = std::max(curEnd, b.y1);
    }
    if (cutIdx > 0 && bestGap >= std::max(1.2f * c.medH, 3.0f)) {
      std::vector<int> upper(order.begin(), order.begin() + (long)cutIdx);
      std::vector<int> lower(order.begin() + (long)cutIdx, order.end());
      segment(c, std::move(upper), depth + 1);
      segment(c, std::move(lower), depth + 1);
      return;
    }
  }
  c.leaves.push_back(std::move(ids));
}

std::vector<LineRec> buildLines(const std::vector<Word>& W, std::vector<int> ids) {
  std::sort(ids.begin(), ids.end(), [&](int a, int b) { return W[a].box.cy() < W[b].box.cy(); });
  struct Acc { std::vector<int> members; float sy0 = 0, sy1 = 0; };
  std::vector<Acc> accs;
  for (int id : ids) {
    const Box& b = W[id].box;
    bool placed = false;
    if (!accs.empty()) {
      Acc& a = accs.back();
      const float n = (float)a.members.size();
      const float ly0 = a.sy0 / n, ly1 = a.sy1 / n;
      const float ov = std::min(b.y1, ly1) - std::max(b.y0, ly0);
      const float minH = std::min(b.h(), ly1 - ly0);
      if (minH > 0 && ov >= 0.5f * minH) {
        a.members.push_back(id);
        a.sy0 += b.y0;
        a.sy1 += b.y1;
        placed = true;
      }
    }
    if (!placed) {
      Acc a;
      a.members.push_back(id);
      a.sy0 = b.y0;
      a.sy1 = b.y1;
      accs.push_back(std::move(a));
    }
  }
  std::vector<LineRec> out;
  out.reserve(accs.size());
  for (auto& a : accs) {
    std::sort(a.members.begin(), a.members.end(),
              [&](int p, int q) { return W[p].box.x0 < W[q].box.x0; });
    LineRec L;
    double cs = 0, cwt = 0;
    std::vector<float> sizes;
    for (int id : a.members) {
      const Word& w = W[id];
      if (!L.text.empty()) L.text.push_back(' ');
      L.text += w.text;
      L.box.merge(w.box);
      cs += (double)w.conf * (double)w.text.size();
      cwt += (double)w.text.size();
      sizes.push_back(w.size > 0 ? w.size : w.box.h());
    }
    L.conf = cwt > 0 ? (float)(cs / cwt) : 1.f;
    L.size = medianOf(sizes);
    L.wordCount = (int)a.members.size();
    out.push_back(std::move(L));
  }
  std::stable_sort(out.begin(), out.end(),
                   [](const LineRec& a, const LineRec& b) { return a.box.cy() < b.box.cy(); });
  return out;
}

}  // namespace

void LayoutAnalyzer::analyze(std::vector<Word>& words, PageRec& page, const LayoutOptions& opt) {
  page.lines.clear();
  page.layout = PageLayout::SINGLE_COLUMN;
  page.bodySize = 0;
  page.typicalGap = 0;

  std::vector<Word> W;
  W.reserve(words.size());
  for (auto& w : words) {
    if (w.box.sane() && !w.text.empty()) W.push_back(std::move(w));
  }
  words.clear();
  words.shrink_to_fit();
  if (W.empty()) return;

  Ctx c;
  c.W = &W;
  c.opt = opt;
  c.pageW = std::max(page.width, 1.f);
  c.pageH = std::max(page.height, 1.f);
  {
    std::vector<float> hs;
    hs.reserve(W.size());
    for (const auto& w : W) hs.push_back(w.box.h());
    c.medH = std::max(medianOf(hs), 1.f);
  }

  std::vector<int> ids(W.size());
  std::iota(ids.begin(), ids.end(), 0);
  segment(c, std::move(ids), 0);

  // Merge near-identical gutters (same physical gutter found at different recursion levels).
  struct G { float xa, xb, cx; };
  std::vector<G> ug;
  {
    std::vector<G> all;
    for (const auto& g : c.gutters) all.push_back({g.xa, g.xb, 0.5f * (g.xa + g.xb)});
    std::sort(all.begin(), all.end(), [](const G& a, const G& b) { return a.cx < b.cx; });
    for (const auto& g : all) {
      if (!ug.empty() && std::fabs(g.cx - ug.back().cx) < 0.03f * c.pageW) {
        ug.back().xa = std::min(ug.back().xa, g.xa);
        ug.back().xb = std::max(ug.back().xb, g.xb);
        ug.back().cx = 0.5f * (ug.back().xa + ug.back().xb);
      } else {
        ug.push_back(g);
      }
    }
  }

  const float tol = 0.004f * c.pageW;
  int regionId = 0;
  bool spanBeforeCols = false, colSeen = false;
  for (const auto& leaf : c.leaves) {
    const Box lb = unionBox(W, leaf);
    bool spans = false;
    for (const auto& g : ug) {
      if (lb.x0 < g.xa - tol && lb.x1 > g.xb + tol) { spans = true; break; }
    }
    int col = 0;
    if (!spans) {
      for (const auto& g : ug) if (g.cx < lb.cx()) ++col;
    }
    if (spans && !colSeen) spanBeforeCols = true;
    if (!spans && !ug.empty()) colSeen = true;
    auto lines = buildLines(W, leaf);
    for (auto& L : lines) {
      L.region = regionId;
      L.column = col;
      L.fullWidth = spans;
      page.lines.push_back(std::move(L));
    }
    ++regionId;
  }

  // Layout classification.
  const bool strict = c.d0Found && c.d0Extent >= opt.gutterMinHeightFrac * c.pageH;
  if (strict) {
    page.layout = (c.d0TopSpan >= opt.hybridTopMinFrac * c.pageH)
                      ? PageLayout::HYBRID_ABSTRACT_TOP_TWO_COL_BOTTOM
                      : PageLayout::DOUBLE_COLUMN;
  } else if (!ug.empty()) {
    page.layout = (spanBeforeCols && colSeen) ? PageLayout::HYBRID_ABSTRACT_TOP_TWO_COL_BOTTOM
                                              : PageLayout::DOUBLE_COLUMN;
  }

  // Per-group left/right reference edges (used for indentation / paragraph logic).
  std::map<int, std::vector<float>> xs0, xs1;
  for (const auto& L : page.lines) {
    if (L.wordCount < 3) continue;
    const int k = L.fullWidth ? -1 : L.column;
    xs0[k].push_back(L.box.x0);
    xs1[k].push_back(L.box.x1);
  }
  std::map<int, std::pair<float, float>> edges;
  for (auto& kv : xs0) edges[kv.first] = {percentileOf(kv.second, 0.15f), percentileOf(xs1[kv.first], 0.90f)};
  for (auto& L : page.lines) {
    const auto it = edges.find(L.fullWidth ? -1 : L.column);
    if (it != edges.end()) { L.regionLeft = it->second.first; L.regionRight = it->second.second; }
    else { L.regionLeft = L.box.x0; L.regionRight = L.box.x1; }
  }

  // Body size = weighted median of line sizes; typical gap = median intra-region line gap.
  {
    std::vector<std::pair<float, float>> sw;
    for (const auto& L : page.lines) sw.push_back({L.size, (float)L.text.size()});
    std::sort(sw.begin(), sw.end());
    float total = 0;
    for (auto& p : sw) total += p.second;
    float acc = 0;
    for (auto& p : sw) {
      acc += p.second;
      if (acc >= 0.5f * total) { page.bodySize = p.first; break; }
    }
    std::vector<float> gaps;
    for (size_t i = 1; i < page.lines.size(); ++i) {
      const auto& a = page.lines[i - 1];
      const auto& b = page.lines[i];
      if (a.region == b.region && a.column == b.column) gaps.push_back(std::max(0.f, b.box.y0 - a.box.y1));
    }
    page.typicalGap = medianOf(gaps);
  }
}

}  // namespace jc

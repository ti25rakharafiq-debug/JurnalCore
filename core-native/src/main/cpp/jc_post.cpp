#include "jc_post.h"

#include <cctype>
#include <map>
#include <regex>
#include <unordered_map>
#include <unordered_set>

#include "jc_utf8.h"

namespace jc {
namespace {

// ---------------------------------------------------------------- text helpers
std::string asciiFold(const std::string& s) {
  std::string o;
  o.reserve(s.size());
  for (size_t i = 0; i < s.size(); ++i) {
    const unsigned char c = (unsigned char)s[i];
    if (c == 0xE2 && i + 2 < s.size()) {
      const unsigned char c1 = (unsigned char)s[i + 1], c2 = (unsigned char)s[i + 2];
      if (c1 == 0x80 && c2 >= 0x90 && c2 <= 0x95) { o.push_back('-'); i += 2; continue; }
      if (c1 == 0x88 && c2 == 0x92) { o.push_back('-'); i += 2; continue; }
    }
    if (c == 0xC2 && i + 1 < s.size() && (unsigned char)s[i + 1] == 0xA0) { o.push_back(' '); ++i; continue; }
    o.push_back((char)c);
  }
  return o;
}

std::string sigOf(const std::string& s) {
  const std::string f = lowerAscii(asciiFold(s));
  std::string out;
  bool lastSpace = true, lastHash = false;
  for (unsigned char ch : f) {
    if (std::isdigit(ch)) {
      if (!lastHash) out.push_back('#');
      lastHash = true;
      lastSpace = false;
    } else if (std::isalpha(ch) || ch >= 0x80) {
      out.push_back((char)ch);
      lastHash = false;
      lastSpace = false;
    } else {
      if (!lastSpace && !out.empty()) { out.push_back(' '); lastSpace = true; }
      lastHash = false;
    }
  }
  while (!out.empty() && out.back() == ' ') out.pop_back();
  return out;
}

bool startsWith(const std::string& s, const std::string& p) { return s.compare(0, p.size(), p) == 0; }

bool looksLikePageNumber(const std::string& raw) {
  static const std::regex re(
      "^(?:(?:page|halaman|hal\\.?|p\\.?)\\s*)?-?\\s*(?:\\d{1,4}|[ivxlcdm]{1,7})\\s*-?(?:\\s*(?:of|dari|/)\\s*\\d{1,4})?$",
      std::regex::icase | std::regex::ECMAScript);
  const std::string t = trim(asciiFold(raw));
  if (t.empty() || t.size() > 24) return false;
  return std::regex_match(t, re);
}

uint32_t firstCp(const std::string& s) {
  if (s.empty()) return 0;
  size_t i = 0;
  return decodeUtf8(s, i);
}

bool startsUpper(const std::string& s) {
  size_t i = 0;
  while (i < s.size()) {
    const uint32_t cp = decodeUtf8(s, i);
    if (isUpperCp(cp)) return true;
    if (isLowerCp(cp)) return false;
    if (cp == '(' || cp == '[' || cp == '"' || cp == '\'' || cp == ' ' || (cp >= '0' && cp <= '9')) continue;
    return false;
  }
  return false;
}

bool endsSentence(const std::string& s) {
  const std::string t = trim(s);
  if (t.empty()) return false;
  const char c = t.back();
  if (c == '.' || c == '!' || c == '?' || c == ':' || c == ';' || c == ')' || c == '"') return true;
  if (t.size() >= 3 && (unsigned char)t[t.size() - 3] == 0xE2 && (unsigned char)t[t.size() - 2] == 0x80 &&
      ((unsigned char)t.back() == 0x9D || (unsigned char)t.back() == 0x99))
    return true;
  return false;
}

// ---------------------------------------------------------------- hyphenation
struct HyphenEnd { bool ok = false; size_t bytes = 0; bool soft = false; };

HyphenEnd detectHyphenEnd(const std::string& s) {
  HyphenEnd h;
  const size_t n = s.size();
  if (n >= 2 && s[n - 1] == '-') h.bytes = 1;
  else if (n >= 4 && (unsigned char)s[n - 3] == 0xE2 && (unsigned char)s[n - 2] == 0x80 &&
           ((unsigned char)s[n - 1] == 0x90 || (unsigned char)s[n - 1] == 0x91)) h.bytes = 3;
  else if (n >= 3 && (unsigned char)s[n - 2] == 0xC2 && (unsigned char)s[n - 1] == 0xAD) { h.bytes = 2; h.soft = true; }
  else return h;
  const unsigned char p = (unsigned char)s[n - h.bytes - 1];
  if (std::isalpha(p) || p >= 0x80) h.ok = true;
  return h;
}

std::string lastWordBefore(const std::string& s, size_t end) {
  size_t b = end;
  while (b > 0 && s[b - 1] != ' ') --b;
  return s.substr(b, end - b);
}

enum class HyphenAction { Remove, Keep, NoJoin };

HyphenAction decideHyphen(const std::string& leftRaw, const std::string& token, bool soft) {
  static const std::unordered_set<std::string> keepPrefix = {
      "self", "well", "ill", "half", "cross", "state", "real", "high", "low", "long", "short",
      "large", "small", "least", "end", "peer", "user", "multi", "inter", "intra"};
  static const std::unordered_set<std::string> compoundSuffix = {
      "based", "oriented", "driven", "related", "like", "free", "wise", "level", "scale", "type",
      "specific", "dependent", "independent", "aware", "centric", "friendly", "art", "term", "world",
      "order", "rate", "shot", "fold", "sized", "bound", "wide", "intensive", "consuming", "effective",
      "efficient", "sensitive", "invariant", "agnostic", "tuned", "trained", "supervised", "resistant",
      "to", "of", "the", "by", "in"};
  if (soft) return HyphenAction::Remove;
  if (token.empty()) return HyphenAction::NoJoin;
  const uint32_t first = firstCp(token);
  if (isUpperCp(first) || (first >= '0' && first <= '9')) return HyphenAction::Keep;
  if (!isLowerCp(first)) return HyphenAction::NoJoin;

  std::string left = leftRaw;
  while (!left.empty() && !std::isalnum((unsigned char)left[0]) && (unsigned char)left[0] < 0x80) left.erase(0, 1);
  int letters = 0;
  bool allUpper = true, hasDigit = false, hasDash = false;
  for (unsigned char ch : left) {
    if (std::isdigit(ch)) hasDigit = true;
    if (ch == '-') hasDash = true;
    if (std::isalpha(ch)) { ++letters; if (!std::isupper(ch)) allUpper = false; }
    else if (ch >= 0x80) { ++letters; allUpper = false; }
  }
  if (hasDigit || hasDash || letters <= 1) return HyphenAction::Keep;
  if (allUpper && letters >= 2) return HyphenAction::Keep;
  const std::string leftLow = lowerAscii(left);
  std::string right;
  for (unsigned char ch : token) {
    if (std::isalpha(ch)) right.push_back((char)std::tolower(ch));
    else break;
  }
  if (keepPrefix.count(leftLow)) return HyphenAction::Keep;
  if (compoundSuffix.count(right)) return HyphenAction::Keep;
  if (right == leftLow) return HyphenAction::Keep;
  if (right.size() >= 3 && leftLow.size() > right.size() &&
      leftLow.compare(leftLow.size() - right.size(), right.size(), right) == 0)
    return HyphenAction::Keep;
  return HyphenAction::Remove;
}

std::string joinLines(const std::vector<std::string>& lines) {
  std::string out;
  for (const auto& raw : lines) {
    const std::string ln = trim(raw);
    if (ln.empty()) continue;
    if (out.empty()) { out = ln; continue; }
    const HyphenEnd he = detectHyphenEnd(out);
    if (he.ok) {
      const size_t sp = ln.find(' ');
      const std::string tok = ln.substr(0, sp);
      const std::string rest = sp == std::string::npos ? std::string() : ln.substr(sp + 1);
      const std::string leftWord = lastWordBefore(out, out.size() - he.bytes);
      const HyphenAction act = decideHyphen(leftWord, tok, he.soft);
      if (act != HyphenAction::NoJoin) {
        out.resize(out.size() - he.bytes);
        if (act == HyphenAction::Keep) out.push_back('-');
        out += tok;
        if (!rest.empty()) { out.push_back(' '); out += rest; }
        continue;
      }
    }
    out.push_back(' ');
    out += ln;
  }
  return out;
}

// Rejoins a hyphenated word split across two blocks (e.g. bottom of column 0 -> top of column 1).
bool joinAcrossBlocks(std::string& a, std::string& b) {
  const HyphenEnd he = detectHyphenEnd(a);
  if (!he.ok || b.empty()) return false;
  const size_t sp = b.find(' ');
  const std::string tok = b.substr(0, sp);
  const std::string rest = sp == std::string::npos ? std::string() : b.substr(sp + 1);
  const HyphenAction act = decideHyphen(lastWordBefore(a, a.size() - he.bytes), tok, he.soft);
  if (act == HyphenAction::NoJoin) return false;
  a.resize(a.size() - he.bytes);
  if (act == HyphenAction::Keep) a.push_back('-');
  a += tok;
  b = rest;
  return true;
}

std::string finalizeText(const std::string& in) {
  std::string out;
  out.reserve(in.size());
  bool lastSpace = true;
  for (size_t i = 0; i < in.size(); ++i) {
    const unsigned char c = (unsigned char)in[i];
    if (c == 0xC2 && i + 1 < in.size() && (unsigned char)in[i + 1] == 0xAD) { ++i; continue; }  // soft hyphen
    if (std::isspace(c)) {
      if (!lastSpace) out.push_back(' ');
      lastSpace = true;
    } else {
      out.push_back((char)c);
      lastSpace = false;
    }
  }
  while (!out.empty() && out.back() == ' ') out.pop_back();
  return out;
}

// ---------------------------------------------------------------- running header/footer/watermark
void stripHeadersFooters(std::vector<PageRec>& pages) {
  const int n = (int)pages.size();
  struct Band { std::string sig; bool top; float ny; };
  std::vector<std::vector<Band>> bands(n);
  for (int p = 0; p < n; ++p) {
    const float H = std::max(pages[p].height, 1.f);
    for (auto& L : pages[p].lines) {
      const float cy = L.box.cy();
      L.bandTop = cy < 0.08f * H;
      L.bandBottom = cy > 0.92f * H;
      if ((L.bandTop || L.bandBottom) && L.wordCount <= 30) bands[p].push_back({sigOf(L.text), L.bandTop, cy / H});
    }
  }
  for (int p = 0; p < n; ++p) {
    const float H = std::max(pages[p].height, 1.f);
    for (auto& L : pages[p].lines) {
      if (!(L.bandTop || L.bandBottom)) continue;
      bool strip = looksLikePageNumber(L.text);
      if (!strip && L.wordCount <= 30) {
        const std::string sig = sigOf(L.text);
        const float ny = L.box.cy() / H;
        if (!sig.empty()) {
          for (int q = std::max(0, p - 2); q <= std::min(n - 1, p + 2) && !strip; ++q) {
            if (q == p) continue;
            for (const auto& b : bands[q]) {
              if (b.top == L.bandTop && b.sig == sig && std::fabs(b.ny - ny) < 0.03f) { strip = true; break; }
            }
          }
        }
      }
      if (strip) { L.stripped = true; L.isHeaderFooter = true; }
    }
  }
}

void stripWatermarks(std::vector<PageRec>& pages) {
  const size_t n = pages.size();
  if (n < 4) return;
  struct Occ { float nx, ny; };
  std::unordered_map<std::string, std::vector<Occ>> occ;
  for (const auto& P : pages) {
    const float W = std::max(P.width, 1.f), H = std::max(P.height, 1.f);
    for (const auto& L : P.lines) {
      if (L.stripped || L.wordCount > 8 || L.text.size() < 3) continue;
      const std::string sig = sigOf(L.text);
      if (sig.size() >= 3) occ[sig].push_back({L.box.cx() / W, L.box.cy() / H});
    }
  }
  const size_t need = std::max<size_t>(3, n / 2);
  std::unordered_map<std::string, Occ> wm;
  for (auto& kv : occ) {
    if (kv.second.size() < need) continue;
    std::vector<float> xs, ys;
    for (auto& o : kv.second) { xs.push_back(o.nx); ys.push_back(o.ny); }
    std::sort(xs.begin(), xs.end());
    std::sort(ys.begin(), ys.end());
    const Occ med{xs[xs.size() / 2], ys[ys.size() / 2]};
    size_t match = 0;
    for (auto& o : kv.second) if (std::fabs(o.nx - med.nx) < 0.03f && std::fabs(o.ny - med.ny) < 0.03f) ++match;
    if (match >= need) wm[kv.first] = med;
  }
  if (wm.empty()) return;
  for (auto& P : pages) {
    const float W = std::max(P.width, 1.f), H = std::max(P.height, 1.f);
    for (auto& L : P.lines) {
      if (L.stripped || L.wordCount > 8) continue;
      const auto it = wm.find(sigOf(L.text));
      if (it == wm.end()) continue;
      if (std::fabs(L.box.cx() / W - it->second.nx) < 0.03f && std::fabs(L.box.cy() / H - it->second.ny) < 0.03f)
        L.stripped = true;  // watermark: dropped, never emitted
    }
  }
}

// ---------------------------------------------------------------- classification
std::string headingKey(const std::string& text) {
  static const std::regex lead(
      "^(?:(?:bab|chapter|section|bagian)\\s+(?:[ivx]+|\\d+)\\s*[.:\\-]?\\s*|(?:\\d{1,2}(?:\\.\\d{1,2}){0,3}\\.?|[ivx]{1,6}\\.)\\s+)");
  std::string s = lowerAscii(asciiFold(trim(text)));
  s = std::regex_replace(s, lead, "");
  while (!s.empty() && !std::isalnum((unsigned char)s.back()) && (unsigned char)s.back() < 0x80) s.pop_back();
  while (!s.empty() && !std::isalnum((unsigned char)s.front()) && (unsigned char)s.front() < 0x80) s.erase(0, 1);
  return s;
}

bool isKnownSection(const std::string& k) {
  static const std::unordered_set<std::string> S = {
      "abstract", "abstrak", "introduction", "pendahuluan", "background", "related work", "literature review",
      "tinjauan pustaka", "methods", "method", "methodology", "materials and methods", "metode",
      "metode penelitian", "results", "results and discussion", "hasil", "hasil dan pembahasan",
      "discussion", "pembahasan", "conclusion", "conclusions", "kesimpulan", "conclusion and future work",
      "acknowledgments", "acknowledgements", "acknowledgment", "ucapan terima kasih", "references",
      "reference", "bibliography", "daftar pustaka", "referensi", "appendix", "appendices", "lampiran",
      "limitations", "future work", "literature cited", "works cited", "rujukan", "daftar referensi"};
  return S.count(k) > 0;
}

bool isRefHeading(const std::string& k) {
  static const std::unordered_set<std::string> S = {"references", "reference", "bibliography", "daftar pustaka",
                                                    "referensi", "literature cited", "works cited", "rujukan",
                                                    "daftar referensi"};
  return S.count(k) > 0;
}

bool isRefTerminator(const std::string& k) {
  static const char* P[] = {"appendix", "appendices", "lampiran", "supplementary", "about the author",
                            "author biograph", "biodata", "riwayat hidup", "acknowledg", "ucapan terima kasih"};
  for (const char* p : P) if (startsWith(k, p)) return true;
  return false;
}

bool isNumberedHeading(const std::string& text) {
  static const std::regex re(
      "^(?:(?:\\d{1,2}(?:\\.\\d{1,2}){0,3}\\.?)|(?:[IVX]{1,6}\\.)|(?:(?:BAB|Bab|Chapter|CHAPTER|Section|SECTION)\\s+(?:[IVX]+|\\d+)))\\s+[A-Z].*$");
  return std::regex_match(trim(asciiFold(text)), re);
}

bool isCaptionStart(const std::string& text) {
  static const std::regex re(
      "^(?:figure|fig|table|tabel|gambar|chart|scheme|plate|algorithm|listing|diagram|grafik)\\.?\\s*(?:\\d+|[ivxlc]+|[a-z]\\d+)",
      std::regex::icase | std::regex::ECMAScript);
  const std::string t = trim(asciiFold(text));
  std::smatch m;
  if (!std::regex_search(t, m, re)) return false;
  const std::string rest = t.substr((size_t)m.length(0));
  if (rest.empty()) return true;
  const char c = rest[0];
  if (c == '.' || c == ':' || c == '-') return true;
  if (c == ' ') {
    size_t i = 0;
    while (i < rest.size() && rest[i] == ' ') ++i;
    if (i < rest.size()) {
      if (rest[i] == '-' || rest[i] == '(') return true;
      if (rest[i] >= 'A' && rest[i] <= 'Z') return true;
    }
  }
  return false;
}

bool startsWithRefMarker(const std::string& text) {
  static const std::regex re("^(?:\\[\\d{1,3}\\]|\\(?\\d{1,3}[.)]\\s+[A-Z])");
  return std::regex_search(trim(text), re);
}

bool containsYear(const std::string& t) {
  static const std::regex re("(?:19|20)\\d{2}");
  return std::regex_search(t, re);
}

enum class Kind { Heading, Caption, Normal };

Kind classify(const LineRec& L, const PageRec& P, bool inRefs, bool prevMidSentence) {
  const std::string t = trim(L.text);
  if (t.empty()) return Kind::Normal;
  if (!prevMidSentence && isCaptionStart(t)) return Kind::Caption;
  const float ratio = P.ocr ? 1.30f : 1.18f;
  if (P.bodySize > 0 && L.size >= ratio * P.bodySize && L.wordCount <= 24 && t.size() <= 220) return Kind::Heading;
  const std::string key = headingKey(t);
  if (L.wordCount <= 6 && isKnownSection(key)) return Kind::Heading;
  const float regionW = L.regionRight - L.regionLeft;
  const bool shortLine = regionW <= 0 || L.box.w() < 0.9f * regionW;
  if (!inRefs && shortLine && L.wordCount <= 14 && t.back() != '.' && isNumberedHeading(t)) return Kind::Heading;
  if (!inRefs && shortLine && L.wordCount <= 10) {
    int letters = 0, upper = 0;
    for (unsigned char ch : t) if (std::isalpha(ch)) { ++letters; if (std::isupper(ch)) ++upper; }
    if (letters >= 4 && upper == letters) return Kind::Heading;
  }
  return Kind::Normal;
}

struct Builder {
  bool active = false;
  BlockType type = BlockType::BODY;
  int page = 0, column = 0, region = -1;
  std::vector<std::string> lines;
  double confSum = 0, confW = 0;
  float lastY1 = 0, lastX0 = 0, lastX1 = 0, size = 0;
  std::string lastText;
};

bool startsNewParagraph(const Builder& cur, const LineRec& L, const PageRec& P, bool refs) {
  const float size = std::max(L.size, 1.f);
  const float gap = L.box.y0 - cur.lastY1;
  const float typ = std::max(0.f, P.typicalGap);
  if (gap > typ + 0.35f * size && gap > 1.5f * typ) return true;
  if (refs) {
    if (startsWithRefMarker(L.text)) return true;
    if (cur.lastX0 - L.box.x0 > 0.8f * size) return true;  // hanging-indent entry start
  } else {
    if (L.box.x0 - L.regionLeft > 0.8f * size && cur.lastX0 - L.regionLeft <= 0.8f * size) return true;  // first-line indent
  }
  if (cur.lastX1 < L.regionRight - 4.0f * size && endsSentence(cur.lastText) && startsUpper(L.text)) return true;
  return false;
}

}  // namespace

std::vector<BlockOut> DocumentProcessor::build(std::vector<PageRec>& pages, const PostConfig& cfg) {
  stripHeadersFooters(pages);
  stripWatermarks(pages);

  std::vector<BlockOut> out;
  bool inRefs = false;

  for (auto& P : pages) {
    if (P.lines.empty()) continue;
    Builder cur;

    auto emit = [&](Builder& b) {
      if (!b.active) return;
      const std::string text = finalizeText(joinLines(b.lines));
      if (!text.empty()) {
        BlockOut o;
        o.page = b.page;
        o.column = b.column;
        o.type = b.type;
        o.text = text;
        o.conf = b.confW > 0 ? (float)std::min(1.0, std::max(0.0, b.confSum / b.confW)) : 1.f;
        out.push_back(std::move(o));
      }
      b = Builder();
    };
    auto emitHF = [&](bool top) {
      for (const auto& L : P.lines) {
        if (!(L.stripped && L.isHeaderFooter) || (top ? !L.bandTop : !L.bandBottom)) continue;
        const std::string text = finalizeText(L.text);
        if (text.empty()) continue;
        BlockOut o;
        o.page = P.pageNumber;
        o.column = 0;
        o.type = BlockType::HEADER_FOOTER;
        o.text = text;
        o.conf = L.conf;
        out.push_back(std::move(o));
      }
    };

    if (cfg.includeHeaderFooter) emitHF(true);

    for (const auto& L : P.lines) {
      if (L.stripped) continue;
      const bool prevMid = cur.active && cur.region == L.region && !endsSentence(cur.lastText);
      const Kind kind = classify(L, P, inRefs, prevMid);
      if (kind == Kind::Heading) {
        const std::string key = headingKey(L.text);
        if (isRefHeading(key)) inRefs = true;
        else if (inRefs && isRefTerminator(key)) inRefs = false;
      }

      BlockType type = BlockType::BODY;
      bool startNew = !cur.active || cur.region != L.region || cur.column != L.column;
      const float sz = std::max(L.size, 1.f);
      const float gap = cur.active ? L.box.y0 - cur.lastY1 : 0.f;

      if (kind == Kind::Heading) {
        type = BlockType::HEADING;
        if (!startNew) {
          startNew = !(cur.type == BlockType::HEADING && std::fabs(L.size - cur.size) <= 0.12f * sz &&
                       gap < 0.9f * sz && !isNumberedHeading(L.text));
        }
      } else if (kind == Kind::Caption) {
        type = BlockType::CAPTION;
        startNew = true;
      } else {
        type = inRefs ? BlockType::REFERENCE : BlockType::BODY;
        if (!startNew) {
          if (cur.type == BlockType::CAPTION) {
            startNew = !(gap < 0.6f * sz + std::max(0.f, P.typicalGap) && std::fabs(L.size - cur.size) <= 0.15f * sz);
            if (!startNew) type = BlockType::CAPTION;
          } else if (cur.type == BlockType::HEADING) {
            startNew = true;
          } else if (cur.type != type) {
            startNew = true;
          } else {
            startNew = startsNewParagraph(cur, L, P, inRefs);
          }
        } else if (type == BlockType::BODY && startsWithRefMarker(L.text) && containsYear(L.text)) {
          type = BlockType::REFERENCE;
        }
      }

      if (startNew) {
        emit(cur);
        cur.active = true;
        cur.type = type;
        cur.page = P.pageNumber;
        cur.column = L.column;
        cur.region = L.region;
      }
      cur.lines.push_back(trim(L.text));
      cur.confSum += (double)L.conf * (double)L.text.size();
      cur.confW += (double)L.text.size();
      cur.lastY1 = L.box.y1;
      cur.lastX0 = L.box.x0;
      cur.lastX1 = L.box.x1;
      cur.size = L.size;
      cur.lastText = L.text;
    }
    emit(cur);

    if (cfg.includeHeaderFooter) emitHF(false);
  }

  // Cross-block hyphen continuation (column break / page break).
  for (size_t i = 0; i + 1 < out.size(); ++i) {
    if (out[i].type == BlockType::BODY && out[i + 1].type == BlockType::BODY) {
      joinAcrossBlocks(out[i].text, out[i + 1].text);
    }
  }
  out.erase(std::remove_if(out.begin(), out.end(), [](const BlockOut& b) { return trim(b.text).empty(); }),
            out.end());
  return out;
}

}  // namespace jc

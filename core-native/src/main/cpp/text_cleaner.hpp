#pragma once
#include <string>

namespace jurnalcore {

// Normalises PDF-extracted UTF-8 text: joins hyphenated line breaks, merges wrapped lines
// into paragraphs, drops lone page numbers and soft hyphens, collapses whitespace.
std::string clean_transcript(const std::string& input);

} // namespace jurnalcore

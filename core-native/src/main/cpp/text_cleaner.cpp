#include "text_cleaner.hpp"
#include <cctype>

namespace jurnalcore {
namespace {

std::string trim_spaces(const std::string& s) {
    size_t b = 0;
    size_t e = s.size();
    while (b < e && s[b] == ' ') ++b;
    while (e > b && s[e - 1] == ' ') --e;
    return s.substr(b, e - b);
}

std::string collapse_spaces(const std::string& s) {
    std::string out;
    out.reserve(s.size());
    bool previous_space = false;
    for (char c : s) {
        if (c == ' ') {
            if (!previous_space) out.push_back(c);
            previous_space = true;
        } else {
            out.push_back(c);
            previous_space = false;
        }
    }
    return out;
}

bool digits_only(const std::string& s) {
    if (s.empty()) return false;
    for (char c : s) {
        if (!std::isdigit(static_cast<unsigned char>(c))) return false;
    }
    return true;
}

bool ends_with_paragraph_break(const std::string& s) {
    return s.size() >= 2 && s[s.size() - 1] == '\n' && s[s.size() - 2] == '\n';
}

bool ends_with_letter_hyphen(const std::string& s) {
    return s.size() >= 2 && s.back() == '-' && std::isalpha(static_cast<unsigned char>(s[s.size() - 2]));
}

} // namespace

std::string clean_transcript(const std::string& input) {
    std::string norm;
    norm.reserve(input.size());
    for (size_t i = 0; i < input.size(); ++i) {
        const unsigned char c = static_cast<unsigned char>(input[i]);
        if (c == '\r') {
            if (i + 1 < input.size() && input[i + 1] == '\n') continue;
            norm.push_back('\n');
        } else if (c == '\f') {
            norm.push_back('\n');
        } else if (c == '\t' || c == '\v') {
            norm.push_back(' ');
        } else if (c == 0) {
            continue;
        } else if (c == 0xC2 && i + 1 < input.size() && static_cast<unsigned char>(input[i + 1]) == 0xAD) {
            ++i; // soft hyphen
        } else {
            norm.push_back(static_cast<char>(c));
        }
    }

    std::string out;
    out.reserve(norm.size());
    size_t pos = 0;
    while (pos <= norm.size()) {
        const size_t nl = norm.find('\n', pos);
        const std::string raw = norm.substr(pos, nl == std::string::npos ? std::string::npos : nl - pos);
        pos = (nl == std::string::npos) ? norm.size() + 1 : nl + 1;
        const std::string line = collapse_spaces(trim_spaces(raw));
        if (line.empty()) {
            if (!out.empty() && !ends_with_paragraph_break(out)) out += "\n\n";
            continue;
        }
        if (line.size() <= 4 && digits_only(line)) continue; // lone page number
        if (out.empty() || ends_with_paragraph_break(out)) {
            out += line;
        } else if (ends_with_letter_hyphen(out) && std::islower(static_cast<unsigned char>(line[0]))) {
            out.pop_back();
            out += line;
        } else {
            out += ' ';
            out += line;
        }
    }
    while (!out.empty() && (out.back() == '\n' || out.back() == ' ')) out.pop_back();
    return out;
}

} // namespace jurnalcore

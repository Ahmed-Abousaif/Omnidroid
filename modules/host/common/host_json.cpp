#include "host_json.h"

#include <string>

#include <cctype>
#include <cstdio>
#include <cstdlib>

namespace omnidroid::host {

std::string json_quote(const std::string &value) {
    std::string out = "\"";
    for (const unsigned char c : value) {
        switch (c) {
        case '"': out += "\\\""; break;
        case '\\': out += "\\\\"; break;
        case '\n': out += "\\n"; break;
        case '\r': out += "\\r"; break;
        case '\t': out += "\\t"; break;
        default:
            if (c < 0x20) {
                char escaped[8];
                std::snprintf(escaped, sizeof(escaped), "\\u%04x", c);
                out += escaped;
            } else {
                out.push_back(static_cast<char>(c));
            }
        }
    }
    return out + "\"";
}

namespace {
std::string trim(const std::string &value) {
    size_t begin = 0, end = value.size();
    while (begin < end && std::isspace(static_cast<unsigned char>(value[begin])))
        ++begin;
    while (end > begin && std::isspace(static_cast<unsigned char>(value[end - 1])))
        --end;
    return value.substr(begin, end - begin);
}

/* Returns the end of the JSON value starting at position (string, number,
 * literal, array or object), or npos for malformed input. */
size_t value_end(const std::string &text, size_t position) {
    if (position >= text.size())
        return std::string::npos;
    if (text[position] == '"') {
        for (size_t i = position + 1; i < text.size(); ++i) {
            if (text[i] == '\\')
                ++i;
            else if (text[i] == '"')
                return i + 1;
        }
        return std::string::npos;
    }
    if (text[position] == '{' || text[position] == '[') {
        int depth = 0;
        for (size_t i = position; i < text.size(); ++i) {
            if (text[i] == '"') {
                i = value_end(text, i);
                if (i == std::string::npos)
                    return i;
                --i;
            } else if (text[i] == '{' || text[i] == '[') {
                ++depth;
            } else if ((text[i] == '}' || text[i] == ']') && --depth == 0) {
                return i + 1;
            }
        }
        return std::string::npos;
    }
    size_t i = position;
    while (i < text.size() && text[i] != ',' && text[i] != '}' && text[i] != ']')
        ++i;
    return i;
}
} // namespace

bool json_bool(const std::string &json, bool fallback) {
    const auto value = trim(json);
    if (value == "true" || value == "1")
        return true;
    if (value == "false" || value == "0")
        return false;
    return fallback;
}

double json_number(const std::string &json, double fallback) {
    const auto value = trim(json);
    if (value.empty())
        return fallback;
    char *end = nullptr;
    const double number = std::strtod(value.c_str(), &end);
    return end && *end == 0 ? number : fallback;
}

std::string json_string(const std::string &json) {
    const auto value = trim(json);
    if (value.size() < 2 || value.front() != '"' || value.back() != '"')
        return value;
    std::string out;
    for (size_t i = 1; i + 1 < value.size(); ++i) {
        char c = value[i];
        if (c != '\\' || i + 2 >= value.size()) {
            out.push_back(c);
            continue;
        }
        c = value[++i];
        switch (c) {
        case 'n': out.push_back('\n'); break;
        case 'r': out.push_back('\r'); break;
        case 't': out.push_back('\t'); break;
        case 'u':
            if (i + 4 < value.size()) {
                const unsigned code = std::strtoul(value.substr(i + 1, 4).c_str(), nullptr, 16);
                i += 4;
                if (code < 0x80) {
                    out.push_back(static_cast<char>(code));
                } else if (code < 0x800) {
                    out.push_back(static_cast<char>(0xc0 | (code >> 6)));
                    out.push_back(static_cast<char>(0x80 | (code & 0x3f)));
                } else {
                    out.push_back(static_cast<char>(0xe0 | (code >> 12)));
                    out.push_back(static_cast<char>(0x80 | ((code >> 6) & 0x3f)));
                    out.push_back(static_cast<char>(0x80 | (code & 0x3f)));
                }
            }
            break;
        default: out.push_back(c);
        }
    }
    return out;
}

std::string json_member(const std::string &object, const std::string &name) {
    const std::string key = json_quote(name);
    size_t position = 0;
    while ((position = object.find(key, position)) != std::string::npos) {
        size_t colon = position + key.size();
        while (colon < object.size() && std::isspace(static_cast<unsigned char>(object[colon])))
            ++colon;
        if (colon < object.size() && object[colon] == ':') {
            size_t start = colon + 1;
            while (start < object.size() && std::isspace(static_cast<unsigned char>(object[start])))
                ++start;
            const size_t end = value_end(object, start);
            return end == std::string::npos ? std::string{} : object.substr(start, end - start);
        }
        position += key.size();
    }
    return {};
}

} // namespace omnidroid::host

// Omnidroid replacement for Eden's common/fs/fs_android.cpp. content:// documents are
// opened and inspected through the host's storage callbacks instead of Java methods.
// Like the file it replaces, this is an implementation unit of Eden's common.fs module.
module;

#include <cctype>
#include <cstdint>
#include <cstdio>
#include <string>
#include <utility>

#include <jni.h>

#include "session.h"

module common.fs;

import :android;

namespace Common::FS::Android {
namespace {

const char *mode_string(OpenMode mode) {
    switch (mode) {
    case OpenMode::Read: return "r";
    case OpenMode::Write: return "w";
    case OpenMode::ReadWrite: return "rw";
    case OpenMode::WriteAppend: return "wa";
    case OpenMode::WriteTruncate: return "wt";
    case OpenMode::ReadWriteAppend: return "rwa";
    case OpenMode::ReadWriteTruncate: return "rwt";
    default: return "r";
    }
}

bool stat(const std::string &path, omni_host_file_info &info) {
    const auto &host = omnidroid::eden::callbacks;
    return host.stat_file && host.stat_file(host.userdata, path.c_str(), &info) != 0;
}

std::string decode(const std::string &value) {
    std::string out;
    for (size_t i = 0; i < value.size(); ++i) {
        if (value[i] == '%' && i + 2 < value.size() && std::isxdigit(static_cast<unsigned char>(value[i + 1]))
            && std::isxdigit(static_cast<unsigned char>(value[i + 2]))) {
            out.push_back(static_cast<char>(std::stoi(value.substr(i + 1, 2), nullptr, 16)));
            i += 2;
        } else {
            out.push_back(value[i]);
        }
    }
    return out;
}

std::string encode(const std::string &value) {
    std::string out;
    for (const unsigned char c : value) {
        if (std::isalnum(c) || c == '-' || c == '_' || c == '.' || c == '~') {
            out.push_back(static_cast<char>(c));
        } else {
            char escaped[4];
            std::snprintf(escaped, sizeof(escaped), "%%%02X", c);
            out += escaped;
        }
    }
    return out;
}

/* ".../document/<encoded document id>" -> (prefix, decoded document id). */
std::pair<std::string, std::string> split_document(const std::string &uri) {
    const auto slash = uri.rfind('/');
    if (slash == std::string::npos)
        return { "", decode(uri) };
    return { uri.substr(0, slash + 1), decode(uri.substr(slash + 1)) };
}

} // namespace

void RegisterCallbacks(JNIEnv *, jclass) {}
void UnRegisterCallbacks() {}

bool IsContentUri(const std::string &path) {
    return path.starts_with("content://");
}

int OpenContentUri(const std::string &filepath, OpenMode openmode) {
    const auto &host = omnidroid::eden::callbacks;
    if (!host.open_file)
        return -1;
    const bool create = openmode != OpenMode::Read && openmode != OpenMode::Never;
    return host.open_file(host.userdata, filepath.c_str(), mode_string(openmode), create ? 1 : 0);
}

std::uint64_t GetSize(const std::string &filepath) {
    omni_host_file_info info{};
    return stat(filepath, info) ? info.size : 0;
}

bool IsDirectory(const std::string &filepath) {
    omni_host_file_info info{};
    return stat(filepath, info) && info.directory;
}

bool Exists(const std::string &filepath) {
    omni_host_file_info info{};
    return stat(filepath, info);
}

std::string GetParentDirectory(const std::string &filepath) {
    const auto [prefix, document] = split_document(filepath);
    const auto slash = document.rfind('/');
    if (slash == std::string::npos)
        return filepath;
    return prefix + encode(document.substr(0, slash));
}

std::string GetFilename(const std::string &filepath) {
    const auto [prefix, document] = split_document(filepath);
    const auto slash = document.find_last_of("/:");
    return slash == std::string::npos ? document : document.substr(slash + 1);
}

} // namespace Common::FS::Android

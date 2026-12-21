#include "runtime.h"

#include <util/log.h>

#include <miniz.h>

#include <fstream>
#include <stdexcept>
#include <string>

/* Produced at build time by pack_assets.py and embedded with .incbin (assets.S):
 * Vita3K's data/, shaders-builtin/ and icons/ directories, which the upstream
 * Android app reads from APK assets through SDL. */
extern "C" const unsigned char omnidroid_vita_assets[];
extern "C" const unsigned char omnidroid_vita_assets_end[];
extern "C" const char omnidroid_vita_assets_id[];

namespace omnidroid::vita {

fs::path prepare_static_assets(const fs::path &data_path) {
    const fs::path root = data_path / "assets";
    const fs::path stamp = root / ".omnidroid-assets";
    {
        fs::ifstream current(stamp);
        std::string id;
        if (current && std::getline(current, id) && id == omnidroid_vita_assets_id)
            return root;
    }
    boost::system::error_code error;
    fs::remove_all(root, error);
    fs::create_directories(root);

    mz_zip_archive zip{};
    const size_t size = static_cast<size_t>(omnidroid_vita_assets_end - omnidroid_vita_assets);
    if (!mz_zip_reader_init_mem(&zip, omnidroid_vita_assets, size, 0))
        throw std::runtime_error("The engine's bundled assets are damaged.");
    const mz_uint count = mz_zip_reader_get_num_files(&zip);
    for (mz_uint i = 0; i < count; ++i) {
        mz_zip_archive_file_stat entry{};
        if (!mz_zip_reader_file_stat(&zip, i, &entry))
            continue;
        const std::string name = entry.m_filename;
        if (name.empty() || name.front() == '/' || name.find("..") != std::string::npos)
            continue;
        const fs::path target = root / name;
        if (mz_zip_reader_is_file_a_directory(&zip, i)) {
            fs::create_directories(target);
            continue;
        }
        fs::create_directories(target.parent_path());
        if (!mz_zip_reader_extract_to_file(&zip, i, target.string().c_str(), 0)) {
            mz_zip_reader_end(&zip);
            throw std::runtime_error("Could not extract the engine's assets.");
        }
    }
    mz_zip_reader_end(&zip);
    fs::ofstream(stamp) << omnidroid_vita_assets_id << '\n';
    return root;
}

} // namespace omnidroid::vita

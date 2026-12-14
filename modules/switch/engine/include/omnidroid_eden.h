#ifndef OMNIDROID_EDEN_H
#define OMNIDROID_EDEN_H

/* Eden (Nintendo Switch) on Omnidroid's shared host contract (omnidroid_host.h). */
#include "omnidroid_host.h"

#ifdef __cplusplus
extern "C" {
#endif

/* install() kinds. */
typedef enum omni_eden_install_kind {
    OMNI_EDEN_RELOAD_KEYS = 0, /* prod.keys/title.keys were copied into keys/; reload them */
    OMNI_EDEN_RELOAD_SYSTEM = 1, /* firmware NCAs changed under nand/; rebuild the filesystem */
    OMNI_EDEN_INSTALL_NSP = 2 /* path: an NSP/XCI to install into the emulated NAND */
} omni_eden_install_kind;

/* boot() takes a game path: a file path or a content:// URI.
 *
 * Host-only settings accepted by setting():
 *   "host.docked"     true (docked, Pro Controller on player 1) or false (handheld)
 *   "host.gpu-driver" {"hookDir","driverDir","driverName","redirectDir"}; before boot
 *   "host.content"    ["path", ...] update and DLC files offered to the next boot
 * Every other key is an Eden setting label ("resolution_setup", "use_docked_mode", ...),
 * with the value as Eden's own string form (JSON strings are unquoted).
 * settings() also answers "firmware" ({"present":bool,"version":"..."}),
 * "save-roots" ({"legacy","account"} save directories of the default profile) and "patches:<path>" (JSON list). */

const omni_host_api *omni_eden_get_api(uint32_t version);

#ifdef __cplusplus
}
#endif
#endif

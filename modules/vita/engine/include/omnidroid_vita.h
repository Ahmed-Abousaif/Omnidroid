#ifndef OMNIDROID_VITA_H
#define OMNIDROID_VITA_H

/* Vita3K engine on Omnidroid's shared host contract (omnidroid_host.h). */
#include "omnidroid_host.h"

#ifdef __cplusplus
extern "C" {
#endif

/* install() kinds. Sources are read from fd when it is >= 0, otherwise from path. */
typedef enum omni_vita_install_kind {
    OMNI_VITA_INSTALL_FIRMWARE = 0, /* PSVUPDAT.PUP or the PSP2UPDAT.PUP font package */
    OMNI_VITA_INSTALL_PKG = 1, /* argument: zRIF string, or empty to use a work.bin path in argument */
    OMNI_VITA_INSTALL_ARCHIVE = 2, /* .vpk / .zip */
    OMNI_VITA_INSTALL_FOLDER = 3, /* dumped folder with sce_sys/param.sfo; path only */
    OMNI_VITA_INSTALL_LICENSE = 4 /* .rif / work.bin; argument: content ID */
} omni_vita_install_kind;

/* boot() targets an installed title ID (e.g. "PCSE00000"). */

/* Host-only settings accepted by setting():
 *   "host.battery"          {"percent":0-100,"seconds":-1,"charging":bool,"present":bool}
 *   "host.touch-mode"       0 front, 1 back, 2 front+back, 3 tilt
 *   "host.display-rotation" 0..3 (Surface.ROTATION_*)
 *   "host.sensors"          true when the host will deliver accelerometer/gyroscope samples
 * Every other key is a Vita3K config key ("resolution-multiplier", "v-sync", ...).
 * settings() also answers "firmware" ({"main":bool,"font":bool,"preinstalled":bool})
 * and "apps" ([{"titleId","title","category","version"}]). */

const omni_host_api *omni_vita_get_api(uint32_t version);

#ifdef __cplusplus
}
#endif
#endif

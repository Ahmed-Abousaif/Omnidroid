#ifndef OMNIDROID_HOST_H
#define OMNIDROID_HOST_H

/* Omnidroid's shared native host contract for standalone console engines.
 * No STL objects, JVM package names or frontend UI types cross this boundary.
 * Strings are UTF-8; callbacks must copy their arguments before returning.
 * File descriptors remain owned by the caller unless stated otherwise. */
#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

#define OMNI_HOST_ABI_VERSION 1u
#define OMNI_HOST_PROFILE "omnidroid-engine-only"

typedef enum omni_host_result {
    OMNI_HOST_OK = 0,
    OMNI_HOST_INVALID_ARGUMENT = 1,
    OMNI_HOST_BUSY = 2,
    OMNI_HOST_NOT_FOUND = 3,
    OMNI_HOST_INCOMPATIBLE = 4,
    OMNI_HOST_FAILED = 5
} omni_host_result;

/* Guest-system dialogs only, never emulator menus or settings. */
typedef enum omni_host_dialog_kind {
    OMNI_HOST_MESSAGE = 1,
    OMNI_HOST_KEYBOARD = 2,
    OMNI_HOST_SAVEDATA = 3,
    OMNI_HOST_DIALOG_UPDATE = 4,
    OMNI_HOST_DIALOG_CLOSE = 5
} omni_host_dialog_kind;

/* Session states reported by state(). */
typedef enum omni_host_state {
    OMNI_HOST_STOPPED = 0,
    OMNI_HOST_STARTING = 1,
    OMNI_HOST_RUNNING = 3,
    OMNI_HOST_PAUSED = 4
} omni_host_state;

/* Bit positions follow com.omnidroid.lib.backend.NormalizedKey. Face buttons use
 * RetroPad positions: A right, B bottom, X top, Y left. */
enum omni_host_button {
    OMNI_HOST_BUTTON_A = 1u << 0,
    OMNI_HOST_BUTTON_B = 1u << 1,
    OMNI_HOST_BUTTON_X = 1u << 2,
    OMNI_HOST_BUTTON_Y = 1u << 3,
    OMNI_HOST_BUTTON_L1 = 1u << 4,
    OMNI_HOST_BUTTON_R1 = 1u << 5,
    OMNI_HOST_BUTTON_L2 = 1u << 6,
    OMNI_HOST_BUTTON_R2 = 1u << 7,
    OMNI_HOST_BUTTON_START = 1u << 8,
    OMNI_HOST_BUTTON_SELECT = 1u << 9,
    OMNI_HOST_BUTTON_L3 = 1u << 10,
    OMNI_HOST_BUTTON_R3 = 1u << 11,
    OMNI_HOST_BUTTON_UP = 1u << 12,
    OMNI_HOST_BUTTON_DOWN = 1u << 13,
    OMNI_HOST_BUTTON_LEFT = 1u << 14,
    OMNI_HOST_BUTTON_RIGHT = 1u << 15,
    OMNI_HOST_BUTTON_HOME = 1u << 16,
    OMNI_HOST_BUTTON_CAPTURE = 1u << 17
};

typedef struct omni_host_pad {
    uint32_t buttons; /* omni_host_button bits */
    int16_t lx, ly, rx, ry; /* -32768..32767, +y is down */
    uint8_t l2, r2; /* 0..255 */
    uint16_t reserved;
} omni_host_pad;

typedef enum omni_host_touch_action {
    OMNI_HOST_TOUCH_DOWN = 0,
    OMNI_HOST_TOUCH_MOVE = 1,
    OMNI_HOST_TOUCH_UP = 2,
    OMNI_HOST_TOUCH_CANCEL = 3
} omni_host_touch_action;

typedef enum omni_host_sensor_kind {
    OMNI_HOST_ACCELEROMETER = 1, /* m/s^2, device axes */
    OMNI_HOST_GYROSCOPE = 2 /* rad/s, device axes */
} omni_host_sensor_kind;

typedef struct omni_host_file_info {
    int32_t directory;
    uint64_t size;
    int64_t modified_seconds;
} omni_host_file_info;
typedef void (*omni_host_directory_entry)(void *sink, const char *name,
                                          const omni_host_file_info *info);

typedef struct omni_host_callbacks {
    uint32_t size;
    void *userdata;
    /* These can arrive on engine threads; the host dispatches UI work itself. */
    void (*log)(void *userdata, int32_t severity, const char *message);
    void (*progress)(void *userdata, uint64_t operation, int64_t value,
                     int64_t maximum, const char *message);
    void (*installation_finished)(void *userdata, uint64_t operation,
                                  omni_host_result result, const char *message);
    /* Durable facts the app may display, e.g. "firmware_version". */
    void (*property)(void *userdata, const char *key, const char *value);
    void (*dialog)(void *userdata, uint64_t token, omni_host_dialog_kind kind,
                   const char *json);
    /* Large is 0-255, small is 0-255. Motors run until the next change. */
    void (*rumble)(void *userdata, uint32_t port, uint8_t large, uint8_t small);
    /* Optional virtual-storage provider for SAF trees. Paths are relative to the
     * host's registered tree keys. open_file transfers ownership of its fd. */
    int32_t (*stat_file)(void *, const char *, omni_host_file_info *);
    int32_t (*list_directory)(void *, const char *, void *sink, omni_host_directory_entry);
    int32_t (*open_file)(void *, const char *, const char *mode, int32_t create);
    int32_t (*create_directory)(void *, const char *);
    int32_t (*remove_file)(void *, const char *);
    int32_t (*rename_file)(void *, const char *, const char *);
} omni_host_callbacks;

typedef struct omni_host_api {
    uint32_t size;
    uint32_t version;
    const char *profile; /* Exactly OMNI_HOST_PROFILE. */
    const char *engine; /* "vita3k", "eden", "armsx3". */
    omni_host_result (*initialize)(const char *data_path, const char *cache_path,
                                   const omni_host_callbacks *callbacks);
    omni_host_result (*boot)(const char *target);
    int32_t (*state)(void);
    omni_host_result (*pause)(void);
    omni_host_result (*resume)(void);
    omni_host_result (*stop)(void);
    /* Android ANativeWindow*, acquired by the engine before returning. NULL detaches. */
    void (*surface)(void *native_window, uint32_t width, uint32_t height);
    void (*display_rate)(double hz);
    void (*input)(uint32_t port, const omni_host_pad *pad);
    /* panel 0 is the main screen, 1 a secondary panel (Vita rear touch).
     * x and y are normalized to 0..1 within the panel. */
    void (*touch)(uint32_t panel, uint32_t pointer, omni_host_touch_action action,
                  float x, float y);
    void (*sensor)(omni_host_sensor_kind kind, float x, float y, float z,
                   uint64_t timestamp_ns);
    omni_host_result (*setting)(const char *key, const char *json_value);
    /* Returns the required size INCLUDING NUL; buffer may be NULL. */
    size_t (*settings)(const char *key, char *buffer, size_t capacity);
    /* Reads metadata as JSON {"titleId","title","version","category"} and writes
     * the icon as PNG to icon_path when non-empty. */
    size_t (*probe)(const char *path, const char *icon_path, char *buffer,
                    size_t capacity);
    /* kind is engine-defined. The fd may be -1 when path names the source. */
    omni_host_result (*install)(uint32_t kind, int32_t fd, const char *path,
                                const char *argument, uint64_t operation);
    /* status is the dialog-specific guest result; text is keyboard input. */
    omni_host_result (*dialog_result)(uint64_t token, int32_t status, const char *text);
    /* Optional: NULL when the engine has no snapshots. */
    omni_host_result (*save_slot)(uint32_t slot);
    omni_host_result (*load_slot)(uint32_t slot);
    /* Optional engine-specific table, versioned by the engine itself. */
    const void *extension;
} omni_host_api;

#ifdef __cplusplus
}
#endif
#endif

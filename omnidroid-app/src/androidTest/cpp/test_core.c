/*
 * A small libretro core for the instrumented tests. It needs no game: the first letter of the
 * content file picks what it shows. It has no code or data from any console or other core.
 *
 *   s  two screens of 256x192, one above the other
 *   w  the same screens side by side
 *   r  a new picture on every fourth run and a repeated frame on the others. The picture shows a
 *      counter from 0 to 15 as four columns, the highest bit first, white for 1 and dark for 0.
 *
 * The main screen is red on the left and green on the right, the touch screen blue and white.
 * A save state holds the pointer the core last read: x, y and pressed as 16-bit integers.
 *
 * With OpenGL it sends its pictures from memory, with Vulkan as images. To build and install it for
 * the tests, run from the repository root with the NDK's clang (use aarch64 for a phone):
 *
 *   clang --target=x86_64-linux-android26 -shared -fPIC -O1 -Wall -Wextra \
 *     -I omni-libretrodroid/src/main/cpp/libretro/libretro-common/include \
 *     -o test_core.so omnidroid-app/src/androidTest/cpp/test_core.c
 *   adb push test_core.so /data/local/tmp/test_core.so
 *   adb shell run-as com.omnidroid.debug mkdir -p files
 *   adb shell run-as com.omnidroid.debug cp /data/local/tmp/test_core.so files/test_core.so
 */
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>

#define VK_NO_PROTOTYPES
#include <libretro.h>
#include <libretro_vulkan.h>

#define SCREEN_WIDTH 256
#define SCREEN_HEIGHT 192
#define PIXELS (SCREEN_WIDTH * SCREEN_HEIGHT * 2)
#define COUNTER_VALUES 16
#define RUNS_PER_PICTURE 4
#define SAMPLE_RATE 48000
#define FRAMES_PER_SECOND 60

#define RED 0xffff0000u
#define GREEN 0xff00ff00u
#define BLUE 0xff0000ffu
#define WHITE 0xffffffffu
#define DARK 0xff202020u

static retro_environment_t environment;
static retro_video_refresh_t video;
static retro_audio_sample_batch_t audio;
static retro_input_poll_t poll_input;
static retro_input_state_t read_input;

static char mode;
static unsigned runs;
static int16_t pointer[3];
static uint32_t pixels[PIXELS];

static bool use_vulkan;
static struct retro_hw_render_callback render;
static const struct retro_hw_render_interface_vulkan *vulkan;
static unsigned picture_count;
static VkImage images[COUNTER_VALUES];
static VkDeviceMemory memories[COUNTER_VALUES];
static struct retro_vulkan_image pictures[COUNTER_VALUES];

static unsigned frame_width(void) { return mode == 'w' ? SCREEN_WIDTH * 2 : SCREEN_WIDTH; }
static unsigned frame_height(void) { return mode == 'w' ? SCREEN_HEIGHT : SCREEN_HEIGHT * 2; }

static uint32_t color_at(unsigned x, unsigned y, unsigned counter) {
    if (mode == 'r') return counter >> (3 - x * 4 / frame_width()) & 1 ? WHITE : DARK;
    const bool touch_screen = mode == 'w' ? x >= SCREEN_WIDTH : y >= SCREEN_HEIGHT;
    const bool right = x % SCREEN_WIDTH >= SCREEN_WIDTH / 2;
    if (touch_screen) return right ? WHITE : BLUE;
    return right ? GREEN : RED;
}

static void draw(uint32_t *target, unsigned counter) {
    for (unsigned y = 0; y < frame_height(); y++) {
        for (unsigned x = 0; x < frame_width(); x++) *target++ = color_at(x, y, counter);
    }
}

/* Vulkan: every picture is uploaded once, and then only shown. */

#define DEVICE_FUNCTION(name) PFN_##name name = (PFN_##name) vulkan->get_device_proc_addr(vulkan->device, #name)

static uint32_t memory_type(uint32_t allowed, VkMemoryPropertyFlags wanted) {
    PFN_vkGetPhysicalDeviceMemoryProperties get_properties =
        (PFN_vkGetPhysicalDeviceMemoryProperties) vulkan->get_instance_proc_addr(
            vulkan->instance, "vkGetPhysicalDeviceMemoryProperties");
    VkPhysicalDeviceMemoryProperties properties;
    get_properties(vulkan->gpu, &properties);
    for (uint32_t i = 0; i < properties.memoryTypeCount; i++) {
        if ((allowed >> i & 1) && (properties.memoryTypes[i].propertyFlags & wanted) == wanted) return i;
    }
    return 0;
}

static void change_layout(
    PFN_vkCmdPipelineBarrier barrier,
    VkCommandBuffer commands,
    VkImage image,
    VkImageLayout from,
    VkImageLayout to
) {
    const bool upload = to == VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
    const VkImageMemoryBarrier change = {
        .sType = VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER,
        .srcAccessMask = upload ? 0 : VK_ACCESS_TRANSFER_WRITE_BIT,
        .dstAccessMask = upload ? VK_ACCESS_TRANSFER_WRITE_BIT : VK_ACCESS_SHADER_READ_BIT,
        .oldLayout = from,
        .newLayout = to,
        .srcQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED,
        .dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED,
        .image = image,
        .subresourceRange = { VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1 },
    };
    barrier(
        commands,
        upload ? VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT : VK_PIPELINE_STAGE_TRANSFER_BIT,
        upload ? VK_PIPELINE_STAGE_TRANSFER_BIT : VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT,
        0, 0, NULL, 0, NULL, 1, &change);
}

static void create_picture(unsigned index) {
    DEVICE_FUNCTION(vkCreateImage);
    DEVICE_FUNCTION(vkGetImageMemoryRequirements);
    DEVICE_FUNCTION(vkAllocateMemory);
    DEVICE_FUNCTION(vkBindImageMemory);
    DEVICE_FUNCTION(vkCreateImageView);

    const VkImageCreateInfo image_info = {
        .sType = VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO,
        .imageType = VK_IMAGE_TYPE_2D,
        .format = VK_FORMAT_R8G8B8A8_UNORM,
        .extent = { frame_width(), frame_height(), 1 },
        .mipLevels = 1,
        .arrayLayers = 1,
        .samples = VK_SAMPLE_COUNT_1_BIT,
        .tiling = VK_IMAGE_TILING_OPTIMAL,
        .usage = VK_IMAGE_USAGE_SAMPLED_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT,
        .sharingMode = VK_SHARING_MODE_EXCLUSIVE,
        .initialLayout = VK_IMAGE_LAYOUT_UNDEFINED,
    };
    vkCreateImage(vulkan->device, &image_info, NULL, &images[index]);

    VkMemoryRequirements needed;
    vkGetImageMemoryRequirements(vulkan->device, images[index], &needed);
    const VkMemoryAllocateInfo memory_info = {
        .sType = VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO,
        .allocationSize = needed.size,
        .memoryTypeIndex = memory_type(needed.memoryTypeBits, VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT),
    };
    vkAllocateMemory(vulkan->device, &memory_info, NULL, &memories[index]);
    vkBindImageMemory(vulkan->device, images[index], memories[index], 0);

    struct retro_vulkan_image *picture = &pictures[index];
    memset(picture, 0, sizeof(*picture));
    picture->image_layout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
    picture->create_info = (VkImageViewCreateInfo) {
        .sType = VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO,
        .image = images[index],
        .viewType = VK_IMAGE_VIEW_TYPE_2D,
        .format = image_info.format,
        .components = {
            VK_COMPONENT_SWIZZLE_R, VK_COMPONENT_SWIZZLE_G, VK_COMPONENT_SWIZZLE_B, VK_COMPONENT_SWIZZLE_A,
        },
        .subresourceRange = { VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1 },
    };
    vkCreateImageView(vulkan->device, &picture->create_info, NULL, &picture->image_view);
}

/* Red and blue are the other way round in the Vulkan image. */
static uint32_t to_rgba(uint32_t color) {
    return (color & 0xff00ff00u) | (color >> 16 & 0xffu) | (color & 0xffu) << 16;
}

static void upload_pictures(void) {
    DEVICE_FUNCTION(vkCreateBuffer);
    DEVICE_FUNCTION(vkGetBufferMemoryRequirements);
    DEVICE_FUNCTION(vkAllocateMemory);
    DEVICE_FUNCTION(vkBindBufferMemory);
    DEVICE_FUNCTION(vkMapMemory);
    DEVICE_FUNCTION(vkUnmapMemory);
    DEVICE_FUNCTION(vkCreateCommandPool);
    DEVICE_FUNCTION(vkAllocateCommandBuffers);
    DEVICE_FUNCTION(vkBeginCommandBuffer);
    DEVICE_FUNCTION(vkCmdPipelineBarrier);
    DEVICE_FUNCTION(vkCmdCopyBufferToImage);
    DEVICE_FUNCTION(vkEndCommandBuffer);
    DEVICE_FUNCTION(vkQueueSubmit);
    DEVICE_FUNCTION(vkQueueWaitIdle);
    DEVICE_FUNCTION(vkDestroyCommandPool);
    DEVICE_FUNCTION(vkDestroyBuffer);
    DEVICE_FUNCTION(vkFreeMemory);

    const VkDeviceSize size = sizeof(pixels);
    const VkBufferCreateInfo buffer_info = {
        .sType = VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO,
        .size = size * picture_count,
        .usage = VK_BUFFER_USAGE_TRANSFER_SRC_BIT,
        .sharingMode = VK_SHARING_MODE_EXCLUSIVE,
    };
    VkBuffer buffer;
    vkCreateBuffer(vulkan->device, &buffer_info, NULL, &buffer);
    VkMemoryRequirements needed;
    vkGetBufferMemoryRequirements(vulkan->device, buffer, &needed);
    const VkMemoryAllocateInfo memory_info = {
        .sType = VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO,
        .allocationSize = needed.size,
        .memoryTypeIndex = memory_type(
            needed.memoryTypeBits,
            VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT),
    };
    VkDeviceMemory memory;
    vkAllocateMemory(vulkan->device, &memory_info, NULL, &memory);
    vkBindBufferMemory(vulkan->device, buffer, memory, 0);
    void *mapped;
    vkMapMemory(vulkan->device, memory, 0, VK_WHOLE_SIZE, 0, &mapped);

    const VkCommandPoolCreateInfo pool_info = {
        .sType = VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO,
        .queueFamilyIndex = vulkan->queue_index,
    };
    VkCommandPool pool;
    vkCreateCommandPool(vulkan->device, &pool_info, NULL, &pool);
    const VkCommandBufferAllocateInfo commands_info = {
        .sType = VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO,
        .commandPool = pool,
        .level = VK_COMMAND_BUFFER_LEVEL_PRIMARY,
        .commandBufferCount = 1,
    };
    VkCommandBuffer commands;
    vkAllocateCommandBuffers(vulkan->device, &commands_info, &commands);
    const VkCommandBufferBeginInfo begin = {
        .sType = VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO,
        .flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT,
    };
    vkBeginCommandBuffer(commands, &begin);
    for (unsigned i = 0; i < picture_count; i++) {
        draw(pixels, i);
        for (unsigned p = 0; p < PIXELS; p++) pixels[p] = to_rgba(pixels[p]);
        memcpy((char *) mapped + size * i, pixels, size);

        const VkBufferImageCopy region = {
            .bufferOffset = size * i,
            .imageSubresource = { VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1 },
            .imageExtent = { frame_width(), frame_height(), 1 },
        };
        const VkImageLayout uploading = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
        change_layout(vkCmdPipelineBarrier, commands, images[i], VK_IMAGE_LAYOUT_UNDEFINED, uploading);
        vkCmdCopyBufferToImage(commands, buffer, images[i], uploading, 1, &region);
        change_layout(
            vkCmdPipelineBarrier, commands, images[i], uploading, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
    }
    vkEndCommandBuffer(commands);
    const VkSubmitInfo submit = {
        .sType = VK_STRUCTURE_TYPE_SUBMIT_INFO,
        .commandBufferCount = 1,
        .pCommandBuffers = &commands,
    };
    vulkan->lock_queue(vulkan->handle);
    vkQueueSubmit(vulkan->queue, 1, &submit, VK_NULL_HANDLE);
    vkQueueWaitIdle(vulkan->queue);
    vulkan->unlock_queue(vulkan->handle);

    vkDestroyCommandPool(vulkan->device, pool, NULL);
    vkUnmapMemory(vulkan->device, memory);
    vkDestroyBuffer(vulkan->device, buffer, NULL);
    vkFreeMemory(vulkan->device, memory, NULL);
}

static void context_reset(void) {
    if (!environment(RETRO_ENVIRONMENT_GET_HW_RENDER_INTERFACE, (void *) &vulkan)) {
        vulkan = NULL;
        return;
    }
    picture_count = mode == 'r' ? COUNTER_VALUES : 1;
    for (unsigned i = 0; i < picture_count; i++) create_picture(i);
    upload_pictures();
}

static void context_destroy(void) {
    if (!vulkan) return;
    DEVICE_FUNCTION(vkDeviceWaitIdle);
    DEVICE_FUNCTION(vkDestroyImageView);
    DEVICE_FUNCTION(vkDestroyImage);
    DEVICE_FUNCTION(vkFreeMemory);
    vkDeviceWaitIdle(vulkan->device);
    for (unsigned i = 0; i < picture_count; i++) {
        vkDestroyImageView(vulkan->device, pictures[i].image_view, NULL);
        vkDestroyImage(vulkan->device, images[i], NULL);
        vkFreeMemory(vulkan->device, memories[i], NULL);
    }
    picture_count = 0;
    vulkan = NULL;
}

static void show_picture(void) {
    const unsigned counter = mode == 'r' ? runs / RUNS_PER_PICTURE % COUNTER_VALUES : 0;
    if (!use_vulkan) {
        draw(pixels, counter);
        video(pixels, frame_width(), frame_height(), frame_width() * sizeof(uint32_t));
    } else if (vulkan) {
        vulkan->set_image(vulkan->handle, &pictures[counter], 0, NULL, VK_QUEUE_FAMILY_IGNORED);
        video(RETRO_HW_FRAME_BUFFER_VALID, frame_width(), frame_height(), 0);
    }
}

/* The libretro API. */

void retro_run(void) {
    static const int16_t silence[SAMPLE_RATE / FRAMES_PER_SECOND * 2];
    poll_input();
    pointer[0] = read_input(0, RETRO_DEVICE_POINTER, 0, RETRO_DEVICE_ID_POINTER_X);
    pointer[1] = read_input(0, RETRO_DEVICE_POINTER, 0, RETRO_DEVICE_ID_POINTER_Y);
    pointer[2] = read_input(0, RETRO_DEVICE_POINTER, 0, RETRO_DEVICE_ID_POINTER_PRESSED);
    if (mode == 'r' && runs % RUNS_PER_PICTURE != 0) {
        video(NULL, frame_width(), frame_height(), frame_width() * sizeof(uint32_t));
    } else {
        show_picture();
    }
    audio(silence, SAMPLE_RATE / FRAMES_PER_SECOND);
    runs++;
}

bool retro_load_game(const struct retro_game_info *game) {
    if (!game || !game->path) return false;
    FILE *file = fopen(game->path, "rb");
    if (!file) return false;
    const int first = fgetc(file);
    fclose(file);
    if (first != 's' && first != 'w' && first != 'r') return false;
    mode = (char) first;

    unsigned preferred = RETRO_HW_CONTEXT_NONE;
    environment(RETRO_ENVIRONMENT_GET_PREFERRED_HW_RENDER, &preferred);
    use_vulkan = preferred == RETRO_HW_CONTEXT_VULKAN;
    if (use_vulkan) {
        render.context_type = RETRO_HW_CONTEXT_VULKAN;
        render.version_major = VK_API_VERSION_1_0;
        render.context_reset = context_reset;
        render.context_destroy = context_destroy;
        return environment(RETRO_ENVIRONMENT_SET_HW_RENDER, &render);
    }
    enum retro_pixel_format format = RETRO_PIXEL_FORMAT_XRGB8888;
    return environment(RETRO_ENVIRONMENT_SET_PIXEL_FORMAT, &format);
}

void retro_init(void) {
    runs = 0;
    vulkan = NULL;
    picture_count = 0;
    memset(pointer, 0, sizeof(pointer));
}

void retro_get_system_info(struct retro_system_info *info) {
    memset(info, 0, sizeof(*info));
    info->library_name = "Omnidroid test core";
    info->library_version = "1";
    info->valid_extensions = "test";
    info->need_fullpath = true;
}

void retro_get_system_av_info(struct retro_system_av_info *info) {
    memset(info, 0, sizeof(*info));
    info->geometry.base_width = info->geometry.max_width = frame_width();
    info->geometry.base_height = info->geometry.max_height = frame_height();
    info->geometry.aspect_ratio = (float) frame_width() / (float) frame_height();
    info->timing.fps = FRAMES_PER_SECOND;
    info->timing.sample_rate = SAMPLE_RATE;
}

size_t retro_serialize_size(void) { return sizeof(pointer); }

bool retro_serialize(void *data, size_t size) {
    if (size < sizeof(pointer)) return false;
    memcpy(data, pointer, sizeof(pointer));
    return true;
}

bool retro_unserialize(const void *data, size_t size) { return data && size >= sizeof(pointer); }
bool retro_load_game_special(unsigned type, const struct retro_game_info *info, size_t count) {
    (void) type;
    (void) info;
    (void) count;
    return false;
}
void retro_set_environment(retro_environment_t callback) { environment = callback; }
void retro_set_video_refresh(retro_video_refresh_t callback) { video = callback; }
void retro_set_audio_sample(retro_audio_sample_t callback) { (void) callback; }
void retro_set_audio_sample_batch(retro_audio_sample_batch_t callback) { audio = callback; }
void retro_set_input_poll(retro_input_poll_t callback) { poll_input = callback; }
void retro_set_input_state(retro_input_state_t callback) { read_input = callback; }
void retro_set_controller_port_device(unsigned port, unsigned device) { (void) port; (void) device; }
void retro_cheat_set(unsigned index, bool enabled, const char *code) { (void) index; (void) enabled; (void) code; }
void *retro_get_memory_data(unsigned id) { (void) id; return NULL; }
size_t retro_get_memory_size(unsigned id) { (void) id; return 0; }
unsigned retro_get_region(void) { return RETRO_REGION_NTSC; }
unsigned retro_api_version(void) { return RETRO_API_VERSION; }
void retro_reset(void) { runs = 0; }
void retro_cheat_reset(void) {}
void retro_unload_game(void) {}
void retro_deinit(void) {}

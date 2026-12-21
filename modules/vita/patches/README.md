# Vita3K-Plus engine patches

These patches are applied by `modules/vita/engine/stage_project.py` to a staged
copy of `modules/vita/upstream/vita3k-plus`; the submodule itself stays pristine.
Every change is behind `OMNIDROID_ENGINE`, so the patched tree still builds the
upstream frontends unchanged.

| Patch | Why |
| --- | --- |
| 0001 | `OMNIDROID_ENGINE` build switch: adds `vita3k/omnidroid-engine` in place of the SDL activity library, and `util/omnidroid_platform.h` for host services. |
| 0002 | Vulkan surface from the host's `ANativeWindow` (`vkCreateAndroidSurfaceKHR`); surface status comes from the host, not a `Java_org_vita3k_*` export. |
| 0003 | Guest threads on `std::thread`. `SDL_CreateThread` on Android attaches threads to SDL's JavaVM, which only exists under `SDLActivity`. |
| 0004 | Battery state from the host. `SDL_GetPowerInfo` on Android calls `SDLActivity`. |
| 0005 | Device motion from the host's sensor listener instead of SDL sensors. |
| 0006 | Custom GPU driver loading uses the host's `JNIEnv`. |
| 0007 | No SDL toast for unsupported BCn textures (it calls `SDLActivity`). |
| 0008 | Adds `util/fork_build.h`, which Vita3K-Plus includes but never committed. |
| 0009 | Adds `Atrac9DecodeBounded` to LibAtrac9. Vita3K-Plus calls it, but its pinned LibAtrac9 submodule does not have it. This patch is a plain diff (not `format-patch`) because LibAtrac9 is a nested submodule. |
| 0010 | File reads use plain streams. `SDL_IOFromFile` on Android falls back to `SDLActivity`'s asset manager for missing files and crashes without it. |

## Updating after an upstream pin change

The series is kept as commits on top of the pinned Vita3K-Plus commit and
exported with `git format-patch`:

```sh
git -C modules/vita/upstream/vita3k-plus worktree add --detach ../../../../build/vita-patches HEAD
cd build/vita-patches
git -c core.autocrlf=false am ../../modules/vita/patches/*.patch   # resolve conflicts, keep OMNIDROID_ENGINE guards
git format-patch --no-signature --zero-commit -N -o ../../modules/vita/patches <new pin>..HEAD
```

Run the Vita native build afterwards; `stage_project.py` fails if a patch no
longer applies, and `verify_boundary.py` fails if an upstream frontend symbol or
source returns to the engine library.

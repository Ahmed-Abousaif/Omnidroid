package com.omnidroid.app.shared.game.view;

import android.os.ParcelFileDescriptor;
import android.view.View;
import androidx.lifecycle.Lifecycle;
import com.omnidroid.libretrodroid.DetachedVirtualFile;
import com.omnidroid.libretrodroid.GLRetroShader;
import com.omnidroid.libretrodroid.ImmersiveMode;
import com.omnidroid.libretrodroid.LibretroDroid;
import com.omnidroid.libretrodroid.ShaderConfig;
import com.omnidroid.libretrodroid.Variable;
import com.omnidroid.libretrodroid.VirtualFile;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class LibretroDroidBridge {

    private LibretroDroidBridge() {}

    public static GLRetroShader buildShader(ShaderConfig shaderConfig) {
        int shaderType = LibretroDroid.SHADER_DEFAULT;
        if (shaderConfig instanceof ShaderConfig.CRT) {
            shaderType = LibretroDroid.SHADER_CRT;
        } else if (shaderConfig instanceof ShaderConfig.LCD) {
            shaderType = LibretroDroid.SHADER_LCD;
        } else if (shaderConfig instanceof ShaderConfig.Sharp) {
            shaderType = LibretroDroid.SHADER_SHARP;
        } else if (shaderConfig instanceof ShaderConfig.CUT) {
            shaderType = LibretroDroid.SHADER_UPSCALE_CUT;
        } else if (shaderConfig instanceof ShaderConfig.CUT2) {
            shaderType = LibretroDroid.SHADER_UPSCALE_CUT2;
        } else if (shaderConfig instanceof ShaderConfig.CUT3) {
            shaderType = LibretroDroid.SHADER_UPSCALE_CUT3;
        }
        return new GLRetroShader(shaderType, Collections.emptyMap());
    }

    public static void create(
            int contextVersion,
            String coreFilePath,
            String systemDirectory,
            String savesDirectory,
            Variable[] variables,
            ShaderConfig shaderConfig,
            float refreshRate,
            boolean preferLowLatencyAudio,
            boolean enableVirtualFileSystem,
            boolean enableMicrophone,
            boolean skipDuplicateFrames,
            boolean allowFrameCatchUp,
            ImmersiveMode immersiveMode,
            String language
    ) {
        GLRetroShader shader = buildShader(shaderConfig);
        LibretroDroid.create(
                contextVersion,
                coreFilePath,
                systemDirectory,
                savesDirectory,
                variables,
                shader,
                refreshRate,
                preferLowLatencyAudio,
                enableVirtualFileSystem,
                enableMicrophone,
                skipDuplicateFrames,
                allowFrameCatchUp,
                immersiveMode,
                language
        );
    }

    public static void setShaderConfig(ShaderConfig shaderConfig) {
        GLRetroShader shader = buildShader(shaderConfig);
        LibretroDroid.setShaderConfig(shader);
    }

    public static void setCacheDirectory(String cacheDir) {
        LibretroDroid.setCacheDirectory(cacheDir);
    }

    public static void enableMotionSensors(View view, Lifecycle lifecycle) throws ReflectiveOperationException {
        // Source-less builds can still use an older bundled runtime.
        LibretroDroid.class.getMethod("enableMotionSensors", View.class, Lifecycle.class)
                .invoke(null, view, lifecycle);
    }

    /** Returns false when the bundled runtime predates tilt recentering or no accelerometer is read. */
    public static boolean recenterMotionSensors() {
        try {
            Object result = LibretroDroid.class.getMethod("recenterMotionSensors").invoke(null);
            return Boolean.TRUE.equals(result);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    /** Takes LibretroDroid.MOTION_STICK_* values; ignored by runtimes without the right-stick fallback. */
    public static void setMotionStickMode(int mode) {
        try {
            LibretroDroid.class.getMethod("setMotionStickMode", int.class).invoke(null, mode);
        } catch (ReflectiveOperationException ignored) {
        }
    }

    public static boolean isMotionStickActive() {
        try {
            Object result = LibretroDroid.class.getMethod("isMotionStickActive").invoke(null);
            return Boolean.TRUE.equals(result);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    public static void onTrimMemory(int level) {
        LibretroDroid.onTrimMemory(level);
    }

    public static void registerWorkerThread(int threadId) {
        LibretroDroid.registerWorkerThread(threadId);
    }

    public static void unregisterWorkerThread(int threadId) {
        LibretroDroid.unregisterWorkerThread(threadId);
    }

    public static void loadGameFromVirtualFiles(List<VirtualFile> virtualFiles) {
        if (virtualFiles == null) return;
        List<DetachedVirtualFile> detached = new ArrayList<>();
        for (VirtualFile vf : virtualFiles) {
            ParcelFileDescriptor pfd = vf.getFileDescriptor();
            int fd = pfd != null ? pfd.detachFd() : -1;
            detached.add(new DetachedVirtualFile(vf.getVirtualPath(), fd));
        }
        LibretroDroid.loadGameFromVirtualFiles(detached);
    }
}

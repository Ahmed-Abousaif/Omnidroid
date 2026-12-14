#pragma once

#include "omnidroid_host.h"
#include <jni.h>
#include <string>

/* JNI glue shared by every engine adapter. The Kotlin callbacks class implements
 * these static methods (see com.omnidroid.app.shared.nativehost.NativeHostCallbacks):
 *   onLog(ILjava/lang/String;)V
 *   onProgress(JJJLjava/lang/String;)V
 *   onInstalled(JILjava/lang/String;)V
 *   onProperty(Ljava/lang/String;Ljava/lang/String;)V
 *   onDialog(JILjava/lang/String;)V
 *   onRumble(III)V
 * The optional storage class implements statPath, listDir, openFd, createDir,
 * deletePath and renamePath (see ContentUri). */
namespace omnidroid::host::jni {

std::string utf8(JNIEnv* env, jstring value);
jstring java_string(JNIEnv* env, const char* value);
void fail(JNIEnv* env, const char* message);
/* Binds the callback classes once. storage may be null. */
bool attach(JNIEnv* env, jclass callbacks, jclass storage, const char* log_tag);
omni_host_callbacks callbacks();
/* JNIEnv for the calling thread, attached as a daemon on first use; null before attach(). */
JNIEnv* current_env();
/* The app's JavaVM once attach() ran, for libraries that need it (FFmpeg MediaCodec). */
JavaVM* java_vm();

} // namespace omnidroid::host::jni

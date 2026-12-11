package com.omnidroid.app.update

sealed class UpdateState {
    data object Idle : UpdateState()

    data object Checking : UpdateState()

    data class Available(
        val version: String,
        val notes: String,
    ) : UpdateState()

    data class Downloading(
        val progress: Float,
    ) : UpdateState()

    data object ReadyToInstall : UpdateState()

    /** The install session is committed and the system confirmation UI owns the next step. */
    data object Installing : UpdateState()

    data class UpToDate(
        val canReinstall: Boolean = false,
    ) : UpdateState()

    data class Error(
        val message: String? = null,
    ) : UpdateState()
}

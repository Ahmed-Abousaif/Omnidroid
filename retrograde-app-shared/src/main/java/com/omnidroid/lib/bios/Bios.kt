package com.omnidroid.lib.bios

import android.content.Context
import androidx.annotation.StringRes
import com.omnidroid.lib.R
import com.omnidroid.lib.library.SystemID

/** Whether games need the file; left out when it is simply one of the supported ones. */
enum class BiosNecessity(
    @StringRes val descriptionRes: Int,
) {
    OPTIONAL(R.string.bios_description_optional),
    REQUIRED(R.string.bios_description_required),
    REQUIRED_FOR_FDS(R.string.bios_description_required_fds),
}

data class Bios(
    val libretroFileName: String,
    val md5: String,
    val description: String,
    val systemID: SystemID,
    val externalCRC32: String? = null,
    val externalName: String? = null,
    val necessity: BiosNecessity? = null,
) {
    fun displayDescription(context: Context): String =
        necessity?.let { context.getString(it.descriptionRes, description) } ?: description

    fun displayName() = externalName ?: libretroFileName
}

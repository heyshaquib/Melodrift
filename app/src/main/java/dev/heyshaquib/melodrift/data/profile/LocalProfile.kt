package dev.heyshaquib.melodrift.data.profile

import androidx.compose.runtime.Immutable
import java.io.File

/**
 * Local-only listener identity stored on this device.
 *
 * [photoFileName] keeps only the basename (`avatar-<stamp>.png`) inside SharedPreferences
 * so container moves, backups, or restores never hold stale absolute paths.
 */
@Immutable
data class LocalProfile(
    val name: String = "",
    val photoFileName: String? = null,
    val photoFile: File? = null,
    val nameEditedMs: Long? = null,
    val photoEditedMs: Long? = null,
) {
    /** True when either a non-blank display name or a readable avatar photo exists. */
    val hasIdentity: Boolean
        get() = name.isNotBlank() || photoFile?.exists() == true

    /** First whitespace-delimited token for greetings and short station titles. */
    val firstName: String
        get() = name.trim().split(WHITESPACE).firstOrNull().orEmpty()

    private companion object {
        val WHITESPACE = Regex("\\s+")
    }
}

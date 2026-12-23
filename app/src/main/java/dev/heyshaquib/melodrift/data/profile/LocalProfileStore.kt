package dev.heyshaquib.melodrift.data.profile

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.graphics.scale
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Persists [LocalProfile] in SharedPreferences alongside normalized PNG avatar files
 * under `<filesDir>/profile/`.
 *
 * Adapted conceptually from Mornye (`UserProfileStore`, LGPL-3.0-only).
 */
object LocalProfileStore {

    const val MAX_NAME_LENGTH = 50
    const val MAX_PHOTO_BYTES = 20 * 1024 * 1024
    const val MAX_PHOTO_DIMENSION_PX = 512

    private const val PREF_NAME = "melodrift_profile"
    private const val KEY_PROFILE = "local_profile_v1"
    private const val PROFILE_DIR = "profile"
    private val AVATAR_FILE_PATTERN = Regex("^avatar-(\\d+)\\.png$")
    private val profileJson = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class StoredProfilePayload(
        val name: String = "",
        val photo: String = "",
        val nameEdited: Long? = null,
        val photoEdited: Long? = null,
    )

    private val lock = Any()
    private val monotonicMicros = AtomicLong(0L)

    @Volatile
    private lateinit var prefs: SharedPreferences

    @Volatile
    private lateinit var profileDir: File

    private val _profile = MutableStateFlow(LocalProfile())
    val profile: StateFlow<LocalProfile> = _profile.asStateFlow()

    val isInitialized: Boolean
        get() = this::prefs.isInitialized && this::profileDir.isInitialized

    fun init(context: Context) {
        val appContext = context.applicationContext
        val p = appContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val dir = File(appContext.filesDir, PROFILE_DIR)
        synchronized(lock) {
            prefs = p
            profileDir = dir
            _profile.value = readFrom(p, dir)
        }
    }

    /** Saves user profile changes cleanly off the main thread and updates [profile]. */
    suspend fun save(
        name: String,
        photoPngBytes: ByteArray? = null,
        removePhoto: Boolean = false,
        nameEditedMs: Long? = null,
        photoEditedMs: Long? = null,
    ): LocalProfile = withContext(Dispatchers.IO) {
        check(isInitialized) { "LocalProfileStore.init must be called before save" }
        synchronized(lock) {
            saveInto(
                prefs = prefs,
                profileDir = profileDir,
                name = name,
                photoPngBytes = photoPngBytes,
                removePhoto = removePhoto,
                nameEditedMs = nameEditedMs,
                photoEditedMs = photoEditedMs,
            ).also { _profile.value = it }
        }
    }

    /** Restores a profile payload from [Backup] (replacing current avatar if present/absent). */
    internal fun restoreFromBackup(
        name: String,
        rawPhotoBytes: ByteArray?,
        nameEditedMs: Long? = null,
        photoEditedMs: Long? = null,
    ): LocalProfile? {
        if (!isInitialized) return null
        val normalizedPhoto = rawPhotoBytes?.let { normalizePhotoPngBytes(it) }
        return synchronized(lock) {
            saveInto(
                prefs = prefs,
                profileDir = profileDir,
                name = name,
                photoPngBytes = normalizedPhoto,
                removePhoto = normalizedPhoto == null,
                nameEditedMs = nameEditedMs,
                photoEditedMs = photoEditedMs,
            ).also { _profile.value = it }
        }
    }

    /** Reads raw avatar PNG bytes if present, for export in [Backup]. */
    internal fun readAvatarBytesSnapshot(): Pair<LocalProfile, ByteArray?> {
        val current = _profile.value
        val bytes = current.photoFile?.takeIf { it.isFile }?.let { file ->
            runCatching { file.readBytes() }.getOrNull()
        }
        return current to bytes
    }

    /**
     * Reads [uri] via [Context.getContentResolver], enforces [MAX_PHOTO_BYTES], handles
     * EXIF orientation, downscales to at most [MAX_PHOTO_DIMENSION_PX], and encodes PNG.
     */
    suspend fun preparePhotoPngFromUri(context: Context, uri: Uri): ByteArray =
        withContext(Dispatchers.IO) {
            val resolver = context.applicationContext.contentResolver
            val reportedLength = runCatching {
                resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
            }.getOrDefault(-1L)
            if (reportedLength > MAX_PHOTO_BYTES) {
                throw IllegalArgumentException("Selected photo exceeds $MAX_PHOTO_BYTES bytes")
            }
            val rawBytes = resolver.openInputStream(uri)?.use { stream ->
                readBoundedBytes(stream, MAX_PHOTO_BYTES)
            } ?: error("Could not read selected image")
            normalizePhotoPngBytes(rawBytes)
        }

    internal fun readFrom(prefs: SharedPreferences, profileDir: File): LocalProfile {
        val raw = prefs.getString(KEY_PROFILE, null) ?: return LocalProfile()
        return try {
            val parsed = profileJson.decodeFromString<StoredProfilePayload>(raw)
            val name = parsed.name.trim().take(MAX_NAME_LENGTH)
            val fileName = parsed.photo.trim()
            val nameEdited = positiveStamp(parsed.nameEdited)
            val photoEdited = positiveStamp(parsed.photoEdited)
            val match = AVATAR_FILE_PATTERN.matchEntire(fileName) ?: return LocalProfile(
                name = name,
                nameEditedMs = nameEdited,
                photoEditedMs = photoEdited,
            )
            val file = File(profileDir, fileName)
            val exists = file.isFile
            val fallbackPhotoStamp = match.groupValues[1].toLongOrNull()?.div(1000L)?.takeIf { it > 0L }
            LocalProfile(
                name = name,
                photoFileName = if (exists) fileName else null,
                photoFile = if (exists) file else null,
                nameEditedMs = nameEdited,
                photoEditedMs = if (exists) (photoEdited ?: fallbackPhotoStamp) else photoEdited,
            )
        } catch (_: Throwable) {
            LocalProfile()
        }
    }

    @SuppressLint("UseKtx")
    internal fun saveInto(
        prefs: SharedPreferences,
        profileDir: File,
        name: String,
        photoPngBytes: ByteArray? = null,
        removePhoto: Boolean = false,
        nameEditedMs: Long? = null,
        photoEditedMs: Long? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): LocalProfile {
        val previous = readFrom(prefs, profileDir)
        val trimmedName = name.trim().take(MAX_NAME_LENGTH)
        var createdFile: File? = null
        var nextFileName = if (removePhoto) null else previous.photoFileName
        var nextFile = if (removePhoto) null else previous.photoFile

        try {
            if (photoPngBytes != null) {
                if (!profileDir.exists() && !profileDir.mkdirs() && !profileDir.isDirectory) {
                    error("Could not create profile directory")
                }
                val fileName = "avatar-${nextMicroStamp(nowMs)}.png"
                val target = File(profileDir, fileName)
                target.writeBytes(photoPngBytes)
                createdFile = target
                nextFileName = fileName
                nextFile = target
            }

            val nextNameStamp = nameEditedMs
                ?: if (trimmedName == previous.name) previous.nameEditedMs else nowMs
            val nextPhotoStamp = photoEditedMs
                ?: if (nextFileName == previous.photoFileName) previous.photoEditedMs else nowMs

            val payload = profileJson.encodeToString(
                StoredProfilePayload(
                    name = trimmedName,
                    photo = nextFileName ?: "",
                    nameEdited = nextNameStamp,
                    photoEdited = nextPhotoStamp,
                ),
            )
            if (!prefs.edit().putString(KEY_PROFILE, payload).commit()) {
                error("Could not commit profile preferences")
            }

            val previousFile = previous.photoFile
            if (previousFile != null && previousFile.path != nextFile?.path) {
                runCatching { previousFile.delete() }
            }

            return LocalProfile(
                name = trimmedName,
                photoFileName = nextFileName,
                photoFile = nextFile,
                nameEditedMs = nextNameStamp,
                photoEditedMs = nextPhotoStamp,
            )
        } catch (t: Throwable) {
            if (createdFile != null && createdFile.exists()) {
                runCatching { createdFile.delete() }
            }
            throw t
        }
    }

    /**
     * Decodes [bytes], rotates per EXIF on API < 28, caps the longest edge to
     * [MAX_PHOTO_DIMENSION_PX], and returns lossless PNG bytes.
     */
    internal fun normalizePhotoPngBytes(
        bytes: ByteArray,
        maxDimensionPx: Int = MAX_PHOTO_DIMENSION_PX,
    ): ByteArray {
        require(bytes.isNotEmpty() && bytes.size <= MAX_PHOTO_BYTES) {
            "Image size out of bounds"
        }
        val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            decodeWithImageDecoder(bytes, maxDimensionPx)
        } else {
            decodeWithBitmapFactory(bytes, maxDimensionPx)
        }
        try {
            val out = ByteArrayOutputStream()
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                "Could not encode PNG avatar"
            }
            return out.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeWithImageDecoder(bytes: ByteArray, maxDimensionPx: Int): Bitmap {
        val source = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width.coerceAtLeast(1)
            val h = info.size.height.coerceAtLeast(1)
            val longest = max(w, h)
            if (longest > maxDimensionPx) {
                val scale = maxDimensionPx.toFloat() / longest
                decoder.setTargetSize(
                    (w * scale).roundToInt().coerceIn(1, maxDimensionPx),
                    (h * scale).roundToInt().coerceIn(1, maxDimensionPx),
                )
            }
        }
    }

    private fun decodeWithBitmapFactory(bytes: ByteArray, maxDimensionPx: Int): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        require(rawW > 0 && rawH > 0) { "Unsupported image format" }

        var sampleSize = 1
        while (max(rawW / sampleSize, rawH / sampleSize) > maxDimensionPx * 2) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
            ?: error("Could not decode image")

        val matrix = exifMatrix(bytes)
        val oriented = if (!matrix.isIdentity) {
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        val longest = max(oriented.width, oriented.height)
        if (longest <= maxDimensionPx) return oriented

        val scale = maxDimensionPx.toFloat() / longest
        val targetW = (oriented.width * scale).roundToInt().coerceIn(1, maxDimensionPx)
        val targetH = (oriented.height * scale).roundToInt().coerceIn(1, maxDimensionPx)
        return oriented.scale(targetW, targetH).also {
            if (it !== oriented) oriented.recycle()
        }
    }

    private fun exifMatrix(bytes: ByteArray): Matrix {
        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        return Matrix().apply {
            when (orientation) {
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
                ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    postRotate(90f)
                    postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    postRotate(270f)
                    postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
            }
        }
    }

    internal fun readBoundedBytes(stream: InputStream, maxBytes: Int): ByteArray {
        val buffer = ByteArray(16 * 1024)
        val out = ByteArrayOutputStream()
        var total = 0
        while (true) {
            val read = stream.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("Selected photo exceeds $maxBytes bytes")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun positiveStamp(value: Long?): Long? =
        value?.takeIf { it > 0L }

    private fun nextMicroStamp(nowMs: Long): Long {
        val candidate = nowMs * 1000L
        while (true) {
            val prev = monotonicMicros.get()
            val next = if (candidate > prev) candidate else prev + 1L
            if (monotonicMicros.compareAndSet(prev, next)) return next
        }
    }
}

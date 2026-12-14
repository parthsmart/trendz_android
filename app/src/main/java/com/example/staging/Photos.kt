package com.example.staging

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.media.ExifInterface
import android.net.Uri
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val PHOTO_SIZE = 256
private val PHOTO_PATH = Regex("""^[0-9a-f-]{36}/[A-Za-z0-9_-]{1,64}\.(jpg|png|webp)$""")

internal fun isPhotoPath(path: String) = PHOTO_PATH.matches(path)

/** How a face fetches an uploaded photo. Empty outside the signed-in game. */
internal val LocalPhotos = staticCompositionLocalOf<(suspend (String) -> ByteArray)?> { null }

internal object PhotoCache {
    private val pictures = LruCache<String, ImageBitmap>(80)

    operator fun get(path: String): ImageBitmap? = pictures.get(path)

    suspend fun load(path: String, fetch: suspend (String) -> ByteArray): ImageBitmap? {
        if (!isPhotoPath(path)) return null
        return try {
            val bytes = fetch(path)
            withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
                ?.also { pictures.put(path, it) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null // The initial stays.
        }
    }
}

/** A chosen photo as the website stores it: a centred 256 px square JPEG, the right way up. */
internal fun shrinkPhoto(context: Context, uri: Uri): ByteArray {
    val unreadable = "We could not open that photo. Please try another one."
    fun <T> read(block: (java.io.InputStream) -> T): T =
        (context.contentResolver.openInputStream(uri) ?: error(unreadable)).use(block)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    read { BitmapFactory.decodeStream(it, null, bounds) }
    check(bounds.outWidth > 0 && bounds.outHeight > 0) { unreadable }
    var sample = 1
    while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= PHOTO_SIZE) sample *= 2
    val picture = read { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        ?: error(unreadable)
    val turn = when (runCatching { read { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) } }.getOrDefault(1)) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
    }
    val square = Bitmap.createBitmap(PHOTO_SIZE, PHOTO_SIZE, Bitmap.Config.ARGB_8888)
    Canvas(square).apply {
        drawColor(Color.WHITE)
        rotate(turn, PHOTO_SIZE / 2f, PHOTO_SIZE / 2f)
        val side = minOf(picture.width, picture.height)
        val left = (picture.width - side) / 2
        val top = (picture.height - side) / 2
        drawBitmap(picture, Rect(left, top, left + side, top + side), Rect(0, 0, PHOTO_SIZE, PHOTO_SIZE), Paint(Paint.FILTER_BITMAP_FLAG))
    }
    return ByteArrayOutputStream().also { square.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
}

/** Add, change or remove the profile photo, using Android's own picker (no storage permission). */
@Composable
internal fun PhotoControls(model: StagingModel, data: JSONObject, saved: () -> Unit) {
    val profile = data.optJSONObject("profile") ?: return
    val has = profile.field("avatar_path").isNotBlank()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf("") }
    var removing by remember { mutableStateOf(false) }

    fun change(work: suspend () -> Unit) {
        saving = true
        problem = ""
        scope.launch {
            try {
                work()
                saved()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = friendlyError(e)
            } finally {
                saving = false
            }
        }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) change {
            val jpeg = withContext(Dispatchers.IO) { shrinkPhoto(context, uri) }
            val lookShowing = isLookToken(data.field("my_avatar"))
            model.call { uploadPhoto(jpeg, lookShowing) }
        }
    }
    GameButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        Modifier.fillMaxWidth(), !saving && !model.busy, Tone.Paper) {
        Text(if (saving) "Saving your photo…" else if (has) "Change my photo" else "Add my photo")
    }
    if (problem.isNotEmpty()) Text(problem, color = Play.Coral)
    if (has) {
        if (isLookToken(data.field("my_avatar"))) GameLink("Your shop avatar is showing. Show my photo instead",
            { change { model.call { shop("photo", "") } } }, enabled = !saving && !model.busy)
        GameLink("Remove my photo", { removing = true }, enabled = !saving && !model.busy, color = Play.Quiet)
    }
    if (removing) GameConfirm("Remove your profile photo?", "Your initial or shop avatar shows instead.", "Remove", "Keep",
        { removing = false; change { model.call { removePhoto() } } }, { removing = false }, yesTone = Tone.Bead)
}

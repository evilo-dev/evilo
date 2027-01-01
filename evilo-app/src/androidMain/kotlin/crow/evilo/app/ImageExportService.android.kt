package crow.evilo.app

import android.app.Activity
import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.ContentValues
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private val exportCacheLock = Mutex()

private fun Context.wallpaperManager(): WallpaperManager? = try {
    WallpaperManager.getInstance(this).takeIf { it.isWallpaperSupported && it.isSetWallpaperAllowed }
} catch (_: RuntimeException) { null }

private fun Context.exportUri(file: java.io.File) =
    FileProvider.getUriForFile(this, "$packageName.evilo.imageprovider", file)

private fun Context.hasWallpaperCropper(): Boolean = try {
    // FileProvider resolves the MIME type from the extension. No file, grant or activity is created here.
    val uri = exportUri(cacheDir.resolve("image-exports/cover.jpg"))
    wallpaperManager()?.getCropAndSetWallpaperIntent(uri)?.resolveActivity(packageManager) != null
} catch (_: RuntimeException) { false }

internal actual suspend fun validateOriginalImage(bytes: ByteArray) = withContext(Dispatchers.Default) {
    validatePluginImage(bytes)
    val options = BitmapFactory.Options()
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: error("The original image could not be decoded.")
    bitmap.recycle()
}
private class ImageDestination {
    var pending: CompletableDeferred<Uri?>? = null
}

@Composable
internal actual fun rememberImageExportService(): ImageExportService {
    val context = LocalContext.current
    val destination = remember(context) { ImageDestination() }
    val picker = if (Build.VERSION.SDK_INT < 29) {
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            destination.pending?.complete(result.data?.data?.takeIf { result.resultCode == Activity.RESULT_OK })
        }
    } else null
    return remember(context, picker) {
        object : ImageExportService {
            override val capabilities by lazy {
                ImageExportCapabilities(save = true, share = true, wallpaper = context.hasWallpaperCropper())
            }
            override suspend fun export(image: OriginalImage, filename: String, action: ImageExportAction): ImageExportResult {
                try {
                    if (action == ImageExportAction.SAVE) {
                        if (Build.VERSION.SDK_INT < 29) {
                            // Storage Access Framework grants only the document explicitly chosen by the user.
                            val launcher = picker ?: return ImageExportResult.UNSUPPORTED
                            if (destination.pending != null) return ImageExportResult.CANCELLED
                            val picked = CompletableDeferred<Uri?>()
                            destination.pending = picked
                            try {
                                launcher.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                                    addCategory(Intent.CATEGORY_OPENABLE)
                                    type = image.metadata.mimeType
                                    putExtra(Intent.EXTRA_TITLE, filename)
                                })
                                val uri = picked.await() ?: return ImageExportResult.CANCELLED
                                return withContext(Dispatchers.IO) {
                                    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(image.bytes) }
                                        ?: return@withContext ImageExportResult.FAILED
                                    ImageExportResult.COMPLETED
                                }
                            } finally { if (destination.pending === picked) destination.pending = null }
                        }
                        return withContext(Dispatchers.IO) {
                            val values = ContentValues().apply {
                                put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                                put(MediaStore.Images.Media.MIME_TYPE, image.metadata.mimeType)
                                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Evilo")
                                put(MediaStore.Images.Media.IS_PENDING, 1)
                            }
                            val resolver = context.contentResolver
                            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                                ?: return@withContext ImageExportResult.FAILED
                            try {
                                resolver.openOutputStream(uri)?.use { it.write(image.bytes) } ?: error("No export destination.")
                                currentCoroutineContext().ensureActive()
                                val published = resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
                                check(published > 0) { "The image was not published." }
                                ImageExportResult.COMPLETED
                            } catch (failure: Exception) { resolver.delete(uri, null, null); throw failure }
                        }
                    }
                    if (!capabilities.supports(action)) return ImageExportResult.UNSUPPORTED
                    return context.presentOriginal(image, filename, action)
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (_: Exception) { return ImageExportResult.FAILED }
            }
            // A chooser or cropper can read its URI after the originating UI is gone.
            override fun close() { destination.pending?.cancel() }
        }
    }
}

private suspend fun Context.presentOriginal(image: OriginalImage, filename: String, action: ImageExportAction): ImageExportResult {
    val directory = cacheDir.resolve("image-exports")
    val target = directory.resolve("${java.util.UUID.randomUUID()}-$filename")
    var presented = false
    try {
        val written = withContext(Dispatchers.IO) {
            exportCacheLock.withLock {
                directory.mkdirs()
                val cutoff = System.currentTimeMillis() - 3_600_000
                directory.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
                val size = directory.listFiles()?.sumOf { it.length() } ?: 0L
                if (size + image.bytes.size > 32L * 1024 * 1024) return@withLock false
                target.writeBytes(image.bytes)
                true
            }
        }
        if (!written) return ImageExportResult.FAILED
        val uri = exportUri(target)
        val intent = when (action) {
            ImageExportAction.WALLPAPER -> wallpaperManager()?.getCropAndSetWallpaperIntent(uri)
                ?: return ImageExportResult.UNSUPPORTED
            ImageExportAction.SHARE -> Intent(Intent.ACTION_SEND).apply {
                type = image.metadata.mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
            }
            ImageExportAction.SAVE -> return ImageExportResult.UNSUPPORTED
        }.apply {
            clipData = ClipData.newRawUri("Image", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        withContext(Dispatchers.Main.immediate) {
            currentCoroutineContext().ensureActive()
            startActivity(if (action == ImageExportAction.SHARE) Intent.createChooser(intent, null) else intent)
            presented = true
        }
        return ImageExportResult.PRESENTED
    } catch (_: ActivityNotFoundException) {
        return ImageExportResult.UNSUPPORTED
    } catch (_: IllegalArgumentException) {
        return ImageExportResult.UNSUPPORTED
    } finally {
        if (!presented) withContext(NonCancellable + Dispatchers.IO) { target.delete() }
    }
}

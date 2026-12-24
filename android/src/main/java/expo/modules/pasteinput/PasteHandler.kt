package expo.modules.pasteinput

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.webkit.MimeTypeMap
import android.widget.EditText
import androidx.core.view.ContentInfoCompat
import androidx.core.view.OnReceiveContentListener
import androidx.core.view.ViewCompat
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.Executors

internal class PasteHandler(
  private val input: EditText,
  private val emit: (Map<String, Any>) -> Unit
) {
  private val selection = input.customSelectionActionModeCallback
  private val insertion = input.customInsertionActionModeCallback
  private val selectionHandler = menuCallback(selection)
  private val insertionHandler = menuCallback(insertion)
  private var generation = 0
  var disabled = false
    set(value) {
      if (value != field) generation++
      field = value
    }

  // AppCompat dispatches receive-content on older Android versions too.
  private val listener = OnReceiveContentListener { _, payload ->
    if (payload.source == ContentInfoCompat.SOURCE_AUTOFILL ||
      payload.source == ContentInfoCompat.SOURCE_PROCESS_TEXT ||
      payload.source == ContentInfoCompat.SOURCE_APP
    ) return@OnReceiveContentListener payload

    if (disabled) return@OnReceiveContentListener null
    val clip = parse(payload.clip)
    if (clip.images.isNotEmpty()) {
      copyImages(clip, payload)
      null
    } else {
      emitTextOrUnsupported(clip.text)
      payload // Leave native insertion, selection and formatting intact.
    }
  }

  init {
    ViewCompat.setOnReceiveContentListener(input, arrayOf("image/*", "text/plain"), listener)
    input.customSelectionActionModeCallback = selectionHandler
    input.customInsertionActionModeCallback = insertionHandler
  }

  fun detach() {
    generation++
    ViewCompat.setOnReceiveContentListener(input, null, null)
    if (input.customSelectionActionModeCallback === selectionHandler) {
      input.customSelectionActionModeCallback = selection
    }
    if (input.customInsertionActionModeCallback === insertionHandler) {
      input.customInsertionActionModeCallback = insertion
    }
  }

  private fun menuCallback(original: ActionMode.Callback?) = object : ActionMode.Callback {
    override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean =
      original?.onCreateActionMode(mode, menu) ?: true

    override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
      val changed = original?.onPrepareActionMode(mode, menu) ?: false
      if (!disabled) return changed
      menu.removeItem(android.R.id.paste)
      menu.removeItem(android.R.id.pasteAsPlainText)
      return true
    }

    override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
      if (item.itemId != android.R.id.paste && item.itemId != android.R.id.pasteAsPlainText) {
        return original?.onActionItemClicked(mode, item) ?: false
      }
      if (!disabled) {
        val clipboard = input.context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = parse(clipboard.primaryClip)
        when {
          clip.images.isNotEmpty() -> copyImages(clip)
          clip.text != null -> {
            // ReactEditText can synchronously dispatch receive-content here. Only
            // report text ourselves if that did not happen (e.g. a plain EditText).
            val before = textEvents
            if (original?.onActionItemClicked(mode, item) != true &&
              !input.onTextContextMenuItem(item.itemId)
            ) {
              val start = minOf(input.selectionStart, input.selectionEnd).coerceAtLeast(0)
              val end = maxOf(input.selectionStart, input.selectionEnd).coerceAtLeast(0)
              input.editableText.replace(start, end, clip.text)
              input.setSelection((start + clip.text.length).coerceAtMost(input.length()))
            }
            if (before == textEvents) emitTextOrUnsupported(clip.text)
          }
          else -> emitTextOrUnsupported(null)
        }
      }
      mode.finish()
      return true
    }

    override fun onDestroyActionMode(mode: ActionMode) {
      original?.onDestroyActionMode(mode)
    }
  }

  private var textEvents = 0
  private fun emitTextOrUnsupported(text: String?) {
    textEvents++
    if (text != null) emit(mapOf("type" to "text", "value" to text))
    else emit(mapOf("type" to "unsupported"))
  }

  private data class Clip(val images: List<Uri>, val text: String?)

  private fun parse(data: ClipData?): Clip {
    if (data == null) return Clip(emptyList(), null)
    val images = mutableListOf<Uri>()
    val strings = mutableListOf<String>()
    for (i in 0 until data.itemCount) {
      val item = data.getItemAt(i)
      // coerceToText can open a provider or synthesize the URI as a caption.
      item.text?.takeIf { it.isNotEmpty() }?.let { strings.add(it.toString()) }
      val uri = item.uri ?: continue
      if (uri.scheme == "content" || uri.scheme == "file") {
        val extension = uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase()
        if (data.description.hasMimeType("image/*") ||
          extension in imageExtensions || hasImageType(uri)
        ) images.add(uri)
      } else if (item.text == null && (uri.scheme == "http" || uri.scheme == "https")) {
        strings.add(uri.toString())
      }
    }
    return Clip(images, strings.joinToString("\n").ifEmpty { null })
  }

  private fun hasImageType(uri: Uri): Boolean = try {
    input.context.contentResolver.getType(uri)?.startsWith("image/", ignoreCase = true) == true
  } catch (_: Exception) {
    false
  }

  private fun copyImages(clip: Clip, content: ContentInfoCompat? = null) {
    val owner = WeakReference(this)
    val token = generation
    val context = input.context.applicationContext
    worker.execute {
      val files = clip.images.mapNotNull { copyToCache(context, it) }
        .sortedByDescending { it.extension == "gif" }
      // Keep the IME content grant alive through the last read.
      main.postAtTime({
        val handler = owner.get()
        if (handler == null || handler.generation != token || handler.disabled) {
          worker.execute { files.forEach { it.delete() } }
        } else if (files.isEmpty()) {
          handler.emit(mapOf("type" to "unsupported"))
        } else {
          val event = mutableMapOf<String, Any>(
            "type" to "images", "uris" to files.map { Uri.fromFile(it).toString() }
          )
          clip.text?.let { event["text"] = it }
          handler.emit(event)
        }
      }, content, android.os.SystemClock.uptimeMillis())
    }
  }

  private companion object {
    val worker = Executors.newSingleThreadExecutor()
    val main = Handler(Looper.getMainLooper())
    val imageExtensions = setOf("png", "jpg", "jpeg", "gif", "webp", "heic", "heif", "avif", "bmp")

    // Stream once. Inspect only the header of the cached file to reject invalid
    // data and choose its true extension. No pixels are allocated or re-encoded.
    fun copyToCache(context: Context, uri: Uri): File? {
      var partial: File? = null
      try {
        val source = context.contentResolver.openInputStream(uri) ?: return null
        val file = source.use { stream ->
          File.createTempFile("paste-", ".tmp", context.cacheDir).also { temp ->
            partial = temp
            temp.outputStream().use { stream.copyTo(it) }
          }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        try {
          BitmapFactory.decodeFile(file.path, bounds)
        } catch (_: OutOfMemoryError) {
          return null
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val mime = bounds.outMimeType ?: return null
        val extension = when (mime) {
          "image/jpeg" -> "jpg"
          "image/png" -> "png"
          "image/gif" -> "gif"
          "image/webp" -> "webp"
          "image/heic" -> "heic"
          "image/heif" -> "heif"
          "image/avif" -> "avif"
          else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: return null
        }
        val result = File(file.parentFile, "${file.nameWithoutExtension}.$extension")
        if (!file.renameTo(result)) return null
        partial = null
        return result
      } catch (_: Exception) {
        return null
      } finally {
        partial?.delete()
      }
    }
  }
}

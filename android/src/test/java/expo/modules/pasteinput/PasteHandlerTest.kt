package expo.modules.pasteinput

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import android.util.Base64
import android.view.ActionMode
import android.view.MenuInflater
import android.view.View
import android.widget.EditText
import androidx.core.view.ContentInfoCompat
import androidx.core.view.ViewCompat
import androidx.exifinterface.media.ExifInterface
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.fakes.RoboMenu
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PasteHandlerTest {
  private val context = RuntimeEnvironment.getApplication()
  private val input = EditText(context)
  private val events = mutableListOf<Map<String, Any>>()
  private lateinit var handler: PasteHandler

  @Before fun setUp() {
    handler = PasteHandler(input) {
      assertSame(Looper.getMainLooper(), Looper.myLooper())
      events.add(it)
    }
  }

  private fun receive(data: ClipData, source: Int = ContentInfoCompat.SOURCE_CLIPBOARD) =
    ViewCompat.performReceiveContent(input, ContentInfoCompat.Builder(data, source).build())

  private fun awaitEvent(): Map<String, Any> {
    val deadline = System.nanoTime() + 5_000_000_000
    while (events.isEmpty() && System.nanoTime() < deadline) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(5)
    }
    return events.single()
  }

  private fun image(format: Bitmap.CompressFormat = Bitmap.CompressFormat.PNG): File {
    val file = File.createTempFile("source", ".bin", context.cacheDir)
    val bitmap = Bitmap.createBitmap(120, 60, Bitmap.Config.ARGB_8888)
    file.outputStream().use { assertTrue(bitmap.compress(format, 90, it)) }
    return file
  }

  private fun clip(file: File) = ClipData("image", arrayOf("image/*"), ClipData.Item(Uri.fromFile(file)))

  private fun files(event: Map<String, Any>): List<File> {
    assertEquals("images", event["type"])
    return (event["uris"] as List<*>).map {
      val uri = Uri.parse(it as String)
      assertEquals("file", uri.scheme)
      File(requireNotNull(uri.path))
    }
  }

  @Test fun imageOnlyAndImePreserveBytesWithoutUriAsCaption() {
    val source = image()
    val uri = Uri.parse("content://test.provider/opaque")
    var reader: Thread? = null
    shadowOf(context.contentResolver).registerInputStreamSupplier(uri) {
      reader = Thread.currentThread()
      source.inputStream()
    }
    val data = ClipData("image", arrayOf("image/png"), ClipData.Item(uri))
    assertNull(receive(data, ContentInfoCompat.SOURCE_INPUT_METHOD))
    assertTrue(events.isEmpty())
    val event = awaitEvent()
    assertNotNull(reader)
    assertNotSame(Thread.currentThread(), reader)
    assertFalse(event.containsKey("text"))
    val saved = files(event).single()
    assertEquals("png", saved.extension)
    assertArrayEquals(source.readBytes(), saved.readBytes())
  }

  @Test fun exifOrientationsOneThroughEightSurviveUnchanged() {
    val data = ClipData("photos", arrayOf("image/jpeg"), ClipData.Item("photo"))
    val sources = (1..8).map { orientation ->
      val file = image(Bitmap.CompressFormat.JPEG)
      ExifInterface(file).apply {
        setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
        saveAttributes()
      }
      data.addItem(ClipData.Item(Uri.fromFile(file)))
      file
    }
    assertNull(receive(data))
    val event = awaitEvent()
    assertEquals("photo", event["text"])
    val results = files(event)
    assertEquals(8, results.distinct().size)
    results.forEachIndexed { index, result ->
      assertEquals("jpg", result.extension)
      assertArrayEquals(sources[index].readBytes(), result.readBytes())
      assertEquals(index + 1, ExifInterface(result).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0))
    }
  }

  @Test fun mixedClipPreservesTextOrderGifAndValidImagesWhenOneItemFails() {
    val png = image()
    val gif = File(context.cacheDir, "source.gif").apply {
      writeBytes(Base64.decode("R0lGODlhAQABAIAAAAAAAP///ywAAAAAAQABAAACAUwAOw==", 0))
    }
    val data = clip(png)
    data.addItem(ClipData.Item("one"))
    data.addItem(ClipData.Item(Uri.fromFile(File(context.cacheDir, "absent.jpg"))))
    data.addItem(ClipData.Item("two", null, Uri.fromFile(gif)))
    assertNull(receive(data))
    val event = awaitEvent()
    assertEquals("one\ntwo", event["text"])
    val saved = files(event)
    assertEquals(listOf("gif", "png"), saved.map { it.extension })
    assertArrayEquals(gif.readBytes(), saved.first().readBytes())
    assertArrayEquals(png.readBytes(), saved.last().readBytes())
    assertTrue(input.text.isEmpty())
  }

  @Test fun fiftyMegapixelPngIsCopiedWithoutReencoding() {
    // A single repeated scanline keeps the fixture small without allocating a bitmap.
    val large = File(context.cacheDir, "large.png")
    DataOutputStream(large.outputStream()).use { output ->
      fun chunk(type: String, data: ByteArray) {
        val bytes = type.toByteArray() + data
        output.writeInt(data.size)
        output.write(bytes)
        output.writeInt(CRC32().apply { update(bytes) }.value.toInt())
      }
      output.writeLong(0x89504e470d0a1a0aUL.toLong())
      val header = ByteArrayOutputStream()
      DataOutputStream(header).apply {
        writeInt(10_000)
        writeInt(5_000)
        write(byteArrayOf(1, 0, 0, 0, 0)) // 1-bit grayscale
      }
      chunk("IHDR", header.toByteArray())
      val pixels = ByteArrayOutputStream()
      DeflaterOutputStream(pixels).use { stream ->
        val row = ByteArray(1 + 10_000 / 8)
        repeat(5_000) { stream.write(row) }
      }
      chunk("IDAT", pixels.toByteArray())
      chunk("IEND", byteArrayOf())
    }
    assertNull(receive(clip(large)))
    assertArrayEquals(large.readBytes(), files(awaitEvent()).single().readBytes())
  }

  @Test fun malformedContentIsUnsupportedAndLeavesNoPartialFile() {
    val invalid = File(context.cacheDir, "bad.jpg").apply { writeText("bad data") }
    receive(clip(invalid))
    assertEquals(mapOf("type" to "unsupported"), awaitEvent())
    assertFalse(context.cacheDir.listFiles()!!.any { it.name.startsWith("paste-") })
  }

  @Test fun consecutiveTextPastesAreNotSuppressed() {
    input.setText("start")
    input.setSelection(5)
    repeat(2) { receive(ClipData.newPlainText("plain", "👋")) }
    assertEquals(2, events.size)
    assertEquals(mapOf("type" to "text", "value" to "👋"), events.last())
    assertEquals("start👋👋", input.text.toString())
  }

  @Test @Config(sdk = [29, 34])
  fun disabledConsumesTextAndImeContentButNormalEditingStillWorks() {
    handler.disabled = true
    assertNull(receive(ClipData.newPlainText("plain", "do not paste")))
    assertNull(receive(clip(image()), ContentInfoCompat.SOURCE_INPUT_METHOD))
    assertTrue(events.isEmpty())
    assertTrue(input.text.isEmpty())
    input.append("typed")
    assertEquals("typed", input.text.toString())
    handler.disabled = false
    receive(ClipData.newPlainText("plain", "ok"))
    assertEquals("ok", events.single()["value"])
  }

  @Test fun disabledLeavesAutofillAlone() {
    handler.disabled = true
    input.setSelection(0)
    receive(ClipData.newPlainText("autofill", "address"), ContentInfoCompat.SOURCE_AUTOFILL)
    assertEquals("address", input.text.toString())
    assertTrue(events.isEmpty())
  }

  @Test fun pendingImageCannotFireAfterDisableAndReenable() {
    receive(clip(image()))
    handler.disabled = true
    handler.disabled = false
    val fresh = clip(image())
    fresh.addItem(ClipData.Item("fresh"))
    receive(fresh)
    assertEquals("fresh", awaitEvent()["text"])
  }

  @Test fun menuHidesBothPasteActionsAndKeepsCopy() {
    handler.disabled = true
    for (callback in listOf(input.customInsertionActionModeCallback, input.customSelectionActionModeCallback)) {
      val mode = TestMode()
      val menu = mode.menu
      menu.add(0, android.R.id.copy, 0, "Copy")
      val paste = menu.add(0, android.R.id.paste, 1, "Paste")
      val plain = menu.add(0, android.R.id.pasteAsPlainText, 2, "Paste plain")
      callback!!.onPrepareActionMode(mode, menu)
      assertEquals(android.R.id.copy, menu.getItem(0).itemId)
      assertEquals(1, menu.size())
      assertTrue(callback.onActionItemClicked(mode, paste))
      assertTrue(callback.onActionItemClicked(mode, plain))
    }
    assertTrue(events.isEmpty())
  }

  @Test fun menuPlainTextReplacesSelectionOnceAndDoesNotSwallowNextPaste() {
    input.setText("first last")
    input.setSelection(6, 10)
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("text", "second"))
    val mode = TestMode()
    val item = mode.menu.add(0, android.R.id.pasteAsPlainText, 0, "Paste plain")
    assertTrue(input.customSelectionActionModeCallback!!.onActionItemClicked(mode, item))
    assertEquals("first second", input.text.toString())
    assertEquals("second", events.single()["value"])
    receive(ClipData.newPlainText("text", "!"))
    assertEquals("first second!", input.text.toString())
    assertEquals(2, events.size)
  }

  @Test fun menuPasteDispatchesMixedContentAndDetachRestoresCallbacks() {
    val data = clip(image())
    data.addItem(ClipData.Item("caption"))
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(data)
    val mode = TestMode()
    val paste = mode.menu.add(0, android.R.id.paste, 0, "Paste")
    assertTrue(input.customInsertionActionModeCallback!!.onActionItemClicked(mode, paste))
    assertEquals("caption", awaitEvent()["text"])
    handler.detach()
    assertNull(input.customInsertionActionModeCallback)
    assertNull(input.customSelectionActionModeCallback)
    assertNull(ViewCompat.getOnReceiveContentMimeTypes(input))
  }

  private class TestMode : ActionMode() {
    private val actions = RoboMenu()
    override fun getMenu() = actions
    override fun getMenuInflater(): MenuInflater = error("unused")
    override fun setTitle(title: CharSequence?) {}
    override fun setTitle(resId: Int) {}
    override fun setSubtitle(subtitle: CharSequence?) {}
    override fun setSubtitle(resId: Int) {}
    override fun getTitle(): CharSequence? = null
    override fun getSubtitle(): CharSequence? = null
    override fun getCustomView(): View? = null
    override fun setCustomView(view: View?) {}
    override fun invalidate() {}
    override fun finish() {}
  }
}

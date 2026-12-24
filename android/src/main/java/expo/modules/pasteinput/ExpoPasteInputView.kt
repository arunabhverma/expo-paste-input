package expo.modules.pasteinput

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import expo.modules.kotlin.AppContext
import expo.modules.kotlin.viewevent.EventDispatcher
import expo.modules.kotlin.views.ExpoView

class ExpoPasteInputView(context: Context, appContext: AppContext) : ExpoView(context, appContext) {
  private val onPaste by EventDispatcher()
  private var textInputView: EditText? = null
  private var pasteHandler: PasteHandler? = null
  var disabled = false
    set(value) {
      field = value
      pasteHandler?.disabled = value
    }

  init {
    // Make view completely transparent and non-interactive - only monitor paste events
    setBackgroundColor(android.graphics.Color.TRANSPARENT)
    isClickable = false
    isFocusable = false
    isFocusableInTouchMode = false
    isEnabled = true // Keep enabled so children can receive events

    // Enable monitoring when view is attached
    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
      override fun onViewAttachedToWindow(v: View) {
        startMonitoring()
      }

      override fun onViewDetachedFromWindow(v: View) {
        stopMonitoring()
      }
    })
  }

  override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
    // Let the wrapper resolve its own size first, then size children to the
    // resolved content box so wrapped RN inputs can fill like a normal container.
    super.onMeasure(widthMeasureSpec, heightMeasureSpec)

    val availableWidth = (measuredWidth - paddingLeft - paddingRight).coerceAtLeast(0)
    val availableHeight = (measuredHeight - paddingTop - paddingBottom).coerceAtLeast(0)

    val childWidthSpec = MeasureSpec.makeMeasureSpec(availableWidth, MeasureSpec.EXACTLY)
    val childHeightSpec = MeasureSpec.makeMeasureSpec(availableHeight, MeasureSpec.EXACTLY)

    for (i in 0 until childCount) {
      val child = getChildAt(i)
      if (child.visibility != View.GONE) {
        child.measure(childWidthSpec, childHeightSpec)
      }
    }
  }

  override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
    val left = paddingLeft
    val top = paddingTop
    val right = (r - l - paddingRight).coerceAtLeast(left)
    val bottom = (b - t - paddingBottom).coerceAtLeast(top)

    for (i in 0 until childCount) {
      val child = getChildAt(i)
      if (child.visibility != View.GONE) {
        child.layout(left, top, right, bottom)
      }
    }
  }

  override fun onViewAdded(child: View?) {
    super.onViewAdded(child)
    // Let default container sizing recalculate after RN inserts a child.
    requestLayout()
    invalidate()

    startMonitoring()
  }

  override fun onViewRemoved(child: View?) {
    super.onViewRemoved(child)
    startMonitoring()
  }

  private fun startMonitoring() {
    val input = findTextInputInView(this)
    if (input === textInputView) return
    stopMonitoring()
    if (input != null) {
      textInputView = input
      pasteHandler = PasteHandler(input) { onPaste(it) }.also { it.disabled = disabled }
    }
  }

  private fun stopMonitoring() {
    pasteHandler?.detach()
    pasteHandler = null
    textInputView = null
  }

  private fun findTextInputInView(view: View?): EditText? {
    if (view is EditText) return view
    if (view is ViewGroup) {
      for (i in 0 until view.childCount) {
        findTextInputInView(view.getChildAt(i))?.let { return it }
      }
    }
    return null
  }
}

package com.archeion.reader.ui.main

import android.content.Context
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.IdRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import com.archeion.reader.R
import com.google.android.material.color.MaterialColors

/**
 * The bottom navigation, drawn as a bookshelf: a light board with a thin edge, where the
 * active tab gets a violet bookmark ribbon hanging from the shelf edge.
 */
class ShelfNavBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    class Item(@IdRes val id: Int, @DrawableRes val icon: Int, @StringRes val label: Int)

    private class Tab(val item: Item, val root: View, val ribbon: View, val icon: ImageView, val label: TextView)

    private val tabs = ArrayList<Tab>()
    private val activeColor = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary)
    private val idleColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant)
    private var listener: ((Int) -> Unit)? = null

    @IdRes
    var selectedId: Int = View.NO_ID
        private set

    init {
        orientation = HORIZONTAL
        background = ContextCompat.getDrawable(context, R.drawable.bg_shelf)
        minimumHeight = dp(64)
    }

    fun setItems(items: List<Item>) {
        removeAllViews()
        tabs.clear()
        items.forEach { addTab(it) }
    }

    fun setOnItemSelected(listener: (Int) -> Unit) {
        this.listener = listener
    }

    /** Marks [id] as the current tab. [animate] drops the ribbon in; off when restoring state. */
    fun select(@IdRes id: Int, animate: Boolean = true) {
        if (id == selectedId) return
        selectedId = id
        for (tab in tabs) {
            val active = tab.item.id == id
            tab.root.isSelected = active
            ImageViewCompat.setImageTintList(
                tab.icon, android.content.res.ColorStateList.valueOf(if (active) activeColor else idleColor),
            )
            tab.label.setTextColor(if (active) activeColor else idleColor)
            tab.label.setTypeface(Typeface.SERIF, if (active) Typeface.BOLD else Typeface.NORMAL)
            tab.ribbon.animate().cancel()
            if (active) {
                tab.ribbon.visibility = View.VISIBLE
                if (animate) {
                    // System animation scale applies, so "remove animations" makes this instant.
                    tab.ribbon.translationY = -tab.ribbon.height.toFloat().coerceAtLeast(dp(18).toFloat())
                    tab.ribbon.animate().translationY(0f).setDuration(RIBBON_MS)
                        .setInterpolator(DecelerateInterpolator()).start()
                } else {
                    tab.ribbon.translationY = 0f
                }
            } else {
                tab.ribbon.visibility = View.INVISIBLE
            }
        }
    }

    private fun addTab(item: Item) {
        val labelText = context.getString(item.label)
        val root = FrameLayout(context).apply {
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
            minimumHeight = dp(64)
            isClickable = true
            isFocusable = true
            contentDescription = labelText
            background = ContextCompat.getDrawable(context, selectableBackground())
            setOnClickListener {
                if (item.id != selectedId) {
                    select(item.id)
                    listener?.invoke(item.id)
                }
            }
            accessibilityDelegate = object : AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = "android.widget.TabWidget"
                    info.isSelected = host.isSelected
                }
            }
        }
        val ribbon = ImageView(context).apply {
            setImageResource(R.drawable.nav_ribbon)
            visibility = View.INVISIBLE
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        root.addView(ribbon, FrameLayout.LayoutParams(dp(14), dp(18), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            // Sits just under the shelf edge, offset left of centre like a ribbon tucked in a book.
            topMargin = dp(1)
            marginStart = dp(22)
        })
        val column = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        val icon = ImageView(context).apply { setImageResource(item.icon) }
        column.addView(icon, LayoutParams(dp(24), dp(24)))
        val label = TextView(context).apply {
            text = labelText
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.SERIF
            setPadding(0, dp(4), 0, 0)
        }
        column.addView(label, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        root.addView(column, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER,
        ).apply { topMargin = dp(6) })
        addView(root)
        tabs += Tab(item, root, ribbon, icon, label)
        ImageViewCompat.setImageTintList(icon, android.content.res.ColorStateList.valueOf(idleColor))
        label.setTextColor(idleColor)
    }

    private fun selectableBackground(): Int {
        val value = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, value, true)
        return value.resourceId
    }

    private fun dp(value: Int) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics,
    ).toInt()

    private companion object {
        const val RIBBON_MS = 220L
    }
}

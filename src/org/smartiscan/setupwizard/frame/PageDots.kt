package org.smartiscan.setupwizard.frame

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.LinearLayout
import org.smartiscan.ui.Design

/** A11 DotLayout (spec-a 6.1): 15 px dots, 10 px margin each side, #0F000000 / selected #3D000000. */
class PageDots(context: Context, count: Int) : LinearLayout(context) {
    init {
        orientation = HORIZONTAL
        val d = Design.px(context, 15f)
        val m = Design.px(context, 10f)
        repeat(count) {
            addView(View(context), LayoutParams(d, d).apply { leftMargin = m; rightMargin = m })
        }
        select(0)
    }

    fun select(index: Int) {
        for (i in 0 until childCount) {
            getChildAt(i).background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (i == index) 0x3D000000 else 0x0F000000)
            }
        }
    }
}

package com.myscript.auto

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class FloatUi(private val ctx: Context, private val svc: AutoService) {

    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var panel: LinearLayout? = null
    private var status: TextView? = null

    fun show() {
        if (panel != null) return
        val root = LinearLayout(ctx)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.parseColor("#DD202020"))
        root.setPadding(12, 8, 12, 8)

        val handle = TextView(ctx)
        handle.text = "≡ 拖动 / 脚本助手"
        handle.setTextColor(Color.WHITE)
        handle.textSize = 12f
        root.addView(handle)

        val st = TextView(ctx)
        st.text = "就绪"
        st.setTextColor(Color.parseColor("#FFD54F"))
        st.textSize = 11f
        root.addView(st)
        status = st

        val row1 = LinearLayout(ctx)
        row1.orientation = LinearLayout.HORIZONTAL
        row1.addView(btn("●录制") { svc.toggleRecord() })
        row1.addView(btn("■停止") { svc.stopAll() })
        root.addView(row1)

        val row2 = LinearLayout(ctx)
        row2.orientation = LinearLayout.HORIZONTAL
        row2.addView(btn("▶运行") { svc.pickAndRun() })
        row2.addView(btn("隐藏") { hide() })
        root.addView(row2)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.x = 20
        params.y = 200

        var dx = 0f
        var dy = 0f
        var sx = 0
        var sy = 0
        handle.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    dx = e.rawX; dy = e.rawY; sx = params.x; sy = params.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = sx + (e.rawX - dx).toInt()
                    params.y = sy + (e.rawY - dy).toInt()
                    try {
                        wm.updateViewLayout(root, params)
                    } catch (_: Exception) {
                    }
                    true
                }
                else -> false
            }
        }

        try {
            wm.addView(root, params)
            panel = root
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun hide() {
        panel?.let {
            try {
                wm.removeView(it)
            } catch (_: Exception) {
            }
        }
        panel = null
    }

    fun setStatus(s: String) {
        status?.post { status?.text = s }
    }

    private fun btn(t: String, f: () -> Unit): Button {
        val b = Button(ctx)
        b.text = t
        b.textSize = 11f
        b.minWidth = 0
        b.minimumWidth = 0
        b.setPadding(14, 4, 14, 4)
        b.setOnClickListener { f() }
        val p = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        p.setMargins(4, 4, 4, 4)
        b.layoutParams = p
        return b
    }
}

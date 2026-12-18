package com.myscript.auto

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

class FloatUi(private val ctx: Context, private val svc: AutoService) {

    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var panel: LinearLayout? = null
    private var status: TextView? = null
    private var recBtn: Button? = null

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
        val rb = btn("●录制") { svc.toggleRecord() }
        recBtn = rb
        row1.addView(rb)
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
        recBtn = null
    }

    fun setStatus(s: String) {
        status?.post { status?.text = s }
    }

    fun setRecording(on: Boolean) {
        recBtn?.post {
            recBtn?.text = if (on) "■结束录制" else "●录制"
        }
    }

    // ================= 屏幕取点 =================
    fun pickPoint(cb: (Int, Int) -> Unit) {
        val root = LinearLayout(ctx)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.parseColor("#22000000"))

        val bar = LinearLayout(ctx)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setBackgroundColor(Color.parseColor("#EE202020"))
        bar.setPadding(16, 40, 16, 10)
        val tip = TextView(ctx)
        tip.text = "点击屏幕上的目标位置取坐标"
        tip.setTextColor(Color.WHITE)
        tip.textSize = 14f
        tip.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        bar.addView(tip)
        bar.addView(btn("取消") { remove(root) })
        root.addView(bar)

        val area = object : View(ctx) {
            val paint = Paint().apply { isAntiAlias = true; textSize = 34f }
            override fun onDraw(c: Canvas) {
                paint.color = Color.parseColor("#FFD54F")
                c.drawText("点这里 → 自动填入 X / Y", 40f, 100f, paint)
            }
        }
        area.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_DOWN) {
                val x = e.rawX.toInt()
                val y = e.rawY.toInt()
                remove(root)
                cb(x, y)
            }
            true
        }
        root.addView(area, LinearLayout.LayoutParams(-1, 0, 1f))

        add(root)
    }

    // ================= 截图框选模板 =================
    fun cropTemplate(screen: Bitmap, cb: (String) -> Unit) {
        val root = LinearLayout(ctx)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.parseColor("#EE111111"))

        val tip = TextView(ctx)
        tip.text = "手指在图上拖一个框，框住要识别的按钮/图案，然后点「保存模板」"
        tip.setTextColor(Color.WHITE)
        tip.textSize = 13f
        tip.setPadding(16, 44, 16, 8)
        root.addView(tip)

        val iv = object : ImageView(ctx) {
            var x1 = 0f; var y1 = 0f; var x2 = 0f; var y2 = 0f
            val paint = Paint().apply {
                color = Color.RED; style = Paint.Style.STROKE; strokeWidth = 5f
            }
            override fun onDraw(c: Canvas) {
                super.onDraw(c)
                c.drawRect(min(x1, x2), min(y1, y2), max(x1, x2), max(y1, y2), paint)
            }
        }
        iv.setImageBitmap(screen)
        iv.scaleType = ImageView.ScaleType.FIT_CENTER
        iv.adjustViewBounds = true
        iv.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { iv.x1 = e.x; iv.y1 = e.y; iv.x2 = e.x; iv.y2 = e.y }
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> { iv.x2 = e.x; iv.y2 = e.y }
            }
            iv.invalidate()
            true
        }
        root.addView(iv, LinearLayout.LayoutParams(-1, 0, 1f))

        val bar = LinearLayout(ctx)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setPadding(16, 8, 16, 24)
        bar.addView(btn("保存模板") {
            val m = FloatArray(9)
            iv.imageMatrix.getValues(m)
            val sc = m[Matrix.MSCALE_X]
            val tx = m[Matrix.MTRANS_X]
            val ty = m[Matrix.MTRANS_Y]
            if (sc <= 0f) { svc.toast("图片未就绪"); return@btn }
            val l = ((min(iv.x1, iv.x2) - tx) / sc).toInt().coerceIn(0, screen.width - 1)
            val t = ((min(iv.y1, iv.y2) - ty) / sc).toInt().coerceIn(0, screen.height - 1)
            val r = ((max(iv.x1, iv.x2) - tx) / sc).toInt().coerceIn(l + 1, screen.width)
            val b = ((max(iv.y1, iv.y2) - ty) / sc).toInt().coerceIn(t + 1, screen.height)
            if (r - l < 8 || b - t < 8) { svc.toast("框太小了，请拖大一点"); return@btn }
            try {
                val cut = Bitmap.createBitmap(screen, l, t, r - l, b - t)
                val name = System.currentTimeMillis().toString()
                FileOutputStream(Store.tplFile(ctx, name)).use {
                    cut.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                svc.log("模板已保存 $name (${r - l}x${b - t})")
                remove(root)
                cb(name)
            } catch (e: Exception) {
                svc.toast("保存失败：${e.message}")
            }
        })
        bar.addView(btn("取消") { remove(root); cb("") })
        root.addView(bar)

        add(root)
    }

    private fun add(v: View) {
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        p.gravity = Gravity.TOP or Gravity.START
        try {
            wm.addView(v, p)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun remove(v: View) {
        try {
            wm.removeView(v)
        } catch (_: Exception) {
        }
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

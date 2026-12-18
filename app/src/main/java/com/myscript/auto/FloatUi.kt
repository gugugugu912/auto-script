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
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class FloatUi(private val ctx: Context, private val svc: AutoService) {

    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var panel: LinearLayout? = null
    private var bubble: TextView? = null
    private var status: TextView? = null
    private var recBtn: Button? = null
    private var listWrap: ScrollView? = null
    private var listBox: LinearLayout? = null
    private var listBtn: Button? = null
    private var listShown = false

    private var px = 20
    private var py = 200

    private fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    /** 整框可拖动的容器 */
    private inner class DragFrame(c: Context) : LinearLayout(c) {
        var downX = 0f
        var downY = 0f
        var sx = 0
        var sy = 0
        var dragging = false
        var onMove: ((Int, Int) -> Unit)? = null
        private val slop = ViewConfiguration.get(c).scaledTouchSlop * 2

        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; sx = px; sy = py; dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging && (abs(e.rawX - downX) > slop || abs(e.rawY - downY) > slop)) {
                        dragging = true
                        return true
                    }
                }
            }
            return dragging
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    onMove?.invoke(sx + (e.rawX - downX).toInt(), sy + (e.rawY - downY).toInt())
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
            }
            return true
        }
    }

    fun show() {
        removeBubble()
        if (panel != null) return

        val root = DragFrame(ctx)
        root.orientation = LinearLayout.VERTICAL
        root.background = ParamUi.bg(ctx, "#E8EAF6FF", 16)
        root.setPadding(dp(10), dp(8), dp(10), dp(8))

        val handle = TextView(ctx)
        handle.text = "≡ 脚本助手（任意处可拖动）"
        handle.setTextColor(Color.parseColor("#0D47A1"))
        handle.textSize = 12f
        root.addView(handle)

        val st = TextView(ctx)
        st.text = "就绪"
        st.setTextColor(Color.parseColor("#1565C0"))
        st.textSize = 11f
        root.addView(st)
        status = st

        val row1 = LinearLayout(ctx)
        row1.orientation = LinearLayout.HORIZONTAL
        val rb = ParamUi.button(ctx, "●录制") { svc.toggleRecord() }
        recBtn = rb
        row1.addView(rb)
        row1.addView(ParamUi.button(ctx, "■停止") { svc.stopAll() })
        root.addView(row1)

        val row2 = LinearLayout(ctx)
        row2.orientation = LinearLayout.HORIZONTAL
        val lb = ParamUi.button(ctx, "脚本列表 ▾") { toggleList() }
        listBtn = lb
        row2.addView(lb)
        row2.addView(ParamUi.button(ctx, "最小化") { minimize() })
        root.addView(row2)

        val lw = ScrollView(ctx)
        val lbox = LinearLayout(ctx)
        lbox.orientation = LinearLayout.VERTICAL
        lw.addView(lbox)
        lw.visibility = View.GONE
        root.addView(lw, LinearLayout.LayoutParams(-1, dp(200)))
        listWrap = lw
        listBox = lbox

        val params = WindowManager.LayoutParams(
            dp(250), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.x = px
        params.y = py

        root.onMove = { nx, ny ->
            px = nx; py = ny
            params.x = nx; params.y = ny
            try { wm.updateViewLayout(root, params) } catch (_: Exception) {}
        }

        try {
            wm.addView(root, params)
            panel = root
            refreshList()
        } catch (e: Exception) { e.printStackTrace() }
    }

    fun refreshList() {
        val box = listBox ?: return
        box.removeAllViews()
        val all = Store.load(ctx)
        if (all.isEmpty()) {
            val t = TextView(ctx)
            t.text = "还没有脚本"
            t.textSize = 11f
            box.addView(t)
            return
        }
        for (s in all) {
            val row = LinearLayout(ctx)
            row.orientation = LinearLayout.HORIZONTAL
            val name = TextView(ctx)
            name.text = "${s.name}(${s.steps.size})"
            name.textSize = 11f
            name.setTextColor(Color.parseColor("#0D47A1"))
            name.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            row.addView(name)
            row.addView(ParamUi.button(ctx, "▶") { svc.run(s.id, 3000) })
            row.addView(ParamUi.button(ctx, "编辑") { OverlayEditor(ctx, svc).open(s.id) })
            box.addView(row)
        }
    }

    private fun toggleList() {
        listShown = !listShown
        listWrap?.visibility = if (listShown) View.VISIBLE else View.GONE
        listBtn?.text = if (listShown) "脚本列表 ▴" else "脚本列表 ▾"
        if (listShown) refreshList()
    }

    /** 缩略悬浮球 */
    fun minimize() {
        panel?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        panel = null
        status = null
        recBtn = null
        listWrap = null
        listBox = null
        listBtn = null
        if (bubble != null) return

        val b = TextView(ctx)
        b.text = "脚本"
        b.textSize = 12f
        b.gravity = Gravity.CENTER
        b.setTextColor(Color.parseColor("#0D47A1"))
        b.background = ParamUi.bg(ctx, "#E8EAF6FF", 18)
        val p = WindowManager.LayoutParams(
            dp(52), dp(52),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        p.gravity = Gravity.TOP or Gravity.START
        p.x = px; p.y = py

        var dx = 0f; var dy = 0f; var sx = 0; var sy = 0; var moved = false
        b.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dx = e.rawX; dy = e.rawY; sx = p.x; sy = p.y; moved = false; true
                }
                MotionEvent.ACTION_MOVE -> {
                    val mx = (e.rawX - dx).toInt(); val my = (e.rawY - dy).toInt()
                    if (abs(mx) > dp(6) || abs(my) > dp(6)) moved = true
                    p.x = sx + mx; p.y = sy + my
                    px = p.x; py = p.y
                    try { wm.updateViewLayout(b, p) } catch (_: Exception) {}
                    true
                }
                MotionEvent.ACTION_UP -> { if (!moved) show(); true }
                else -> false
            }
        }
        try { wm.addView(b, p); bubble = b } catch (e: Exception) { e.printStackTrace() }
    }

    private fun removeBubble() {
        bubble?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        bubble = null
    }

    fun hide() {
        panel?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        panel = null
        removeBubble()
        status = null; recBtn = null; listWrap = null; listBox = null; listBtn = null
    }

    fun setStatus(s: String) { status?.post { status?.text = s } }

    fun setRecording(on: Boolean) {
        recBtn?.post { recBtn?.text = if (on) "■结束录制" else "●录制" }
    }

    // ================= 屏幕取点 =================
    fun pickPoint(cb: (Int, Int) -> Unit) {
        val root = LinearLayout(ctx)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.parseColor("#22000000"))

        val bar = LinearLayout(ctx)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.background = ParamUi.bg(ctx, "#E8EAF6FF", 0)
        bar.setPadding(dp(12), dp(36), dp(12), dp(10))
        val tip = TextView(ctx)
        tip.text = "点击目标位置取坐标"
        tip.setTextColor(Color.parseColor("#0D47A1"))
        tip.textSize = 14f
        tip.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        bar.addView(tip)
        bar.addView(ParamUi.button(ctx, "取消") { remove(root) })
        root.addView(bar)

        val area = object : View(ctx) {
            val paint = Paint().apply { isAntiAlias = true; textSize = 34f; color = Color.parseColor("#FFD54F") }
            override fun onDraw(c: Canvas) { c.drawText("点这里 → 自动填入 X / Y", 40f, 100f, paint) }
        }
        area.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_DOWN) {
                val x = e.rawX.toInt(); val y = e.rawY.toInt()
                remove(root); cb(x, y)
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
        tip.text = "拖一个框框住要识别的图案，然后点「保存模板」"
        tip.setTextColor(Color.WHITE)
        tip.textSize = 13f
        tip.setPadding(dp(14), dp(40), dp(14), dp(8))
        root.addView(tip)

        val iv = object : ImageView(ctx) {
            var x1 = 0f; var y1 = 0f; var x2 = 0f; var y2 = 0f
            val paint = Paint().apply { color = Color.RED; style = Paint.Style.STROKE; strokeWidth = 5f }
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
            iv.invalidate(); true
        }
        root.addView(iv, LinearLayout.LayoutParams(-1, 0, 1f))

        val bar = LinearLayout(ctx)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setPadding(dp(14), dp(8), dp(14), dp(24))
        bar.addView(ParamUi.button(ctx, "保存模板") {
            val m = FloatArray(9)
            iv.imageMatrix.getValues(m)
            val sc = m[Matrix.MSCALE_X]; val tx = m[Matrix.MTRANS_X]; val ty = m[Matrix.MTRANS_Y]
            if (sc <= 0f) { svc.toast("图片未就绪"); return@button }
            val l = ((min(iv.x1, iv.x2) - tx) / sc).toInt().coerceIn(0, screen.width - 1)
            val t = ((min(iv.y1, iv.y2) - ty) / sc).toInt().coerceIn(0, screen.height - 1)
            val r = ((max(iv.x1, iv.x2) - tx) / sc).toInt().coerceIn(l + 1, screen.width)
            val b = ((max(iv.y1, iv.y2) - ty) / sc).toInt().coerceIn(t + 1, screen.height)
            if (r - l < 8 || b - t < 8) { svc.toast("框太小了"); return@button }
            try {
                val cut = Bitmap.createBitmap(screen, l, t, r - l, b - t)
                val name = System.currentTimeMillis().toString()
                FileOutputStream(Store.tplFile(ctx, name)).use { cut.compress(Bitmap.CompressFormat.PNG, 100, it) }
                svc.log("模板已保存 $name")
                remove(root); cb(name)
            } catch (e: Exception) { svc.toast("保存失败：${e.message}") }
        })
        bar.addView(ParamUi.button(ctx, "取消") { remove(root); cb("") })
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
        try { wm.addView(v, p) } catch (e: Exception) { e.printStackTrace() }
    }

    private fun remove(v: View) { try { wm.removeView(v) } catch (_: Exception) {} }
}

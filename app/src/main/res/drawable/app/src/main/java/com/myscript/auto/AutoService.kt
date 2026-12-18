package com.myscript.auto

import android.accessibilityservice.AccessibilityService
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

class AutoService : AccessibilityService() {

    companion object {
        var instance: AutoService? = null
    }

    val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var engine: Engine? = null
    private var floatUi: FloatUi? = null

    private var recording = false
    private var recScript: Script? = null
    private var lastRec = 0L
    private val logs = ArrayDeque<String>()

    override fun onServiceConnected() {
        instance = this
        floatUi = FloatUi(this, this)
        floatUi?.show()
        toast("脚本助手已启用")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        floatUi?.hide()
        instance = null
        scope.cancel()
        return super.onUnbind(intent)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    fun log(s: String) {
        mainHandler.post {
            logs.addLast(s)
            while (logs.size > 200) logs.removeFirst()
            floatUi?.setStatus(s)
        }
    }

    fun logText(): String = logs.joinToString("\n")

    fun toast(s: String) {
        mainHandler.post {
            Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
        }
    }

    fun toggleRecord() {
        if (recording) {
            recording = false
            recScript?.let { Store.put(this, it) }
            toast("录制结束：${recScript?.name}（${recScript?.steps?.size ?: 0}步）")
            floatUi?.setStatus("录制已保存")
            recScript = null
        } else {
            val name = "录制 " + SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
            recScript = Script(name = name)
            recording = true
            toast("开始录制，请正常操作手机")
            floatUi?.setStatus("● 录制中…")
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!recording || event == null) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return
        val now = System.currentTimeMillis()
        if (now - lastRec < 250) return

        val s = recScript ?: return
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                val n = event.source ?: return
                val text = n.text?.toString() ?: n.contentDescription?.toString() ?: ""
                val id = n.viewIdResourceName ?: ""
                val b = Rect()
                n.getBoundsInScreen(b)
                val st: Step = if (text.isNotEmpty() && text.length < 30) {
                    Step("clickText", mutableMapOf("text" to text, "index" to "0"))
                } else if (id.isNotEmpty()) {
                    Step("clickId", mutableMapOf("id" to id, "index" to "0"))
                } else {
                    Step("click", mutableMapOf("x" to b.centerX().toString(), "y" to b.centerY().toString()))
                }
                s.steps.add(Step("wait", mutableMapOf("ms" to "600")))
                s.steps.add(st)
                lastRec = now
                floatUi?.setStatus("● 已录 ${s.steps.size / 2} 步")
            }
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                val t = event.text?.joinToString("") ?: return
                if (t.isEmpty()) return
                val id = event.source?.viewIdResourceName ?: ""
                val last = s.steps.lastOrNull()
                if (last != null && last.type == "input") {
                    last.p["text"] = t
                } else {
                    s.steps.add(Step("input", mutableMapOf("text" to t, "id" to id)))
                }
                lastRec = now
            }
        }
    }

    fun stopAll() {
        engine?.stopped = true
        floatUi?.setStatus("已停止")
        toast("已停止")
    }

    fun pickAndRun() {
        val list = Store.load(this)
        if (list.isEmpty()) {
            toast("还没有脚本")
            return
        }
        val names = list.map { it.name }.toTypedArray()
        val d = AlertDialog.Builder(this)
            .setTitle("选择要运行的脚本")
            .setItems(names) { _, i -> run(list[i].id, 2000) }
            .setNegativeButton("取消", null)
            .create()
        d.window?.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        d.show()
    }

    fun run(id: String, delayMs: Long) {
        val running = engine
        if (running != null && !running.stopped) {
            toast("正在运行中，请先停止")
            return
        }
        val s = Store.get(this, id)
        if (s == null) {
            toast("脚本不存在")
            return
        }
        val e = Engine(this)
        engine = e
        toast("${delayMs / 1000}秒后开始，请切到目标App")
        scope.launch {
            delay(delayMs)
            try {
                e.runScript(s)
            } catch (ex: Exception) {
                log("出错：${ex.message}")
            }
            if (!e.stopped) log("运行完成")
            floatUi?.setStatus(if (e.stopped) "已停止" else "运行完成")
            e.stopped = true
        }
    }

    suspend fun shot(): Bitmap? {
        if (Build.VERSION.SDK_INT < 30) return null
        return withTimeoutOrNull(6000) {
            suspendCancellableCoroutine { cont ->
                try {
                    takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor,
                        object : TakeScreenshotCallback {
                            override fun onSuccess(res: ScreenshotResult) {
                                val hb = res.hardwareBuffer
                                val bmp = Bitmap.wrapHardwareBuffer(hb, res.colorSpace)
                                    ?.copy(Bitmap.Config.ARGB_8888, false)
                                hb.close()
                                if (cont.isActive) cont.resume(bmp)
                            }
                            override fun onFailure(code: Int) {
                                if (cont.isActive) cont.resume(null)
                            }
                        })
                } catch (e: Exception) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    fun loadTpl(name: String): Bitmap? {
        if (name.isEmpty()) return null
        val f = Store.tplFile(this, name)
        if (!f.exists()) return null
        return BitmapFactory.decodeFile(f.absolutePath)
    }

    // ===== 供编辑页调用：屏幕取点 =====
    fun pickPoint(cb: (Int, Int) -> Unit) {
        mainHandler.post {
            val ui = floatUi
            if (ui == null) {
                toast("悬浮面板未就绪，请重新开启无障碍")
                return@post
            }
            ui.pickPoint(cb)
        }
    }

    // ===== 供编辑页调用：延时截图后框选模板 =====
    fun captureTemplate(delayMs: Long, cb: (String) -> Unit) {
        scope.launch {
            toast("${delayMs / 1000}秒后截图，请切到目标界面")
            delay(delayMs)
            val bmp = shot()
            if (bmp == null) {
                toast("截图失败（需安卓11+且无障碍已开启）")
                cb("")
                return@launch
            }
            val ui = floatUi
            if (ui == null) {
                toast("悬浮面板未就绪")
                cb("")
                return@launch
            }
            ui.cropTemplate(bmp) { name -> cb(name) }
        }
    }
}

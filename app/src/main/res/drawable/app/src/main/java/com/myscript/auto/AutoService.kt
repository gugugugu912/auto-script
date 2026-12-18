package com.myscript.auto

import android.accessibilityservice.AccessibilityService
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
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

        /** 系统层面判断无障碍是否真的开启 */
        fun enabled(c: Context): Boolean {
            return try {
                val s = Settings.Secure.getString(
                    c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                ) ?: return false
                s.contains(c.packageName)
            } catch (e: Exception) { false }
        }
    }

    val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var engine: Engine? = null
    private var floatUi: FloatUi? = null

    private var recording = false
    private var recScript: Script? = null
    private var lastRec = 0L
    private var lastPkg = ""
    private var lastClickKey = ""
    private val logs = ArrayDeque<String>()

    override fun onServiceConnected() {
        instance = this
        floatUi = FloatUi(this, this)
        floatUi?.show()
        toast("脚本助手已启用")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (recording) {
            recording = false
            recScript?.let { if (it.steps.isNotEmpty()) Store.put(this, it) }
            recScript = null
        }
        floatUi?.hide()
        instance = null
        scope.cancel()
        return super.onUnbind(intent)
    }

    override fun onInterrupt() {}

    override fun onDestroy() { instance = null; super.onDestroy() }

    fun log(s: String) {
        mainHandler.post {
            logs.addLast(s)
            while (logs.size > 200) logs.removeFirst()
            floatUi?.setStatus(s)
        }
    }

    fun logText(): String = logs.joinToString("\n")

    fun toast(s: String) {
        mainHandler.post { Toast.makeText(this, s, Toast.LENGTH_SHORT).show() }
    }

    fun isRecording(): Boolean = recording

    /** 召回悬浮窗（从缩略球或隐藏状态） */
    fun showPanel() {
        mainHandler.post {
            if (floatUi == null) floatUi = FloatUi(this, this)
            floatUi?.show()
        }
    }

    fun openEditor(id: String) {
        mainHandler.post { OverlayEditor(this, this).open(id) }
    }

    // ================= 录制 =================
    fun toggleRecord() { if (recording) stopRecord() else startRecord() }

    fun startRecord() {
        if (recording) { toast("已经在录制中了"); return }
        val name = "录制 " + SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        recScript = Script(name = name)
        recording = true
        lastRec = 0L; lastPkg = ""; lastClickKey = ""
        floatUi?.setRecording(true)
        floatUi?.setStatus("● 录制中… 0 步")
        toast("开始录制，完成后点「■停止」")
        log("开始录制：$name")
    }

    fun stopRecord() {
        if (!recording) { toast("当前没有在录制"); return }
        recording = false
        floatUi?.setRecording(false)
        val s = recScript
        recScript = null
        if (s == null || s.steps.isEmpty()) {
            floatUi?.setStatus("录制结束：0 步")
            toast("没录到动作。自绘/游戏界面请用「取点」或「识别图片」")
            return
        }
        floatUi?.setStatus("录制结束：${s.steps.size} 步")
        askSave(s)
    }

    private fun askSave(s: Script) {
        val pad = ParamUi.dp(this, 16)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(pad, pad / 2, pad, 0)

        box.addView(ParamUi.label(this, "脚本名称"))
        val et = EditText(this)
        et.setText(s.name); et.setSingleLine(true)
        box.addView(et)

        val count = s.steps.count { it.type != "wait" }
        val info = TextView(this)
        info.text = "共 ${s.steps.size} 步（有效动作 $count 个）\n预览："
        info.textSize = 12f
        info.setPadding(0, pad / 2, 0, 4)
        box.addView(info)

        val preview = TextView(this)
        val sb = StringBuilder()
        var shown = 0
        for (st in s.steps) {
            if (st.type == "wait") continue
            shown++
            if (shown > 12) { sb.append("…（其余省略）\n"); break }
            sb.append(shown).append(". ").append(st.desc()).append('\n')
        }
        preview.text = sb.toString()
        preview.textSize = 11f
        preview.setTextColor(Color.DKGRAY)
        val sv = ScrollView(this)
        sv.addView(preview)
        box.addView(sv, LinearLayout.LayoutParams(-1, ParamUi.dp(this, 150)))

        val d = AlertDialog.Builder(this)
            .setTitle("录制结束，要保存吗？")
            .setView(box)
            .setCancelable(false)
            .setPositiveButton("保存") { _, _ ->
                val n = et.text.toString().trim()
                if (n.isNotEmpty()) s.name = n
                Store.put(this, s)
                floatUi?.setStatus("已保存：${s.steps.size} 步")
                floatUi?.refreshList()
                toast("已保存「${s.name}」")
                log("录制保存：${s.name}")
            }
            .setNegativeButton("放弃") { _, _ ->
                floatUi?.setStatus("录制已放弃")
                toast("已放弃本次录制")
            }
            .setNeutralButton("继续录制") { _, _ ->
                recScript = s
                recording = true
                lastClickKey = ""
                floatUi?.setRecording(true)
                floatUi?.setStatus("● 录制中… ${s.steps.count { it.type != "wait" }} 步")
            }
            .create()
        d.window?.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        d.show()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!recording || event == null) return
        val s = recScript ?: return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || pkg.contains("systemui")) return
        val now = System.currentTimeMillis()

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                if (pkg == lastPkg) return
                lastPkg = pkg
                if (now - lastRec < 300) return
                s.steps.add(Step("launch", mutableMapOf("pkg" to pkg)))
                s.steps.add(Step("wait", mutableMapOf("ms" to "2500")))
                lastRec = now; lastClickKey = ""
                updateRecStatus(s)
            }
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                val n = event.source ?: return
                val text = try { n.text?.toString() ?: n.contentDescription?.toString() ?: "" } catch (_: Exception) { "" }
                val id = try { n.viewIdResourceName ?: "" } catch (_: Exception) { "" }
                val b = Rect()
                try { n.getBoundsInScreen(b) } catch (_: Exception) {}
                if (b.width() <= 0 || b.height() <= 0) return
                val key = "$pkg|$text|$id|${b.centerX()}|${b.centerY()}"
                if (key == lastClickKey && now - lastRec < 600) return
                lastClickKey = key
                val st: Step = when {
                    text.isNotEmpty() && text.length < 30 -> Step("clickText", mutableMapOf("text" to text, "index" to "0"))
                    id.isNotEmpty() -> Step("clickId", mutableMapOf("id" to id, "index" to "0"))
                    else -> Step("click", mutableMapOf("x" to b.centerX().toString(), "y" to b.centerY().toString()))
                }
                s.steps.add(st)
                s.steps.add(Step("wait", mutableMapOf("ms" to "800")))
                lastRec = now
                updateRecStatus(s)
            }
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                val t = event.text?.joinToString("") ?: return
                if (t.isEmpty()) return
                val id = try { event.source?.viewIdResourceName ?: "" } catch (_: Exception) { "" }
                val last = s.steps.lastOrNull()
                if (last != null && last.type == "input") last.p["text"] = t
                else {
                    s.steps.add(Step("input", mutableMapOf("text" to t, "id" to id)))
                    s.steps.add(Step("wait", mutableMapOf("ms" to "500")))
                }
                lastRec = now
                updateRecStatus(s)
            }
        }
    }

    private fun updateRecStatus(s: Script) {
        floatUi?.setStatus("● 录制中… ${s.steps.count { it.type != "wait" }} 步")
    }

    fun stopAll() {
        var did = false
        if (recording) { stopRecord(); did = true }
        val e = engine
        if (e != null && !e.stopped) { e.stopped = true; floatUi?.setStatus("已停止执行"); did = true }
        if (!did) { floatUi?.setStatus("就绪"); toast("当前没有录制或运行中的任务") }
    }

    fun pickAndRun() {
        val list = Store.load(this)
        if (list.isEmpty()) { toast("还没有脚本"); return }
        val names = list.map { it.name }.toTypedArray()
        val d = AlertDialog.Builder(this)
            .setTitle("选择要运行的脚本")
            .setItems(names) { _, i -> run(list[i].id, 2000) }
            .setNegativeButton("取消", null).create()
        d.window?.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        d.show()
    }

    fun run(id: String, delayMs: Long) {
        if (recording) { toast("正在录制中，请先点■停止"); return }
        val running = engine
        if (running != null && !running.stopped) { toast("正在运行中，请先停止"); return }
        val s = Store.get(this, id) ?: run { toast("脚本不存在"); return }
        val e = Engine(this)
        engine = e
        toast("${delayMs / 1000}秒后开始，请切到目标App")
        scope.launch {
            delay(delayMs)
            try { e.runScript(s) } catch (ex: Exception) { log("出错：${ex.message}") }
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
                            override fun onFailure(code: Int) { if (cont.isActive) cont.resume(null) }
                        })
                } catch (e: Exception) { if (cont.isActive) cont.resume(null) }
            }
        }
    }

    fun loadTpl(name: String): Bitmap? {
        if (name.isEmpty()) return null
        val f = Store.tplFile(this, name)
        if (!f.exists()) return null
        return BitmapFactory.decodeFile(f.absolutePath)
    }

    fun pickPoint(cb: (Int, Int) -> Unit) {
        mainHandler.post {
            if (floatUi == null) floatUi = FloatUi(this, this)
            floatUi?.pickPoint(cb)
        }
    }

    fun captureTemplate(delayMs: Long, cb: (String) -> Unit) {
        scope.launch {
            toast("${delayMs / 1000}秒后截图，请切到目标界面")
            delay(delayMs)
            val bmp = shot()
            if (bmp == null) { toast("截图失败（需安卓11+且无障碍已开）"); cb(""); return@launch }
            if (floatUi == null) floatUi = FloatUi(this, this)
            floatUi?.cropTemplate(bmp) { name -> cb(name) }
        }
    }
}

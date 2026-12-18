package com.myscript.auto

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class Engine(private val svc: AutoService) {

    var stopped = false
    private var depth = 0

    private val recognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    private fun log(s: String) = svc.log(s)
    private val screenW get() = svc.resources.displayMetrics.widthPixels
    private val screenH get() = svc.resources.displayMetrics.heightPixels

    suspend fun runScript(s: Script) {
        if (depth > 6) { log("调用层级过深，已中止"); return }
        depth++
        try {
            val times = if (s.repeat < 1) 1 else s.repeat
            for (r in 1..times) {
                if (stopped) break
                log("【${s.name}】第 $r/$times 轮")
                runList(s.steps)
                if (stopped) break
                if (r < times) delay(if (s.intervalMs < 0) 0 else s.intervalMs)
            }
        } finally { depth-- }
    }

    private suspend fun runList(list: List<Step>) {
        for (st in list) {
            if (stopped) return
            exec(st)
        }
    }

    private suspend fun exec(st: Step) {
        if (stopped) return
        log("→ ${st.desc()}")
        when (st.type) {
            "wait" -> delay(st.i("ms", 1000).toLong().coerceAtLeast(0))
            "click" -> tap(st.i("x", 0).toFloat(), st.i("y", 0).toFloat())
            "clickText" -> {
                val n = findByText(st.s("text"), st.i("index", 0))
                if (n == null) log("未找到文字：${st.s("text")}") else clickNode(n)
            }
            "clickId" -> {
                val n = findById(st.s("id"), st.i("index", 0))
                if (n == null) log("未找到ID：${st.s("id")}") else clickNode(n)
            }
            "swipe" -> swipe(
                st.i("x1", 0).toFloat(), st.i("y1", 0).toFloat(),
                st.i("x2", 0).toFloat(), st.i("y2", 0).toFloat(),
                st.i("ms", 300).toLong()
            )
            "input" -> input(st.s("text"), st.s("id"))
            "launch" -> launch(st.s("pkg"))
            "back" -> { svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK); delay(400) }
            "home" -> { svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME); delay(600) }
            "toast" -> svc.toast(st.s("text"))
            "stop" -> { stopped = true }

            "image" -> {
                val tpl = svc.loadTpl(st.s("img"))
                if (tpl == null) log("模板图不存在：${st.s("img")}")
                else {
                    val th = st.i("threshold", 80)
                    val p = retryFind(st.i("retry", 5)) { shot -> Vision.find(shot, tpl, th) }
                    if (p == null) log("图片未匹配")
                    else if (st.b("click")) tap(p.x.toFloat(), p.y.toFloat())
                }
            }

            "ocr" -> {
                val kw = st.s("keyword")
                val r = retryFind(st.i("retry", 3)) { shot -> ocrFind(shot, kw) }
                if (r == null) log("未识别到文字：$kw")
                else {
                    log("文字命中区域 ${r.left},${r.top}-${r.right},${r.bottom}")
                    if (st.b("click")) tap(r.centerX().toFloat(), r.centerY().toFloat())
                }
            }

            "if" -> {
                val ok = condition(st)
                log("条件结果：$ok → 走「${if (ok) "成立" else "否则"}」分支")
                if (ok) runList(st.kids) else runList(st.els)
            }

            "loop" -> {
                val c = st.i("count", 1).coerceIn(1, 1000)
                for (i in 1..c) {
                    if (stopped) return
                    log("循环 $i/$c")
                    runList(st.kids)
                    if (stopped) return
                    delay(150)
                }
            }

            "call" -> {
                val sid = st.s("sid")
                if (sid.isEmpty()) log("未选择被调用脚本")
                else {
                    val target = Store.get(svc, sid)
                    if (target == null) log("被调用脚本不存在") else runScript(target)
                }
            }

            else -> log("未知步骤：${st.type}")
        }
        delay(120)
    }

    private suspend fun condition(st: Step): Boolean {
        val cond = st.s("cond", "text")
        for (i in 1..3) {
            if (stopped) return false
            val ok = when (cond) {
                "text" -> findByText(st.s("text"), 0) != null
                "image" -> {
                    val tpl = svc.loadTpl(st.s("img"))
                    if (tpl == null) false
                    else retryFind(1) { shot -> Vision.find(shot, tpl, st.i("threshold", 80)) } != null
                }
                "ocr" -> retryFind(1) { shot -> ocrFind(shot, st.s("text")) } != null
                else -> false
            }
            if (ok) return true
            if (i < 3) delay(800)
        }
        return false
    }

    private suspend fun <T> retryFind(times: Int, block: suspend (Bitmap) -> T?): T? {
        val n = times.coerceIn(1, 60)
        for (i in 1..n) {
            if (stopped) return null
            val shot = svc.shot()
            if (shot == null) { log("截屏失败(需Android11+)"); return null }
            val r = try { block(shot) } catch (e: Exception) { log("识别出错:${e.message}"); null }
            shot.recycle()
            if (r != null) return r
            if (i < n) delay(950)
        }
        return null
    }

    /** 直接在原始截图上识别，返回命中文字的屏幕矩形 */
    private suspend fun ocrFind(bmp: Bitmap, kw: String): Rect? {
        if (kw.isEmpty()) return null
        return suspendCancellableCoroutine { cont ->
            recognizer.process(InputImage.fromBitmap(bmp, 0))
                .addOnSuccessListener { res ->
                    var hit: Rect? = null
                    for (block in res.textBlocks) {
                        for (line in block.lines) {
                            if (line.text.contains(kw)) {
                                val b = line.boundingBox
                                if (b != null) { hit = Rect(b); break }
                            }
                        }
                        if (hit != null) break
                    }
                    if (cont.isActive) cont.resume(hit)
                }
                .addOnFailureListener { if (cont.isActive) cont.resume(null) }
        }
    }

    private fun roots(): List<AccessibilityNodeInfo> {
        val out = mutableListOf<AccessibilityNodeInfo>()
        try { for (w in svc.windows) { val r = w.root ?: continue; out.add(r) } } catch (_: Exception) {}
        val r = svc.rootInActiveWindow
        if (r != null) out.add(r)
        return out
    }

    private fun collect(
        root: AccessibilityNodeInfo,
        pred: (AccessibilityNodeInfo) -> Boolean
    ): List<AccessibilityNodeInfo> {
        val out = mutableListOf<AccessibilityNodeInfo>()
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.addLast(root)
        var guard = 0
        val b = Rect()
        while (stack.isNotEmpty() && guard < 4000) {
            guard++
            val n = stack.removeLast()
            var visible = false
            try {
                n.getBoundsInScreen(b)
                visible = n.isVisibleToUser && b.width() > 0 && b.height() > 0
            } catch (_: Exception) {}
            if (visible && pred(n)) out.add(n)
            for (i in 0 until n.childCount) {
                val c = try { n.getChild(i) } catch (_: Exception) { null } ?: continue
                stack.addLast(c)
            }
        }
        return out
    }

    private fun findByText(text: String, index: Int): AccessibilityNodeInfo? {
        if (text.isEmpty()) return null
        for (r in roots()) {
            val hits = collect(r) { n ->
                val t = n.text?.toString() ?: ""
                val d = n.contentDescription?.toString() ?: ""
                t.contains(text) || d.contains(text)
            }
            if (hits.isNotEmpty()) return hits.getOrNull(index) ?: hits.last()
        }
        return null
    }

    private fun findById(id: String, index: Int): AccessibilityNodeInfo? {
        if (id.isEmpty()) return null
        for (r in roots()) {
            val hits = collect(r) { n ->
                val v = try { n.viewIdResourceName ?: "" } catch (_: Exception) { "" }
                v == id || v.endsWith("/$id") || v.endsWith(id)
            }
            if (hits.isNotEmpty()) return hits.getOrNull(index) ?: hits.last()
        }
        return null
    }

    private suspend fun clickNode(n: AccessibilityNodeInfo) {
        var cur: AccessibilityNodeInfo? = n
        var hop = 0
        while (cur != null && hop < 6) {
            if (cur.isClickable && cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { delay(300); return }
            cur = try { cur.parent } catch (_: Exception) { null }
            hop++
        }
        val b = Rect()
        n.getBoundsInScreen(b)
        tap(b.centerX().toFloat(), b.centerY().toFloat())
    }

    private suspend fun input(text: String, id: String) {
        var n = if (id.isNotEmpty()) findById(id, 0) else null
        if (n == null) {
            for (r in roots()) {
                val hits = collect(r) {
                    it.isEditable || (it.isFocused && it.className?.toString()?.contains("EditText") == true)
                }
                if (hits.isNotEmpty()) { n = hits[0]; break }
            }
        }
        if (n == null) { log("没有可输入的输入框"); return }
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        if (!n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            clickNode(n); delay(300)
            val a2 = Bundle()
            a2.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, a2)
        }
        delay(300)
    }

    private suspend fun tap(x: Float, y: Float) {
        val cx = x.coerceIn(1f, (screenW - 2).toFloat())
        val cy = y.coerceIn(1f, (screenH - 2).toFloat())
        val p = Path()
        p.moveTo(cx, cy)
        gesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, 60)).build())
        delay(350)
    }

    private suspend fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, ms: Long) {
        val p = Path()
        p.moveTo(x1.coerceIn(0f, screenW.toFloat()), y1.coerceIn(0f, screenH.toFloat()))
        p.lineTo(x2.coerceIn(0f, screenW.toFloat()), y2.coerceIn(0f, screenH.toFloat()))
        gesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, ms.coerceIn(50, 5000))).build())
        delay(400)
    }

    private suspend fun gesture(g: GestureDescription) {
        suspendCancellableCoroutine<Unit> { cont ->
            val ok = svc.dispatchGesture(g, object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(d: GestureDescription?) { if (cont.isActive) cont.resume(Unit) }
                override fun onCancelled(d: GestureDescription?) { if (cont.isActive) cont.resume(Unit) }
            }, svc.mainHandler)
            if (!ok && cont.isActive) cont.resume(Unit)
        }
    }

    private suspend fun launch(pkg: String) {
        if (pkg.isEmpty()) return
        try {
            val i = svc.packageManager.getLaunchIntentForPackage(pkg)
            if (i == null) { log("应用未安装：$pkg"); return }
            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            svc.startActivity(i)
            delay(2500)
        } catch (e: Exception) { log("启动失败：${e.message}") }
    }
}

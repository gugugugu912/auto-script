package com.myscript.auto

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Point
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine

class Engine(private val svc: AutoService) {

    var stopped = false
    private var depth = 0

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
        } finally {
            depth--
        }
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
            "toast"

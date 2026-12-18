package com.myscript.auto

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var box: LinearLayout
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(24, 24, 24, 24)

        val title = TextView(this)
        title.text = "脚本助手"
        title.textSize = 22f
        title.setTextColor(Color.parseColor("#3F51B5"))
        root.addView(title)

        status = TextView(this)
        status.textSize = 12f
        root.addView(status)

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.addView(mkBtn("开启无障碍") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Toast.makeText(this, "找到「脚本助手」并开启", Toast.LENGTH_LONG).show()
        })
        row.addView(mkBtn("悬浮窗") {
            val svc = AutoService.instance
            if (svc == null) Toast.makeText(this, "服务未连接，请重开无障碍", Toast.LENGTH_LONG).show()
            else { svc.showPanel(); Toast.makeText(this, "悬浮窗已召回", Toast.LENGTH_SHORT).show() }
        })
        root.addView(row)

        val row2 = LinearLayout(this)
        row2.orientation = LinearLayout.HORIZONTAL
        row2.addView(mkBtn("＋新建") { newScript() })
        row2.addView(mkBtn("日志") {
            val s = AutoService.instance?.logText() ?: "服务未开启"
            AlertDialog.Builder(this).setTitle("运行日志").setMessage(s)
                .setPositiveButton("关闭", null).show()
        })
        root.addView(row2)

        val tip = TextView(this)
        tip.text = "推荐：点脚本的「悬浮编辑」，编辑器会浮在目标App上层，边看边编排。"
        tip.textSize = 11f
        tip.setTextColor(Color.GRAY)
        root.addView(tip)

        val scroll = ScrollView(this)
        box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        scroll.addView(box)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        setContentView(root)
    }

    override fun onResume() { super.onResume(); render() }

    private fun newScript() {
        val et = EditText(this)
        et.hint = "脚本名称"
        AlertDialog.Builder(this).setTitle("新建脚本").setView(et)
            .setPositiveButton("确定") { _, _ ->
                Store.put(this, Script(name = et.text.toString().ifEmpty { "新脚本" }))
                render()
            }.setNegativeButton("取消", null).show()
    }

    private fun render() {
        val on = AutoService.enabled(this)
        val connected = AutoService.instance != null
        status.text = when {
            connected -> "无障碍：已开启 ✅ 服务已连接"
            on -> "无障碍：已开启，但服务未连接（点「悬浮窗」或重开无障碍）"
            else -> "无障碍：未开启 ❌ 请先点「开启无障碍」"
        }
        status.setTextColor(if (connected) Color.parseColor("#1B7F3B") else Color.parseColor("#C62828"))

        box.removeAllViews()
        val list = Store.load(this)
        if (list.isEmpty()) {
            val t = TextView(this)
            t.text = "还没有脚本。点「＋新建」，或用悬浮窗「●录制」。"
            t.setPadding(0, 30, 0, 0)
            box.addView(t)
            return
        }
        for (s in list) {
            val card = LinearLayout(this)
            card.orientation = LinearLayout.VERTICAL
            card.background = ParamUi.bg(this, "#F2F7FF", 12)
            card.setPadding(18, 14, 18, 14)
            val lp = LinearLayout.LayoutParams(-1, -2)
            lp.setMargins(0, 10, 0, 10)
            card.layoutParams = lp

            val name = TextView(this)
            name.text = "${s.name}   （${s.steps.size} 步）"
            name.textSize = 16f
            name.setTextColor(Color.parseColor("#222222"))
            card.addView(name)

            val info = TextView(this)
            info.text = "运行次数：${s.repeat}    执行间隔：${s.intervalMs} 毫秒"
            info.textSize = 12f
            card.addView(info)

            val r1 = LinearLayout(this)
            r1.addView(mkBtn("执行") { doRun(s.id) })
            r1.addView(mkBtn("编辑") {
                startActivity(Intent(this, EditorActivity::class.java).putExtra("id", s.id))
            })
            r1.addView(mkBtn("删除") {
                AlertDialog.Builder(this).setTitle("删除「${s.name}」？")
                    .setPositiveButton("删除") { _, _ -> Store.del(this, s.id); render() }
                    .setNegativeButton("取消", null).show()
            })
            card.addView(r1)

            val r2 = LinearLayout(this)
            r2.addView(mkBtn("悬浮编辑") {
                val svc = AutoService.instance
                if (svc == null) { Toast.makeText(this, "请先开启无障碍", Toast.LENGTH_LONG).show(); return@mkBtn }
                svc.openEditor(s.id)
                startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
            })
            r2.addView(mkBtn("运行次数") {
                numDlg("运行次数", s.repeat.toString()) { v ->
                    s.repeat = v.toIntOrNull()?.coerceAtLeast(1) ?: 1
                    Store.put(this, s); render()
                }
            })
            r2.addView(mkBtn("执行间隔") {
                numDlg("执行间隔(毫秒)", s.intervalMs.toString()) { v ->
                    s.intervalMs = v.toLongOrNull()?.coerceAtLeast(0) ?: 1000
                    Store.put(this, s); render()
                }
            })
            card.addView(r2)

            box.addView(card)
        }
    }

    private fun doRun(id: String) {
        val svc = AutoService.instance
        if (svc == null) {
            Toast.makeText(this, if (AutoService.enabled(this)) "服务未连接，请重开无障碍" else "请先开启无障碍", Toast.LENGTH_LONG).show()
            return
        }
        svc.run(id, 3000)
        Toast.makeText(this, "3秒后开始，请切到目标App", Toast.LENGTH_LONG).show()
    }

    private fun numDlg(title: String, cur: String, cb: (String) -> Unit) {
        val et = EditText(this)
        et.setText(cur)
        et.inputType = InputType.TYPE_CLASS_NUMBER
        AlertDialog.Builder(this).setTitle(title).setView(et)
            .setPositiveButton("确定") { _, _ -> cb(et.text.toString()) }
            .setNegativeButton("取消", null).show()
    }

    private fun mkBtn(t: String, f: () -> Unit): Button {
        val b = Button(this)
        b.text = t
        b.textSize = 12f
        b.isAllCaps = false
        b.setOnClickListener { f() }
        val p = LinearLayout.LayoutParams(0, -2, 1f)
        p.setMargins(4, 4, 4, 4)
        b.layoutParams = p
        return b
    }
}

// ==================================================================
// 页面版流程图编辑器（悬浮版见 OverlayEditor）
// ==================================================================
class EditorActivity : AppCompatActivity() {

    private lateinit var script: Script
    private lateinit var listBox: LinearLayout
    private val rows = ArrayList<ERow>()

    private class ERow(
        val step: Step, val parent: MutableList<Step>,
        val index: Int, val depth: Int, val tag: String
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra("id")
        script = if (id == null) Script() else (Store.get(this, id) ?: Script(id = id))

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(10), dp(10), dp(10), dp(10))

        val title = TextView(this)
        title.text = "编辑流程图：${script.name}"
        title.textSize = 18f
        title.setTypeface(null, Typeface.BOLD)
        root.addView(title)

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.addView(ebtn("+添加", 1f) {
            ParamUi.pickType(this, false, "添加到主流程") { t ->
                script.steps.add(ParamUi.newStep(t))
                save()
                ParamUi.editStep(this, script, script.steps.last(), false) { rebuild() }
            }
        })
        bar.addView(ebtn("悬浮编辑", 1.2f) {
            save()
            val svc = AutoService.instance
            if (svc == null) { toast("请先开启无障碍"); return@ebtn }
            svc.openEditor(script.id)
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        })
        bar.addView(ebtn("保存", 0.8f) { save(); toast("已保存") })
        bar.addView(ebtn("返回", 0.8f) { save(); finish() })
        root.addView(bar)

        val tip = TextView(this)
        tip.text = "需要边看目标App边编辑？点「悬浮编辑」。步骤编辑框里可「改类型」。"
        tip.textSize = 12f
        tip.setTextColor(Color.DKGRAY)
        root.addView(tip)

        val sv = ScrollView(this)
        listBox = LinearLayout(this)
        listBox.orientation = LinearLayout.VERTICAL
        sv.addView(listBox)
        root.addView(sv, LinearLayout.LayoutParams(-1, 0, 1f))

        setContentView(root)
        rebuild()
    }

    override fun onBackPressed() { save(); super.onBackPressed() }

    private fun save() = Store.put(this, script)

    private fun rebuild() {
        rows.clear()
        walk(script.steps, 0, "")
        listBox.removeAllViews()
        if (rows.isEmpty()) {
            val t = TextView(this)
            t.text = "还没有步骤，点「+添加」"
            listBox.addView(t)
            return
        }
        for (i in rows.indices) listBox.addView(rowView(rows[i], i))
    }

    private fun walk(list: MutableList<Step>, depth: Int, tag: String) {
        for (i in list.indices) {
            val st = list[i]
            rows.add(ERow(st, list, i, depth, tag))
            if (Spec.isContainer(st.type)) {
                walk(st.kids, depth + 1, if (st.type == "if") "成立" else "循环体")
                if (st.type == "if") walk(st.els, depth + 1, "否则")
            }
        }
    }

    private fun rowView(r: ERow, pos: Int): View {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.leftMargin = dp(16) * r.depth
        lp.bottomMargin = dp(6)
        wrap.layoutParams = lp

        if (!(pos == 0 && r.depth == 0)) {
            val a = TextView(this)
            a.text = if (r.depth > 0) "└ ↓" else "↓"
            a.setTextColor(Color.parseColor("#2E6BE6"))
            a.gravity = Gravity.CENTER
            wrap.addView(a)
        }

        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = ParamUi.bg(this, "#FFFFFF", 10)
        card.setPadding(dp(8), dp(6), dp(8), dp(6))
        wrap.addView(card)

        val t = TextView(this)
        t.text = "${pos + 1}. ${r.step.desc()}"
        t.textSize = 15f
        t.setTypeface(null, Typeface.BOLD)
        t.setTextColor(Color.parseColor(
            when (r.step.type) {
                "if" -> "#FF6D00"; "loop" -> "#7B1FA2"
                "image", "ocr" -> "#00838F"; else -> "#1B4FB8"
            }
        ))
        card.addView(t)

        val r1 = LinearLayout(this)
        r1.addView(ebtn("编辑", 1f) { ParamUi.editStep(this, script, r.step, false) { rebuild() } })
        r1.addView(ebtn("↑", 0.6f) {
            if (r.index > 0) { r.parent.removeAt(r.index); r.parent.add(r.index - 1, r.step); save(); rebuild() }
        })
        r1.addView(ebtn("↓", 0.6f) {
            if (r.index < r.parent.size - 1) { r.parent.removeAt(r.index); r.parent.add(r.index + 1, r.step); save(); rebuild() }
        })
        r1.addView(ebtn("复制", 1f) { r.parent.add(r.index + 1, Step.from(r.step.toJson())); save(); rebuild() })
        r1.addView(ebtn("删除", 1f) { r.parent.removeAt(r.index); save(); rebuild() })
        card.addView(r1)

        if (Spec.isContainer(r.step.type)) {
            val r2 = LinearLayout(this)
            r2.addView(ebtn("+子步骤", 1f) {
                ParamUi.pickType(this, false, "添加子步骤") { t2 ->
                    r.step.kids.add(ParamUi.newStep(t2)); save()
                    ParamUi.editStep(this, script, r.step.kids.last(), false) { rebuild() }
                }
            })
            if (r.step.type == "if") {
                r2.addView(ebtn("+否则", 1f) {
                    ParamUi.pickType(this, false, "添加到否则分支") { t2 ->
                        r.step.els.add(ParamUi.newStep(t2)); save()
                        ParamUi.editStep(this, script, r.step.els.last(), false) { rebuild() }
                    }
                })
            }
            card.addView(r2)
        }
        return wrap
    }

    private fun ebtn(text: String, w: Float, f: () -> Unit): Button {
        val b = Button(this)
        b.text = text
        b.textSize = 11f
        b.isAllCaps = false
        b.minWidth = 0
        b.minimumWidth = 0
        val lp = LinearLayout.LayoutParams(0, -2, w)
        lp.setMargins(dp(1), dp(1), dp(1), dp(1))
        b.layoutParams = lp
        b.setOnClickListener { f() }
        return b
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}

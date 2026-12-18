package com.myscript.auto

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast

/** 参数编辑 / 类型选择：Activity 和悬浮窗共用 */
object ParamUi {

    fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()

    fun toast(c: Context, s: String) = Toast.makeText(c, s, Toast.LENGTH_SHORT).show()

    fun show(c: Context, b: AlertDialog.Builder, overlay: Boolean): AlertDialog {
        val d = b.create()
        if (overlay) {
            d.window?.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
            d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        d.show()
        return d
    }

    fun bg(c: Context, color: String, radius: Int = 14): GradientDrawable {
        val g = GradientDrawable()
        g.cornerRadius = dp(c, radius).toFloat()
        g.setColor(Color.parseColor(color))
        g.setStroke(dp(c, 1), Color.parseColor("#90CAF9"))
        return g
    }

    fun label(c: Context, t: String): TextView {
        val tv = TextView(c)
        tv.text = t
        tv.textSize = 12f
        tv.setTextColor(Color.parseColor("#37474F"))
        tv.setPadding(0, dp(c, 8), 0, 0)
        return tv
    }

    fun button(c: Context, t: String, f: () -> Unit): Button {
        val b = Button(c)
        b.text = t
        b.textSize = 12f
        b.isAllCaps = false
        b.setTextColor(Color.parseColor("#0D47A1"))
        b.background = bg(c, "#BBDEFB", 10)
        b.minWidth = 0
        b.minimumWidth = 0
        b.setPadding(dp(c, 8), dp(c, 6), dp(c, 8), dp(c, 6))
        b.setOnClickListener { f() }
        return b
    }

    fun tplNames(c: Context): List<String> {
        val fs = c.filesDir.listFiles() ?: return emptyList()
        return fs.filter { it.name.startsWith("tpl_") && it.name.endsWith(".png") }
            .map { it.name.removePrefix("tpl_").removeSuffix(".png") }
            .sorted()
    }

    fun appList(c: Context): List<Pair<String, String>> {
        val pm = c.packageManager
        val it = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(it, 0)
            .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
            .distinctBy { it.second }
            .sortedBy { it.first }
    }

    /** 选择步骤类型 */
    fun pickType(c: Context, overlay: Boolean, title: String, onPick: (String) -> Unit) {
        val labels = Spec.ALL.map { it.label }.toTypedArray()
        show(c, AlertDialog.Builder(c)
            .setTitle(title)
            .setItems(labels) { _, i -> onPick(Spec.ALL[i].type) }
            .setNegativeButton("取消", null), overlay)
    }

    fun newStep(type: String): Step {
        val st = Step(type)
        for (f in Spec.of(type).fields) if (f.def.isNotEmpty()) st.p[f.key] = f.def
        return st
    }

    /** 编辑步骤参数（含改类型、取点、截图框选） */
    fun editStep(
        c: Context,
        script: Script,
        st: Step,
        overlay: Boolean,
        onDone: () -> Unit
    ) {
        val sp = Spec.of(st.type)
        val sv = ScrollView(c)
        val box = LinearLayout(c)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(c, 18), dp(c, 8), dp(c, 18), dp(c, 8))
        sv.addView(box)

        val getters = HashMap<String, () -> String>()
        var dialog: AlertDialog? = null

        fun apply() { for ((k, g) in getters) st.p[k] = g() }
        fun save() = Store.put(c, script)

        for (f in sp.fields) {
            box.addView(label(c, f.label))
            val cur = st.s(f.key, f.def)
            when (f.kind) {

                Kind.TEXT, Kind.NUM -> {
                    val et = EditText(c)
                    if (f.kind == Kind.NUM) et.inputType = android.text.InputType.TYPE_CLASS_NUMBER
                    et.setText(cur)
                    box.addView(et)
                    getters[f.key] = { et.text.toString().trim() }

                    if (f.key == "x" || f.key == "x1" || f.key == "x2") {
                        box.addView(button(c, "取点：在屏幕上点一下") {
                            apply(); save()
                            val svc = AutoService.instance
                            if (svc == null) { toast(c, "无障碍未连接"); return@button }
                            dialog?.dismiss()
                            svc.pickPoint { x, y ->
                                when (f.key) {
                                    "x" -> { st.p["x"] = x.toString(); st.p["y"] = y.toString() }
                                    "x1" -> { st.p["x1"] = x.toString(); st.p["y1"] = y.toString() }
                                    "x2" -> { st.p["x2"] = x.toString(); st.p["y2"] = y.toString() }
                                }
                                save()
                                svc.mainHandler.post { editStep(c, script, st, overlay, onDone) }
                            }
                        })
                        val h = TextView(c)
                        h.text = "屏幕：${c.resources.displayMetrics.widthPixels} x ${c.resources.displayMetrics.heightPixels}"
                        h.textSize = 11f
                        h.setTextColor(Color.GRAY)
                        box.addView(h)
                    }
                }

                Kind.BOOL -> {
                    val cb = CheckBox(c)
                    cb.text = "启用"
                    cb.isChecked = if (cur.isEmpty()) f.def == "1" else cur == "1"
                    box.addView(cb)
                    getters[f.key] = { if (cb.isChecked) "1" else "0" }
                }

                Kind.COND -> {
                    val sp2 = Spinner(c)
                    sp2.adapter = ArrayAdapter(
                        c, android.R.layout.simple_spinner_dropdown_item,
                        Spec.COND_OPTIONS.map { it.second }
                    )
                    val idx = Spec.COND_OPTIONS.indexOfFirst { it.first == cur }
                    sp2.setSelection(if (idx >= 0) idx else 0)
                    box.addView(sp2)
                    getters[f.key] = { Spec.COND_OPTIONS[sp2.selectedItemPosition].first }
                }

                Kind.APP -> {
                    val apps = appList(c)
                    val sp2 = Spinner(c)
                    sp2.adapter = ArrayAdapter(
                        c, android.R.layout.simple_spinner_dropdown_item,
                        apps.map { "${it.first} (${it.second})" }
                    )
                    val idx = apps.indexOfFirst { it.second == cur }
                    if (idx >= 0) sp2.setSelection(idx)
                    box.addView(sp2)
                    getters[f.key] = { if (apps.isEmpty()) "" else apps[sp2.selectedItemPosition].second }
                }

                Kind.SCRIPT -> {
                    val all = Store.load(c).filter { it.id != script.id }
                    val labels = listOf("（不选）") + all.map { it.name }
                    val sp2 = Spinner(c)
                    sp2.adapter = ArrayAdapter(c, android.R.layout.simple_spinner_dropdown_item, labels)
                    val idx = all.indexOfFirst { it.id == cur }
                    sp2.setSelection(if (idx >= 0) idx + 1 else 0)
                    box.addView(sp2)
                    getters[f.key] = {
                        val i = sp2.selectedItemPosition
                        if (i <= 0) "" else all[i - 1].id
                    }
                }

                Kind.IMAGE -> {
                    val names = tplNames(c)
                    val labels = listOf("（不选）") + names
                    val sp2 = Spinner(c)
                    sp2.adapter = ArrayAdapter(c, android.R.layout.simple_spinner_dropdown_item, labels)
                    val idx = names.indexOf(cur)
                    sp2.setSelection(if (idx >= 0) idx + 1 else 0)
                    box.addView(sp2)
                    getters[f.key] = {
                        val i = sp2.selectedItemPosition
                        if (i <= 0) "" else names[i - 1]
                    }
                    box.addView(button(c, "截图框选模板（3秒后截取当前屏幕）") {
                        apply(); save()
                        val svc = AutoService.instance
                        if (svc == null) { toast(c, "无障碍未连接"); return@button }
                        dialog?.dismiss()
                        svc.captureTemplate(3000) { name ->
                            if (name.isNotEmpty()) st.p[f.key] = name
                            save()
                            svc.mainHandler.post { editStep(c, script, st, overlay, onDone) }
                        }
                    })
                    val h = TextView(c)
                    h.text = "已有模板：${if (names.isEmpty()) "无" else names.joinToString(", ")}"
                    h.textSize = 11f
                    h.setTextColor(Color.GRAY)
                    box.addView(h)
                }
            }
        }

        if (sp.fields.isEmpty()) {
            val t = TextView(c)
            t.text = "这一步没有参数，直接确定即可。"
            box.addView(t)
        }

        dialog = show(c, AlertDialog.Builder(c)
            .setTitle("编辑：${sp.label}")
            .setView(sv)
            .setPositiveButton("确定") { _, _ -> apply(); save(); onDone() }
            .setNeutralButton("改类型") { _, _ ->
                apply(); save()
                pickType(c, overlay, "把这一步改成…") { newType ->
                    val old = HashMap(st.p)
                    st.type = newType
                    st.p.clear()
                    for (f in Spec.of(newType).fields) {
                        st.p[f.key] = old[f.key] ?: f.def
                    }
                    save()
                    editStep(c, script, st, overlay, onDone)
                }
            }
            .setNegativeButton("取消") { _, _ -> onDone() }, overlay)
    }
}

package com.myscript.auto

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.io.FileOutputStream

class MainActivity : AppCompatActivity() {

    private lateinit var box: LinearLayout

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

        val tip = TextView(this)
        tip.text = "1) 先开启无障碍  2) 新建或录制脚本  3) 编辑流程图  4) 执行"
        tip.textSize = 12f
        root.addView(tip)

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val b1 = Button(this)
        b1.text = "开启无障碍"
        b1.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Toast.makeText(this, "找到「脚本助手」并开启", Toast.LENGTH_LONG).show()
        }
        val b2 = Button(this)
        b2.text = "＋新建"
        b2.setOnClickListener { newScript() }
        val b3 = Button(this)
        b3.text = "日志"
        b3.setOnClickListener {
            val s = AutoService.instance?.logText() ?: "服务未开启"
            AlertDialog.Builder(this).setTitle("运行日志").setMessage(s)
                .setPositiveButton("关闭", null).show()
        }
        row.addView(b1); row.addView(b2); row.addView(b3)
        root.addView(row)

        val scroll = ScrollView(this)
        box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        scroll.addView(box)
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun newScript() {
        val et = EditText(this)
        et.hint = "脚本名称"
        AlertDialog.Builder(this).setTitle("新建脚本").setView(et)
            .setPositiveButton("确定") { _, _ ->
                val n = et.text.toString().ifEmpty { "新脚本" }
                Store.put(this, Script(name = n))
                render()
            }
            .setNegativeButton("取消", null).show()
    }

    private fun render() {
        box.removeAllViews()
        val list = Store.load(this)
        if (list.isEmpty()) {
            val t = TextView(this)
            t.text = "还没有脚本。点「＋新建」，或开启无障碍后用悬浮面板的「●录制」。"
            t.setPadding(0, 30, 0, 0)
            box.addView(t)
            return
        }
        for (s in list) {
            val card = LinearLayout(this)
            card.orientation = LinearLayout.VERTICAL
            card.setBackgroundColor(Color.parseColor("#F2F3F7"))
            card.setPadding(18, 14, 18, 14)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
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
            r1.addView(mkBtn("执行") {
                val svc = AutoService.instance
                if (svc == null) {
                    Toast.makeText(this, "请先开启无障碍服务", Toast.LENGTH_LONG).show()
                } else {
                    svc.run(s.id, 3000)
                    Toast.makeText(this, "3秒后开始，请切到目标App", Toast.LENGTH_LONG).show()
                }
            })
            r1.addView(mkBtn("编辑") {
                val i = Intent(this, EditorActivity::class.java)
                i.putExtra("id", s.id)
                startActivity(i)
            })
            r1.addView(mkBtn("删除") {
                AlertDialog.Builder(this).setTitle("删除「${s.name}」？")
                    .setPositiveButton("删除") { _, _ -> Store.del(this, s.id); render() }
                    .setNegativeButton("取消", null).show()
            })
            card.addView(r1)

            val r2 = LinearLayout(this)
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
            r2.addView(mkBtn("重命名") {
                val et = EditText(this)
                et.setText(s.name)
                AlertDialog.Builder(this).setTitle("重命名").setView(et)
                    .setPositiveButton("确定") { _, _ ->
                        s.name = et.text.toString().ifEmpty { s.name }
                        Store.put(this, s); render()
                    }.setNegativeButton("取消", null).show()
            })
            card.addView(r2)

            box.addView(card)
        }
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
        b.setOnClickListener { f() }
        val p = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        p.setMargins(4, 4, 4, 4)
        b.layoutParams = p
        return b
    }
}

// ==================================================================
// 流程图编辑页（放在同一个文件里，避免找不到类）
// ==================================================================
class EditorActivity : AppCompatActivity() {

    private lateinit var script: Script
    private lateinit var listBox: LinearLayout
    private val rows = ArrayList<ERow>()

    private var pendingStep: Step? = null
    private var pendingKey: String? = null

    private class ERow(
        val step: Step,
        val parent: MutableList<Step>,
        val index: Int,
        val depth: Int,
        val tag: String
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val id = intent.getStringExtra("id")
        script = if (id == null) Script() else (Store.get(this, id) ?: Script(id = id))

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(edp(10), edp(10), edp(10), edp(10))

        val title = TextView(this)
        title.text = "编辑流程图：${script.name}"
        title.textSize = 18f
        title.setTypeface(null, Typeface.BOLD)
        root.addView(title)

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.addView(ebtn("+ 添加步骤", 1.3f) { pickType(script.steps, "主流程") })
        bar.addView(ebtn("脚本设置", 1f) { scriptSetting() })
        bar.addView(ebtn("保存", 0.8f) { save(); etoast("已保存") })
        bar.addView(ebtn("返回", 0.8f) { save(); finish() })
        root.addView(bar)

        val tip = TextView(this)
        tip.text = "从上往下执行。IF / LOOP 用「+子步骤」往里加；坐标可用「取点」，模板可用「截图框选」。"
        tip.textSize = 12f
        tip.setTextColor(Color.DKGRAY)
        tip.setPadding(0, edp(4), 0, edp(6))
        root.addView(tip)

        val sv = ScrollView(this)
        listBox = LinearLayout(this)
        listBox.orientation = LinearLayout.VERTICAL
        sv.addView(listBox)
        root.addView(sv, LinearLayout.LayoutParams(-1, 0, 1f))

        setContentView(root)
        rebuild()
    }

    override fun onBackPressed() {
        save()
        super.onBackPressed()
    }

    private fun save() = Store.put(this, script)

    private fun rebuild() {
        rows.clear()
        walk(script.steps, 0, "")
        listBox.removeAllViews()
        if (rows.isEmpty()) {
            val t = TextView(this)
            t.text = "还没有步骤，点上面「+ 添加步骤」"
            t.setPadding(edp(6), edp(30), edp(6), edp(6))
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
        lp.leftMargin = edp(16) * r.depth
        lp.bottomMargin = edp(6)
        wrap.layoutParams = lp

        if (!(pos == 0 && r.depth == 0)) {
            val a = TextView(this)
            a.text = if (r.depth > 0) "└ ↓" else "↓"
            a.setTextColor(Color.parseColor("#2E6BE6"))
            a.textSize = 13f
            a.gravity = Gravity.CENTER
            wrap.addView(a)
        }

        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setBackgroundColor(Color.WHITE)
        card.setPadding(edp(8), edp(6), edp(8), edp(6))
        wrap.addView(card)

        val t = TextView(this)
        t.text = "${pos + 1}. ${r.step.desc()}"
        t.textSize = 15f
        t.setTypeface(null, Typeface.BOLD)
        t.setTextColor(
            Color.parseColor(
                when (r.step.type) {
                    "if" -> "#FF6D00"
                    "loop" -> "#7B1FA2"
                    "image", "ocr" -> "#00838F"
                    else -> "#1B4FB8"
                }
            )
        )
        card.addView(t)

        if (r.tag.isNotEmpty() || Spec.isContainer(r.step.type)) {
            val s = TextView(this)
            s.textSize = 11f
            s.setTextColor(Color.GRAY)
            s.text = buildString {
                if (r.tag.isNotEmpty()) append("[${r.tag}] ")
                if (r.step.type == "if") append("成立 ${r.step.kids.size} 步 / 否则 ${r.step.els.size} 步")
                if (r.step.type == "loop") append("循环体 ${r.step.kids.size} 步")
            }
            card.addView(s)
        }

        val r1 = LinearLayout(this)
        r1.orientation = LinearLayout.HORIZONTAL
        r1.addView(ebtn("编辑", 1f) { editStep(r.step) })
        r1.addView(ebtn("↑", 0.6f) {
            if (r.index > 0) {
                r.parent.removeAt(r.index); r.parent.add(r.index - 1, r.step); save(); rebuild()
            }
        })
        r1.addView(ebtn("↓", 0.6f) {
            if (r.index < r.parent.size - 1) {
                r.parent.removeAt(r.index); r.parent.add(r.index + 1, r.step); save(); rebuild()
            }
        })
        r1.addView(ebtn("复制", 1f) {
            r.parent.add(r.index + 1, Step.from(r.step.toJson())); save(); rebuild()
        })
        r1.addView(ebtn("删除", 1f) {
            AlertDialog.Builder(this).setTitle("删除这一步？")
                .setMessage(r.step.desc())
                .setPositiveButton("删除") { _, _ ->
                    r.parent.removeAt(r.index); save(); rebuild()
                }
                .setNegativeButton("取消", null).show()
        })
        card.addView(r1)

        if (Spec.isContainer(r.step.type)) {
            val r2 = LinearLayout(this)
            r2.orientation = LinearLayout.HORIZONTAL
            r2.addView(ebtn("+ 子步骤", 1f) {
                pickType(r.step.kids, if (r.step.type == "if") "成立分支" else "循环体")
            })
            if (r.step.type == "if") {
                r2.addView(ebtn("+ 否则分支", 1f) { pickType(r.step.els, "否则分支") })
            }
            card.addView(r2)
        }
        return wrap
    }

    private fun pickType(target: MutableList<Step>, where: String) {
        val labels = Spec.ALL.map { it.label }.toTypedArray()
        AlertDialog.Builder(this).setTitle("添加到：$where")
            .setItems(labels) { _, i ->
                val sp = Spec.ALL[i]
                val st = Step(sp.type)
                for (f in sp.fields) if (f.def.isNotEmpty()) st.p[f.key] = f.def
                target.add(st)
                save(); rebuild(); editStep(st)
            }
            .setNegativeButton("取消", null).show()
    }

    private fun editStep(st: Step) {
        val sp = Spec.of(st.type)
        val sv = ScrollView(this)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(edp(18), edp(8), edp(18), edp(8))
        sv.addView(box)

        val getters = HashMap<String, () -> String>()
        var dialog: AlertDialog? = null

        fun apply() {
            for ((k, g) in getters) st.p[k] = g()
        }

        for (f in sp.fields) {
            box.addView(elabel(f.label))
            val cur = st.s(f.key, f.def)
            when (f.kind) {
                Kind.TEXT, Kind.NUM -> {
                    val et = EditText(this)
                    if (f.kind == Kind.NUM) et.inputType = InputType.TYPE_CLASS_NUMBER
                    et.setText(cur)
                    box.addView(et)
                    getters[f.key] = { et.text.toString().trim() }

                    if (f.key == "x" || f.key == "x1" || f.key == "x2") {
                        val b = Button(this)
                        b.text = "取点（屏幕上点一下，自动填X/Y）"
                        b.isAllCaps = false
                        b.setOnClickListener {
                            apply()
                            val svc = AutoService.instance
                            if (svc == null) { etoast("请先开启无障碍"); return@setOnClickListener }
                            dialog?.dismiss()
                            svc.pickPoint { x, y ->
                                when (f.key) {
                                    "x" -> { st.p["x"] = x.toString(); st.p["y"] = y.toString() }
                                    "x1" -> { st.p["x1"] = x.toString(); st.p["y1"] = y.toString() }
                                    "x2" -> { st.p["x2"] = x.toString(); st.p["y2"] = y.toString() }
                                }
                                save()
                                runOnUiThread { rebuild(); editStep(st) }
                            }
                        }
                        box.addView(b)
                        val h = TextView(this)
                        h.text = "屏幕：${resources.displayMetrics.widthPixels} x ${resources.displayMetrics.heightPixels}"
                        h.textSize = 11f
                        h.setTextColor(Color.GRAY)
                        box.addView(h)
                    }
                }
                Kind.BOOL -> {
                    val cb = CheckBox(this)
                    cb.text = "启用"
                    cb.isChecked = if (cur.isEmpty()) f.def == "1" else cur == "1"
                    box.addView(cb)
                    getters[f.key] = { if (cb.isChecked) "1" else "0" }
                }
                Kind.APP -> {
                    val apps = appList()
                    val sp2 = Spinner(this)
                    sp2.adapter = ArrayAdapter(
                        this, android.R.layout.simple_spinner_dropdown_item,
                        apps.map { "${it.first} (${it.second})" }
                    )
                    val idx = apps.indexOfFirst { it.second == cur }
                    if (idx >= 0) sp2.setSelection(idx)
                    box.addView(sp2)
                    getters[f.key] = {
                        if (apps.isEmpty()) "" else apps[sp2.selectedItemPosition].second
                    }
                }
                Kind.SCRIPT -> {
                    val all = Store.load(this).filter { it.id != script.id }
                    val labels = listOf("（不选）") + all.map { it.name }
                    val sp2 = Spinner(this)
                    sp2.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
                    val idx = all.indexOfFirst { it.id == cur }
                    sp2.setSelection(if (idx >= 0) idx + 1 else 0)
                    box.addView(sp2)
                    getters[f.key] = {
                        val i = sp2.selectedItemPosition
                        if (i <= 0) "" else all[i - 1].id
                    }
                }
                Kind.IMAGE -> {
                    val names = tplNames()
                    val labels = listOf("（不选）") + names
                    val sp2 = Spinner(this)
                    sp2.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
                    val idx = names.indexOf(cur)
                    sp2.setSelection(if (idx >= 0) idx + 1 else 0)
                    box.addView(sp2)
                    getters[f.key] = {
                        val i = sp2.selectedItemPosition
                        if (i <= 0) "" else names[i - 1]
                    }

                    val b1 = Button(this)
                    b1.text = "截图框选模板（推荐）"
                    b1.isAllCaps = false
                    b1.setOnClickListener {
                        apply()
                        val svc = AutoService.instance
                        if (svc == null) { etoast("请先开启无障碍"); return@setOnClickListener }
                        dialog?.dismiss()
                        svc.captureTemplate(3000) { name ->
                            if (name.isNotEmpty()) st.p[f.key] = name
                            save()
                            runOnUiThread { rebuild(); editStep(st) }
                        }
                    }
                    box.addView(b1)

                    val b2 = Button(this)
                    b2.text = "从相册导入图片"
                    b2.isAllCaps = false
                    b2.setOnClickListener {
                        apply()
                        pendingStep = st; pendingKey = f.key
                        dialog?.dismiss()
                        try {
                            startActivityForResult(
                                Intent(Intent.ACTION_OPEN_DOCUMENT)
                                    .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 1001
                            )
                        } catch (e: Exception) { etoast("打不开文件选择器") }
                    }
                    box.addView(b2)

                    val h = TextView(this)
                    h.text = "已有模板：${if (names.isEmpty()) "无" else names.joinToString(", ")}"
                    h.textSize = 11f
                    h.setTextColor(Color.GRAY)
                    box.addView(h)
                }
            }
        }

        if (sp.fields.isEmpty()) {
            val t = TextView(this)
            t.text = "这一步没有参数，直接确定即可。"
            box.addView(t)
        }

        dialog = AlertDialog.Builder(this)
            .setTitle("编辑：${sp.label}")
            .setView(sv)
            .setPositiveButton("确定") { _, _ -> apply(); save(); rebuild() }
            .setNegativeButton("取消") { _, _ -> rebuild() }
            .create()
        dialog?.show()
    }

    @Deprecated("deprecated")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 1001 || resultCode != RESULT_OK) {
            pendingStep?.let { editStep(it) }
            return
        }
        val uri: Uri? = data?.data
        val st = pendingStep
        val key = pendingKey
        if (uri == null || st == null || key == null) return
        val name = System.currentTimeMillis().toString()
        try {
            contentResolver.openInputStream(uri).use { input ->
                FileOutputStream(Store.tplFile(this, name)).use { out -> input?.copyTo(out) }
            }
            st.p[key] = name
            save()
            etoast("模板已导入：$name")
        } catch (e: Exception) {
            etoast("导入失败：${e.message}")
        }
        editStep(st)
    }

    private fun tplNames(): List<String> {
        val fs = filesDir.listFiles() ?: return emptyList()
        return fs.filter { it.name.startsWith("tpl_") && it.name.endsWith(".png") }
            .map { it.name.removePrefix("tpl_").removeSuffix(".png") }
            .sorted()
    }

    private fun appList(): List<Pair<String, String>> {
        val pm = packageManager
        val it = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(it, 0)
            .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
            .distinctBy { it.second }
            .sortedBy { it.first }
    }

    private fun scriptSetting() {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(edp(18), edp(8), edp(18), edp(8))

        val n = EditText(this); n.setText(script.name)
        val r = EditText(this); r.inputType = InputType.TYPE_CLASS_NUMBER; r.setText(script.repeat.toString())
        val v = EditText(this); v.inputType = InputType.TYPE_CLASS_NUMBER; v.setText(script.intervalMs.toString())
        box.addView(elabel("脚本名称")); box.addView(n)
        box.addView(elabel("运行次数")); box.addView(r)
        box.addView(elabel("执行间隔（毫秒）")); box.addView(v)

        AlertDialog.Builder(this).setTitle("脚本设置").setView(box)
            .setPositiveButton("保存") { _, _ ->
                script.name = n.text.toString().ifEmpty { "脚本" }
                script.repeat = (r.text.toString().toIntOrNull() ?: 1).coerceAtLeast(1)
                script.intervalMs = (v.text.toString().toLongOrNull() ?: 1000L).coerceAtLeast(0L)
                save(); rebuild(); etoast("已保存")
            }
            .setNegativeButton("取消", null).show()
    }

    private fun elabel(t: String): TextView {
        val tv = TextView(this)
        tv.text = t
        tv.textSize = 12f
        tv.setTextColor(Color.parseColor("#555555"))
        tv.setPadding(0, edp(8), 0, 0)
        return tv
    }

    private fun ebtn(text: String, w: Float, f: () -> Unit): Button {
        val b = Button(this)
        b.text = text
        b.textSize = 11f
        b.isAllCaps = false
        b.setPadding(0, 0, 0, 0)
        b.minWidth = 0
        b.minimumWidth = 0
        val lp = LinearLayout.LayoutParams(0, -2, w)
        lp.setMargins(edp(1), edp(1), edp(1), edp(1))
        b.layoutParams = lp
        b.setOnClickListener { f() }
        return b
    }

    private fun edp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun etoast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}

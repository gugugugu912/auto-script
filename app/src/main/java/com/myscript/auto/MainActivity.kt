package com.myscript.auto

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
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
        et.inputType = android.text.InputType.TYPE_CLASS_NUMBER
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

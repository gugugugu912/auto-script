package com.myscript.auto

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** 浮在任何 App 上层的流程图编辑器 */
class OverlayEditor(private val ctx: Context, private val svc: AutoService) {

    private class Row(
        val step: Step,
        val parent: MutableList<Step>,
        val index: Int,
        val depth: Int,
        val tag: String
    )

    fun open(id: String) {
        val s = Store.get(ctx, id)
        if (s == null) { svc.toast("脚本不存在"); return }
        list(s)
    }

    private fun dp(v: Int) = ParamUi.dp(ctx, v)

    private fun list(s: Script) {
        val rows = ArrayList<Row>()
        fun walk(l: MutableList<Step>, d: Int, tag: String) {
            for (i in l.indices) {
                val st = l[i]
                rows.add(Row(st, l, i, d, tag))
                if (Spec.isContainer(st.type)) {
                    walk(st.kids, d + 1, if (st.type == "if") "成立" else "循环体")
                    if (st.type == "if") walk(st.els, d + 1, "否则")
                }
            }
        }
        walk(s.steps, 0, "")

        val root = LinearLayout(ctx)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(10), dp(6), dp(10), dp(6))

        val head = TextView(ctx)
        head.text = "【${s.name}】共 ${rows.size} 个节点"
        head.textSize = 13f
        head.setTextColor(Color.parseColor("#0D47A1"))
        root.addView(head)

        val top = LinearLayout(ctx)
        top.orientation = LinearLayout.HORIZONTAL
        top.addView(ParamUi.button(ctx, "+添加") {
            ParamUi.pickType(ctx, true, "添加到主流程") { t ->
                s.steps.add(ParamUi.newStep(t))
                Store.put(ctx, s)
                ParamUi.editStep(ctx, s, s.steps.last(), true) { list(s) }
            }
        })
        top.addView(ParamUi.button(ctx, "脚本设置") { setting(s) })
        top.addView(ParamUi.button(ctx, "▶运行") { svc.run(s.id, 3000) })
        root.addView(top)

        val sv = ScrollView(ctx)
        val box = LinearLayout(ctx)
        box.orientation = LinearLayout.VERTICAL
        sv.addView(box)
        root.addView(sv, LinearLayout.LayoutParams(-1, dp(300)))

        if (rows.isEmpty()) {
            val t = TextView(ctx)
            t.text = "还没有步骤，点「+添加」"
            box.addView(t)
        }

        for (i in rows.indices) {
            val r = rows[i]
            val card = LinearLayout(ctx)
            card.orientation = LinearLayout.VERTICAL
            card.background = ParamUi.bg(ctx, "#F5FAFF", 10)
            card.setPadding(dp(8), dp(5), dp(8), dp(5))
            val lp = LinearLayout.LayoutParams(-1, -2)
            lp.leftMargin = dp(12) * r.depth
            lp.bottomMargin = dp(5)
            card.layoutParams = lp

            val t = TextView(ctx)
            t.text = "${i + 1}. ${r.step.desc()}"
            t.textSize = 13f
            t.setTextColor(Color.parseColor("#1B4FB8"))
            card.addView(t)

            if (r.tag.isNotEmpty() || Spec.isContainer(r.step.type)) {
                val sub = TextView(ctx)
                sub.textSize = 10f
                sub.setTextColor(Color.GRAY)
                sub.text = buildString {
                    if (r.tag.isNotEmpty()) append("[${r.tag}] ")
                    if (r.step.type == "if") append("成立${r.step.kids.size} / 否则${r.step.els.size}")
                    if (r.step.type == "loop") append("循环体${r.step.kids.size}")
                }
                card.addView(sub)
            }

            val b1 = LinearLayout(ctx)
            b1.orientation = LinearLayout.HORIZONTAL
            b1.addView(ParamUi.button(ctx, "编辑") { ParamUi.editStep(ctx, s, r.step, true) { list(s) } })
            b1.addView(ParamUi.button(ctx, "↑") {
                if (r.index > 0) {
                    r.parent.removeAt(r.index); r.parent.add(r.index - 1, r.step)
                    Store.put(ctx, s); list(s)
                }
            })
            b1.addView(ParamUi.button(ctx, "↓") {
                if (r.index < r.parent.size - 1) {
                    r.parent.removeAt(r.index); r.parent.add(r.index + 1, r.step)
                    Store.put(ctx, s); list(s)
                }
            })
            b1.addView(ParamUi.button(ctx, "删") {
                r.parent.removeAt(r.index); Store.put(ctx, s); list(s)
            })
            card.addView(b1)

            if (Spec.isContainer(r.step.type)) {
                val b2 = LinearLayout(ctx)
                b2.orientation = LinearLayout.HORIZONTAL
                b2.addView(ParamUi.button(ctx, "+子步骤") {
                    ParamUi.pickType(ctx, true, "添加到${if (r.step.type == "if") "成立分支" else "循环体"}") { t2 ->
                        r.step.kids.add(ParamUi.newStep(t2))
                        Store.put(ctx, s)
                        ParamUi.editStep(ctx, s, r.step.kids.last(), true) { list(s) }
                    }
                })
                if (r.step.type == "if") {
                    b2.addView(ParamUi.button(ctx, "+否则") {
                        ParamUi.pickType(ctx, true, "添加到否则分支") { t2 ->
                            r.step.els.add(ParamUi.newStep(t2))
                            Store.put(ctx, s)
                            ParamUi.editStep(ctx, s, r.step.els.last(), true) { list(s) }
                        }
                    })
                }
                card.addView(b2)
            }
            box.addView(card)
        }

        ParamUi.show(ctx, AlertDialog.Builder(ctx)
            .setTitle("悬浮编辑（可看着目标App操作）")
            .setView(root)
            .setPositiveButton("关闭") { _, _ -> }
            .setCancelable(true), true)
    }

    private fun setting(s: Script) {
        val box = LinearLayout(ctx)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(18), dp(8), dp(18), dp(8))
        val n = EditText(ctx); n.setText(s.name)
        val r = EditText(ctx); r.inputType = android.text.InputType.TYPE_CLASS_NUMBER; r.setText(s.repeat.toString())
        val v = EditText(ctx); v.inputType = android.text.InputType.TYPE_CLASS_NUMBER; v.setText(s.intervalMs.toString())
        box.addView(ParamUi.label(ctx, "名称")); box.addView(n)
        box.addView(ParamUi.label(ctx, "运行次数")); box.addView(r)
        box.addView(ParamUi.label(ctx, "间隔毫秒")); box.addView(v)
        ParamUi.show(ctx, AlertDialog.Builder(ctx)
            .setTitle("脚本设置").setView(box)
            .setPositiveButton("保存") { _, _ ->
                s.name = n.text.toString().ifEmpty { s.name }
                s.repeat = (r.text.toString().toIntOrNull() ?: 1).coerceAtLeast(1)
                s.intervalMs = (v.text.toString().toLongOrNull() ?: 1000L).coerceAtLeast(0L)
                Store.put(ctx, s); list(s)
            }.setNegativeButton("取消", null), true)
    }
}

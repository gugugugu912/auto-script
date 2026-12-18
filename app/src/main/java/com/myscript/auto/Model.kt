package com.myscript.auto

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class Step(
    var type: String,
    var p: MutableMap<String, String> = mutableMapOf(),
    var kids: MutableList<Step> = mutableListOf(),
    var els: MutableList<Step> = mutableListOf()
) {
    fun s(k: String, d: String = ""): String = p[k] ?: d
    fun i(k: String, d: Int): Int = p[k]?.trim()?.toIntOrNull() ?: d
    fun b(k: String): Boolean = p[k] == "1"

    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("t", type)
        val pp = JSONObject()
        for ((k, v) in p) pp.put(k, v)
        o.put("p", pp)
        o.put("k", arrToJson(kids))
        o.put("e", arrToJson(els))
        return o
    }

    fun desc(): String {
        val sp = Spec.of(type)
        val sb = StringBuilder(sp.label)
        val parts = mutableListOf<String>()
        for (f in sp.fields) {
            if (f.kind == Kind.BOOL) continue
            val v = s(f.key)
            if (v.isNotEmpty()) {
                val show = if (f.kind == Kind.COND) Spec.condLabel(v) else v
                parts.add("${f.label}=${if (show.length > 18) show.take(18) + "…" else show}")
            }
        }
        if (parts.isNotEmpty()) sb.append("  ").append(parts.joinToString(" "))
        return sb.toString()
    }

    companion object {
        fun arrToJson(l: List<Step>): JSONArray {
            val a = JSONArray()
            for (s in l) a.put(s.toJson())
            return a
        }

        fun from(o: JSONObject): Step {
            val st = Step(o.optString("t", "wait"))
            val pp = o.optJSONObject("p")
            if (pp != null) for (k in pp.keys()) st.p[k] = pp.optString(k)
            val k = o.optJSONArray("k")
            if (k != null) for (i in 0 until k.length()) st.kids.add(from(k.getJSONObject(i)))
            val e = o.optJSONArray("e")
            if (e != null) for (i in 0 until e.length()) st.els.add(from(e.getJSONObject(i)))
            return st
        }
    }
}

class Script(
    var id: String = UUID.randomUUID().toString(),
    var name: String = "新脚本",
    var repeat: Int = 1,
    var intervalMs: Long = 1000,
    var steps: MutableList<Step> = mutableListOf()
) {
    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("id", id); o.put("name", name)
        o.put("repeat", repeat); o.put("interval", intervalMs)
        o.put("steps", Step.arrToJson(steps))
        return o
    }

    companion object {
        fun from(o: JSONObject): Script {
            val s = Script()
            s.id = o.optString("id", UUID.randomUUID().toString())
            s.name = o.optString("name", "脚本")
            s.repeat = o.optInt("repeat", 1)
            s.intervalMs = o.optLong("interval", 1000)
            val a = o.optJSONArray("steps")
            if (a != null) for (i in 0 until a.length()) s.steps.add(Step.from(a.getJSONObject(i)))
            return s
        }
    }
}

object Store {
    private fun file(c: Context) = File(c.filesDir, "scripts.json")

    fun load(c: Context): MutableList<Script> {
        val out = mutableListOf<Script>()
        try {
            val f = file(c)
            if (!f.exists()) return out
            val a = JSONArray(f.readText())
            for (i in 0 until a.length()) out.add(Script.from(a.getJSONObject(i)))
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return out
    }

    fun save(c: Context, list: List<Script>) {
        val a = JSONArray()
        for (s in list) a.put(s.toJson())
        file(c).writeText(a.toString())
    }

    fun get(c: Context, id: String): Script? = load(c).firstOrNull { it.id == id }

    fun put(c: Context, s: Script) {
        val l = load(c)
        val idx = l.indexOfFirst { it.id == s.id }
        if (idx >= 0) l[idx] = s else l.add(s)
        save(c, l)
    }

    fun del(c: Context, id: String) {
        val l = load(c)
        l.removeAll { it.id == id }
        save(c, l)
    }

    fun tplFile(c: Context, name: String) = File(c.filesDir, "tpl_$name.png")
}

enum class Kind { TEXT, NUM, IMAGE, SCRIPT, APP, BOOL, COND }

class Field(
    val key: String,
    val label: String,
    val kind: Kind = Kind.TEXT,
    val def: String = ""
)

class Spec(val type: String, val label: String, val fields: List<Field>) {
    companion object {
        val COND_OPTIONS = listOf(
            "text" to "文字存在",
            "image" to "图片存在",
            "ocr" to "识别文字存在"
        )

        fun condLabel(k: String): String =
            COND_OPTIONS.firstOrNull { it.first == k }?.second ?: k

        val ALL: List<Spec> = listOf(
            Spec("wait", "等待", listOf(Field("ms", "毫秒", Kind.NUM, "1000"))),
            Spec("clickText", "点击文字", listOf(Field("text", "文字"), Field("index", "第几个(0起)", Kind.NUM, "0"))),
            Spec("clickId", "点击控件ID", listOf(Field("id", "控件ID"), Field("index", "第几个(0起)", Kind.NUM, "0"))),
            Spec("click", "点击坐标", listOf(Field("x", "X", Kind.NUM, "500"), Field("y", "Y", Kind.NUM, "1000"))),
            Spec("swipe", "滑动", listOf(Field("x1", "起X", Kind.NUM, "500"), Field("y1", "起Y", Kind.NUM, "1500"), Field("x2", "终X", Kind.NUM, "500"), Field("y2", "终Y", Kind.NUM, "600"), Field("ms", "时长毫秒", Kind.NUM, "300"))),
            Spec("input", "输入文字", listOf(Field("text", "内容"), Field("id", "控件ID(可空=当前焦点)"))),
            Spec("launch", "打开应用", listOf(Field("pkg", "应用", Kind.APP))),
            Spec("back", "返回键", emptyList()),
            Spec("home", "Home键", emptyList()),
            Spec("image", "识别图片", listOf(Field("img", "模板图", Kind.IMAGE), Field("threshold", "相似度%", Kind.NUM, "80"), Field("retry", "重试次数", Kind.NUM, "5"), Field("click", "找到后点击", Kind.BOOL, "1"))),
            Spec("ocr", "文字识别匹配", listOf(Field("keyword", "包含文字"), Field("click", "找到后点击", Kind.BOOL, "1"), Field("retry", "重试次数", Kind.NUM, "3"))),
            Spec("if", "如果 IF", listOf(Field("cond", "条件类型", Kind.COND, "text"), Field("text", "文字/关键字"), Field("img", "模板图", Kind.IMAGE), Field("threshold", "图片相似度%", Kind.NUM, "80"))),
            Spec("loop", "循环 LOOP", listOf(Field("count", "次数", Kind.NUM, "3"))),
            Spec("call", "调用其它脚本", listOf(Field("sid", "脚本", Kind.SCRIPT))),
            Spec("toast", "屏幕提示", listOf(Field("text", "内容", Kind.TEXT, "提示"))),
            Spec("stop", "停止运行", emptyList())
        )

        fun of(t: String): Spec = ALL.firstOrNull { it.type == t } ?: Spec(t, t, emptyList())
        fun isContainer(t: String) = t == "if" || t == "loop"
    }
}

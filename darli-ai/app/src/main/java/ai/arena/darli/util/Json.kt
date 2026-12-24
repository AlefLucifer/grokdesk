package ai.arena.darli.util

/** Minimal JSON parser/serializer — pure Kotlin (no android.*), runs on JVM tests and Android. */
sealed class J

class JO(val m: LinkedHashMap<String, J> = LinkedHashMap()) : J() {
    operator fun get(k: String): J? = m[k]
    fun str(k: String): String? = (m[k] as? JS)?.v
    fun strOr(k: String, d: String): String = str(k) ?: d
    fun num(k: String): Double? = (m[k] as? JN)?.v
    fun numOr(k: String, d: Double): Double = num(k) ?: d
    fun bool(k: String): Boolean? = (m[k] as? JB)?.v
    fun obj(k: String): JO? = m[k] as? JO
    fun arr(k: String): JA? = m[k] as? JA
    fun strArr(k: String): List<String> =
        arr(k)?.items?.mapNotNull { (it as? JS)?.v } ?: emptyList()
}

class JA(val items: MutableList<J> = mutableListOf()) : J(), Iterable<J> {
    override fun iterator(): Iterator<J> = items.iterator()
    val size: Int get() = items.size
}

class JS(val v: String) : J()
class JN(val v: Double) : J()
class JB(val v: Boolean) : J()
object JNull : J()

class JsonErr(msg: String) : RuntimeException(msg)

object Json {

    fun parse(s: String): J {
        val p = P(s)
        val v = p.value()
        p.ws()
        if (p.i < p.n) throw JsonErr("trailing data at ${p.i}")
        return v
    }

    // builders
    fun o(vararg pairs: Pair<String, J>): JO {
        val r = JO()
        for ((k, v) in pairs) r.m[k] = v
        return r
    }

    fun a(vararg items: J): JA {
        val r = JA()
        r.items.addAll(items)
        return r
    }

    fun s(v: String): J = JS(v)
    fun n(v: Number): J = JN(v.toDouble())
    fun b(v: Boolean): J = JB(v)
    fun arrOf(items: List<J>): JA {
        val r = JA()
        r.items.addAll(items)
        return r
    }

    // writer
    fun write(j: J): String = when (j) {
        is JO -> j.m.entries.joinToString(",", "{", "}") { "\"" + esc(it.key) + "\":" + write(it.value) }
        is JA -> j.items.joinToString(",", "[", "]") { write(it) }
        is JS -> "\"" + esc(j.v) + "\""
        is JN -> {
            val d = j.v
            if (d == Math.floor(d) && !d.isInfinite() && Math.abs(d) < 9e15) d.toLong().toString() else d.toString()
        }
        is JB -> j.v.toString()
        JNull -> "null"
    }

    private fun esc(s: String): String {
        val sb = StringBuilder(s.length + 8)
        for (ch in s) when (ch) {
            '"' -> sb.append("\\\"")
            '\\' -> sb.append("\\\\")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            '\t' -> sb.append("\\t")
            '\b' -> sb.append("\\b")
            else -> if (ch < ' ') sb.append(String.format("\\u%04x", ch.code)) else sb.append(ch)
        }
        return sb.toString()
    }

    // parser
    private class P(val s: String) {
        var i = 0
        val n: Int get() = s.length

        fun ws() {
            while (i < n && s[i].isWhitespace()) i++
        }

        fun value(): J {
            ws()
            if (i >= n) throw JsonErr("unexpected end")
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> JS(str())
                't' -> lit("true", JB(true))
                'f' -> lit("false", JB(false))
                'n' -> lit("null", JNull)
                else -> {
                    if (c == '-' || c.isDigit()) num() else throw JsonErr("bad char at $i")
                }
            }
        }

        fun lit(word: String, v: J): J {
            if (!s.startsWith(word, i)) throw JsonErr("bad literal at $i")
            i += word.length
            return v
        }

        fun obj(): JO {
            i++
            val r = JO()
            ws()
            if (i < n && s[i] == '}') {
                i++
                return r
            }
            while (true) {
                ws()
                if (i >= n || s[i] != '"') throw JsonErr("object key expected at $i")
                val k = str()
                ws()
                if (i >= n || s[i] != ':') throw JsonErr("colon expected at $i")
                i++
                r.m[k] = value()
                ws()
                if (i < n && s[i] == ',') {
                    i++
                    continue
                }
                if (i < n && s[i] == '}') {
                    i++
                    return r
                }
                throw JsonErr("brace expected at $i")
            }
        }

        fun arr(): JA {
            i++
            val r = JA()
            ws()
            if (i < n && s[i] == ']') {
                i++
                return r
            }
            while (true) {
                r.items.add(value())
                ws()
                if (i < n && s[i] == ',') {
                    i++
                    continue
                }
                if (i < n && s[i] == ']') {
                    i++
                    return r
                }
                throw JsonErr("bracket expected at $i")
            }
        }

        fun str(): String {
            i++ // opening quote
            val sb = StringBuilder()
            while (i < n) {
                val c = s[i++]
                when {
                    c == '"' -> return sb.toString()
                    c == '\\' -> {
                        if (i >= n) throw JsonErr("escape eof")
                        when (val e = s[i++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'b' -> sb.append('\b')
                            'f' -> sb.append(12.toChar())
                            'u' -> {
                                if (i + 4 > n) throw JsonErr("bad unicode escape")
                                sb.append(s.substring(i, i + 4).toInt(16).toChar())
                                i += 4
                            }
                            else -> throw JsonErr("bad escape")
                        }
                    }
                    else -> sb.append(c)
                }
            }
            throw JsonErr("unterminated string")
        }

        fun num(): J {
            val st = i
            if (i < n && s[i] == '-') i++
            while (i < n && (s[i].isDigit() || s[i] == '.' || s[i] == 'e' || s[i] == 'E' || s[i] == '+' || s[i] == '-')) i++
            val t = s.substring(st, i)
            val d = t.toDoubleOrNull() ?: throw JsonErr("bad number")
            return JN(d)
        }
    }
}

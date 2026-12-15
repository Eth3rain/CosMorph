package com.eth3rain.customtailoring.markdown

import kotlin.math.abs

/**
 * 二维仿射变换，行向量约定：x' = a·x + c·y + e，y' = b·x + d·y + f。
 * SVG 的 `transform="A B"` 是先做 A 再做 B，对应 [times]。
 */
data class Affine(val a: Float, val b: Float, val c: Float, val d: Float, val e: Float, val f: Float) {

    /** 先做这一个，再做 [next]。 */
    operator fun times(next: Affine): Affine = Affine(
        a = a * next.a + b * next.c,
        b = a * next.b + b * next.d,
        c = c * next.a + d * next.c,
        d = c * next.b + d * next.d,
        e = e * next.a + f * next.c + next.e,
        f = e * next.b + f * next.d + next.f,
    )

    fun x(px: Float, py: Float): Float = a * px + c * py + e

    fun y(px: Float, py: Float): Float = b * px + d * py + f

    companion object {
        val IDENTITY = Affine(1f, 0f, 0f, 1f, 0f, 0f)

        fun translate(tx: Float, ty: Float) = Affine(1f, 0f, 0f, 1f, tx, ty)

        fun scale(sx: Float, sy: Float) = Affine(sx, 0f, 0f, sy, 0f, 0f)
    }
}

/** 公式里的一个笔画。[matrix] 把它自己的坐标换到公式的 SVG 坐标（千分之一 em，y 向下，基线起点是原点）。 */
sealed interface Glyph {
    val matrix: Affine

    /** ARGB 颜色；空是用文字的颜色（currentColor）。 */
    val fill: Int?

    /** SVG 路径的数据，交给 Compose 解析。 */
    data class Path(override val matrix: Affine, override val fill: Int?, val data: String) : Glyph

    data class Rect(override val matrix: Affine, override val fill: Int?, val x: Float, val y: Float, val width: Float, val height: Float) : Glyph

    /** `\text{}` 里的字，一个字一条。 */
    data class Text(override val matrix: Affine, override val fill: Int?, val text: String, val fontSize: Float, val family: String) : Glyph
}

/**
 * 一个排好的公式：宽、基线以上和基线以下的高度都按 em 计。
 * [left] 和 [top] 是整个公式的外框在 SVG 坐标里（y 向下）的左上角，取自 viewBox；单位是千分之一 em。
 */
class FormulaLayout(
    val widthEm: Float,
    val ascentEm: Float,
    val depthEm: Float,
    val glyphs: List<Glyph>,
    val left: Float,
    val top: Float,
) {

    /** 字号 [fontPx] 时的宽高（像素）。 */
    fun widthPx(fontPx: Float): Float = widthEm * fontPx

    fun heightPx(fontPx: Float): Float = (ascentEm + depthEm) * fontPx

    /**
     * 把各个笔画换算到「外框左上角是原点、y 向下」的画布上，一个单位（千分之一 em）是 [unitsPx] 像素。
     * 路径和矩形带着换算好的矩阵；文字的矩阵只剩基线起点的平移，字号已经是像素。
     */
    fun at(unitsPx: Float): List<Glyph> {
        val move = Affine.translate(-left, -top) * Affine.scale(unitsPx, unitsPx)
        return glyphs.map { glyph ->
            when (glyph) {
                is Glyph.Path -> glyph.copy(matrix = glyph.matrix * move)
                is Glyph.Rect -> glyph.copy(matrix = glyph.matrix * move)
                // 文字按最终的像素字号另外排版：外层带的缩放并进字号
                is Glyph.Text -> {
                    val grown = abs(glyph.matrix.d).let { if (it == 0f) 1f else it }
                    val placed = glyph.matrix * move
                    glyph.copy(matrix = Affine.translate(placed.e, placed.f), fontSize = glyph.fontSize * unitsPx * grown)
                }
            }
        }
    }
}

/** MathJax 输出的 SVG（`<mjx-container>…<svg>…</svg>…`）解析成 [FormulaLayout]：只认路径、矩形和文字。 */
object MathSvg {

    fun parse(svg: String): FormulaLayout? {
        val start = svg.indexOf("<svg")
        if (start < 0) return null
        val root = tag(svg, start) ?: return null
        val box = root.attributes["viewBox"]?.split(' ')?.filter { it.isNotBlank() }?.mapNotNull { it.toFloatOrNull() }
        if (box == null || box.size < 4) return null
        val ascent = -box[1] / 1000f
        val depth = (box[1] + box[3]) / 1000f
        if (ascent <= 0f || depth < 0f || box[2] <= 0f) return null

        val glyphs = mutableListOf<Glyph>()
        val matrices = ArrayDeque<Affine>()
        val fills = ArrayDeque<Int?>()
        var matrix = Affine.IDENTITY
        var fill: Int? = null
        var i = root.end
        while (i < svg.length) {
            val open = svg.indexOf('<', i)
            if (open < 0) break
            if (svg.startsWith("<!--", open)) {
                i = svg.indexOf("-->", open).let { if (it < 0) svg.length else it + 3 }
                continue
            }
            if (svg.startsWith("</", open)) {
                val close = svg.indexOf('>', open)
                if (close < 0) break
                when (svg.substring(open + 2, close).trim()) {
                    "g" -> {
                        // 两摞总是一样深；弹出来的颜色可能本来就是「用文字的颜色」（空）
                        val outer = matrices.removeLastOrNull()
                        if (outer != null) {
                            matrix = outer
                            fill = fills.removeLastOrNull()
                        }
                    }
                    // 公式到这里就画完了，后面是给读屏软件的
                    "svg", "mjx-container" -> break
                }
                i = close + 1
                continue
            }
            val tag = tag(svg, open)
            if (tag == null) {
                i = open + 1
                continue
            }
            // 里层的变换先作用于点，外层的后作用：所以都是「自己 × 外面累计的」
            when (tag.name) {
                "g" -> {
                    matrices.addLast(matrix)
                    fills.addLast(fill)
                    matrix = tag.transform * matrix
                    fill = tag.fill ?: fill
                }

                "path" -> glyphs += Glyph.Path(tag.transform * matrix, tag.fill ?: fill, tag.attributes["d"].orEmpty())

                "rect" -> {
                    val x = tag.number("x")
                    val y = tag.number("y")
                    glyphs += Glyph.Rect(tag.transform * matrix, tag.fill ?: fill, x, y, tag.number("width"), tag.number("height"))
                }

                "text" -> {
                    val close = svg.indexOf("</text>", tag.end)
                    val content = unescape(svg.substring(tag.end, if (close < 0) svg.length else close))
                    // 文字自己带着 scale(1,-1)，和最外层的翻转抵消：字是正的，剩下的缩放并进字号，(e, f) 是基线的起点
                    val placed = tag.transform * Affine.translate(tag.number("x"), tag.number("y")) * matrix
                    glyphs += Glyph.Text(
                        matrix = placed,
                        fill = tag.fill ?: fill,
                        text = content,
                        fontSize = tag.number("font-size", 1000f),
                        family = tag.attributes["font-family"].orEmpty(),
                    )
                    i = if (close < 0) svg.length else close + "</text>".length
                    continue
                }

                "svg", "defs", "mjx-assistive-mml", "style", "title", "desc" -> {
                    if (!tag.selfClosing) {
                        val close = svg.indexOf("</${tag.name}", tag.end)
                        i = if (close < 0) svg.length else close
                        continue
                    }
                }

                else -> Unit
            }
            i = tag.end
        }
        return FormulaLayout(box[2] / 1000f, ascent, depth, glyphs, left = box[0], top = box[1])
    }

    private class Tag(val name: String, val attributes: Map<String, String>, val selfClosing: Boolean, val end: Int) {
        val transform: Affine get() = attributes["transform"]?.let(::transform) ?: Affine.IDENTITY
        val fill: Int? get() = attributes["fill"]?.let(::colour)

        fun number(name: String, default: Float = 0f): Float = attributes[name]?.trim()?.takeWhile { it.isDigit() || it == '.' || it == '-' || it == 'e' }
            ?.toFloatOrNull() ?: default
    }

    /** 从 [<] 开始读一个标签。 */
    private fun tag(svg: String, from: Int): Tag? {
        var i = from + 1
        while (i < svg.length && svg[i].isLetter()) i++
        if (i == from + 1) return null
        val name = svg.substring(from + 1, i)
        val attributes = mutableMapOf<String, String>()
        while (i < svg.length) {
            while (i < svg.length && svg[i].isWhitespace()) i++
            if (i >= svg.length) return null
            if (svg[i] == '>') return Tag(name, attributes, selfClosing = false, end = i + 1)
            if (svg[i] == '/') {
                val close = svg.indexOf('>', i)
                return if (close < 0) null else Tag(name, attributes, selfClosing = true, end = close + 1)
            }
            val nameStart = i
            while (i < svg.length && svg[i] != '=' && !svg[i].isWhitespace() && svg[i] != '>' && svg[i] != '/') i++
            val key = svg.substring(nameStart, i)
            while (i < svg.length && svg[i].isWhitespace()) i++
            var value = ""
            if (svg.getOrNull(i) == '=') {
                i++
                while (i < svg.length && svg[i].isWhitespace()) i++
                val quote = svg.getOrNull(i)
                if (quote == '"' || quote == '\'') {
                    i++
                    val valueStart = i
                    while (i < svg.length && svg[i] != quote) i++
                    value = svg.substring(valueStart, i)
                    i++
                } else {
                    val valueStart = i
                    while (i < svg.length && !svg[i].isWhitespace() && svg[i] != '>') i++
                    value = svg.substring(valueStart, i)
                }
            }
            if (key.isNotEmpty()) attributes[key] = unescape(value)
        }
        return null
    }

    /** `translate(1,2) scale(1,-1)` 这样的属性。 */
    internal fun transform(text: String): Affine {
        var result = Affine.IDENTITY
        for (match in function.findAll(text)) {
            val name = match.groupValues[1]
            val numbers = match.groupValues[2].split(',').mapNotNull { it.trim().toFloatOrNull() }
            val step = when (name) {
                "translate" -> Affine.translate(numbers.getOrNull(0) ?: 0f, numbers.getOrNull(1) ?: 0f)
                "scale" -> Affine.scale(numbers.getOrNull(0) ?: 1f, numbers.getOrNull(1) ?: numbers.getOrNull(0) ?: 1f)
                "rotate" -> rotate(numbers.getOrNull(0) ?: 0f, numbers.getOrNull(1), numbers.getOrNull(2))
                "skewX" -> Affine(1f, 0f, tan(numbers.getOrNull(0) ?: 0f), 1f, 0f, 0f)
                "skewY" -> Affine(1f, tan(numbers.getOrNull(0) ?: 0f), 0f, 1f, 0f, 0f)
                "matrix" -> Affine(
                    numbers.getOrNull(0) ?: 1f, numbers.getOrNull(1) ?: 0f, numbers.getOrNull(2) ?: 0f,
                    numbers.getOrNull(3) ?: 1f, numbers.getOrNull(4) ?: 0f, numbers.getOrNull(5) ?: 0f,
                )
                else -> Affine.IDENTITY
            }
            // 列表里写在后面的先作用于点：translate(1,2) scale(2) 是先缩放再平移
            result = step * result
        }
        return result
    }

    private val function = Regex("""\s*(\w+)\s*\(([^)]*)\)""")

    private fun rotate(degrees: Float, cx: Float?, cy: Float?): Affine {
        val radians = Math.toRadians(degrees.toDouble())
        val cos = Math.cos(radians).toFloat()
        val sin = Math.sin(radians).toFloat()
        val turn = Affine(cos, sin, -sin, cos, 0f, 0f)
        if (cx == null || cy == null) return turn
        return Affine.translate(cx, cy) * turn * Affine.translate(-cx, -cy)
    }

    private fun tan(degrees: Float): Float = Math.tan(Math.toRadians(degrees.toDouble())).toFloat()

    private val named = mapOf(
        "black" to 0xFF000000, "white" to 0xFFFFFFFF, "red" to 0xFFFF0000, "green" to 0xFF008000, "blue" to 0xFF0000FF,
        "yellow" to 0xFFFFFF00, "cyan" to 0xFF00FFFF, "magenta" to 0xFFFF00FF, "aqua" to 0xFF00FFFF, "fuchsia" to 0xFFFF00FF,
        "gray" to 0xFF808080, "grey" to 0xFF808080, "orange" to 0xFFFFA500, "purple" to 0xFF800080, "brown" to 0xFFA52A2A,
        "pink" to 0xFFFFC0CB, "lime" to 0xFF00FF00, "olive" to 0xFF808000, "navy" to 0xFF000080, "teal" to 0xFF008080,
        "silver" to 0xFFC0C0C0, "maroon" to 0xFF800000,
    )

    /** 颜色写法：名字、#rgb、#rrggbb、rgb(r, g, b)。认不出来的和 currentColor 都返回空（用文字的颜色）。 */
    internal fun colour(text: String): Int? {
        val value = text.trim()
        // fill="none"：不画
        if (value == "none") return 0
        named[value.lowercase()]?.let { return it.toInt() }
        if (value.startsWith("#")) {
            val hex = value.substring(1)
            val full = when (hex.length) {
                3 -> hex.map { "$it$it" }.joinToString("")
                4 -> hex.substring(0, 3).map { "$it$it" }.joinToString("")
                6 -> hex
                else -> return null
            }
            return (0xFF000000L or full.toLong(16)).toInt()
        }
        val rgb = Regex("""rgb\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)\s*\)""").find(value) ?: return null
        val (r, g, b) = rgb.destructured
        return (0xFF000000L or (r.toInt().toLong() shl 16) or (g.toInt().toLong() shl 8) or b.toInt().toLong()).toInt()
    }

    internal fun unescape(text: String): String = text
        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
}

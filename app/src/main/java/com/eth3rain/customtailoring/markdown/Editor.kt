package com.eth3rain.customtailoring.markdown

/** 发布页里正文的一块：一段文字、一张图或一个视频、一个独占一行的公式。[id] 是这一块的编号，发布页靠它认块。 */
sealed interface EditBlock {
    val id: Long

    /** 一段 Markdown 源码，里面没有空行。 */
    data class Text(override val id: Long, val source: String) : EditBlock

    /** [path] 是应用里的文件路径，图片还是视频按扩展名认。 */
    data class Media(override val id: Long, val path: String) : EditBlock

    data class Formula(override val id: Long, val tex: String) : EditBlock
}

/** 一张图、一个视频在正文里的写法。 */
fun mediaMarkdown(path: String): String =
    if (MediaKind.of(path) == MediaKind.VIDEO) "<video src=\"$path\"/>" else "![](<$path>)"

/** 独占一行的公式在正文里的写法。 */
fun formulaMarkdown(tex: String): String = "$$\n${tex.trim()}\n$$"

fun blockMarkdown(block: EditBlock): String = when (block) {
    is EditBlock.Text -> block.source.trim()
    is EditBlock.Media -> mediaMarkdown(block.path)
    is EditBlock.Formula -> formulaMarkdown(block.tex)
}

// 花括号、方括号都转义：手机上的正则是 ICU，不转义的括号会报语法错
private val imageLine = Regex("""^!\[[^\]]*\]\(<?([^\n)]+?)>?\)$""")
private val videoLine = Regex("""^<video\s+src="([^"]+)"\s*/?>$""", RegexOption.IGNORE_CASE)

/** 这一行是不是正好一张图或一个视频；是就返回它的路径。 */
internal fun mediaLine(line: String): String? =
    imageLine.find(line)?.groupValues?.get(1) ?: videoLine.find(line)?.groupValues?.get(1)

/** 这几行是不是正好一个独占一行的公式（`$$` 和 `$$` 各占一行，或者只有一行 `$$…$$`）；是就返回 LaTeX 原文。 */
private fun displayFormula(lines: List<String>): String? {
    if (lines.size == 1) {
        val line = lines[0].trim()
        return if (line.startsWith("$$") && line.endsWith("$$") && line.length > 4) line.substring(2, line.length - 2) else null
    }
    if (lines.size < 3 || lines.first().trim() != "$$" || lines.last().trim() != "$$") return null
    return lines.subList(1, lines.size - 1).joinToString("\n").trim().ifEmpty { null }
}

/**
 * 发布页里的正文：按空行分成的一串块，最后一块永远是文字块，光标总有地方落脚。
 * 每次修改都返回新的文档，界面上只认最新的那一份。
 */
data class EditorDoc(val blocks: List<EditBlock>, val nextId: Long) {

    /** 存进动态的 Markdown：各个块之间空一行。 */
    val markdown: String get() = blocks.joinToString("\n\n") { blockMarkdown(it) }.trim()

    fun block(id: Long): EditBlock? = blocks.firstOrNull { it.id == id }

    fun indexOf(id: Long): Int = blocks.indexOfFirst { it.id == id }

    fun setText(id: Long, source: String): EditorDoc = replace(id) { EditBlock.Text(id, source) }

    fun setTex(id: Long, tex: String): EditorDoc = replace(id) { EditBlock.Formula(id, tex) }

    private fun replace(id: Long, make: (Long) -> EditBlock): EditorDoc {
        val index = indexOf(id)
        if (index < 0) return this
        return copy(blocks = blocks.toMutableList().also { it[index] = make(id) })
    }

    fun insert(index: Int, block: EditBlock): EditorDoc {
        val at = index.coerceIn(0, blocks.size)
        return copy(blocks = blocks.subList(0, at) + block + blocks.subList(at, blocks.size))
    }

    /** 删掉一块；最后一块不是文字块的话补一个空的。 */
    fun remove(id: Long): EditorDoc {
        val rest = blocks.filterNot { it.id == id }
        if (rest.lastOrNull() is EditBlock.Text) return copy(blocks = rest)
        return copy(blocks = rest + EditBlock.Text(nextId, ""), nextId = nextId + 1)
    }

    /** 把一块往上（[up] 为真）或往下挪一位；已经在头上或尾上就不动。 */
    fun move(id: Long, up: Boolean): EditorDoc {
        val index = indexOf(id)
        val target = if (up) index - 1 else index + 1
        if (index < 0 || target !in blocks.indices) return this
        val moved = blocks.toMutableList()
        moved.add(target, moved.removeAt(index))
        return copy(blocks = moved)
    }

    /**
     * 在文字块 [textId] 的 [caret] 处插入一块新内容：光标把这段文字劈成前后两半，新块夹在中间。
     * 光标前面是空的就不劈，新块排在最前；新块后面留一个文字块接着写。
     * 返回新的文档，和接着编辑的文字块的编号。
     */
    fun insertAtCaret(textId: Long?, caret: Int, make: (Long) -> EditBlock): Pair<EditorDoc, Long> {
        val index = textId?.let(::indexOf) ?: -1
        val block = blocks.getOrNull(index) as? EditBlock.Text
        if (index < 0 || block == null) {
            // 没有正在编辑的文字块：接在最后一块的前面，接着编辑最后那一块
            val fresh = make(nextId)
            return insert(blocks.lastIndex, fresh).copy(nextId = nextId + 1) to blocks.last().id
        }
        val cut = caret.coerceIn(0, block.source.length)
        val head = block.source.substring(0, cut)
        val tail = block.source.substring(cut)
        var id = nextId
        val pieces = buildList {
            if (head.isNotBlank()) add(EditBlock.Text(block.id, head))
            add(make(id++))
            // 后面还有字就接着改后面的字；没有就留一个空的文字块
            add(EditBlock.Text(id++, tail))
        }
        val rest = blocks.subList(0, index) + pieces + blocks.subList(index + 1, blocks.size)
        return copy(blocks = rest, nextId = id) to pieces.last().id
    }

    /**
     * 在文字块 [id] 的 [at] 处另起一段（按了回车）：前面的字留在这块里，后面的字挪到紧跟着的新的一块里，接着写新的一块。
     * 前面没有字就不必拆，这一块直接从后面的字开始。返回新的文档，和接着写的那一块的编号。
     *
     * [dropLine] 用在一个只有列表记号的行上按了回车（「- 」「1. 」后面没写字）：[at] 是这一行的开头，
     * 这一行整个收掉，前面的字最后带的换行也去掉，后面另起一块空的。
     */
    fun split(id: Long, at: Int, dropLine: Boolean = false): Pair<EditorDoc, Long> {
        val block = block(id) as? EditBlock.Text ?: return this to id
        val cut = at.coerceIn(0, block.source.length)
        val head = block.source.substring(0, cut).let { if (dropLine) it.trimEnd('\n') else it }
        val tail = if (dropLine) "" else block.source.substring(cut)
        if (head.isBlank()) return setText(id, tail) to id
        val index = indexOf(id)
        val fresh = EditBlock.Text(nextId, tail)
        return copy(
            blocks = blocks.subList(0, index) + EditBlock.Text(id, head) + fresh + blocks.subList(index + 1, blocks.size),
            nextId = nextId + 1,
        ) to fresh.id
    }

    /**
     * 文字块 [id] 里带着空行（整段粘进来的）：按空行拆成几块，拆法和 [fromMarkdown] 一样，拆出来的块用新的编号。
     * 没有空行就原样返回。
     */
    fun settle(id: Long): EditorDoc {
        val block = block(id) as? EditBlock.Text ?: return this
        if (block.source.lines().none { it.isBlank() }) return this
        var fresh = nextId
        val pieces = fromMarkdown(block.source).blocks.map { piece ->
            when (piece) {
                is EditBlock.Text -> EditBlock.Text(fresh++, piece.source)
                is EditBlock.Media -> EditBlock.Media(fresh++, piece.path)
                is EditBlock.Formula -> EditBlock.Formula(fresh++, piece.tex)
            }
        }.dropLastWhile { it is EditBlock.Text && it.source.isEmpty() }
        val index = indexOf(id)
        return copy(blocks = blocks.subList(0, index) + pieces + blocks.subList(index + 1, blocks.size), nextId = fresh)
    }

    companion object {

        /** 一份空文档：只有一个空的文字块。 */
        fun empty() = EditorDoc(listOf(EditBlock.Text(0, "")), 1)

        /**
         * 从 Markdown 还原出发布页的文档。一行一行地看：代码围栏里的原样留着，空行把正文分成一段一段，
         * 单独一行的一张图、一个视频、一个 `$$` 公式各成一块。最后不是文字块的话补一个空的。
         */
        fun fromMarkdown(source: String): EditorDoc {
            val chunks = mutableListOf<String>()
            val text = mutableListOf<String>()
            var fence: String? = null

            fun flush() {
                if (text.any { it.isNotBlank() }) {
                    val formula = displayFormula(text.toList())
                    chunks += formula?.let(::formulaMarkdown) ?: text.joinToString("\n").trim()
                }
                text.clear()
            }

            val lines = source.lines()
            var i = 0
            while (i < lines.size) {
                val line = lines[i]
                val marker = fenceMarkerAt(line, 0)
                val open = fence
                if (open != null) {
                    text += line
                    if (marker != null && marker[0] == open[0] && marker.length >= open.length) fence = null
                } else if (marker != null) {
                    fence = marker
                    text += line
                } else if (line.isBlank()) {
                    flush()
                } else if (mediaLine(line) != null) {
                    flush()
                    chunks += line.trim()
                } else if (line.trim() == "$$" && text.isEmpty()) {
                    // 往后找结束的 $$；找不到就当普通文字
                    var close = i + 1
                    while (close < lines.size && lines[close].trim() != "$$" && lines[close].isNotBlank()) close++
                    if (close < lines.size && lines[close].trim() == "$$") {
                        flush()
                        chunks += formulaMarkdown(lines.subList(i + 1, close).joinToString("\n"))
                        i = close
                    } else {
                        text += line
                    }
                } else {
                    text += line
                }
                i++
            }
            flush()

            val found = chunks.mapIndexed { index, chunk ->
                val media = mediaLine(chunk)
                val formula = if (chunk.startsWith("$$")) displayFormula(chunk.lines()) else null
                when {
                    media != null -> EditBlock.Media(index.toLong(), media)
                    formula != null -> EditBlock.Formula(index.toLong(), formula)
                    else -> EditBlock.Text(index.toLong(), chunk)
                }
            }
            val all = if (found.lastOrNull() is EditBlock.Text) found else found + EditBlock.Text(found.size.toLong(), "")
            return EditorDoc(all, all.size.toLong())
        }
    }
}

/** 一次编辑之后的样子：新的源码和选区两头的位置（[start] 等于 [end] 时是光标）。 */
data class Edited(val text: String, val start: Int, val end: Int)

/** 发布页工具栏用得上的源码编辑，都是纯函数：源码加选区进去，新的源码加选区出来。 */
object MarkdownEdits {

    /**
     * 给选中的文字加上或去掉记号（`**`、`*`、`~~`、反引号）。
     * 没有选中文字时：光标挨着一个词，就给那个词加（加过的去掉）；光标旁边没有字，就放一段示例文字 [sample] 并选中它，接着打字就替换掉。
     */
    fun wrap(text: String, start: Int, end: Int, marker: String, sample: String): Edited {
        val s = minOf(start, end).coerceIn(0, text.length)
        val e = maxOf(start, end).coerceIn(0, text.length)
        if (e > s) return wrapRange(text, s, e, marker)
        // 光标挨着的那个词：汉字、字母、数字连成的一串
        var wordStart = s
        var wordEnd = s
        while (wordStart > 0 && isWordChar(text[wordStart - 1])) wordStart--
        while (wordEnd < text.length && isWordChar(text[wordEnd])) wordEnd++
        if (wordEnd > wordStart) return wrapRange(text, wordStart, wordEnd, marker)
        // 旁边没有字：放一段示例
        val put = marker + sample + marker
        return Edited(text.substring(0, s) + put + text.substring(s), s + marker.length, s + marker.length + sample.length)
    }

    /** 记号加过了就去掉，没加就加上；选区始终落在里面的文字上。 */
    private fun wrapRange(text: String, s: Int, e: Int, marker: String): Edited {
        val size = marker.length
        val inner = text.substring(s, e)
        // 记号在选区外面：两头各去一个
        if (s >= size && e + size <= text.length && text.substring(s - size, s) == marker && text.substring(e, e + size) == marker) {
            return Edited(text.substring(0, s - size) + inner + text.substring(e + size), s - size, e - size)
        }
        // 选区把记号一起选进去了：去掉两头的记号
        if (inner.length >= size * 2 && inner.startsWith(marker) && inner.endsWith(marker)) {
            return Edited(text.substring(0, s) + inner.substring(size, inner.length - size) + text.substring(e), s, e - size * 2)
        }
        return Edited(text.substring(0, s) + marker + inner + marker + text.substring(e), s + size, e + size)
    }

    private fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() || c == '_'

    /** 标题记号在「不是标题、一级、二级」之间轮换，以选区第一行为准；选区碰到的每一行一起改。 */
    fun heading(text: String, start: Int, end: Int): Edited {
        val next = (headingLevel(lineAt(text, start)) + 1) % 3
        return prefixLines(text, start, end) { line ->
            val current = headingLevel(line)
            if (current == next) {
                null
            } else {
                val prefix = if (next == 0) "" else "#".repeat(next) + " "
                prefix + line.substring(if (current > 0) current + 1 else 0) to prefix.length
            }
        }
    }

    /** 一行开头的标题记号是几级（井号后面要有空格）；不是标题返回 0。 */
    private fun headingLevel(line: String): Int {
        var level = 0
        while (level < line.length && line[level] == '#') level++
        return if (level in 1..6 && level < line.length && line[level] == ' ') level else 0
    }

    private fun lineAt(text: String, position: Int): String {
        val at = position.coerceIn(0, text.length)
        val from = text.lastIndexOf('\n', at - 1).let { if (it < 0) 0 else it + 1 }
        val to = text.indexOf('\n', at).let { if (it < 0) text.length else it }
        return text.substring(from, to)
    }

    private val orderedItem = Regex("""^\s*\d+[.)] """)
    private val bulletItem = Regex("""^\s*[-*+] """)

    /** 列表项开头的记号：first 是不是有序的，second 是记号之后的位置；不是列表项返回空。 */
    internal fun listMarker(line: String): Pair<Boolean, Int>? =
        orderedItem.find(line)?.let { true to it.range.last + 1 }
            ?: bulletItem.find(line)?.let { false to it.range.last + 1 }

    /** 无序列表：每行开头加「- 」，加过的去掉；本来是有序的换成无序。 */
    fun bullet(text: String, start: Int, end: Int): Edited = prefixLines(text, start, end) { line ->
        val marker = listMarker(line)
        when {
            marker == null -> "- $line" to 2
            !marker.first -> line.substring(marker.second) to 0
            else -> "- " + line.substring(marker.second) to 2
        }
    }

    /** 有序列表：每行开头加「1. 」（显示时自动排号），加过的去掉；本来是无序的换成有序。 */
    fun ordered(text: String, start: Int, end: Int): Edited = prefixLines(text, start, end) { line ->
        val marker = listMarker(line)
        when {
            marker == null -> "1. $line" to 3
            marker.first -> line.substring(marker.second) to 0
            else -> "1. " + line.substring(marker.second) to 3
        }
    }

    /** 引用：每行开头加「> 」，加过的去掉一层。 */
    fun quote(text: String, start: Int, end: Int): Edited = prefixLines(text, start, end) { line ->
        if (line.startsWith("> ")) line.substring(2) to 0 else "> $line" to 2
    }

    /**
     * 给选区碰到的每一行改写开头。[rewrite] 收进一行，返回改写之后的内容和记号之后的位置（不用改返回空）。
     * 选区跟着文字走；选区开头就在行首时，跟到新记号的后面。
     */
    private fun prefixLines(text: String, start: Int, end: Int, rewrite: (String) -> Pair<String, Int>?): Edited {
        val lines = text.split('\n')
        val starts = IntArray(lines.size)
        var position = 0
        for (i in lines.indices) {
            starts[i] = position
            position += lines[i].length + 1
        }
        val s = minOf(start, end).coerceIn(0, text.length)
        val e = maxOf(start, end).coerceIn(0, text.length)
        val first = starts.indexOfLast { it <= s }
        // 选区的结尾正好落在下一行开头时，那一行不算
        val last = starts.indexOfLast { it <= if (e > s) e - 1 else e }
        val out = lines.toMutableList()
        var shift = 0
        var shiftAtStart = 0
        var shiftAtEnd = 0
        var head = 0
        for (i in first..last) {
            val rewritten = rewrite(lines[i])
            if (rewritten != null) {
                out[i] = rewritten.first
                shift += rewritten.first.length - lines[i].length
                if (i == first) {
                    shiftAtStart = shift
                    head = rewritten.second
                }
            }
            if (i == last) shiftAtEnd = shift
        }
        val from = if (s == starts[first]) s + head else s + shiftAtStart
        // 只是光标时两头一致
        val to = if (e == s) from else e + shiftAtEnd
        return Edited(out.joinToString("\n"), from, to)
    }

    /** 把选区里的文字换成 [snippet]，换上去的文字全选中。 */
    fun replace(text: String, start: Int, end: Int, snippet: String): Edited {
        val s = minOf(start, end).coerceIn(0, text.length)
        val e = maxOf(start, end).coerceIn(0, text.length)
        return Edited(text.substring(0, s) + snippet + text.substring(e), s, s + snippet.length)
    }
}

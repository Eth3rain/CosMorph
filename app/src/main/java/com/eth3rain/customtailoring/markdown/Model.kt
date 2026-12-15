package com.eth3rain.customtailoring.markdown

/** 正文里的一个块：一段文字、一个标题、一个列表、一张图…… */
sealed interface Block {
    data class Paragraph(val runs: List<Inline>) : Block

    /** [level] 从 1 起。 */
    data class Heading(val level: Int, val runs: List<Inline>) : Block

    data class Quote(val blocks: List<Block>) : Block

    data class ListBlock(val ordered: Boolean, val start: Int, val items: List<Item>) : Block {
        /** [checked] 是任务列表项的勾选状态；不是任务列表项时是空。 */
        data class Item(val blocks: List<Block>, val checked: Boolean? = null)
    }

    /** 代码块。[info] 是围栏后面那段语言名，没有就是空串。 */
    data class Code(val info: String, val text: String) : Block

    data class Table(val align: List<Align>, val head: List<List<Inline>>, val rows: List<List<List<Inline>>>) : Block

    /** [path] 是应用里的文件路径。 */
    data class Image(val path: String, val alt: String) : Block

    data class Video(val path: String) : Block

    /** 独占一行的公式。 */
    data class Formula(val tex: String) : Block

    data object Rule : Block
}

enum class Align { LEFT, CENTRE, RIGHT }

/** 段落里的行内内容。 */
sealed interface Inline {
    data class Text(val text: String) : Inline

    /** 加粗、斜体、删除线可以叠在一起。 */
    data class Styled(val bold: Boolean, val italic: Boolean, val strike: Boolean, val runs: List<Inline>) : Inline

    data class Code(val text: String) : Inline

    data class Link(val label: List<Inline>, val url: String) : Inline

    data class Formula(val tex: String) : Inline
}

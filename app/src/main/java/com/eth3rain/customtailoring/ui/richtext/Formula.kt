package com.eth3rain.customtailoring.ui.richtext

import android.annotation.SuppressLint
import android.content.Context
import android.util.LruCache
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.eth3rain.customtailoring.markdown.Affine
import com.eth3rain.customtailoring.markdown.FormulaLayout
import com.eth3rain.customtailoring.markdown.Glyph
import com.eth3rain.customtailoring.markdown.MathSvg
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive

/** 一个公式现在的样子：还在排；排好了；MathJax 排不出来（这时把 LaTeX 原文给用户看）。 */
sealed interface FormulaState {
    data object Loading : FormulaState
    data class Ready(val layout: FormulaLayout) : FormulaState
    data class Failed(val tex: String, val reason: String) : FormulaState
}

/**
 * 后台的一个 WebView 里跑 MathJax，把 LaTeX 排成 SVG，读成 [FormulaLayout] 交给界面去画。
 *
 * WebView 全程序只开一个，等第一个公式来要的时候才开：MathJax 的脚本两兆多，开一次就一直留着，
 * 页面上一个挂它的地方都没有之后过一会儿才关。WebView 得挂在窗口上脚本才照常跑，所以用到公式的页面上放一个 [FormulaHost]。
 * 排过的结果按「是不是独占一行 + LaTeX」缓存，同一个公式再出现是现成的。
 *
 * 所有方法都要在主线程上调。
 */
object FormulaEngine {

    private const val PAGE = "file:///android_asset/mathjax/formula.html"

    /** 最后一个 [FormulaHost] 离开页面之后，WebView 再留这么久（毫秒），免得来回翻页时反复加载。 */
    private const val LINGER_MS = 15_000L

    /** 公式等了这么久（毫秒）还没有结果就不等了。 */
    private const val TIMEOUT_MS = 20_000L

    private const val CACHE_SIZE = 400

    private const val NOT_LOADED = "MathJax 没有加载出来"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val cache = LruCache<String, FormulaState>(CACHE_SIZE)

    /** 一个还没排完的公式：[id] 是交给网页的编号，发出去之后才有。 */
    private class Order(val key: String, val tex: String, val display: Boolean) {
        var id: Int? = null
        val callbacks = mutableListOf<(FormulaState) -> Unit>()
    }

    private val pending = LinkedHashMap<String, Order>()
    private val keysOf = HashMap<Int, String>()
    private var nextId = 1

    private var webView: WebView? = null
    private val holders = ArrayList<FrameLayout>()
    private var hostContext: Context? = null
    private var ready = false
    private var broken = false
    private var watchdog: Job? = null
    private var closing: Job? = null

    /** 网页那头调回来的两个口（网页在别的线程上调，这里转回主线程）。 */
    private class Bridge {
        @JavascriptInterface
        fun ready() {
            scope.launch { onReady() }
        }

        @JavascriptInterface
        fun result(id: Int, svg: String?, error: String?) {
            scope.launch { onResult(id, svg.orEmpty(), error.orEmpty()) }
        }
    }

    /**
     * 页面上挂 WebView 的地方要一个格子。WebView 只有一个，挂在第一个格子里；别的地方只是先把格子占上。
     * 只留应用的 Context：WebView 活得比页面长。
     */
    fun attach(context: Context): FrameLayout {
        closing?.cancel()
        closing = null
        hostContext = context.applicationContext
        return FrameLayout(context).also {
            holders.add(it)
            // 等着它的公式先来过：现在有地方挂了，开 WebView
            if (pending.isNotEmpty()) startWebView()
            mountWebView()
        }
    }

    /** 拿着格子的地方离开页面了。一个格子都不剩，WebView 过一会儿关掉。 */
    fun detach(holder: FrameLayout) {
        holders.remove(holder)
        val view = webView
        if (view != null && view.parent === holder) {
            holder.removeView(view)
            mountWebView()
        }
        if (holders.isEmpty()) {
            closing = scope.launch {
                delay(LINGER_MS)
                if (holders.isEmpty()) close()
            }
        }
    }

    /** 有现成的就返回，没有返回空。 */
    fun cached(key: String): FormulaState? = cache.get(key)

    /**
     * 排一个公式：[key] 是「是不是独占一行 + LaTeX」，结果经 [onResult] 回来（主线程），有缓存的话当场回。
     * 调用处收不到结果也没有关系：回调里只改自己的状态，页面没了就没有人听了。
     */
    fun layout(key: String, tex: String, display: Boolean, onResult: (FormulaState) -> Unit) {
        cache.get(key)?.let {
            onResult(it)
            return
        }
        val order = pending.getOrPut(key) { Order(key, tex, display) }
        order.callbacks.add(onResult)
        if (order.id != null) return
        if (!startWebView()) return
        if (ready) send(order) else armWatchdog()
    }

    /** 开 WebView（开过就不动）。页面上还没有挂它的格子时开不了，返回否。 */
    @SuppressLint("SetJavaScriptEnabled")
    private fun startWebView(): Boolean {
        if (webView != null) return true
        if (broken) {
            pending.values.toList().forEach { fail(it, NOT_LOADED) }
            return false
        }
        val context = hostContext ?: return false
        val view = try {
            WebView(context)
        } catch (e: Exception) {
            // 这台设备上没有可用的 WebView
            broken = true
            pending.values.toList().forEach { fail(it, NOT_LOADED) }
            return false
        }
        with(view.settings) {
            javaScriptEnabled = true
            // 不联网，也打不开别的文件；应用自己的 assets 照常能读
            blockNetworkLoads = true
            allowFileAccess = false
            allowContentAccess = false
        }
        view.addJavascriptInterface(Bridge(), "FormulaBridge")
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) scope.launch { pending.values.toList().forEach { fail(it, NOT_LOADED) } }
            }
        }
        view.loadUrl(PAGE)
        webView = view
        mountWebView()
        return true
    }

    /** 把 WebView 挂到第一个格子里（已经挂着就不动）。 */
    private fun mountWebView() {
        val view = webView ?: return
        if (view.parent != null) return
        holders.firstOrNull()?.addView(view)
    }

    private fun send(order: Order) {
        val view = webView ?: return
        val id = nextId++
        order.id = id
        keysOf[id] = order.key
        view.evaluateJavascript("renderFormula($id, ${JsonPrimitive(order.tex)}, ${order.display})", null)
        armWatchdog()
    }

    /** MathJax 加载好了：把等着的公式都发过去。 */
    private fun onReady() {
        watchdog?.cancel()
        watchdog = null
        ready = true
        pending.values.toList().forEach { if (it.id == null) send(it) }
    }

    private fun onResult(id: Int, svg: String, error: String) {
        val key = keysOf.remove(id) ?: return
        val order = pending.remove(key) ?: return
        scope.launch {
            val state = withContext(Dispatchers.Default) {
                when {
                    error.isNotBlank() -> FormulaState.Failed(order.tex, error)
                    else -> MathSvg.parse(svg)?.let(FormulaState::Ready) ?: FormulaState.Failed(order.tex, "公式排不出来")
                }
            }
            cache.put(key, state)
            order.callbacks.toList().forEach { it(state) }
            if (pending.isEmpty()) {
                watchdog?.cancel()
                watchdog = null
            }
        }
    }

    /** 有公式在等就开始计时：到点还没有结果就都按排不出来处理，不让界面一直等着。 */
    private fun armWatchdog() {
        if (watchdog?.isActive == true) return
        watchdog = scope.launch {
            delay(TIMEOUT_MS)
            pending.values.toList().forEach { fail(it, NOT_LOADED) }
        }
    }

    private fun fail(order: Order, reason: String) {
        pending.remove(order.key)
        order.callbacks.forEach { it(FormulaState.Failed(order.tex, reason)) }
    }

    private fun close() {
        ready = false
        val view = webView ?: return
        webView = null
        pending.values.toList().forEach { fail(it, NOT_LOADED) }
        (view.parent as? ViewGroup)?.removeView(view)
        view.destroy()
    }
}

/** 公式现在的样子：头一回见到的先给「还在排」，排好之后自动换掉。 */
@Composable
fun rememberFormula(tex: String, display: Boolean): FormulaState {
    val key = (if (display) "D" else "I") + tex
    return produceState<FormulaState>(FormulaEngine.cached(key) ?: FormulaState.Loading, key) {
        FormulaEngine.layout(key, tex, display) { value = it }
        awaitDispose { }
    }.value
}

/** 挂 WebView 的格子：1dp，看不见。页面上有公式就放一个；没有公式来要的时候它什么都不做。 */
@Composable
fun FormulaHost(modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier.size(1.dp),
        factory = { FormulaEngine.attach(it) },
        onRelease = { FormulaEngine.detach(it) },
    )
}

/**
 * 我的仿射变换换算成 Compose 的矩阵。Compose 的矩阵按行存，点和矩阵按行向量乘：
 * x' = m00·x + m10·y + m30，y' = m01·x + m11·y + m31；我的写法是 x' = a·x + c·y + e，y' = b·x + d·y + f。
 */
internal fun Affine.toMatrix(): Matrix = Matrix().also { matrix ->
    matrix[0, 0] = a
    matrix[0, 1] = b
    matrix[1, 0] = c
    matrix[1, 1] = d
    matrix[3, 0] = e
    matrix[3, 1] = f
}

/** 一个公式在某个字号下的笔画：路径已经换算成像素，文字已经排好。 */
private class Strokes(layout: FormulaLayout, fontPx: Float, color: Color, measurer: TextMeasurer, density: Density) {
    val width = layout.widthPx(fontPx)
    val height = layout.heightPx(fontPx)

    private val shapes = ArrayList<Pair<Path, Color>>()
    private val letters = ArrayList<Triple<TextLayoutResult, Offset, Color>>()

    init {
        layout.at(fontPx / 1000f).forEach { glyph ->
            // 公式里自己写了颜色的用它的，其余的用文字的颜色
            val paint = glyph.fill?.let { Color(it) } ?: color
            when (glyph) {
                is Glyph.Path -> shapes += PathParser().parsePathString(glyph.data).toPath()
                    .also { it.transform(glyph.matrix.toMatrix()) } to paint

                is Glyph.Rect -> shapes += Path().apply {
                    addRect(Rect(glyph.x, glyph.y, glyph.x + glyph.width, glyph.y + glyph.height))
                    transform(glyph.matrix.toMatrix())
                } to paint

                is Glyph.Text -> {
                    val style = TextStyle(fontSize = with(density) { glyph.fontSize.toSp() }, fontFamily = familyOf(glyph.family))
                    val text = measurer.measure(AnnotatedString(glyph.text), style, softWrap = false)
                    // (e, f) 是基线的起点
                    letters += Triple(text, Offset(glyph.matrix.e, glyph.matrix.f - text.firstBaseline), paint)
                }
            }
        }
    }

    private fun familyOf(family: String): FontFamily = when {
        "mono" in family -> FontFamily.Monospace
        "serif" in family -> FontFamily.Serif
        "sans" in family -> FontFamily.SansSerif
        else -> FontFamily.Default
    }

    fun draw(scope: DrawScope) {
        shapes.forEach { (path, paint) -> if (paint.alpha > 0f) scope.drawPath(path, paint) }
        letters.forEach { (text, topLeft, paint) -> scope.drawText(text, paint, topLeft) }
    }
}

/** 排好的公式按 [fontSize] 画出来，多大就是多大的一个方块。 */
@Composable
fun FormulaCanvas(layout: FormulaLayout, fontSize: TextUnit, color: Color, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val fontPx = with(density) { fontSize.toPx() }
    val strokes = remember(layout, fontPx, color, density) { Strokes(layout, fontPx, color, measurer, density) }
    Canvas(modifier.size(with(density) { strokes.width.toDp() }, with(density) { strokes.height.toDp() })) { strokes.draw(this) }
}

/** 独占一行的公式：居中放，比正文宽的时候可以左右滑着看。 */
@Composable
fun FormulaBlock(tex: String, fontSize: TextUnit, color: Color, modifier: Modifier = Modifier) {
    when (val state = rememberFormula(tex, display = true)) {
        is FormulaState.Ready -> BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val density = LocalDensity.current
            val width = with(density) { state.layout.widthPx(fontSize.toPx()) }
            if (width <= with(density) { maxWidth.toPx() }) {
                FormulaCanvas(state.layout, fontSize, color)
            } else {
                Box(Modifier.horizontalScroll(rememberScrollState())) { FormulaCanvas(state.layout, fontSize, color) }
            }
        }

        // 还在排：原文淡淡地先放着；排不出来：原文照原色放着，用户看得出哪里没排出来
        is FormulaState.Failed -> Text(tex, modifier, color = color, fontSize = fontSize)
        FormulaState.Loading -> Text(tex, modifier, color = color.copy(alpha = 0.4f), fontSize = fontSize)
    }
}

/**
 * 行内公式在文字里占的地方：底边贴着文字的基线，整个占位在基线上方。高度是「基线以上 + 两倍基线以下」，
 * 画的时候往下挪「两倍基线以下」（见 [InlineFormula]）：公式的基线和文字的基线对齐，基线以下的部分伸进留白里。
 * 还没排好的先按原文的长短估一个地方。
 */
internal fun inlinePlaceholder(state: FormulaState, tex: String): Placeholder {
    val layout = (state as? FormulaState.Ready)?.layout
    val width = layout?.widthEm ?: (tex.length.coerceIn(2, 30) * 0.5f)
    val height = layout?.let { it.ascentEm + 2 * it.depthEm } ?: 2.2f
    return Placeholder(width.em, height.em, PlaceholderVerticalAlign.AboveBaseline)
}

/** 行内公式的内容：排好了画出来；没排好先把原文 [tex] 给用户看。占位的规矩见 [inlinePlaceholder]。 */
@Composable
internal fun InlineFormula(state: FormulaState, tex: String, fontSize: TextUnit, color: Color) {
    val density = LocalDensity.current
    val layout = (state as? FormulaState.Ready)?.layout
    // 没排好时占位高 2.2em，原文放在最下面，字脚伸到基线下面一点
    val top = with(density) { ((layout?.let { 2 * it.depthEm } ?: 0.9f) * fontSize.toPx()).toDp() }
    Box(Modifier.fillMaxSize().padding(top = top)) {
        when (state) {
            is FormulaState.Ready -> FormulaCanvas(state.layout, fontSize, color, Modifier.fillMaxSize())
            // 排不出来：原文照原色放着，用户能看出来哪里没排出来
            is FormulaState.Failed -> Text(state.tex, Modifier.fillMaxSize(), color = color, fontSize = fontSize, maxLines = 1, softWrap = false)
            FormulaState.Loading -> Text(tex, Modifier.fillMaxSize(), color = color.copy(alpha = 0.4f), fontSize = fontSize, maxLines = 1, softWrap = false)
        }
    }
}

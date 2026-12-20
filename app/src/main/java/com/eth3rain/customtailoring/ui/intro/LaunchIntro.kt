package com.eth3rain.customtailoring.ui.intro

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView

/**
 * 冷启动引导动画：潮牌吊牌卡翻转开场 + 三页左右滑动的引导页。
 * 画面与交互由 assets/launch_intro.html 绘制；点「跳过」或「开始定制 →」后通过 JS 桥通知进入首页。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LaunchIntro(onFinished: () -> Unit) {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val finishCallback = rememberUpdatedState(onFinished)
    val finished = remember { booleanArrayOf(false) }

    val webView = remember {
        WebView(context).apply {
            setBackgroundColor(Color.parseColor("#F8F5FD"))
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.setSupportZoom(false)
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            addJavascriptInterface(object {
                @JavascriptInterface
                fun finish() {
                    if (finished[0]) return
                    finished[0] = true
                    // 稍等一拍再切换页面，避免跳过按钮的同一次点击穿透到首页的“+”入口
                    mainHandler.postDelayed({ finishCallback.value() }, 180)
                }
            }, "TailoringIntro")
            loadUrl("file:///android_asset/launch_intro.html")
        }
    }

    // 动画期间按返回键直接进入首页，避免停在动画页
    BackHandler {
        if (!finished[0]) {
            finished[0] = true
            finishCallback.value()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ComposeColor(0xFFF8F5FD)),
    ) {
        AndroidView(
            factory = { webView },
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            webView.removeJavascriptInterface("TailoringIntro")
            webView.destroy()
        }
    }
}

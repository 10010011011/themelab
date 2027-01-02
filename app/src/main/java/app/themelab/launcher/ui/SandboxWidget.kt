package app.themelab.launcher.ui

import android.annotation.SuppressLint
import android.graphics.Color as AColor
import android.net.Uri
import android.view.MotionEvent
import android.webkit.CookieManager
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.themelab.launcher.Lab
import app.themelab.launcher.logic.SandboxCodec
import app.themelab.launcher.logic.SandboxData
import app.themelab.launcher.logic.SandboxPolicy
import app.themelab.launcher.logic.SandboxSamples
import java.io.ByteArrayInputStream

/**
 * Isolated HTML/CSS/JS Web Sandbox widget.
 * Strictly isolated from the launcher: offline by default (opt-in web access), no @JavascriptInterface,
 * no file/content access, no external intent escapes, JS modal dialogs blocked, and WebView renderer crashes
 * are caught and auto-paused so a heavy or broken page cannot kill or crash-loop the launcher.
 */
@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun SandboxWidget(itemId: String, preview: Boolean = false, modifier: Modifier = Modifier) {
    val t = LocalLab.current
    val ink = themedInk()
    val dim = themedInk(dim = true)
    val links = LocalLinks.current
    val all by Lab.sandboxes.items.collectAsState()
    val crashed by Lab.sandboxes.crashedIds.collectAsState()
    val id = itemId.ifBlank { "preview" }
    val data = all[id] ?: SandboxData(id = id)
    val didCrash = id in crashed

    ThemedCard(modifier) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().height(30.dp)
                    .background(if (t.manga) Color(0xFF0B0B0B) else t.cardHigh.copy(alpha = 0.72f))
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    data.title,
                    color = if (t.manga) Color.White else ink,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    if (data.allowWeb) "WEB" else "OFFLINE",
                    color = if (data.allowWeb) t.good else (if (t.manga) Color(0xFFCCCCCC) else dim),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable(enabled = !preview) { Lab.sandboxes.toggleWeb(id) },
                )
                if (!preview) {
                    Icon(
                        if (data.paused) UiIcons.Play else UiIcons.Pause,
                        if (data.paused) "Resume sandbox" else "Pause sandbox",
                        Modifier.size(16.dp).clickable { Lab.sandboxes.togglePause(id) },
                        tint = if (t.manga) Color.White else ink,
                    )
                    Icon(
                        UiIcons.Edit,
                        "Edit HTML/JS",
                        Modifier.size(15.dp).clickable { links.editSandbox(id) },
                        tint = if (t.manga) Color.White else ink,
                    )
                }
            }
            if (preview || data.paused) {
                Box(Modifier.fillMaxSize().background(Color(0xFF0E0E12)), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(12.dp),
                    ) {
                        Text("</>", color = if (didCrash) t.danger else t.accent, fontSize = 22.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                        Text(
                            when {
                                preview -> "HTML / JS Sandbox (offline by default)"
                                didCrash -> "Stopped after crash or low memory"
                                else -> "Paused · tap Play to run"
                            },
                            color = Color(0xFFB5B8C5),
                            fontSize = 11.sp,
                        )
                        if (!preview && didCrash) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "Resume",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(t.accent)
                                        .clickable { Lab.sandboxes.togglePause(id) }.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                                Text(
                                    "Edit",
                                    color = Color(0xFFE8ECF4),
                                    fontSize = 11.sp,
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFF262A36))
                                        .clickable { links.editSandbox(id) }.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                }
            } else {
                SandboxWebView(data = data, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
private fun SandboxWebView(data: SandboxData, modifier: Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val webView = remember(data.id) {
        WebView(context).apply {
            setBackgroundColor(AColor.parseColor("#0E0E12"))
            // Reclaim the sandbox renderer first under memory pressure so the launcher stays alive.
            setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_WAIVED, true)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = false
                allowFileAccess = false
                allowContentAccess = false
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                cacheMode = WebSettings.LOAD_DEFAULT
                mediaPlaybackRequiresUserGesture = true
                blockNetworkLoads = !data.allowWeb
            }
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
            webChromeClient = object : WebChromeClient() {
                override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                    result?.cancel()
                    return true
                }

                override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                    result?.cancel()
                    return true
                }

                override fun onJsPrompt(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    defaultValue: String?,
                    result: JsPromptResult?,
                ): Boolean {
                    result?.cancel()
                    return true
                }
            }
            setOnTouchListener { v, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                        Lab.sandboxTouch = true
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        Lab.sandboxTouch = false
                        v.parent?.requestDisallowInterceptTouchEvent(false)
                    }
                }
                false
            }
        }
    }

    DisposableEffect(webView, lifecycle, data.id) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> runCatching { webView.onResume() }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    Lab.sandboxes.finishLoad(data.id)
                    runCatching { webView.onPause() }
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            Lab.sandboxTouch = false
            Lab.sandboxes.finishLoad(data.id)
            lifecycle.removeObserver(observer)
            runCatching { (webView.parent as? android.view.ViewGroup)?.removeView(webView) }
            runCatching { webView.stopLoading() }
            runCatching { webView.loadUrl("about:blank") }
            runCatching { webView.destroy() }
        }
    }

    val wrapped = remember(data.html, data.allowWeb) { SandboxPolicy.wrapDocument(data.html, data.allowWeb) }
    AndroidView(
        factory = { webView },
        modifier = modifier,
        update = { wv ->
            wv.settings.blockNetworkLoads = !data.allowWeb
            wv.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val url = request?.url?.toString().orEmpty()
                    return !SandboxPolicy.allowNavigation(url, data.allowWeb)
                }

                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    val url = request?.url?.toString().orEmpty()
                    if (!SandboxPolicy.allowResource(url, data.allowWeb)) {
                        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                    }
                    return null
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    Lab.sandboxes.finishLoad(data.id)
                }

                override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                    // Returning true keeps the launcher process alive; auto-pause so restarts cannot crash-loop.
                    Lab.sandboxes.markCrashed(data.id)
                    runCatching { (view?.parent as? android.view.ViewGroup)?.removeView(view) }
                    runCatching { view?.destroy() }
                    return true
                }
            }
            if (wv.tag != wrapped) {
                wv.tag = wrapped
                Lab.sandboxes.beginLoad(data.id)
                wv.loadDataWithBaseURL(SandboxPolicy.BASE_URL, wrapped, "text/html", "utf-8", null)
            }
        },
    )
}

/** Full-screen editor for pasting, importing (.html), or loading a preset into a Web Sandbox widget. */
@Composable
fun SandboxEditorScreen(itemId: String, onClose: () -> Unit) {
    val t = LocalLab.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val current = remember(itemId) { Lab.sandboxes.get(itemId) }
    var title by remember(itemId) { mutableStateOf(current.title) }
    var html by remember(itemId) { mutableStateOf(current.html) }
    var allowWeb by remember(itemId) { mutableStateOf(current.allowWeb) }

    val importHtml = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val max = SandboxPolicy.MAX_HTML_BYTES
                    val out = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(8192)
                    while (out.size() <= max) {
                        val n = stream.read(chunk, 0, minOf(chunk.size, max + 1 - out.size()))
                        if (n <= 0) break
                        out.write(chunk, 0, n)
                    }
                    val buf = out.toByteArray()
                    if (buf.size > max) {
                        Toast.makeText(context, "Trimmed to 512 KB for launcher stability", Toast.LENGTH_SHORT).show()
                        buf.decodeToString(0, max)
                    } else {
                        Toast.makeText(context, "Imported HTML", Toast.LENGTH_SHORT).show()
                        buf.decodeToString()
                    }
                }
            }.getOrNull()?.let { imported -> html = imported }
        }
    }

    fun commitSave() {
        val clamped = SandboxCodec.clampHtml(html)
        if (clamped.length < html.length) {
            Toast.makeText(context, "Trimmed HTML to 512 KB limit", Toast.LENGTH_SHORT).show()
        }
        Lab.sandboxes.save(SandboxData(itemId, title.trim().ifBlank { "Web Sandbox" }, clamped, allowWeb = allowWeb, paused = false))
        onClose()
    }

    LabPage("Edit Web Sandbox", onDone = ::commitSave, onBack = onClose, scroll = false) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LabField(title, "Widget title", { title = it.take(36) })
            Group {
                SwitchRow(
                    "Allow web access",
                    allowWeb,
                    "Off by default. Turn on to let sandboxed HTML/JS call HTTPS APIs or CDNs. Local files, contacts, and launcher APIs stay blocked.",
                ) { allowWeb = it }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LabButton("Paste") {
                    clipboard.getText()?.text?.let { html = SandboxCodec.clampHtml(it) }
                }
                LabButton("Import .html") {
                    runCatching { importHtml.launch(arrayOf("text/html", "text/plain", "*/*")) }
                }
                SandboxSamples.all.forEach { (name, sample) ->
                    LabButton(name) {
                        title = name
                        html = sample
                    }
                }
                LabButton("Clear") { html = "" }
            }
            Box(
                Modifier.weight(1f).fillMaxWidth().clip(t.cardShape).background(Color(0xFF0E0E12))
                    .border(1.dp, t.textDim.copy(alpha = 0.25f), t.cardShape)
                    .padding(12.dp).verticalScroll(rememberScrollState()),
            ) {
                BasicTextField(
                    value = html,
                    onValueChange = { html = it },
                    textStyle = TextStyle(color = Color(0xFFE8ECF4), fontSize = 12.sp, fontFamily = FontFamily.Monospace, lineHeight = 18.sp),
                    cursorBrush = SolidColor(t.accent),
                    modifier = Modifier.fillMaxSize(),
                    decorationBox = { inner ->
                        if (html.isEmpty()) Text("Paste HTML / CSS / JS here…", color = Color(0xFF7B8194), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        inner()
                    },
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                LabButton("Cancel", onClick = onClose)
                LabButton("Save & Run", filled = true, onClick = ::commitSave)
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

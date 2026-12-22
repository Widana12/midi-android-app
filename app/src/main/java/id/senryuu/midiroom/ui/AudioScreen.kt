package id.senryuu.midiroom.ui

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

private const val AUDIO_URL = "https://midi.senryuu.my.id/audio-to-midi"
private const val SITE_HOST = "midi.senryuu.my.id"

class AudioWebState {
    var webView: WebView? = null
    var progress by mutableStateOf(0)
    var failed by mutableStateOf(false)
    var fileCallback by mutableStateOf<ValueCallback<Array<Uri>>?>(null)
    var launchFilePicker: (() -> Unit)? = null
    var onSaved: ((String, String) -> Unit)? = null
    var onOpenInConverter: ((String, String) -> Unit)? = null
    var onOpenSheets: (() -> Unit)? = null
}

private class MidiBridge(private val state: AudioWebState) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun saveMidi(base64: String, name: String) {
        val handler = state.onSaved ?: return
        main.post { handler(base64, name) }
    }

    @JavascriptInterface
    fun openInConverter(base64: String, name: String) {
        val handler = state.onOpenInConverter ?: return
        main.post { handler(base64, name) }
    }

    @JavascriptInterface
    fun openSheets() {
        val handler = state.onOpenSheets ?: return
        main.post { handler() }
    }
}

// Lets the site's blob downloads (.mid) reach Android and hands the Audio -> MIDI
// result straight to the native converter when the site navigates to /converter.
// Also keeps the page pinned to the top: the site's smooth scroll lets Chromium's
// restored scroll position animate back down after load.
private const val INJECT_JS = """
(function(){
  if (window.__midiHook) return;
  window.__midiHook = true;
  try {
    document.documentElement.style.setProperty('scroll-behavior', 'auto', 'important');
    if (history.scrollRestoration) history.scrollRestoration = 'manual';
    var touched = false;
    var until = Date.now() + 6000;
    var unlock = function(){ touched = true; };
    ['touchstart', 'touchmove', 'pointerdown', 'wheel', 'keydown'].forEach(function(n){
      window.addEventListener(n, unlock, { passive: true });
    });
    var snap = function(){
      if (touched || Date.now() > until) return;
      if (window.scrollY || document.documentElement.scrollTop || document.body.scrollTop) {
        window.scrollTo(0, 0);
        document.documentElement.scrollTop = 0;
        document.body.scrollTop = 0;
      }
    };
    window.addEventListener('scroll', snap, { passive: true });
    snap();
    var pin = setInterval(function(){
      if (touched || Date.now() > until) { clearInterval(pin); return; }
      snap();
    }, 100);
  } catch(e){}
  var blobs = {};
  var origCreate = URL.createObjectURL.bind(URL);
  URL.createObjectURL = function(obj){
    var u = origCreate(obj);
    try { if (obj && obj instanceof Blob) blobs[u] = obj; } catch(e){}
    return u;
  };
  function bridge(){
    return (window.AndroidMidi && typeof window.AndroidMidi.saveMidi === 'function') ? window.AndroidMidi : null;
  }
  function send(anchor, blob){
    var b = bridge();
    if (!b) return false;
    var name = anchor.getAttribute('download') || 'sheet.mid';
    var openNext = !!window.__midiOpenNext;
    window.__midiOpenNext = false;
    var reader = new FileReader();
    reader.onload = function(){
      try {
        var res = String(reader.result || '');
        var comma = res.indexOf(',');
        if (comma < 0) return;
        var b64 = res.slice(comma + 1);
        if (openNext && typeof b.openInConverter === 'function') b.openInConverter(b64, name);
        else b.saveMidi(b64, name);
      } catch(e){}
    };
    reader.readAsDataURL(blob);
    return true;
  }
  var origClick = HTMLAnchorElement.prototype.click;
  HTMLAnchorElement.prototype.click = function(){
    try {
      var blob = blobs[this.href || ''];
      if (blob && bridge() && send(this, blob)) return;
    } catch(e){}
    return origClick.apply(this, arguments);
  };
  document.addEventListener('click', function(ev){
    try {
      var t = ev.target;
      var a = t && t.closest ? t.closest('a') : null;
      if (!a) return;
      var blob = blobs[a.href || ''];
      if (blob && bridge() && send(a, blob)) {
        ev.preventDefault();
        ev.stopPropagation();
      }
    } catch(e){}
  }, true);
  document.addEventListener('click', function(ev){
    try {
      var t = ev.target;
      var btn = t && t.closest ? t.closest('.audio-result .converter-sheet-actions button') : null;
      if (!btn || btn.classList.contains('btn-dark') || !bridge()) return;
      var actions = btn.closest('.converter-sheet-actions');
      var dl = actions ? actions.querySelector('button.btn-dark') : null;
      if (!dl) return;
      ev.preventDefault();
      ev.stopPropagation();
      window.__midiOpenNext = true;
      try { dl.click(); } catch(e){ window.__midiOpenNext = false; }
      window.__midiOpenNext = false;
    } catch(e){}
  }, true);
  document.addEventListener('click', function(ev){
    try {
      var t = ev.target;
      var a = t && t.closest ? t.closest('a[href]') : null;
      if (!a) return;
      var u;
      try { u = new URL(a.href, location.href); } catch(e){ return; }
      if (u.origin !== location.origin) return;
      var p = u.pathname.replace(/\/+$/, '') || '/';
      if (p === '/audio-to-midi') return;
      ev.preventDefault();
      ev.stopPropagation();
      if (p === '/converter') {
        var b = bridge();
        if (b && typeof b.openSheets === 'function') b.openSheets();
      }
    } catch(e){}
  }, true);
  var origPush = history.pushState.bind(history);
  history.pushState = function(state, title, url){
    try {
      var u = new URL(String(url == null ? '' : url), location.href);
      if (u.origin === location.origin) {
        var p = u.pathname.replace(/\/+$/, '') || '/';
        if (p !== '/audio-to-midi') return;
      }
    } catch(e){}
    return origPush(state, title, url);
  };
})();
"""

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AudioScreen(
    state: AudioWebState,
    onOpenInConverter: (base64: String, name: String) -> Unit,
    onSavedMidi: (base64: String, name: String) -> Unit,
    onOpenSheets: () -> Unit,
) {
    val context = LocalContext.current

    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val cb = state.fileCallback
        state.fileCallback = null
        cb?.onReceiveValue(if (uri != null) arrayOf(uri) else null)
    }
    SideEffect {
        state.launchFilePicker = { fileLauncher.launch("*/*") }
        state.onOpenInConverter = onOpenInConverter
        state.onSaved = onSavedMidi
        state.onOpenSheets = onOpenSheets
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(shape = RoundedCornerShape(14.dp), color = Ink, modifier = Modifier.size(42.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = Accent, modifier = Modifier.size(24.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Game tools", style = MaterialTheme.typography.labelMedium, color = Accent, fontWeight = FontWeight.SemiBold)
                Text(
                    "Audio to MIDI",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = Ink,
                )
            }
            Surface(
                shape = CircleShape,
                color = CardWhite,
                border = BorderStroke(1.dp, OutlineSoft),
                modifier = Modifier.size(40.dp).clip(CircleShape).clickable {
                    state.failed = false
                    state.progress = 0
                    state.webView?.loadUrl(AUDIO_URL)
                },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Reload", tint = Ink, modifier = Modifier.size(20.dp))
                }
            }
        }
        Text(
            "Record or pick an audio clip — the site's converter runs inside the app and the MIDI result opens in the Game Sheet Converter.",
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(8.dp))

        Box(Modifier.fillMaxWidth().weight(1f)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val existing = state.webView
                    if (existing != null) {
                        (existing.parent as? ViewGroup)?.removeView(existing)
                        existing
                    } else {
                        val web = WebView(ctx)
                        web.layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        web.setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        web.settings.javaScriptEnabled = true
                        web.settings.domStorageEnabled = true
                        web.settings.allowFileAccess = false
                        web.settings.allowContentAccess = false
                        web.settings.javaScriptCanOpenWindowsAutomatically = false
                        web.addJavascriptInterface(MidiBridge(state), "AndroidMidi")
                        web.webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val uri = request?.url ?: return false
                                if (uri.host != SITE_HOST) {
                                    openLink(ctx, uri.toString())
                                    return true
                                }
                                val path = (uri.path ?: "/").trimEnd('/').ifEmpty { "/" }
                                if (path == "/audio-to-midi") return false
                                if (path == "/converter") state.onOpenSheets?.invoke()
                                return true
                            }

                            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                state.failed = false
                                super.onPageStarted(view, url, favicon)
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                state.progress = 100
                                view?.evaluateJavascript(INJECT_JS, null)
                            }

                            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                                super.onReceivedError(view, request, error)
                                if (request?.isForMainFrame == true) state.failed = true
                            }
                        }
                        web.webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                state.progress = newProgress
                            }

                            override fun onShowFileChooser(
                                webView: WebView?,
                                filePathCallback: ValueCallback<Array<Uri>>?,
                                fileChooserParams: FileChooserParams?,
                            ): Boolean {
                                state.fileCallback?.onReceiveValue(null)
                                state.fileCallback = filePathCallback
                                val launch = state.launchFilePicker
                                if (launch == null) {
                                    state.fileCallback = null
                                    filePathCallback?.onReceiveValue(null)
                                    return false
                                }
                                launch()
                                return true
                            }
                        }
                        state.webView = web
                        web.loadUrl(AUDIO_URL)
                        web
                    }
                },
            )

            if (state.progress in 1..99 && !state.failed) {
                LinearProgressIndicator(
                    progress = { state.progress / 100f },
                    modifier = Modifier.fillMaxWidth().height(3.dp).align(Alignment.TopCenter),
                    color = Accent,
                    trackColor = TagBg,
                )
            }

            if (state.failed) {
                Surface(color = Cream, modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(28.dp),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier.size(64.dp).clip(CircleShape).background(AccentSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = Accent, modifier = Modifier.size(30.dp))
                        }
                        Spacer(Modifier.height(14.dp))
                        Text("Couldn't load the audio converter", style = MaterialTheme.typography.titleMedium, color = Ink, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Check your connection and try again.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Muted,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = {
                                state.failed = false
                                state.progress = 0
                                state.webView?.loadUrl(AUDIO_URL)
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Cream),
                        ) {
                            Text("Retry")
                        }
                    }
                }
            }
        }
    }
}

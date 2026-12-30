package com.garfield.swingsync

import android.annotation.SuppressLint
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.appcompat.app.AppCompatActivity
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewClientCompat
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Side-by-side synced playback. Reuses the Swing Sync web player (assets/player.html)
 * inside a WebView. The two clips are served from the app's private storage, and the
 * starting alignment comes from the phones' synced clocks (meta.json).
 */
class PlayerActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_SESSION = "session"
    }

    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val name = intent.getStringExtra(EXTRA_SESSION) ?: run { finish(); return }
        val dir = File(Sessions.root(this), name)
        val meta = Sessions.readMeta(dir)

        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .addPathHandler("/sessions/", WebViewAssetLoader.InternalStoragePathHandler(this, Sessions.root(this)))
            .build()

        web = WebView(this)
        web.setBackgroundColor(Color.BLACK)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.mediaPlaybackRequiresUserGesture = false
        web.settings.allowFileAccess = false
        web.addJavascriptInterface(Bridge(dir, this), "SwingSyncApp")
        web.webViewClient = object : WebViewClientCompat() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                loader.shouldInterceptRequest(request.url)
        }

        // Launch monitor swings open on a numbers-only results screen, measured from the face-on clip alone.
        val results = meta.optString("mode", "") == Sessions.LAUNCH
        val hasA = File(dir, "a.mp4").exists()
        val hasB = !results && File(dir, "b.mp4").exists()
        val q = StringBuilder("app=1")
        if (hasA) q.append("&a=").append(Uri.encode("/sessions/$name/a.mp4"))
        if (hasB) q.append("&b=").append(Uri.encode("/sessions/$name/b.mp4"))

        // Line the clips up using the clock-synced start times.
        // A moment that happened at main-clock time T is at (T - aStart) in clip A and (T - bStart) in clip B.
        if (hasA && hasB && meta.has("aStart") && meta.has("bStart")) {
            val d = (meta.getLong("bStart") - meta.getLong("aStart")) / 1e9
            val ia = maxOf(0.0, d)
            val ib = ia - d
            q.append("&ia=").append(String.format(Locale.US, "%.4f", ia))
            q.append("&ib=").append(String.format(Locale.US, "%.4f", ib))
        }

        meta.optString("mode", "").takeIf { it.isNotEmpty() }?.let { q.append("&mode=").append(Uri.encode(it)) }
        meta.optString("club", "").takeIf { it.isNotEmpty() && it != Sessions.DRILL }?.let { q.append("&club=").append(Uri.encode(it)) }
        if (meta.has("loft")) q.append("&loft=").append(meta.optDouble("loft"))
        if (hasA && meta.has("fpsA")) q.append("&fa=").append(meta.optInt("fpsA"))
        if (results) q.append("&view=results")
        if (hasA && meta.optBoolean("highSpeedA", false)) q.append("&na=1")
        if (hasB && meta.has("fpsB")) q.append("&fb=").append(meta.optInt("fpsB"))

        setContentView(web)
        web.loadUrl("https://appassets.androidplatform.net/assets/player.html?$q")
    }

    /** Lets the player save and reload this swing's measurements (stored in meta.json as "result"). */
    class Bridge(private val dir: File, private val act: PlayerActivity) {
        private val ctx: android.content.Context = act.applicationContext

        /** "Next shot" on the results screen: back to the camera. */
        @JavascriptInterface
        fun close() { act.runOnUiThread { act.finish() } }

        @JavascriptInterface
        fun getBag(): String {
            val id = Sessions.readMeta(dir).optString("profile", "")
            val p = Bag.profile(ctx, id.ifEmpty { null }) ?: Bag.active(ctx)
            return Bag.toJson(p.clubs)
        }

        @JavascriptInterface
        fun saveResult(json: String) {
            try {
                val o = JSONObject(json)
                Sessions.writeMeta(dir) { it.put("result", o) }
            } catch (_: Exception) {
            }
        }

        @JavascriptInterface
        fun loadResult(): String = Sessions.readMeta(dir).optJSONObject("result")?.toString() ?: ""
    }

    override fun onDestroy() {
        if (::web.isInitialized) web.destroy()
        super.onDestroy()
    }
}

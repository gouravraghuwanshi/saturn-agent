package io.github.pimobile.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import java.io.File

/**
 * Small previews for the Artifacts grid: web pages are drawn once by a hidden WebView, PDFs by their first page.
 * Saved in the cache (keyed by path and modification time), so each file is drawn only when it changes.
 */
object Thumbs {
    private const val W = 360; private const val H = 266   // the card's 1.35:1 box
    private val main = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<Pair<File, (Bitmap?) -> Unit>>()
    private var busy = false

    private fun cached(f: File): File {
        val dir = File(io.github.pimobile.ui.state.UiStore.app.cacheDir, "thumbs").apply { mkdirs() }
        return File(dir, Integer.toHexString((f.path + "@" + f.lastModified()).hashCode()) + ".jpg")
    }

    /** A saved preview, if there is one (call off the main thread). */
    fun saved(f: File): Bitmap? = cached(f).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }

    /** First page of a PDF (call off the main thread). */
    fun pdf(f: File): Bitmap? = saved(f) ?: runCatching {
        android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            android.graphics.pdf.PdfRenderer(fd).use { r ->
                r.openPage(0).use { p ->
                    val scale = W.toFloat() / p.width
                    val b = Bitmap.createBitmap(W, maxOf(1, (p.height * scale).toInt()), Bitmap.Config.ARGB_8888)
                    b.eraseColor(android.graphics.Color.WHITE)
                    p.render(b, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    save(f, b); b
                }
            }
        }
    }.getOrNull()

    private fun save(f: File, b: Bitmap) = runCatching { cached(f).outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 80, it) } }

    /** Draws a web page in a hidden WebView (one at a time), then calls [done] on the main thread. */
    fun html(root: ViewGroup, f: File, done: (Bitmap?) -> Unit) = main.post {
        queue.addLast(f to done); next(root)
    }

    private fun next(root: ViewGroup) {
        if (busy) return
        val (f, done) = queue.removeFirstOrNull() ?: return
        busy = true
        // A phone-sized page (in px), drawn off screen, then scaled down.
        val pw = root.width.takeIf { it > 0 } ?: 1080
        val ph = (pw / 1.35f).toInt()
        val wv = WebView(root.context)
        var taken = false
        fun capture() {
            if (taken) return; taken = true
            val b = runCatching {
                Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888).also { wv.draw(Canvas(it)) }
                    .let { full -> Bitmap.createScaledBitmap(full, W, H, true).also { if (it !== full) full.recycle() } }
            }.getOrNull()
            runCatching { root.removeView(wv); wv.destroy() }
            if (b != null) Thread { save(f, b) }.start()
            busy = false
            done(b)
            next(root)
        }
        wv.settings.javaScriptEnabled = true
        wv.settings.allowFileAccess = true
        wv.settings.loadWithOverviewMode = true
        wv.settings.useWideViewPort = true
        wv.setBackgroundColor(android.graphics.Color.WHITE)
        wv.translationX = -4f * pw // laid out and drawn, but never on screen
        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) { main.postDelayed({ capture() }, 900) } // fonts, first animation frame
        }
        root.addView(wv, FrameLayout.LayoutParams(pw, ph))
        wv.loadUrl(android.net.Uri.fromFile(f).toString())
        main.postDelayed({ capture() }, 8000) // a page that never finishes loading
    }
}

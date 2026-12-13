package com.voxen.browser

import android.Manifest
import android.app.Activity
import android.app.DownloadManager
import android.app.Dialog
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.text.InputType
import android.text.TextUtils
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.*
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream

private class Row(val icon: Int, val title: String, val sub: String?, val onClose: (() -> Unit)?, val onClick: () -> Unit) {
    /** Bila diisi, baris menampilkan logo asli situs (favicon) menggantikan ikon. */
    var host: String? = null
}

class MainActivity : Activity() {
    private val tabs = mutableListOf<WebView>()
    private val homeTabs = mutableSetOf<WebView>()
    private val urlOf = mutableMapOf<WebView, String>()
    private val pending = mutableMapOf<WebView, String>()
    private val thumbs = mutableMapOf<WebView, Bitmap>()
    private val trOrig = mutableMapOf<WebView, String>()
    private lateinit var cur: WebView
    private lateinit var box: FrameLayout
    private lateinit var url: EditText
    private lateinit var bar: ProgressBar
    private lateinit var tabBtn: TextView
    private lateinit var lock: ImageView
    private lateinit var reload: ImageView
    private lateinit var homeView: View
    private lateinit var topWrap: View
    private lateinit var bottomWrap: View
    private lateinit var fab: View
    private var homeCol: LinearLayout? = null
    private lateinit var prefs: SharedPreferences
    private var loading = false
    private var wvVer = 0
    private var fullUi = false
    private var trLang = "id"
    @Volatile private var lite = false
    @Volatile private var adblock = true
    @Volatile private var jsOn = true
    private var autoClear = false
    private var textPct = 100
    private var remoteDbg = false
    private val consoleMsgs = mutableListOf<String>()
    private var consoleTv: TextView? = null
    private var consoleSv: ScrollView? = null
    private val ui = Handler(Looper.getMainLooper())
    private val io = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val iconIo = java.util.concurrent.Executors.newFixedThreadPool(3)
    private val iconCache = java.util.concurrent.ConcurrentHashMap<String, Bitmap>()
    private val MED: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private var night = false
    // Warna hanya hitam / putih polos (transparansi untuk efek kaca, tanpa gradasi)
    private var cBg = 0; private var cGlass = 0; private var cText = 0
    private var cSub = 0; private var cAccent = 0; private var cLine = 0; private var cField = 0
    private var fileCb: ValueCallback<Array<Uri>>? = null
    private var pendingDl: (() -> Unit)? = null
    private var customView: View? = null
    private var customCb: WebChromeClient.CustomViewCallback? = null

    private val DESKTOP_UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    /** User-Agent ala Chrome biasa (tanpa penanda "wv") agar login akun (mis. Google) tidak ditolak di WebView. */
    private val baseUa: String by lazy {
        WebSettings.getDefaultUserAgent(this).replace("; wv", "").replace(Regex("Version/\\d+(\\.\\d+)? "), "")
    }

    private val adHosts = arrayOf("doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "adservice.google.com", "adnxs.com", "taboola.com", "outbrain.com", "popads.net", "propellerads.com",
        "adsterra.com", "exoclick.com", "mgid.com", "criteo.com", "pubmatic.com", "rubiconproject.com",
        "scorecardresearch.com", "amazon-adsystem.com", "moatads.com", "adsrvr.org", "smartadserver.com",
        "onclickads.net", "popcash.net", "juicyads.com")

    // ---------- helpers ----------
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun act(l: String, f: () -> Unit) = l to f
    private fun lp(w: Int, h: Int, wt: Float = 0f) = LinearLayout.LayoutParams(w, h, wt)

    /** Bentuk polos: warna solid / transparan, tanpa gradasi dan tanpa bayangan. */
    private fun rect(fill: Int, r: Int, stroke: Int = 0, sw: Int = 1) = GradientDrawable().apply {
        setColor(fill); cornerRadius = dp(r).toFloat(); if (stroke != 0) setStroke(dp(sw), stroke)
    }

    private fun ripple(v: View, borderless: Boolean = true) {
        val ta = obtainStyledAttributes(intArrayOf(
            if (borderless) android.R.attr.selectableItemBackgroundBorderless else android.R.attr.selectableItemBackground))
        v.background = ta.getDrawable(0); ta.recycle()
    }

    private fun icon(res: Int, color: Int, f: () -> Unit) = ImageView(this).apply {
        setImageResource(res); setColorFilter(color); scaleType = ImageView.ScaleType.CENTER
        ripple(this); setOnClickListener { f() }
    }

    /** ScrollView tanpa indikator scrollbar. */
    private fun sv(child: View, fill: Boolean = false) = ScrollView(this).apply {
        isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER
        isFillViewport = fill; addView(child)
    }

    private fun inp(h: String, lines: Int = 1, fixed: Boolean = false) = EditText(this).apply {
        hint = h; setTextColor(cText); setHintTextColor(cSub); background = rect(cField, 14)
        setPadding(dp(14), dp(11), dp(14), dp(11)); textSize = 14f
        isVerticalScrollBarEnabled = false
        if (fixed) typeface = Typeface.MONOSPACE
        minLines = lines
        if (lines == 1) setSingleLine() else gravity = Gravity.TOP
    }

    /** Tema kaca iOS, hanya hitam / putih polos. */
    private fun initTheme() {
        val mode = prefs.getInt("theme", 0)
        night = if (mode == 0) (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        else mode == 2
        if (night) {
            cBg = 0xFF000000.toInt(); cGlass = 0xE6000000.toInt(); cText = 0xFFFFFFFF.toInt()
            cSub = 0xFF9A9A9A.toInt(); cAccent = 0xFFFFFFFF.toInt(); cLine = 0x38FFFFFF; cField = 0x1FFFFFFF
        } else {
            cBg = 0xFFFFFFFF.toInt(); cGlass = 0xE6FFFFFF.toInt(); cText = 0xFF000000.toInt()
            cSub = 0xFF6B6B6B.toInt(); cAccent = 0xFF000000.toInt(); cLine = 0x24000000; cField = 0x0F000000
        }
    }

    private fun lightBars() = if (night) 0 else
        View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

    private fun immersiveFlags() = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE

    /** Atur bar sistem: hilang total saat layar penuh, normal (hitam/putih) bila tidak. */
    private fun applySystemUi() {
        window.decorView.systemUiVisibility = if (fullUi) immersiveFlags() else lightBars()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && customView == null) applySystemUi()
    }

    /** Tambah menu "Terjemahkan" di menu seleksi teks pada halaman web. */
    override fun onActionModeStarted(mode: ActionMode?) {
        super.onActionModeStarted(mode)
        try {
            val m = mode?.menu ?: return
            if (m.findItem(0x7001) == null) {
                m.add(0, 0x7001, 0, "Terjemahkan").setOnMenuItemClickListener {
                    translateSelection { mode.finish() }; true }
            }
        } catch (e: Exception) { }
    }

    // ---------- lifecycle ----------
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        prefs = getSharedPreferences("voxen", 0)
        adblock = prefs.getBoolean("adblock", true)
        // Android 7 ke bawah: mode hemat aktif otomatis agar halaman lebih lancar (bisa dimatikan di Pengaturan)
        lite = prefs.getBoolean("lite", Build.VERSION.SDK_INT <= Build.VERSION_CODES.N)
        jsOn = prefs.getBoolean("js", true)
        autoClear = prefs.getBoolean("autoClear", false)
        textPct = prefs.getInt("textPct", 100)
        remoteDbg = prefs.getBoolean("remoteDbg", false)
        trLang = prefs.getString("trLang", "id") ?: "id"
        WebView.setWebContentsDebuggingEnabled(remoteDbg)
        // Login akun tersimpan: cookie diterima dan disimpan permanen, jadi akun otomatis masuk
        CookieManager.getInstance().setAcceptCookie(true)
        initTheme()
        window.statusBarColor = cBg
        window.navigationBarColor = cBg
        window.setBackgroundDrawable(ColorDrawable(cBg))
        window.decorView.systemUiVisibility = lightBars()

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        lock = ImageView(this).apply { setImageResource(R.drawable.ic_search); setColorFilter(cSub) }
        url = EditText(this).apply {
            background = null; setTextColor(cText); setHintTextColor(cSub); hint = "Cari atau ketik alamat"
            setSingleLine(); textSize = 14f; setPadding(dp(8), 0, dp(4), 0)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO; setSelectAllOnFocus(true)
            setOnEditorActionListener { _, _, _ -> go(text.toString()); true }
            setOnFocusChangeListener { _, f -> if (f) { setText(fullUrl()); selectAll() } else refreshChrome() }
        }
        reload = icon(R.drawable.ic_refresh, cSub) {
            if (loading) cur.stopLoading() else if (cur !in homeTabs) cur.reload() }
        // Kolom alamat: kapsul kaca melayang tanpa latar penuh
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = rect(cGlass, 22, cLine); setPadding(dp(14), 0, dp(2), 0)
            addView(lock, lp(dp(16), dp(16))); addView(url, lp(0, -1, 1f)); addView(reload, lp(dp(40), dp(40)))
        }
        topWrap = FrameLayout(this).apply {
            setPadding(dp(12), dp(8), dp(12), dp(6))
            addView(pill, FrameLayout.LayoutParams(-1, dp(44)))
        }
        root.addView(topWrap, lp(-1, -2))

        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; progressTintList = ColorStateList.valueOf(cAccent)
            progressBackgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT); visibility = View.INVISIBLE
        }
        root.addView(bar, lp(-1, dp(2)))

        box = FrameLayout(this)
        root.addView(box, lp(-1, 0, 1f))

        tabBtn = TextView(this).apply {
            textSize = 11f; typeface = MED; setTextColor(cText); gravity = Gravity.CENTER
            background = rect(0, 6, cText, 2)
        }
        val tabWrap = FrameLayout(this).apply {
            ripple(this); setOnClickListener { tabsDialog() }
            addView(tabBtn, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
        }
        // Bilah bawah: kapsul kaca melayang ala iOS
        val capsule = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; background = rect(cGlass, 30, cLine)
            addView(icon(R.drawable.ic_back, cText) { if (canBackNav()) back() }, lp(0, -1, 1f))
            addView(icon(R.drawable.ic_forward, cText) {
                if (cur.canGoForward()) { homeTabs.remove(cur); homeView.visibility = View.GONE; cur.goForward() } }, lp(0, -1, 1f))
            addView(icon(R.drawable.ic_home, cText) { showHome() }, lp(0, -1, 1f))
            addView(tabWrap, lp(0, -1, 1f))
            addView(icon(R.drawable.ic_more, cText) { menu() }, lp(0, -1, 1f))
        }
        bottomWrap = FrameLayout(this).apply {
            setPadding(dp(14), dp(6), dp(14), dp(8))
            addView(capsule, FrameLayout.LayoutParams(-1, dp(54)))
        }
        root.addView(bottomWrap, lp(-1, -2))

        // Tombol kaca kecil saat layar penuh: ketuk = menu, tahan = keluar layar penuh
        fab = ImageView(this).apply {
            setImageResource(R.drawable.ic_more); setColorFilter(cText); scaleType = ImageView.ScaleType.CENTER
            background = rect(cGlass, 23, cLine); visibility = View.GONE
            setOnClickListener { menu() }
            setOnLongClickListener { setFullscreen(false); true }
        }
        val frame = FrameLayout(this).apply {
            addView(root, FrameLayout.LayoutParams(-1, -1))
            addView(fab, FrameLayout.LayoutParams(dp(46), dp(46), Gravity.BOTTOM or Gravity.END).apply {
                setMargins(0, 0, dp(16), dp(28)) })
        }

        homeView = buildHome()
        setContentView(frame)

        wvVer = Regex("Chrome/(\\d+)").find(WebSettings.getDefaultUserAgent(this))?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val d = intent?.data?.toString()
        val ses = JSONArray(prefs.getString("session", "[]"))
        if (ses.length() == 0) newTab(d)
        else {
            for (i in 0 until ses.length()) {
                val u = ses.getString(i); val wv = createTab()
                if (u.isEmpty()) homeTabs.add(wv) else pending[wv] = u
            }
            show(tabs[prefs.getInt("sel", 0).coerceIn(0, tabs.size - 1)])
            if (d != null) newTab(d)
        }
        if (wvVer in 1..99 && prefs.getInt("wvwarn", 0) != wvVer) {
            prefs.edit().putInt("wvwarn", wvVer).apply(); window.decorView.post { webviewDialog() }
        }
        // Ekstensi yang dipasang dari sumbernya diperiksa & diperbarui otomatis
        window.decorView.postDelayed({ autoUpdateExts() }, 3000)
    }

    /** Layar penuh: semua UI (kolom alamat, bilah bawah, bar sistem) disembunyikan. */
    private fun setFullscreen(on: Boolean) {
        fullUi = on
        topWrap.visibility = if (on) View.GONE else View.VISIBLE
        bottomWrap.visibility = if (on) View.GONE else View.VISIBLE
        fab.visibility = if (on) View.VISIBLE else View.GONE
        applySystemUi()
        if (on) toast("Layar penuh. Ketuk ⋯ untuk menu, tahan ⋯ untuk keluar")
    }

    private fun webviewDialog() {
        var d: Dialog? = null
        val msg = TextView(this).apply {
            text = "Mesin web di HP ini: Chrome $wvVer.\n\n" + (if (wvVer in 1..99)
                "Versi ini lama sehingga browsing terasa berat dan tampilan web kurang baik. Update \"Android System WebView\" dan \"Chrome\" di Play Store agar jauh lebih cepat."
                else "Versi sudah cukup baru.")
            textSize = 14f; setTextColor(cText); setPadding(dp(20), dp(4), dp(20), dp(12))
        }
        d = sheet("Mesin web", msg, listOf(act("Update WebView") { d?.dismiss(); openStore("com.google.android.webview") },
            act("Update Chrome") { d?.dismiss(); openStore("com.android.chrome") }, act("Tutup") { d?.dismiss() }))
    }

    private fun openStore(pkg: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))) }
        catch (e: Exception) { openUrl("https://play.google.com/store/apps/details?id=$pkg") }
    }

    override fun onNewIntent(i: Intent?) { super.onNewIntent(i); i?.data?.let { newTab(it.toString()) } }

    private fun saveSession() {
        if (tabs.isEmpty()) return
        val a = JSONArray()
        tabs.forEach { a.put(if (it in homeTabs) "" else (urlOf[it] ?: pending[it] ?: "")) }
        prefs.edit().putString("session", a.toString()).putInt("sel", tabs.indexOf(cur)).apply()
    }

    override fun onPause() {
        super.onPause(); snap(cur); tabs.forEach { it.onPause() }; saveSession()
        CookieManager.getInstance().flush()   // simpan login akun ke penyimpanan
    }
    override fun onResume() { super.onResume(); cur.onResume() }
    override fun onDestroy() {
        // Hapus otomatis: cache dan riwayat dibersihkan saat browser ditutup (login akun TETAP tersimpan)
        if (autoClear && isFinishing) { clearBrowsingData(); prefs.edit().remove("session").apply() }
        CookieManager.getInstance().flush()
        tabs.forEach { it.destroy() }; super.onDestroy()
    }

    override fun onBackPressed() { if (customView != null) hideCustom() else back() }

    // ---------- navigation ----------
    private fun canBackNav() = (cur in homeTabs && cur.url != null) || cur.canGoBack()

    private fun back() {
        if (cur in homeTabs && cur.url != null) { homeTabs.remove(cur); homeView.visibility = View.GONE; refreshChrome(); return }
        if (cur.canGoBack()) { cur.goBack(); return }
        if (tabs.size > 1) closeTab(tabs.indexOf(cur)) else finish()
    }

    private fun showHome() {
        homeTabs.add(cur); homeView.visibility = View.VISIBLE; url.clearFocus(); refreshChrome()
    }

    private fun openUrl(u: String) {
        homeTabs.remove(cur); pending.remove(cur); homeView.visibility = View.GONE
        urlOf[cur] = u; cur.loadUrl(u)
    }

    private fun go(t: String) {
        val q = t.trim(); if (q.isEmpty()) return
        val target = when {
            q.startsWith("http://") || q.startsWith("https://") -> q
            q.contains(".") && !q.contains(" ") -> "https://$q"
            else -> "https://www.google.com/search?q=" + Uri.encode(q)
        }
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(url.windowToken, 0)
        openUrl(target); url.clearFocus()
    }

    private fun fullUrl() = if (cur in homeTabs) "" else (urlOf[cur] ?: pending[cur] ?: "")

    private fun refreshChrome() {
        val u = fullUrl()
        if (!url.hasFocus()) url.setText(u.removePrefix("https://").removePrefix("http://").removePrefix("www.").trimEnd('/'))
        lock.setImageResource(if (u.startsWith("https")) R.drawable.ic_lock else R.drawable.ic_search)
        reload.setImageResource(if (loading) R.drawable.ic_close else R.drawable.ic_refresh)
        tabBtn.text = tabs.size.toString()
    }

    // ---------- tabs ----------
    private fun createTab(): WebView { val wv = WebView(this); setup(wv); tabs.add(wv); return wv }

    private fun newTab(u: String?) {
        val wv = createTab(); if (u == null) homeTabs.add(wv)
        show(wv); if (u != null) openUrl(u)
    }

    private fun show(wv: WebView) {
        if (::cur.isInitialized && cur !== wv) snap(cur)
        (wv.parent as? ViewGroup)?.removeView(wv)
        box.removeAllViews()
        box.addView(wv, FrameLayout.LayoutParams(-1, -1)); cur = wv
        (homeView.parent as? ViewGroup)?.removeView(homeView)
        box.addView(homeView, FrameLayout.LayoutParams(-1, -1))
        homeView.visibility = if (wv in homeTabs) View.VISIBLE else View.GONE
        pending.remove(wv)?.let { urlOf[wv] = it; wv.loadUrl(it) }
        tabs.forEach { if (it === wv) it.onResume() else it.onPause() }
        loading = false; bar.visibility = View.INVISIBLE; url.clearFocus(); refreshChrome()
    }

    private fun closeTab(i: Int) {
        val w = tabs.removeAt(i)
        homeTabs.remove(w); urlOf.remove(w); pending.remove(w); thumbs.remove(w); trOrig.remove(w)
        box.removeView(w); w.destroy()
        if (tabs.isEmpty()) newTab(null)
        else if (w === cur) show(tabs[minOf(i, tabs.size - 1)])
        else refreshChrome()
    }

    /** Ambil cuplikan halaman web yang sedang tampil (untuk pratinjau di pemilih tab). */
    private fun snap(w: WebView) {
        try {
            if (w.parent == null || w in homeTabs || w.width <= 0 || w.height <= 0) return
            val sc = 0.35f
            val b = Bitmap.createBitmap((w.width * sc).toInt().coerceAtLeast(1),
                (w.height * sc).toInt().coerceAtLeast(1), Bitmap.Config.RGB_565)
            val c = Canvas(b); c.drawColor(Color.WHITE); c.scale(sc, sc); w.draw(c)
            thumbs[w] = b
        } catch (e: Throwable) { }
    }

    // ---------- webview ----------
    private fun setup(wv: WebView) {
        wv.settings.apply {
            javaScriptEnabled = jsOn; domStorageEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            useWideViewPort = true; loadWithOverviewMode = true
            setSupportZoom(true); builtInZoomControls = true; displayZoomControls = false
            mediaPlaybackRequiresUserGesture = false; allowFileAccess = false
            blockNetworkImage = lite
            textZoom = textPct
            userAgentString = baseUa
        }
        wv.overScrollMode = View.OVER_SCROLL_NEVER
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
        wv.webViewClient = object : WebViewClient() {
            override fun onPageStarted(v: WebView, u: String, f: Bitmap?) {
                urlOf[v] = u; if (v === cur) { loading = true; refreshChrome() }
            }
            override fun onPageFinished(v: WebView, u: String) {
                urlOf[v] = u; if (v === cur) { loading = false; refreshChrome() }
                if (u.startsWith("http") && v !in homeTabs) { val t = v.title ?: u; io.execute { push("history", t, u) } }
                if (v !in homeTabs) injectExtensions(v, u)
                if (v === cur) v.postDelayed({ snap(v) }, 600)
                CookieManager.getInstance().flush()
            }
            override fun doUpdateVisitedHistory(v: WebView, u: String, r: Boolean) {
                urlOf[v] = u; if (v === cur) refreshChrome()
            }
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val s = r.url.toString()
                // Buka file .user.js langsung menawarkan pemasangan ekstensi
                if (s.startsWith("http") && s.substringBefore('?').endsWith(".user.js")) { installFromUrl(s); return true }
                if (s.startsWith("http") || s.startsWith("about:") || s.startsWith("data:")) return false
                try { startActivity(Intent(Intent.ACTION_VIEW, r.url)) } catch (e: Exception) {}
                return true
            }
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? {
                if (adblock) {
                    val h = r.url.host ?: return null
                    for (x in adHosts) if (h == x || h.endsWith(".$x"))
                        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }
                return null
            }
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(v: WebView, p: Int) {
                if (v !== cur) return
                bar.progress = p; bar.visibility = if (p in 1..99) View.VISIBLE else View.INVISIBLE
                val l = p < 100; if (l != loading) { loading = l; refreshChrome() }
            }
            override fun onShowFileChooser(w: WebView, cb: ValueCallback<Array<Uri>>, p: WebChromeClient.FileChooserParams): Boolean {
                fileCb?.onReceiveValue(null); fileCb = cb
                return try { startActivityForResult(p.createIntent(), 77); true }
                catch (e: Exception) { fileCb = null; false }
            }
            override fun onShowCustomView(v: View, cb: WebChromeClient.CustomViewCallback) { showCustom(v, cb) }
            override fun onHideCustomView() { hideCustom() }
            override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                val src = m.sourceId()?.substringAfterLast('/') ?: ""
                addConsole(m.messageLevel().name, m.message() + "  ($src:${m.lineNumber()})")
                return false
            }
        }
        wv.setDownloadListener { u, ua, cd, mime, _ -> download(u, ua, cd, mime) }
    }

    private fun showCustom(v: View, cb: WebChromeClient.CustomViewCallback) {
        if (customView != null) { cb.onCustomViewHidden(); return }
        customView = v; customCb = cb; v.setBackgroundColor(Color.BLACK)
        (window.decorView as ViewGroup).addView(v, FrameLayout.LayoutParams(-1, -1))
        window.decorView.systemUiVisibility = immersiveFlags()
    }

    private fun hideCustom() {
        val v = customView ?: return
        (v.parent as? ViewGroup)?.removeView(v); customView = null
        customCb?.onCustomViewHidden(); customCb = null
        applySystemUi()
    }

    override fun onActivityResult(rq: Int, rs: Int, d: Intent?) {
        when (rq) {
            77 -> { fileCb?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(rs, d)); fileCb = null }
            78 -> if (rs == RESULT_OK) d?.data?.let { readExtUri(it) }
            else -> super.onActivityResult(rq, rs, d)
        }
    }

    // ---------- downloads & storage ----------
    private fun download(u: String, ua: String, cd: String?, mime: String?) {
        if (Build.VERSION.SDK_INT < 29 &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            pendingDl = { download(u, ua, cd, mime) }
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 1); return
        }
        val name = URLUtil.guessFileName(u, cd, mime)
        try {
            val r = DownloadManager.Request(Uri.parse(u)).setTitle(name)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            if (mime != null) r.setMimeType(mime)
            r.addRequestHeader("User-Agent", ua)
            CookieManager.getInstance().getCookie(u)?.let { r.addRequestHeader("Cookie", it) }
            (getSystemService(DOWNLOAD_SERVICE) as DownloadManager).enqueue(r)
            push("downloads", name, u); toast("Mengunduh: $name")
        } catch (e: Exception) { toast("Gagal mengunduh") }
    }

    override fun onRequestPermissionsResult(rq: Int, p: Array<out String>, g: IntArray) {
        if (g.isNotEmpty() && g[0] == PackageManager.PERMISSION_GRANTED) pendingDl?.invoke()
        else toast("Izin penyimpanan ditolak")
        pendingDl = null
    }

    private fun push(key: String, title: String, u: String, max: Int = 200) {
        val old = JSONArray(prefs.getString(key, "[]"))
        val n = JSONArray().put(JSONObject().put("t", title).put("u", u))
        for (i in 0 until old.length()) {
            if (n.length() >= max) break
            val o = old.getJSONObject(i)
            if (key != "downloads" && o.getString("u") == u) continue
            n.put(o)
        }
        prefs.edit().putString(key, n.toString()).apply()
    }

    private fun removeAt(key: String, i: Int) {
        val a = JSONArray(prefs.getString(key, "[]")); a.remove(i)
        prefs.edit().putString(key, a.toString()).apply()
    }

    /** Hapus cache + riwayat. Login akun (cookie & data situs) TIDAK ikut dihapus. */
    private fun clearBrowsingData() {
        tabs.forEach { it.clearCache(true) }
        prefs.edit().remove("history").apply()
    }

    /** Keluar dari semua akun: hapus cookie dan data situs. */
    private fun clearLogins() {
        WebStorage.getInstance().deleteAllData()
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
    }

    // ---------- icons (logo asli situs / favicon) ----------
    private fun faviconUrl(host: String) = "https://www.google.com/s2/favicons?sz=128&domain=" + Uri.encode(host)

    private fun fetchBitmap(src: String): Bitmap? = try {
        val c = java.net.URL(src).openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 6000; c.readTimeout = 6000; c.instanceFollowRedirects = true
        c.inputStream.use { BitmapFactory.decodeStream(it) }
    } catch (e: Exception) { null }

    /** Ambil logo situs di background (cache memori + cache disk), lalu tampilkan di UI utama. */
    private fun loadIcon(host: String, onOk: (Bitmap) -> Unit) {
        iconCache[host]?.let { onOk(it); return }
        iconIo.execute {
            val f = java.io.File(cacheDir, "ico_" + host.hashCode() + ".png")
            val disk: Bitmap? = if (f.exists()) BitmapFactory.decodeFile(f.path) else null
            val got: Bitmap? = disk ?: fetchBitmap(faviconUrl(host))
                ?: fetchBitmap("https://icons.duckduckgo.com/ip3/$host.ico")
                ?: fetchBitmap("https://$host/favicon.ico")
            if (got != null) {
                if (disk == null) try {
                    java.io.FileOutputStream(f).use { got.compress(Bitmap.CompressFormat.PNG, 100, it) }
                } catch (e: Exception) { }
                iconCache[host] = got
                runOnUiThread { onOk(got) }
            }
        }
    }

    /** Ikon huruf hitam-putih (hanya untuk shortcut layar utama bila logo tidak bisa diambil). */
    private fun letterBitmap(s: String): Bitmap {
        val bmp = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        c.drawRoundRect(RectF(0f, 0f, 192f, 192f), 44f, 44f, p)
        p.color = Color.WHITE; p.textSize = 110f; p.textAlign = Paint.Align.CENTER; p.typeface = MED
        val baseY = 96f - (p.descent() + p.ascent()) / 2f
        c.drawText((s.firstOrNull() ?: 'V').uppercaseChar().toString(), 96f, baseY, p)
        return bmp
    }

    private fun addToHome() {
        val u = fullUrl()
        if (cur in homeTabs || !u.startsWith("http")) { toast("Buka situs dulu"); return }
        val host = Uri.parse(u).host ?: u
        val title = (cur.title?.takeIf { it.isNotBlank() } ?: host).take(40)
        iconIo.execute {
            val bmp = iconCache[host] ?: fetchBitmap(faviconUrl(host))?.also { iconCache[host] = it } ?: letterBitmap(title)
            runOnUiThread { pinShortcut(title, u, bmp) }
        }
    }

    private fun pinShortcut(title: String, u: String, bmp: Bitmap) {
        val open = Intent(Intent.ACTION_VIEW, Uri.parse(u)).setClass(this, MainActivity::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Android 8 ke atas: pin resmi ke layar utama
            val sm = getSystemService(ShortcutManager::class.java)
            if (sm == null || !sm.isRequestPinShortcutSupported) { toast("Launcher HP tidak mendukung"); return }
            val info = ShortcutInfo.Builder(this, "web_" + u.hashCode())
                .setShortLabel(title).setLongLabel(title)
                .setIcon(Icon.createWithBitmap(bmp)).setIntent(open).build()
            sm.requestPinShortcut(info, null)
            toast("Konfirmasi di layar untuk menambah")
        } else {
            // Android 7 ke bawah: broadcast shortcut klasik
            sendBroadcast(Intent("com.android.launcher.action.INSTALL_SHORTCUT")
                .putExtra(Intent.EXTRA_SHORTCUT_INTENT, open)
                .putExtra(Intent.EXTRA_SHORTCUT_NAME, title)
                .putExtra(Intent.EXTRA_SHORTCUT_ICON, bmp))
            toast("Ditambahkan ke layar utama")
        }
    }

    // ---------- UI: sheets & rows (kaca iOS) ----------
    private fun rowView(r: Row): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(20), dp(6), dp(8), dp(6)); minimumHeight = dp(52); ripple(this, false)
        val h = r.host
        if (h != null) {
            // Logo asli situs
            val logo = ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER; setPadding(dp(4), dp(4), dp(4), dp(4))
                setImageResource(R.drawable.ic_desktop); setColorFilter(0xFF888888.toInt())
                loadIcon(h) { b -> clearColorFilter(); setImageBitmap(b) }
            }
            addView(FrameLayout(context).apply {
                background = rect(Color.WHITE, 9, cLine)
                addView(logo, FrameLayout.LayoutParams(-1, -1))
            }, lp(dp(32), dp(32)).apply { rightMargin = dp(14) })
        } else if (r.icon != 0) addView(ImageView(context).apply { setImageResource(r.icon); setColorFilter(cText) },
            lp(dp(22), dp(22)).apply { rightMargin = dp(16) })
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(context).apply { text = r.title; textSize = 16f; setTextColor(cText)
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
            if (r.sub != null) addView(TextView(context).apply { text = r.sub; textSize = 12f; setTextColor(cSub)
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        }
        addView(col, lp(0, -2, 1f))
        if (r.onClose != null) addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_close); setColorFilter(cSub); scaleType = ImageView.ScaleType.CENTER
            ripple(this); setOnClickListener { r.onClose?.invoke() } }, lp(dp(40), dp(40)))
        setOnClickListener { r.onClick() }
    }

    private fun rowList(rows: List<Row>) = ListView(this).apply {
        divider = null; isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER
        adapter = object : ArrayAdapter<Row>(this@MainActivity, 0, rows) {
            override fun getView(p: Int, c: View?, g: ViewGroup): View = rowView(getItem(p)!!)
        }
    }

    private fun sheet(title: String?, body: View, actions: List<Pair<String, () -> Unit>> = emptyList(), h: Float = 0f): Dialog {
        val d = Dialog(this); d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val rr = dp(28).toFloat()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, dp(6))
            background = GradientDrawable().apply {
                setColor(cGlass); setStroke(dp(1), cLine)
                setCornerRadii(floatArrayOf(rr, rr, rr, rr, 0f, 0f, 0f, 0f)) }
        }
        col.addView(View(this).apply { background = rect(cLine, 3) },
            lp(dp(40), dp(5)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(10) })
        if (title != null) col.addView(TextView(this).apply {
            text = title; textSize = 18f; typeface = MED; setTextColor(cText)
            setPadding(dp(20), dp(2), dp(20), dp(8)) })
        col.addView(body, if (h > 0f) lp(-1, 0, 1f) else lp(-1, -2))
        if (actions.isNotEmpty()) col.addView(LinearLayout(this).apply {
            gravity = Gravity.END
            for ((l, f) in actions) addView(TextView(context).apply {
                text = l; setTextColor(cAccent); textSize = 15f; typeface = MED
                setPadding(dp(14), dp(12), dp(14), dp(12)); setOnClickListener { f() } })
        })
        d.setContentView(col)
        d.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT)); setGravity(Gravity.BOTTOM)
            setLayout(-1, if (h > 0f) (resources.displayMetrics.heightPixels * h).toInt() else -2)
            setWindowAnimations(android.R.style.Animation_InputMethod)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            setDimAmount(0.25f)
            // Efek kaca: latar halaman di belakang panel diburamkan (Android 12 ke atas)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                val a = attributes; a.blurBehindRadius = 30; attributes = a
            }
        }
        d.show(); return d
    }

    private fun confirm(title: String, msg: String, ok: String, f: () -> Unit) {
        var d: Dialog? = null
        d = sheet(title, TextView(this).apply {
            text = msg; textSize = 14f; setTextColor(cSub); setPadding(dp(20), dp(4), dp(20), dp(12)) },
            listOf(act("Batal") { d?.dismiss() }, act(ok) { d?.dismiss(); f() }))
    }

    private fun showList(title: String, key: String, ic: Int) {
        val arr = JSONArray(prefs.getString(key, "[]"))
        var d: Dialog? = null
        val body: View = if (arr.length() == 0) TextView(this).apply {
            text = "Belum ada data"; setTextColor(cSub); gravity = Gravity.CENTER; setPadding(0, dp(40), 0, dp(40)) }
        else rowList((0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Row(ic, o.getString("t"), o.getString("u"), { removeAt(key, i); d?.dismiss(); showList(title, key, ic) }, {
                d?.dismiss()
                if (key == "downloads") startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
                else openUrl(o.getString("u"))
            })
        })
        d = sheet(title, body, listOf(
            act("Hapus semua") { prefs.edit().remove(key).apply(); d?.dismiss() },
            act("Tutup") { d?.dismiss() }), 0.7f)
    }

    // ---------- tab modern: kartu kaca dengan pratinjau web ----------
    private fun tabsDialog() {
        if (::cur.isInitialized) snap(cur)
        val d = Dialog(this); d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(cBg) }
        root.addView(TextView(this).apply {
            text = "Tab (${tabs.size})"; textSize = 20f; typeface = MED; setTextColor(cText)
            setPadding(dp(20), dp(20), dp(20), dp(10)) }, lp(-1, -2))
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(6), 0, dp(6), dp(12)) }
        var curImg: ImageView? = null
        var i = 0
        while (i < tabs.size) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (j in 0..1) {
                val idx = i + j
                if (idx < tabs.size) {
                    val (card, img) = tabCard(idx, tabs[idx], d)
                    if (tabs[idx] === cur) curImg = img
                    row.addView(card, lp(0, -2, 1f).apply { setMargins(dp(6), dp(6), dp(6), dp(6)) })
                } else row.addView(View(this), lp(0, 1, 1f))
            }
            grid.addView(row, lp(-1, -2)); i += 2
        }
        root.addView(sv(grid), lp(-1, 0, 1f))
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; background = rect(cGlass, 30, cLine)
            fun btn(t: String, f: () -> Unit) = TextView(context).apply {
                text = t; textSize = 15f; typeface = MED; setTextColor(cText); gravity = Gravity.CENTER
                ripple(this, false); setOnClickListener { f() } }
            addView(btn("+ Tab baru") { d.dismiss(); newTab(null) }, lp(0, -1, 1f))
            addView(btn("Selesai") { d.dismiss() }, lp(0, -1, 1f))
        }, lp(-1, dp(54)).apply { setMargins(dp(14), dp(6), dp(14), dp(12)) })

        // Pratinjau tab aktif diperbarui terus selama pemilih tab terbuka
        val tick = object : Runnable {
            override fun run() {
                if (cur !in homeTabs) { snap(cur); thumbs[cur]?.let { curImg?.setImageBitmap(it) } }
                ui.postDelayed(this, 1500)
            }
        }
        d.setContentView(root)
        d.window?.apply { setBackgroundDrawable(ColorDrawable(cBg)); setLayout(-1, -1) }
        d.setOnDismissListener { ui.removeCallbacks(tick) }
        d.show()
        ui.postDelayed(tick, 1500)
    }

    private fun tabCard(i: Int, w: WebView, d: Dialog): Pair<View, ImageView?> {
        val isHome = w in homeTabs
        val u = if (isHome) "" else (urlOf[w] ?: pending[w] ?: "")
        val host = if (u.startsWith("http")) (Uri.parse(u).host ?: "") else ""
        val title = if (isHome) "Beranda" else (w.title?.takeIf { it.isNotBlank() } ?: host.ifEmpty { "Tab baru" })
        val active = w === cur
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rect(cField, 20, if (active) cText else cLine, if (active) 2 else 1)
            setOnClickListener { d.dismiss(); show(w) }
        }
        val fav = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER; setImageResource(R.drawable.ic_desktop); setColorFilter(cSub) }
        if (host.isNotEmpty()) loadIcon(host) { b -> fav.clearColorFilter(); fav.setImageBitmap(b) }
        card.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), 0, 0, 0)
            addView(fav, lp(dp(16), dp(16)))
            addView(TextView(context).apply {
                text = title; textSize = 12f; setTextColor(cText); maxLines = 1
                ellipsize = TextUtils.TruncateAt.END; setPadding(dp(8), 0, dp(4), 0) }, lp(0, -2, 1f))
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_close); setColorFilter(cSub); scaleType = ImageView.ScaleType.CENTER
                setOnClickListener { d.dismiss(); closeTab(i); tabsDialog() } }, lp(dp(36), dp(36)))
        }, lp(-1, dp(36)))

        val frame = FrameLayout(this).apply {
            setBackgroundColor(cBg)
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, o: Outline) { o.setRoundRect(0, 0, v.width, v.height, dp(14).toFloat()) } }
            clipToOutline = true
        }
        var img: ImageView? = null
        val bmp = thumbs[w]
        if (!isHome && bmp != null) {
            val fw = (resources.displayMetrics.widthPixels - dp(12)) / 2 - dp(24)
            val iv = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_XY; setImageBitmap(bmp) }
            frame.addView(iv, FrameLayout.LayoutParams(-1, (fw.toFloat() * bmp.height / bmp.width).toInt(), Gravity.TOP))
            img = iv
        } else {
            frame.addView(TextView(this).apply {
                text = if (isHome) "VOXEN" else "Belum dimuat"; textSize = 13f; typeface = MED
                setTextColor(cSub); gravity = Gravity.CENTER; letterSpacing = if (isHome) 0.2f else 0f },
                FrameLayout.LayoutParams(-1, -1))
        }
        card.addView(frame, lp(-1, dp(200)).apply { setMargins(dp(6), 0, dp(6), dp(6)) })
        return card to img
    }

    // ---------- menu utama (titik 3): tanpa indikator scrollbar ----------
    private fun menu() {
        var d: Dialog? = null
        val desk = cur.tag == true
        fun r(ic: Int, t: String, sub: String? = null, f: () -> Unit) = Row(ic, t, sub, null) { d?.dismiss(); f() }
        val items = listOf(
            r(R.drawable.ic_lock, "Akun", "Daftar akun · buka cepat, login tersimpan") { accountSheet() },
            r(R.drawable.ic_download, "Unduhan", "Lihat dan buka file yang diunduh") { showList("Unduhan", "downloads", R.drawable.ic_download) },
            r(R.drawable.ic_forward, "Terjemahkan", "Halaman, teks terpilih, atau ketik · ke ${langName(trLang)}") { translateSheet() },
            r(R.drawable.ic_image, "Layar penuh: ${if (fullUi) "aktif" else "mati"}", "Sembunyikan semua UI") { setFullscreen(!fullUi) },
            r(R.drawable.ic_add, "Tab baru") { newTab(null) },
            r(R.drawable.ic_star_border, "Tambah bookmark") {
                val u = urlOf[cur] ?: ""
                if (cur !in homeTabs && u.startsWith("http")) { push("bookmarks", cur.title ?: u, u); toast("Disimpan") } },
            r(R.drawable.ic_star, "Bookmark") { showList("Bookmark", "bookmarks", R.drawable.ic_star) },
            r(R.drawable.ic_history, "Riwayat") { showList("Riwayat", "history", R.drawable.ic_history) },
            r(R.drawable.ic_search, "Cari di halaman") { findSheet() },
            r(R.drawable.ic_add, "Tambah ke beranda Voxen", "Situs ini jadi ikon di halaman beranda") { addSiteFromCurrent() },
            r(R.drawable.ic_home, "Tambah ke layar utama", "Ikon situs muncul di layar HP") { addToHome() },
            r(R.drawable.ic_desktop, "Situs desktop: ${if (desk) "aktif" else "mati"}") {
                cur.tag = !desk; cur.settings.userAgentString = if (!desk) DESKTOP_UA else baseUa
                if (cur !in homeTabs) cur.reload() },
            r(R.drawable.ic_share, "Bagikan halaman") {
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, fullUrl()), "Bagikan")) },
            r(R.drawable.ic_extension, "Ekstensi", "Cari & unduh dari sumbernya, hapus manual") { extSheet() },
            r(R.drawable.ic_code, "DevTools", "Konsol, edit HTML, edit langsung, info") { devtoolsSheet() },
            r(R.drawable.ic_settings, "Pengaturan", "Tema, blokir iklan, hapus otomatis, dll") { settingsSheet() }
        )
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; items.forEach { addView(rowView(it)) } }
        d = sheet(null, sv(list), h = 0.7f)
    }

    // ---------- terjemah ----------
    private val trLangs = listOf("id" to "Indonesia", "en" to "Inggris", "ms" to "Melayu", "ja" to "Jepang",
        "ko" to "Korea", "zh-CN" to "Mandarin", "ar" to "Arab", "hi" to "Hindi", "es" to "Spanyol",
        "fr" to "Prancis", "de" to "Jerman", "pt" to "Portugis", "ru" to "Rusia", "nl" to "Belanda",
        "it" to "Italia", "tr" to "Turki", "th" to "Thai", "vi" to "Vietnam")

    private fun langName(c: String) = trLangs.firstOrNull { it.first == c }?.second ?: c

    /** Alamat versi terjemahan sebuah halaman (layanan Google Translate, halaman tetap utuh). */
    private fun gtUrl(u: String, tl: String): String? {
        val p = Uri.parse(u); val host = p.host ?: return null
        if (host.endsWith(".translate.goog")) return null
        val h = host.replace("-", "--").replace(".", "-") + ".translate.goog"
        val q = p.encodedQuery
        val tr = "_x_tr_sl=auto&_x_tr_tl=$tl&_x_tr_hl=$tl&_x_tr_pto=wapp"
        return "https://$h" + (p.encodedPath ?: "/") + "?" + (if (q.isNullOrEmpty()) "" else "$q&") + tr
    }

    /** Kembalikan alamat asli dari alamat terjemahan. */
    private fun gtOriginal(u: String): String? {
        val p = Uri.parse(u); val host = p.host ?: return null
        if (!host.endsWith(".translate.goog")) return null
        val orig = host.removeSuffix(".translate.goog").replace("--", "\u0000").replace("-", ".").replace("\u0000", "-")
        val q = (p.encodedQuery ?: "").split("&").filter { it.isNotEmpty() && !it.startsWith("_x_tr_") }.joinToString("&")
        return "https://$orig" + (p.encodedPath ?: "/") + (if (q.isEmpty()) "" else "?$q")
    }

    private fun translatePage() {
        val u = fullUrl()
        if (cur in homeTabs || !u.startsWith("https")) { toast("Buka situs https dulu"); return }
        val g = gtUrl(u, trLang)
        if (g == null) { toast("Halaman ini sudah diterjemahkan"); return }
        trOrig[cur] = u
        toast("Menerjemahkan ke ${langName(trLang)}...")
        openUrl(g)
    }

    private fun showOriginal() {
        val o = trOrig[cur] ?: gtOriginal(fullUrl())
        if (o == null) { toast("Halaman asli tidak ditemukan"); return }
        openUrl(o)
    }

    /** Terjemahkan teks (dipecah per bagian agar teks panjang tetap bisa). Hasil: (bahasa asal, terjemahan). */
    private fun translateText(text: String, tl: String): Pair<String, String>? {
        val chunks = mutableListOf<String>()
        var buf = StringBuilder()
        for (para in text.split("\n")) {
            if (para.length > 1500) {
                if (buf.isNotEmpty()) { chunks.add(buf.toString()); buf = StringBuilder() }
                para.chunked(1500).forEach { chunks.add(it) }
                continue
            }
            if (buf.isNotEmpty() && buf.length + para.length + 1 > 1500) { chunks.add(buf.toString()); buf = StringBuilder() }
            if (buf.isNotEmpty()) buf.append('\n')
            buf.append(para)
        }
        if (buf.isNotEmpty()) chunks.add(buf.toString())
        var lang = ""
        val out = StringBuilder()
        for ((idx, c) in chunks.withIndex()) {
            val t = fetchText("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=" +
                Uri.encode(tl) + "&dt=t&q=" + Uri.encode(c)) ?: return null
            try {
                val a = JSONArray(t); val segs = a.getJSONArray(0)
                for (i in 0 until segs.length()) {
                    if (segs.isNull(i)) continue
                    val sg = segs.getJSONArray(i)
                    if (!sg.isNull(0)) out.append(sg.getString(0))
                }
                if (lang.isEmpty() && !a.isNull(2)) lang = a.getString(2)
            } catch (e: Exception) { return null }
            if (idx < chunks.size - 1) out.append('\n')
        }
        return lang to out.toString().trim()
    }

    private fun translateSheet() {
        var d: Dialog? = null
        val onTr = cur !in homeTabs && (Uri.parse(fullUrl()).host?.endsWith(".translate.goog") == true)
        val rows = mutableListOf<Row>()
        rows.add(Row(R.drawable.ic_forward, "Terjemahkan halaman ini", "Ke ${langName(trLang)}, tampilan halaman tetap utuh", null) {
            d?.dismiss(); translatePage() })
        if (onTr) rows.add(Row(R.drawable.ic_back, "Tampilkan halaman asli", "Kembali ke bahasa asli", null) {
            d?.dismiss(); showOriginal() })
        rows.add(Row(R.drawable.ic_search, "Terjemahkan teks terpilih", "Tahan & pilih teks di halaman, lalu pilih Terjemahkan", null) {
            d?.dismiss(); translateSelection(null) })
        rows.add(Row(R.drawable.ic_code, "Terjemahkan teks", "Ketik atau tempel teks", null) {
            d?.dismiss(); textTranslateSheet("") })
        rows.add(Row(R.drawable.ic_contrast, "Bahasa tujuan: ${langName(trLang)}", "Ketuk untuk mengganti", null) {
            d?.dismiss(); langSheet { translateSheet() } })
        d = sheet("Terjemahkan", rowList(rows), listOf(act("Tutup") { d?.dismiss() }))
    }

    private fun langSheet(after: () -> Unit) {
        var d: Dialog? = null
        val rows = trLangs.map { (c, n) ->
            Row(0, (if (c == trLang) "✓ " else "") + n, c, null) {
                trLang = c; prefs.edit().putString("trLang", c).apply(); d?.dismiss(); after() }
        }
        d = sheet("Bahasa tujuan", rowList(rows), listOf(act("Tutup") { d?.dismiss() }), 0.7f)
    }

    /** Ambil teks terpilih di halaman lalu terjemahkan. */
    private fun translateSelection(onDone: (() -> Unit)?) {
        if (cur in homeTabs) { toast("Buka situs dulu"); return }
        cur.evaluateJavascript("(function(){try{return window.getSelection().toString()}catch(e){return ''}})()") { raw ->
            onDone?.invoke()
            val t = decodeJs(raw).trim()
            if (t.isEmpty()) toast("Pilih (tahan) teks di halaman dulu") else textTranslateSheet(t)
        }
    }

    private fun textTranslateSheet(initial: String) {
        var d: Dialog? = null
        val input = inp("Teks yang diterjemahkan", 3)
        input.setText(initial)
        val result = TextView(this).apply {
            setTextColor(cText); textSize = 15f; setTextIsSelectable(true); setPadding(dp(4), dp(4), dp(4), dp(4)) }
        val info = TextView(this).apply { textSize = 12f; setTextColor(cSub); setPadding(dp(4), dp(10), dp(4), dp(4)) }
        fun run() {
            val t = input.text.toString().trim()
            if (t.isEmpty()) { toast("Isi teks dulu"); return }
            val tl = trLang
            info.text = "Menerjemahkan..."; result.text = ""
            iconIo.execute {
                val r = translateText(t, tl)
                runOnUiThread {
                    if (r == null) info.text = "Gagal menerjemahkan. Cek internet."
                    else {
                        info.text = (if (r.first.isEmpty()) "Otomatis" else langName(r.first)) + " → " + langName(tl)
                        result.text = r.second
                    }
                }
            }
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(4), dp(20), dp(4))
            addView(input, lp(-1, -2)); addView(info, lp(-1, -2)); addView(sv(result), lp(-1, 0, 1f))
        }
        d = sheet("Terjemahkan teks", body, listOf(
            act("Terjemahkan") { run() },
            act("Bahasa") { langSheet { d?.dismiss(); textTranslateSheet(input.text.toString()) } },
            act("Salin") {
                val t = result.text.toString()
                if (t.isNotEmpty()) {
                    (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                        .setPrimaryClip(android.content.ClipData.newPlainText("terjemahan", t))
                    toast("Disalin")
                } },
            act("Tutup") { d?.dismiss() }), 0.8f)
        if (initial.isNotEmpty()) run()
    }

    // ---------- akun: daftar akun untuk buka cepat ----------
    private fun defaultAccounts() = listOf(
        "Google / Gmail" to "https://mail.google.com",
        "YouTube" to "https://www.youtube.com",
        "WhatsApp Web" to "https://web.whatsapp.com",
        "GitHub" to "https://github.com",
        "Claude AI" to "https://claude.ai")

    private fun loadAccounts(): MutableList<Pair<String, String>> {
        val raw = prefs.getString("accounts", null) ?: return defaultAccounts().toMutableList()
        val a = JSONArray(raw)
        return (0 until a.length()).map { val o = a.getJSONObject(it); o.getString("n") to o.getString("u") }.toMutableList()
    }

    private fun saveAccounts(l: List<Pair<String, String>>) {
        val a = JSONArray()
        l.forEach { a.put(JSONObject().put("n", it.first).put("u", it.second)) }
        prefs.edit().putString("accounts", a.toString()).apply()
    }

    /** Apakah ada sesi login tersimpan (cookie) untuk situs ini. */
    private fun hasSession(u: String): Boolean = try {
        !CookieManager.getInstance().getCookie(u).isNullOrEmpty()
    } catch (e: Exception) { false }

    /** Keluar dari satu situs: hapus cookie situs itu saja. */
    private fun logoutHost(u: String) {
        val cm = CookieManager.getInstance()
        val host = Uri.parse(u).host ?: return
        val bare = host.removePrefix("www.")
        for (base in listOf("https://$host", "https://$bare", "https://www.$bare")) {
            val c = cm.getCookie(base) ?: continue
            c.split(";").forEach { kv ->
                val n = kv.substringBefore('=').trim()
                if (n.isNotEmpty()) {
                    cm.setCookie(base, "$n=; Max-Age=0; Path=/")
                    cm.setCookie(base, "$n=; Max-Age=0; Path=/; Domain=.$bare")
                }
            }
        }
        cm.flush()
    }

    private fun accountSheet() {
        var d: Dialog? = null
        val list = loadAccounts()
        val rows = list.mapIndexed { i, a ->
            val h = Uri.parse(a.second).host ?: a.second
            Row(0, a.first, h + " · " + (if (hasSession(a.second)) "sesi aktif, otomatis masuk" else "belum masuk"),
                { confirm("Hapus akun?", "${a.first} dihapus dari daftar dan sesi login $h dikeluarkan.", "Hapus") {
                    logoutHost(a.second)
                    val x = loadAccounts(); if (i in x.indices) { x.removeAt(i); saveAccounts(x) }
                    d?.dismiss(); accountSheet() } },
                { d?.dismiss(); if (cur in homeTabs) openUrl(a.second) else newTab(a.second) }).also { it.host = h }
        }
        val body: View = if (rows.isEmpty()) TextView(this).apply {
            text = "Belum ada akun. Buka situs yang sudah Anda masuki, lalu ketuk Tambah."
            setTextColor(cSub); gravity = Gravity.CENTER; setPadding(dp(20), dp(40), dp(20), dp(40)) }
        else rowList(rows)
        d = sheet("Akun", body, listOf(
            act("Unduhan") { d?.dismiss(); showList("Unduhan", "downloads", R.drawable.ic_download) },
            act("Tambah") { d?.dismiss(); accountEditor() },
            act("Tutup") { d?.dismiss() }), 0.7f)
    }

    private fun accountEditor() {
        var d: Dialog? = null
        val u = fullUrl()
        val pre = if (u.startsWith("http")) Uri.parse(u).let { it.scheme + "://" + it.host } else ""
        val nameF = inp("Nama akun, mis. Gmail pribadi")
        val urlF = inp("Alamat situs, mis. mail.google.com").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            if (pre.isNotEmpty()) setText(pre) }
        if (pre.isNotEmpty()) nameF.setText((cur.title?.takeIf { it.isNotBlank() } ?: Uri.parse(pre).host ?: "").take(30))
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(4), dp(20), dp(8))
            addView(nameF, lp(-1, -2)); addView(urlF, lp(-1, -2).apply { topMargin = dp(8) })
            addView(TextView(context).apply {
                text = "Masuk sekali di situsnya, lalu login tersimpan otomatis dan bisa dibuka cepat dari daftar ini."
                textSize = 12f; setTextColor(cSub); setPadding(dp(4), dp(8), 0, 0) }, lp(-1, -2))
        }
        d = sheet("Tambah akun", body, listOf(
            act("Batal") { d?.dismiss(); accountSheet() },
            act("Simpan") {
                val nu = normUrl(urlF.text.toString())
                if (nu == null) { toast("Alamat situs tidak valid"); return@act }
                val p = Uri.parse(nu); val origin = p.scheme + "://" + p.host
                val n = nameF.text.toString().trim().ifEmpty { p.host ?: origin }
                val x = loadAccounts()
                if (x.any { Uri.parse(it.second).host == p.host }) { toast("Akun situs ini sudah ada"); return@act }
                x.add(n to origin); saveAccounts(x); d?.dismiss(); accountSheet()
            }))
    }

    // ---------- pengaturan ----------
    private fun settingsSheet() {
        var d: Dialog? = null
        fun on(b: Boolean) = if (b) "aktif" else "mati"
        fun r(ic: Int, t: String, sub: String? = null, reopen: Boolean = true, f: () -> Unit) =
            Row(ic, t, sub, null) { d?.dismiss(); f(); if (reopen) settingsSheet() }
        val themeName = arrayOf("Otomatis", "Putih", "Hitam")[prefs.getInt("theme", 0)]
        val items = listOf(
            r(R.drawable.ic_contrast, "Tema: $themeName", "Otomatis, putih polos, atau hitam polos", false) {
                prefs.edit().putInt("theme", (prefs.getInt("theme", 0) + 1) % 3).apply()
                saveSession(); recreate() },
            r(R.drawable.ic_search, "Ukuran teks: $textPct%", "Ubah ukuran tulisan halaman web") {
                val steps = intArrayOf(100, 125, 150, 200)
                textPct = steps[(steps.indexOf(textPct) + 1) % steps.size]
                prefs.edit().putInt("textPct", textPct).apply()
                tabs.forEach { it.settings.textZoom = textPct } },
            r(R.drawable.ic_shield, "Blokir iklan: ${on(adblock)}", "Memblokir iklan dan pelacak umum") {
                adblock = !adblock; prefs.edit().putBoolean("adblock", adblock).apply()
                if (cur !in homeTabs) cur.reload() },
            r(R.drawable.ic_image, "Mode hemat (tanpa gambar): ${on(lite)}",
                "Lebih lancar di Android 7 ke bawah") {
                lite = !lite; prefs.edit().putBoolean("lite", lite).apply()
                tabs.forEach { it.settings.blockNetworkImage = lite }
                if (cur !in homeTabs) cur.reload() },
            r(R.drawable.ic_lock, "JavaScript: ${on(jsOn)}", "Matikan untuk memuat halaman lebih ringan") {
                jsOn = !jsOn; prefs.edit().putBoolean("js", jsOn).apply()
                tabs.forEach { it.settings.javaScriptEnabled = jsOn }
                if (cur !in homeTabs) cur.reload() },
            r(R.drawable.ic_code, "Remote debugging: ${on(remoteDbg)}",
                "Inspeksi dari PC lewat chrome://inspect (USB debugging)") {
                remoteDbg = !remoteDbg; prefs.edit().putBoolean("remoteDbg", remoteDbg).apply()
                WebView.setWebContentsDebuggingEnabled(remoteDbg) },
            r(R.drawable.ic_info, "Info mesin web", "Chrome $wvVer") { webviewDialog() },
            r(R.drawable.ic_delete, "Hapus otomatis saat keluar: ${on(autoClear)}",
                "Cache, riwayat, dan tab dibersihkan. Login akun tetap tersimpan") {
                autoClear = !autoClear; prefs.edit().putBoolean("autoClear", autoClear).apply() },
            r(R.drawable.ic_delete, "Hapus cache & riwayat sekarang", "Login akun tidak ikut terhapus") {
                clearBrowsingData(); toast("Cache dan riwayat dihapus") },
            r(R.drawable.ic_lock, "Keluar dari semua akun", "Hapus cookie & data login semua situs", false) {
                confirm("Keluar dari semua akun?", "Anda harus masuk lagi di tiap situs.", "Keluar") {
                    clearLogins(); if (cur !in homeTabs) cur.reload(); toast("Semua akun dikeluarkan") } },
            r(0, "Perangkat", "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", false) { }
        )
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; items.forEach { addView(rowView(it)) } }
        d = sheet("Pengaturan", sv(list), h = 0.75f)
    }

    // ---------- cari di halaman ----------
    private fun findSheet() {
        if (cur in homeTabs) { toast("Buka situs dulu"); return }
        var d: Dialog? = null
        val info = TextView(this).apply { setTextColor(cSub); textSize = 12f; setPadding(dp(4), dp(6), dp(4), dp(4)) }
        val input = inp("Cari teks di halaman").apply {
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { _, _, _ -> cur.findAllAsync(text.toString()); true }
        }
        cur.setFindListener { active, total, _ ->
            info.text = if (total == 0) "Tidak ditemukan" else "$active dari $total" }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(4), dp(20), 0)
            addView(input, lp(-1, -2)); addView(info, lp(-1, -2))
        }
        d = sheet("Cari di halaman", body, listOf(
            act("Cari") { cur.findAllAsync(input.text.toString()) },
            act("Berikutnya") { cur.findNext(true) },
            act("Tutup") { cur.clearMatches(); d?.dismiss() }))
    }

    // ---------- ekstensi ----------
    private data class Ext(val name: String, val host: String, val css: String, val js: String,
                           val on: Boolean, val exp: Long = 0L, val src: String = "", val upd: Long = 0L)

    private data class Remote(val name: String, val desc: String, val code: String, val installs: Long)

    private val expChoices = longArrayOf(0L, 1L, 7L, 30L)
    private fun expLabel(days: Long) = if (days == 0L) "tidak" else "$days hari"

    private fun defaultExts() = listOf(
        Ext("Mode gelap paksa", "", "html{filter:invert(1) hue-rotate(180deg)} img,video,picture{filter:invert(1) hue-rotate(180deg)}", "", false),
        Ext("Sembunyikan banner cookie", "", "[id*=cookie i],[class*=cookie i],[id*=consent i],[class*=consent i]{display:none !important}", "", false),
        Ext("Contoh JS: judul berawalan [VX]", "", "", "if(!document.title.startsWith('[VX] ')) document.title='[VX] '+document.title;", false)
    )

    /** Memuat ekstensi dan otomatis menghapus yang sudah kedaluwarsa. */
    private fun loadExts(): MutableList<Ext> {
        val raw = prefs.getString("exts", null) ?: return defaultExts().toMutableList().also { saveExts(it) }
        val a = JSONArray(raw)
        val all = (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Ext(o.getString("name"), o.optString("host"), o.optString("css"), o.optString("js"),
                o.optBoolean("on", true), o.optLong("exp", 0L), o.optString("src"), o.optLong("upd", 0L))
        }
        val now = System.currentTimeMillis()
        val keep = all.filter { it.exp == 0L || it.exp > now }
        if (keep.size != all.size) saveExts(keep)
        return keep.toMutableList()
    }

    private fun saveExts(list: List<Ext>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("name", it.name).put("host", it.host)
            .put("css", it.css).put("js", it.js).put("on", it.on).put("exp", it.exp)
            .put("src", it.src).put("upd", it.upd)) }
        prefs.edit().putString("exts", a.toString()).apply()
    }

    private fun extMatch(e: Ext, u: String): Boolean {
        if (e.host.isBlank()) return true
        val h = Uri.parse(u).host ?: return false
        return h == e.host || h.endsWith("." + e.host)
    }

    /** Pengganti fungsi GM_* dasar supaya skrip dari sumbernya (Greasy Fork) bisa berjalan. */
    private val gmShim = "var unsafeWindow=window;" +
        "function GM_addStyle(c){var s=document.createElement('style');s.textContent=c;(document.head||document.documentElement).appendChild(s);return s}" +
        "function GM_getValue(k,d){try{var v=localStorage.getItem('__gm_'+k);return v===null?d:JSON.parse(v)}catch(e){return d}}" +
        "function GM_setValue(k,v){try{localStorage.setItem('__gm_'+k,JSON.stringify(v))}catch(e){}}" +
        "function GM_deleteValue(k){try{localStorage.removeItem('__gm_'+k)}catch(e){}}" +
        "function GM_log(){console.log.apply(console,arguments)}" +
        "function GM_registerMenuCommand(){}" +
        "function GM_setClipboard(t){try{navigator.clipboard.writeText(t)}catch(e){}}" +
        "function GM_openInTab(u){window.open(u)}" +
        "var GM_info={script:{name:'voxen'},scriptHandler:'Voxen'};" +
        "var GM={info:GM_info,addStyle:GM_addStyle,log:GM_log,openInTab:GM_openInTab,setClipboard:GM_setClipboard," +
        "getValue:function(k,d){return Promise.resolve(GM_getValue(k,d))},setValue:function(k,v){GM_setValue(k,v);return Promise.resolve()}," +
        "deleteValue:function(k){GM_deleteValue(k);return Promise.resolve()}};\n"

    private fun injectExtensions(v: WebView, u: String) {
        if (!u.startsWith("http")) return
        for (e in loadExts()) {
            if (!e.on || !extMatch(e, u)) continue
            if (e.css.isNotBlank()) v.evaluateJavascript(
                "(function(){var s=document.createElement('style');s.textContent=" + JSONObject.quote(e.css) +
                    ";(document.head||document.documentElement).appendChild(s)})();", null)
            if (e.js.isNotBlank()) {
                val needShim = e.js.contains("GM_") || e.js.contains("GM.") || e.js.contains("unsafeWindow")
                v.evaluateJavascript("(function(){\n" + (if (needShim) gmShim else "") + e.js + "\n})();", null)
            }
        }
    }

    private fun readLimited(s: java.io.InputStream, max: Int = 512 * 1024): String? {
        val buf = ByteArray(max + 1); var n = 0
        while (n < buf.size) { val r = s.read(buf, n, buf.size - n); if (r < 0) break; n += r }
        return if (n > max) null else String(buf, 0, n, Charsets.UTF_8)
    }

    private fun fetchText(src: String, max: Int = 512 * 1024): String? = try {
        val c = java.net.URL(src).openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 10000; c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) Voxen/1.0")
        c.setRequestProperty("Accept", "application/json, text/javascript, text/plain, */*")
        c.inputStream.use { readLimited(it, max) }
    } catch (e: Exception) { null }

    private fun hostFromMatch(m: String?): String {
        var s = (m ?: "").trim()
        if (s.isEmpty() || s == "*" || s == "<all_urls>") return ""
        s = s.substringAfter("://", s).substringBefore('/').substringBefore(':')
        s = s.removePrefix("*.").removePrefix("www.")
        return if (s.contains('*')) "" else s.lowercase()
    }

    /** Mengenali .user.js (userscript), .js, .css, atau .json {name, matches, css, js}. */
    private fun parseExt(fileName: String, text: String): Ext? {
        val t = text.trim(); if (t.isEmpty()) return null
        val base = fileName.substringAfterLast('/').substringBefore('?')
        if (base.endsWith(".json", true) || t.startsWith("{")) {
            return try {
                val o = JSONObject(t)
                val m = o.optJSONArray("matches")?.optString(0) ?: o.optString("host")
                Ext(o.optString("name", base).take(40), hostFromMatch(m), o.optString("css"), o.optString("js"), true)
            } catch (e: Exception) { null }
        }
        if (base.endsWith(".css", true)) return Ext(base.removeSuffix(".css").take(40), "", t, "", true)
        var name = base.removeSuffix(".user.js").removeSuffix(".js"); var host = ""
        Regex("//\\s*@name\\s+(.+)").find(t)?.let { name = it.groupValues[1].trim() }
        Regex("//\\s*@(?:match|include)\\s+(\\S+)").find(t)?.let { host = hostFromMatch(it.groupValues[1]) }
        return Ext(name.ifBlank { "Ekstensi" }.take(40), host, "", t, true)
    }

    private fun installFromUrl(u: String) {
        toast("Mengambil ekstensi dari sumbernya...")
        iconIo.execute {
            val t = fetchText(u, 2 * 1024 * 1024)
            val e = if (t != null) parseExt(u, t) else null
            runOnUiThread {
                if (t == null) toast("Gagal mengambil (atau berkas > 2 MB)")
                else if (e == null) toast("Format tidak dikenali")
                else confirmInstall(e.copy(src = u, upd = System.currentTimeMillis()))
            }
        }
    }

    private fun pickExtFile() {
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 78)
        } catch (e: Exception) { toast("Tidak bisa membuka berkas") }
    }

    private fun readExtUri(uri: Uri) {
        iconIo.execute {
            try {
                var name = uri.lastPathSegment ?: "ekstensi.js"
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) name = c.getString(0) ?: name }
                val txt = contentResolver.openInputStream(uri)?.use { readLimited(it, 2 * 1024 * 1024) }
                val e = if (txt != null) parseExt(name, txt) else null
                runOnUiThread { if (e == null) toast("Berkas tidak valid / terlalu besar") else confirmInstall(e) }
            } catch (ex: Exception) { runOnUiThread { toast("Gagal membaca berkas") } }
        }
    }

    /** Periksa & perbarui otomatis ekstensi yang berasal dari sumber (maks. tiap 12 jam). */
    private fun autoUpdateExts() {
        val now = System.currentTimeMillis()
        val due = loadExts().filter { it.src.isNotEmpty() && now - it.upd > 12L * 3600_000L }
        if (due.isEmpty()) return
        iconIo.execute {
            val fresh = mutableMapOf<String, Ext>()
            for (e in due) {
                val t = fetchText(e.src, 2 * 1024 * 1024) ?: continue
                val n = parseExt(e.src, t) ?: continue
                fresh[e.src] = n
            }
            runOnUiThread {
                val l = loadExts(); var changed = 0
                for (i in l.indices) {
                    val e = l[i]; val n = fresh[e.src] ?: continue
                    if (e.src.isEmpty()) continue
                    if (n.js != e.js || n.css != e.css) changed++
                    l[i] = e.copy(css = n.css, js = n.js, upd = now)
                }
                saveExts(l)
                if (changed > 0) toast("$changed ekstensi diperbarui dari sumbernya")
            }
        }
    }

    private fun extSheet() {
        var d: Dialog? = null
        val list = loadExts()
        val now = System.currentTimeMillis()
        val rows = list.mapIndexed { i, e ->
            val left = if (e.exp > 0) " · hapus otomatis ${(e.exp - now) / 86400000L + 1} hari lagi" else ""
            val from = if (e.src.isNotEmpty()) " · dari sumber" else ""
            Row(R.drawable.ic_extension, (if (e.on) "● " else "○ ") + e.name,
                (if (e.host.isBlank()) "Semua situs" else e.host) +
                    (if (e.css.isNotBlank()) " · CSS" else "") + (if (e.js.isNotBlank()) " · JS" else "") + from + left,
                // Hapus manual: langsung terhapus
                { list.removeAt(i); saveExts(list); d?.dismiss(); extSheet() },
                { list[i] = e.copy(on = !e.on); saveExts(list); d?.dismiss(); extSheet()
                  if (cur !in homeTabs) cur.reload() })
        }.toMutableList()
        if (list.isNotEmpty()) rows.add(Row(R.drawable.ic_delete, "Hapus semua ekstensi", null, null) {
            confirm("Hapus semua ekstensi?", "Semua ekstensi akan dihapus.", "Hapus") {
                saveExts(emptyList()); d?.dismiss(); extSheet() } })
        val body: View = if (rows.isEmpty()) TextView(this).apply {
            text = "Belum ada ekstensi. Ketuk Cari untuk mengunduh dari sumbernya."
            setTextColor(cSub); gravity = Gravity.CENTER; setPadding(dp(20), dp(40), dp(20), dp(40)) }
        else rowList(rows)
        d = sheet("Ekstensi", body, listOf(
            act("Cari") { d?.dismiss(); extStoreSheet() },
            act("Pasang") { d?.dismiss(); installSheet() },
            act("Tutup") { d?.dismiss() }), 0.7f)
    }

    // ---------- cari ekstensi langsung dari sumbernya (Greasy Fork) ----------
    private fun fetchRemote(api: String): List<Remote>? {
        val t = fetchText(api, 3 * 1024 * 1024) ?: return null
        return try {
            val a = JSONArray(t)
            (0 until a.length()).mapNotNull { i ->
                val o = a.optJSONObject(i) ?: return@mapNotNull null
                val code = o.optString("code_url")
                if (code.isEmpty() || o.optBoolean("deleted", false)) return@mapNotNull null
                if (o.optString("script_type", "public") != "public") return@mapNotNull null
                if (!code.substringBefore('?').endsWith(".js")) return@mapNotNull null
                Remote(o.optString("name"), o.optString("description"), code, o.optLong("total_installs", 0L))
            }
        } catch (e: Exception) { null }
    }

    private fun installRemote(r: Remote, done: () -> Unit) {
        toast("Mengunduh ${r.name}...")
        iconIo.execute {
            val t = fetchText(r.code, 2 * 1024 * 1024)
            val e = if (t != null) parseExt(r.code, t) else null
            runOnUiThread {
                if (e == null) toast("Gagal mengunduh dari sumbernya")
                else {
                    val l = loadExts(); l.removeAll { it.src == r.code }
                    l.add(e.copy(name = r.name.take(40).ifBlank { e.name }, src = r.code, upd = System.currentTimeMillis()))
                    saveExts(l); toast("Terpasang: ${r.name}"); done()
                }
            }
        }
    }

    private fun extStoreSheet() {
        var d: Dialog? = null
        val input = inp("Cari ekstensi, mis. youtube atau dark mode").apply {
            imeOptions = EditorInfo.IME_ACTION_SEARCH
        }
        val status = TextView(this).apply { textSize = 12f; setTextColor(cSub); setPadding(dp(4), dp(8), dp(4), dp(4)) }
        val holder = FrameLayout(this)

        fun render(res: List<Remote>?, label: String) {
            holder.removeAllViews()
            if (res == null) { status.text = "Gagal terhubung ke sumbernya. Cek internet."; return }
            if (res.isEmpty()) { status.text = "Tidak ada hasil"; return }
            status.text = "$label (${res.size}) · ketuk untuk memasang"
            val have = loadExts().map { it.src }.toSet()
            val rows = res.map { r ->
                Row(R.drawable.ic_extension, (if (r.code in have) "✓ " else "") + r.name,
                    (r.desc.take(90)) + " · ${r.installs} pasang", null) {
                    installRemote(r) { render(res, label) } }
            }
            holder.addView(rowList(rows), FrameLayout.LayoutParams(-1, -1))
        }
        fun load(api: String, label: String) {
            status.text = "Mengambil dari sumbernya..."; holder.removeAllViews()
            iconIo.execute { val res = fetchRemote(api); runOnUiThread { render(res, label) } }
        }
        fun search(q: String) {
            val api = "https://api.greasyfork.org/en/scripts.json?language=js&sort=total_installs" +
                (if (q.isBlank()) "" else "&q=" + Uri.encode(q))
            load(api, if (q.isBlank()) "Terpopuler" else "Hasil \"$q\"")
        }
        fun forSite() {
            val h = (if (cur in homeTabs) null else Uri.parse(fullUrl()).host)?.removePrefix("www.")
            if (h.isNullOrEmpty()) { toast("Buka situs dulu"); return }
            load("https://api.greasyfork.org/en/scripts/by-site/$h.json", "Untuk $h")
        }
        input.setOnEditorActionListener { _, _, _ -> search(input.text.toString()); true }

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(input, lp(-1, -2).apply { setMargins(dp(20), dp(4), dp(20), 0) })
            addView(status, lp(-1, -2).apply { setMargins(dp(16), 0, dp(16), 0) })
            addView(holder, lp(-1, 0, 1f))
        }
        d = sheet("Cari ekstensi", body, listOf(
            act("Cari") { search(input.text.toString()) },
            act("Situs ini") { forSite() },
            act("Kembali") { d?.dismiss(); extSheet() }), 0.85f)
        // Otomatis tampilkan ekstensi untuk situs yang sedang dibuka, atau yang terpopuler
        if (cur !in homeTabs && fullUrl().startsWith("http")) forSite() else search("")
    }

    private fun installSheet() {
        var d: Dialog? = null
        val rows = listOf(
            Row(R.drawable.ic_download, "Dari URL", ".user.js, .js, .css, atau .json", null) { d?.dismiss(); installUrlSheet() },
            Row(R.drawable.ic_extension, "Dari berkas di HP", "Pilih berkas ekstensi dari penyimpanan", null) { d?.dismiss(); pickExtFile() },
            Row(R.drawable.ic_code, "Tulis manual", "CSS / JavaScript buatan sendiri", null) { d?.dismiss(); extEditor() }
        )
        d = sheet("Pasang ekstensi", rowList(rows), listOf(act("Kembali") { d?.dismiss(); extSheet() }))
    }

    private fun installUrlSheet() {
        var d: Dialog? = null
        val f = inp("https://.../skrip.user.js", 1, true).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(4), dp(20), dp(8)); addView(f, lp(-1, -2)) }
        d = sheet("Pasang dari URL", body, listOf(
            act("Batal") { d?.dismiss(); installSheet() },
            act("Ambil") {
                val u = f.text.toString().trim()
                if (!u.startsWith("http")) { toast("URL harus diawali http/https"); return@act }
                d?.dismiss(); installFromUrl(u) }))
    }

    /** Tampilkan isi ekstensi + pilihan hapus otomatis sebelum dipasang. */
    private fun confirmInstall(e: Ext) {
        var d: Dialog? = null
        var days = 0L
        val expTv = TextView(this).apply {
            textSize = 14f; setTextColor(cText); setPadding(dp(14), dp(10), dp(14), dp(10)); background = rect(cField, 14) }
        fun upd() { expTv.text = "Hapus otomatis: ${expLabel(days)}  (ketuk untuk ganti)" }
        upd()
        expTv.setOnClickListener { days = expChoices[(expChoices.indexOf(days) + 1) % expChoices.size]; upd() }
        val info = TextView(this).apply {
            text = "Nama: ${e.name}\nSitus: ${if (e.host.isBlank()) "Semua situs" else e.host}\n" +
                "Isi: " + listOfNotNull(if (e.css.isNotBlank()) "CSS" else null, if (e.js.isNotBlank()) "JS" else null).joinToString(" + ") +
                (if (e.src.isNotEmpty()) "\nSumber: ${e.src.take(60)} (diperbarui otomatis)" else "")
            textSize = 13f; setTextColor(cSub); setPadding(0, 0, 0, dp(8)) }
        val code = mono().apply {
            text = (e.css + (if (e.css.isNotEmpty() && e.js.isNotEmpty()) "\n\n" else "") + e.js).take(1500) }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(4), dp(20), dp(4))
            addView(info, lp(-1, -2)); addView(expTv, lp(-1, -2))
            addView(sv(code), lp(-1, 0, 1f).apply { topMargin = dp(8) })
        }
        d = sheet("Pasang ekstensi?", body, listOf(
            act("Batal") { d?.dismiss() },
            act("Pasang") {
                val l = loadExts()
                if (e.src.isNotEmpty()) l.removeAll { it.src == e.src }
                l.add(e.copy(exp = if (days > 0) System.currentTimeMillis() + days * 86400000L else 0L))
                saveExts(l); d?.dismiss(); toast("Ekstensi terpasang"); extSheet()
            }), 0.8f)
    }

    private fun extEditor() {
        var d: Dialog? = null
        val nameF = inp("Nama ekstensi", 1, true)
        val hostF = inp("Situs (mis. youtube.com, kosong = semua)", 1, true)
        val cssF = inp("CSS (opsional)", 3, true)
        val jsF = inp("JavaScript (opsional)", 4, true)
        val body = sv(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(4), dp(20), dp(4))
            addView(nameF, lp(-1, -2))
            addView(hostF, lp(-1, -2).apply { topMargin = dp(8) })
            addView(cssF, lp(-1, -2).apply { topMargin = dp(8) })
            addView(jsF, lp(-1, -2).apply { topMargin = dp(8) })
        })
        d = sheet("Ekstensi baru", body, listOf(
            act("Batal") { d?.dismiss(); extSheet() },
            act("Lanjut") {
                val n = nameF.text.toString().trim()
                if (n.isEmpty()) { toast("Isi nama dulu"); return@act }
                val h = hostFromMatch(hostF.text.toString().trim())
                d?.dismiss()
                confirmInstall(Ext(n, h, cssF.text.toString(), jsF.text.toString(), true))
            }), 0.8f)
    }

    // ---------- DevTools ----------
    private fun addConsole(level: String, msg: String) {
        synchronized(consoleMsgs) {
            consoleMsgs.add("[$level] $msg")
            if (consoleMsgs.size > 300) consoleMsgs.removeAt(0)
        }
        consoleTv?.let { renderConsole(it) }
    }

    private fun renderConsole(tv: TextView) {
        val snap = synchronized(consoleMsgs) { consoleMsgs.toList() }
        tv.text = if (snap.isEmpty()) "Konsol kosong. Pesan console.log halaman dan hasil perintah muncul di sini."
        else snap.joinToString("\n\n")
        consoleSv?.post { consoleSv?.fullScroll(View.FOCUS_DOWN) }
    }

    private fun devtoolsSheet() {
        var d: Dialog? = null
        val rows = listOf(
            Row(R.drawable.ic_code, "Konsol", "Lihat log + jalankan JavaScript di situs", null) { d?.dismiss(); consoleSheet() },
            Row(R.drawable.ic_code, "Edit HTML / elemen", "Ubah seluruh halaman atau satu elemen (selector)", null) { d?.dismiss(); htmlEditor() },
            Row(R.drawable.ic_code, "Edit langsung di halaman", "Ketuk teks di situs untuk mengubahnya", null) { d?.dismiss(); toggleDesignMode() },
            Row(R.drawable.ic_info, "Info halaman", "URL, mesin web, status fitur", null) { d?.dismiss(); infoSheet() }
        )
        d = sheet("DevTools", rowList(rows), listOf(act("Tutup") { d?.dismiss() }), 0.6f)
    }

    private fun mono(): TextView = TextView(this).apply {
        setTextColor(cText); typeface = Typeface.MONOSPACE; textSize = 12f; setTextIsSelectable(true)
        setPadding(dp(16), dp(8), dp(16), dp(8)) }

    private fun wrapEval(code: String) =
        "(function(){try{var r=(0,eval)(" + JSONObject.quote(code) + ");" +
            "if(typeof r==='undefined')return 'undefined';if(typeof r==='string')return r;" +
            "try{var s=JSON.stringify(r,null,1);return s===undefined?String(r):s}catch(_){return String(r)}" +
            "}catch(e){return 'Error: '+e}})()"

    private fun decodeJs(raw: String?): String = try {
        if (raw == null || raw == "null") "" else JSONArray("[$raw]").getString(0)
    } catch (e: Exception) { raw ?: "" }

    /** Konsol: log halaman + baris perintah untuk menjalankan JavaScript di situs aktif. */
    private fun consoleSheet() {
        var d: Dialog? = null
        val tv = mono(); val sc = sv(tv)
        consoleTv = tv; consoleSv = sc
        val input = inp("JavaScript: Jalankan, atau Simpan jadi ekstensi situs ini", 2, true)
        renderConsole(tv)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(4))
            addView(sc, lp(-1, 0, 1f))
            addView(input, lp(-1, -2).apply { setMargins(dp(16), dp(6), dp(16), dp(4)) })
        }
        d = sheet("Konsol", body, listOf(
            act("Jalankan") {
                val code = input.text.toString()
                if (code.isBlank()) return@act
                if (cur in homeTabs) { toast("Buka situs dulu"); return@act }
                addConsole("IN", "> $code")
                cur.evaluateJavascript(wrapEval(code)) { r -> addConsole("OUT", decodeJs(r).ifEmpty { "(kosong)" }) }
                input.setText("")
            },
            act("Simpan") {
                val code = input.text.toString()
                val host = Uri.parse(fullUrl()).host
                if (code.isBlank() || host == null) { toast("Isi kode dan buka situs dulu"); return@act }
                val l = loadExts()
                l.add(Ext("Script $host", host.removePrefix("www."), "", code, true))
                saveExts(l); toast("Disimpan sebagai ekstensi $host")
            },
            act("Bersihkan") { synchronized(consoleMsgs) { consoleMsgs.clear() }; renderConsole(tv) },
            act("Tutup") { d?.dismiss() }), 0.85f)
        d.setOnDismissListener { consoleTv = null; consoleSv = null }
    }

    /** Edit HTML seluruh halaman, atau satu elemen lewat CSS selector. */
    private fun htmlEditor() {
        if (cur in homeTabs) { toast("Buka situs dulu"); return }
        var d: Dialog? = null
        val sel = inp("CSS selector (kosong = seluruh halaman), mis. h1 atau .judul", 1, true)
        val code = inp("HTML", 12, true)
        val status = TextView(this).apply { textSize = 12f; setTextColor(cSub); setPadding(dp(4), dp(6), dp(4), dp(4)) }
        fun selJs(s: String) = if (s.isEmpty()) "document.documentElement" else "document.querySelector(" + JSONObject.quote(s) + ")"
        fun load() {
            val s = sel.text.toString().trim()
            val js = "(function(){try{var e=" + selJs(s) + ";if(!e)return null;return " +
                (if (s.isEmpty()) "e.innerHTML" else "e.outerHTML") + "}catch(x){return null}})()"
            cur.evaluateJavascript(js) { raw ->
                if (raw == null || raw == "null") { status.text = "Elemen tidak ditemukan"; code.setText("") }
                else {
                    val t = decodeJs(raw)
                    if (t.length > 150000) { status.text = "Terlalu besar (${t.length} karakter). Pakai selector."; code.setText("") }
                    else { code.setText(t); status.text = "${t.length} karakter dimuat" }
                }
            }
        }
        fun apply() {
            val s = sel.text.toString().trim(); val q = JSONObject.quote(code.text.toString())
            val js = "(function(){try{var e=" + selJs(s) + ";if(!e)return 'x';" +
                (if (s.isEmpty()) "e.innerHTML=$q" else "e.outerHTML=$q") + ";return 'ok'}catch(x){return 'x'}})()"
            cur.evaluateJavascript(js) { r -> toast(if (r?.contains("ok") == true) "Diterapkan ke halaman" else "Gagal menerapkan") }
        }
        fun remove() {
            val s = sel.text.toString().trim()
            if (s.isEmpty()) { toast("Isi selector dulu"); return }
            cur.evaluateJavascript("(function(){var e=" + selJs(s) + ";if(!e)return 'x';e.remove();return 'ok'})()") { r ->
                toast(if (r?.contains("ok") == true) "Elemen dihapus" else "Elemen tidak ditemukan"); if (r?.contains("ok") == true) code.setText("") }
        }
        val body = sv(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(4), dp(16), dp(4))
            addView(sel, lp(-1, -2)); addView(status, lp(-1, -2)); addView(code, lp(-1, -2))
        })
        d = sheet("Edit HTML", body, listOf(
            act("Muat") { load() }, act("Terapkan") { apply() }, act("Hapus") { remove() },
            act("Tutup") { d?.dismiss() }), 0.85f)
        load()
    }

    private fun toggleDesignMode() {
        if (cur in homeTabs) { toast("Buka situs dulu"); return }
        cur.evaluateJavascript("document.designMode") { raw ->
            val on = raw?.contains("on") == true
            cur.evaluateJavascript("document.designMode='" + (if (on) "off" else "on") + "'", null)
            toast(if (on) "Edit langsung mati" else "Edit langsung aktif: ketuk teks di halaman")
        }
    }

    private fun infoSheet() {
        val c = cur
        val text = listOf(
            "URL: " + (c.url ?: "-"),
            "Judul: " + (c.title ?: "-"),
            "Mesin web: Chrome $wvVer",
            "User-Agent: $baseUa",
            "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            "JavaScript: " + (if (jsOn) "aktif" else "mati"),
            "Blokir iklan: " + (if (adblock) "aktif" else "mati"),
            "Mode hemat: " + (if (lite) "aktif" else "mati"),
            "Hapus otomatis: " + (if (autoClear) "aktif" else "mati"),
            "Layar penuh: " + (if (fullUi) "aktif" else "mati"),
            "Bahasa terjemah: " + langName(trLang),
            "Remote debugging: " + (if (remoteDbg) "aktif" else "mati"),
            "Tab terbuka: ${tabs.size}",
            "Ekstensi aktif: ${loadExts().count { it.on }}"
        ).joinToString("\n\n")
        var d: Dialog? = null
        d = sheet("Info halaman", sv(mono().apply { this.text = text }),
            listOf(act("Tutup") { d?.dismiss() }), 0.7f)
    }

    // ---------- beranda: banner + situs dengan logo asli ----------
    private fun defaultSites() = listOf(
        "Claude AI" to "https://claude.ai",
        "Google" to "https://www.google.com",
        "YouTube" to "https://www.youtube.com",
        "Gmail" to "https://mail.google.com",
        "Maps" to "https://maps.google.com",
        "WhatsApp" to "https://web.whatsapp.com",
        "Wikipedia" to "https://id.wikipedia.org",
        "GitHub" to "https://github.com",
        "Tokopedia" to "https://www.tokopedia.com",
        "Shopee" to "https://shopee.co.id",
        "Detik" to "https://www.detik.com",
        "Kompas" to "https://www.kompas.com")

    private fun loadSites(): MutableList<Pair<String, String>> {
        val raw = prefs.getString("sites", null) ?: return defaultSites().toMutableList()
        val a = JSONArray(raw)
        return (0 until a.length()).map { val o = a.getJSONObject(it); o.getString("n") to o.getString("u") }.toMutableList()
    }

    private fun saveSites(l: List<Pair<String, String>>) {
        val a = JSONArray()
        l.forEach { a.put(JSONObject().put("n", it.first).put("u", it.second)) }
        prefs.edit().putString("sites", a.toString()).apply()
    }

    private fun normUrl(s: String): String? {
        var t = s.trim()
        if (t.isEmpty() || t.contains(" ")) return null
        if (!t.startsWith("http://") && !t.startsWith("https://")) t = "https://$t"
        val h = Uri.parse(t).host ?: return null
        return if (h.contains(".")) t else null
    }

    private fun buildHome(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(16)) }
        // Banner (tetap ada): gambar + keterangan di atas panel hitam transparan polos
        val banner = FrameLayout(this).apply {
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, o: Outline) { o.setRoundRect(0, 0, v.width, v.height, dp(24).toFloat()) } }
            clipToOutline = true
        }
        banner.addView(ImageView(this).apply { setImageResource(R.drawable.banner); scaleType = ImageView.ScaleType.CENTER_CROP },
            FrameLayout.LayoutParams(-1, -1))
        fun tv(t: String, sz: Float, c: Int, top: Int = 0) = TextView(this).apply {
            text = t; textSize = sz; setTextColor(c); setPadding(0, top, 0, 0) }
        val txt = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(14))
            setBackgroundColor(0x99000000.toInt())
            addView(tv("VOXEN", 22f, Color.WHITE).apply { typeface = MED; letterSpacing = 0.2f })
            addView(tv("Browser ringan & cepat. Multi-tab, riwayat, bookmark, unduhan, blokir iklan, tema terang/gelap.", 12f, 0xE6FFFFFF.toInt(), dp(2)))
            addView(tv("by honysepele x devnsepele", 11f, 0xB3FFFFFF.toInt(), dp(6)))
        }
        banner.addView(txt, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        col.addView(banner, lp(-1, dp(160)))

        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        homeCol = grid
        col.addView(grid, lp(-1, -2).apply { topMargin = dp(10) })
        fillHome()
        return sv(col, true).apply { setBackgroundColor(cBg) }
    }

    private fun fillHome() {
        val col = homeCol ?: return
        col.removeAllViews()
        val sites = loadSites()
        val total = sites.size + 1
        var idx = 0
        while (idx < total) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (c in 0 until 4) {
                val k = idx + c
                val cell: View = when {
                    k < sites.size -> {
                        val (n, u) = sites[k]
                        tile(n, Uri.parse(u).host ?: n, { openUrl(u) }, { siteOptions(k) })
                    }
                    k == sites.size -> tile("Tambah", null, { siteEditor(-1) }, null)
                    else -> View(this)
                }
                row.addView(cell, lp(0, -2, 1f))
            }
            col.addView(row, lp(-1, -2)); idx += 4
        }
    }

    /** Satu ikon situs: logo asli (favicon), bukan huruf. host == null berarti tombol "+ Tambah". */
    private fun tile(label: String, host: String?, click: () -> Unit, long: (() -> Unit)?): View {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(10), 0, dp(6)); ripple(this, false); setOnClickListener { click() }
            if (long != null) setOnLongClickListener { long(); true }
        }
        val box = FrameLayout(this).apply { background = rect(Color.WHITE, 16, cLine) }
        val img = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER; setPadding(dp(10), dp(10), dp(10), dp(10)) }
        if (host == null) {
            box.background = rect(cField, 16, cLine)
            img.setImageResource(R.drawable.ic_add); img.setColorFilter(cText)
        } else {
            img.setImageResource(R.drawable.ic_desktop); img.setColorFilter(0xFF888888.toInt())
            loadIcon(host) { bmp -> img.clearColorFilter(); img.setImageBitmap(bmp) }
        }
        box.addView(img, FrameLayout.LayoutParams(-1, -1))
        item.addView(box, lp(dp(54), dp(54)))
        item.addView(TextView(this).apply {
            text = label; textSize = 11f; setTextColor(cSub); gravity = Gravity.CENTER
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(dp(2), dp(6), dp(2), 0) }, lp(-1, -2))
        return item
    }

    private fun siteOptions(i: Int) {
        val l = loadSites(); if (i !in l.indices) return
        var d: Dialog? = null
        val rows = listOf(
            Row(R.drawable.ic_home, "Buka", l[i].second, null) { d?.dismiss(); openUrl(l[i].second) },
            Row(R.drawable.ic_code, "Ubah", null, null) { d?.dismiss(); siteEditor(i) },
            Row(R.drawable.ic_delete, "Hapus dari beranda", null, null) {
                d?.dismiss(); val x = loadSites(); if (i in x.indices) { x.removeAt(i); saveSites(x); fillHome() } }
        )
        d = sheet(l[i].first, rowList(rows), listOf(act("Tutup") { d?.dismiss() }))
    }

    private fun siteEditor(i: Int) {
        val l = loadSites()
        val old = if (i in l.indices) l[i] else null
        var d: Dialog? = null
        val nameF = inp("Nama (opsional)").apply { old?.let { setText(it.first) } }
        val urlF = inp("Alamat situs, mis. contoh.com").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI; old?.let { setText(it.second) } }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(4), dp(20), dp(8))
            addView(nameF, lp(-1, -2)); addView(urlF, lp(-1, -2).apply { topMargin = dp(8) })
            addView(TextView(context).apply { text = "Logo situs diambil otomatis dari situsnya."
                textSize = 12f; setTextColor(cSub); setPadding(dp(4), dp(8), 0, 0) }, lp(-1, -2))
        }
        d = sheet(if (old == null) "Tambah situs" else "Ubah situs", body, listOf(
            act("Batal") { d?.dismiss() },
            act("Simpan") {
                val u = normUrl(urlF.text.toString())
                if (u == null) { toast("Alamat situs tidak valid"); return@act }
                val host = Uri.parse(u).host ?: u
                val n = nameF.text.toString().trim().ifEmpty { host.removePrefix("www.").substringBefore('.').replaceFirstChar { it.uppercase() } }
                val x = loadSites()
                if (i in x.indices) x[i] = n to u else x.add(n to u)
                saveSites(x); fillHome(); d?.dismiss()
            }))
    }

    private fun addSiteFromCurrent() {
        val u = fullUrl()
        if (cur in homeTabs || !u.startsWith("http")) { toast("Buka situs dulu"); return }
        val p = Uri.parse(u); val host = p.host ?: return
        val base = p.scheme + "://" + host
        val l = loadSites()
        if (l.any { Uri.parse(it.second).host == host }) { toast("Situs sudah ada di beranda"); return }
        l.add((cur.title?.takeIf { it.isNotBlank() } ?: host).take(20) to base)
        saveSites(l); fillHome(); toast("Ditambahkan ke beranda")
    }
}

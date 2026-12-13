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

internal class Row(val icon: Int, val title: String, val sub: String?, val onClose: (() -> Unit)?, val onClick: () -> Unit)

class MainActivity : Activity() {
    internal val tabs = mutableListOf<WebView>()
    private val homeTabs = mutableSetOf<WebView>()
    private val urlOf = mutableMapOf<WebView, String>()
    private val pending = mutableMapOf<WebView, String>()
    internal lateinit var cur: WebView
    internal lateinit var box: FrameLayout
    private lateinit var url: EditText
    private lateinit var bar: ProgressBar
    private lateinit var tabBtn: TextView
    private lateinit var lock: ImageView
    private lateinit var reload: ImageView
    private lateinit var homeView: View
    private lateinit var prefs: SharedPreferences
    internal val accounts by lazy { AccountStore(this) }
    internal var pendingFill: Pair<Long, Long>? = null   // id akun to waktu diminta
    private var loading = false
    private var wvVer = 0
    @Volatile private var lite = false
    @Volatile private var adblock = true
    @Volatile private var jsOn = true
    private var textPct = 100
    private var remoteDbg = false
    private val consoleMsgs = mutableListOf<String>()
    private val io = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val iconIo = java.util.concurrent.Executors.newFixedThreadPool(3)
    private val iconCache = java.util.concurrent.ConcurrentHashMap<String, Bitmap>()
    private val MED: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private var night = false
    private var cBg = 0; private var cSurface = 0; private var cText = 0
    private var cSub = 0; private var cAccent = 0; private var cLine = 0
    private var fileCb: ValueCallback<Array<Uri>>? = null
    private var pendingDl: (() -> Unit)? = null
    private var customView: View? = null
    private var customCb: WebChromeClient.CustomViewCallback? = null

    private val DESKTOP_UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
    private val adHosts = arrayOf("doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "adservice.google.com", "adnxs.com", "taboola.com", "outbrain.com", "popads.net", "propellerads.com",
        "adsterra.com", "exoclick.com", "mgid.com", "criteo.com", "pubmatic.com", "rubiconproject.com",
        "scorecardresearch.com", "amazon-adsystem.com", "moatads.com", "adsrvr.org", "smartadserver.com",
        "onclickads.net", "popcash.net", "juicyads.com")

    // ---------- helpers ----------
    internal fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    internal fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    internal fun act(l: String, f: () -> Unit) = l to f
    internal fun lp(w: Int, h: Int, wt: Float = 0f) = LinearLayout.LayoutParams(w, h, wt)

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

    private fun initTheme() {
        val mode = prefs.getInt("theme", 0)
        night = if (mode == 0) (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        else mode == 2
        if (night) {
            cBg = 0xFF0E0E10.toInt(); cSurface = 0xFF1C1C1E.toInt(); cText = 0xFFF2F2F7.toInt()
            cSub = 0xFF98989F.toInt(); cAccent = 0xFF0A84FF.toInt(); cLine = 0xFF2E2E32.toInt()
        } else {
            cBg = 0xFFF2F2F7.toInt(); cSurface = 0xFFFFFFFF.toInt(); cText = 0xFF1C1C1E.toInt()
            cSub = 0xFF8E8E93.toInt(); cAccent = 0xFF007AFF.toInt(); cLine = 0xFFE0E0E5.toInt()
        }
    }

    private fun lightBars() = if (night) 0 else
        View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

    // ---------- lifecycle ----------
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        prefs = getSharedPreferences("voxen", 0)
        adblock = prefs.getBoolean("adblock", true)
        // Android 7 ke bawah: mode hemat aktif otomatis agar halaman lebih lancar (bisa dimatikan di Pengaturan)
        lite = prefs.getBoolean("lite", Build.VERSION.SDK_INT <= Build.VERSION_CODES.N)
        jsOn = prefs.getBoolean("js", true)
        textPct = prefs.getInt("textPct", 100)
        remoteDbg = prefs.getBoolean("remoteDbg", false)
        WebView.setWebContentsDebuggingEnabled(remoteDbg)
        initTheme()
        window.statusBarColor = cBg
        window.navigationBarColor = if (!night && Build.VERSION.SDK_INT < 26) Color.BLACK else cSurface
        window.setBackgroundDrawable(Glass.Aurora(night))
        window.decorView.systemUiVisibility = lightBars()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = Glass.Aurora(night) }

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
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = Glass.panel(context, night, 23); setPadding(dp(14), 0, dp(4), 0)
            addView(lock, lp(dp(16), dp(16))); addView(url, lp(0, -1, 1f)); addView(reload, lp(dp(38), dp(38)))
        }
        root.addView(FrameLayout(this).apply {
            setPadding(dp(10), dp(8), dp(10), dp(6))
            addView(pill, FrameLayout.LayoutParams(-1, dp(46)))
        }, lp(-1, -2))

        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; progressTintList = ColorStateList.valueOf(cAccent)
            progressBackgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT); visibility = View.INVISIBLE
        }
        root.addView(bar, lp(-1, dp(2)))

        box = FrameLayout(this)
        box.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) { o.setRoundRect(0, 0, v.width, v.height, dp(18).toFloat()) } }
        box.clipToOutline = true
        root.addView(box, lp(-1, 0, 1f).apply { leftMargin = dp(4); rightMargin = dp(4) })

        tabBtn = TextView(this).apply {
            textSize = 11f; typeface = MED; setTextColor(cText); gravity = Gravity.CENTER
            background = rect(0, 6, cText, 2)
        }
        val tabWrap = FrameLayout(this).apply {
            ripple(this); setOnClickListener { tabsDialog() }
            addView(tabBtn, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
        }
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; background = Glass.panel(context, night, 28)
            addView(icon(R.drawable.ic_back, cText) { if (canBackNav()) back() }, lp(0, -1, 1f))
            addView(icon(R.drawable.ic_forward, cText) {
                if (cur.canGoForward()) { homeTabs.remove(cur); homeView.visibility = View.GONE; cur.goForward() } }, lp(0, -1, 1f))
            addView(icon(R.drawable.ic_home, cText) { showHome() }, lp(0, -1, 1f))
            addView(tabWrap, lp(0, -1, 1f))
            addView(icon(R.drawable.ic_more, cText) { menu() }, lp(0, -1, 1f))
        }, lp(-1, dp(56)).apply { setMargins(dp(14), dp(6), dp(14), dp(8)) })

        homeView = buildHome()
        setContentView(root)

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
        super.onPause(); tabs.forEach { it.onPause() }; saveSession(); CookieManager.getInstance().flush() }
    override fun onResume() { super.onResume(); cur.onResume() }
    override fun onDestroy() { tabs.forEach { it.destroy() }; super.onDestroy() }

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

    internal fun openUrl(u: String) {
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

    internal fun fullUrl() = if (cur in homeTabs) "" else (urlOf[cur] ?: pending[cur] ?: "")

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
        homeTabs.remove(w); urlOf.remove(w); pending.remove(w); box.removeView(w); w.destroy()
        if (tabs.isEmpty()) newTab(null)
        else if (w === cur) show(tabs[minOf(i, tabs.size - 1)])
        else refreshChrome()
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
                CookieManager.getInstance().flush()   // sesi login langsung ditulis ke penyimpanan
                pendingFill?.let { (id, since) ->
                    val a = accounts.all().find { it.id == id }
                    if (a == null || System.currentTimeMillis() - since > 60000) pendingFill = null
                    else if (v === cur) v.postDelayed({ if (pendingFill?.first == id && v in tabs) fillAccount(a, false, v) }, 800)
                }
            }
            override fun doUpdateVisitedHistory(v: WebView, u: String, r: Boolean) {
                urlOf[v] = u; if (v === cur) refreshChrome()
            }
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val s = r.url.toString()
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
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
    }

    private fun hideCustom() {
        val v = customView ?: return
        (v.parent as? ViewGroup)?.removeView(v); customView = null
        customCb?.onCustomViewHidden(); customCb = null
        window.decorView.systemUiVisibility = lightBars()
    }

    override fun onActivityResult(rq: Int, rs: Int, d: Intent?) {
        if (rq == 77) { fileCb?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(rs, d)); fileCb = null }
        else super.onActivityResult(rq, rs, d)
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

    // ---------- icons (favicon & ikon layar utama) ----------
    private fun faviconUrl(host: String) = "https://www.google.com/s2/favicons?sz=128&domain=" + Uri.encode(host)

    private fun fetchBitmap(src: String): Bitmap? = try {
        val c = java.net.URL(src).openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 6000; c.readTimeout = 6000; c.instanceFollowRedirects = true
        c.inputStream.use { BitmapFactory.decodeStream(it) }
    } catch (e: Exception) { null }

    /** Ambil favicon di background, lalu tampilkan di UI utama. Hasil di-cache. */
    private fun loadIcon(host: String, onOk: (Bitmap) -> Unit) {
        iconCache[host]?.let { onOk(it); return }
        iconIo.execute {
            val b = fetchBitmap(faviconUrl(host))
            if (b != null) { iconCache[host] = b; runOnUiThread { onOk(b) } }
        }
    }

    /** Ikon huruf (dipakai jika favicon tidak bisa diambil). */
    private fun letterBitmap(s: String): Bitmap {
        val bmp = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cAccent }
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

    // ---------- UI: sheets & rows ----------
    private fun rowView(r: Row): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(20), dp(6), dp(8), dp(6)); minimumHeight = dp(48); ripple(this, false)
        if (r.icon != 0) addView(ImageView(context).apply { setImageResource(r.icon); setColorFilter(cSub) },
            lp(dp(24), dp(24)).apply { rightMargin = dp(16) })
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(context).apply { text = r.title; textSize = 15f; setTextColor(cText)
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
            if (r.sub != null) addView(TextView(context).apply { text = r.sub; textSize = 11f; setTextColor(cSub)
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        }
        addView(col, lp(0, -2, 1f))
        if (r.onClose != null) addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_close); setColorFilter(cSub); scaleType = ImageView.ScaleType.CENTER
            ripple(this); setOnClickListener { r.onClose?.invoke() } }, lp(dp(40), dp(40)))
        setOnClickListener { r.onClick() }
    }

    internal fun rowList(rows: List<Row>) = ListView(this).apply {
        divider = null
        adapter = object : ArrayAdapter<Row>(this@MainActivity, 0, rows) {
            override fun getView(p: Int, c: View?, g: ViewGroup): View = rowView(getItem(p)!!)
        }
    }

    internal fun sheet(title: String?, body: View, actions: List<Pair<String, () -> Unit>> = emptyList(), h: Float = 0f): Dialog {
        val d = Dialog(this); d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, dp(4))
            background = Glass.sheet(context, night)
        }
        col.addView(View(this).apply { background = rect(cLine, 2) },
            lp(dp(36), dp(4)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(8) })
        if (title != null) col.addView(TextView(this).apply {
            text = title; textSize = 16f; typeface = MED; setTextColor(cText)
            setPadding(dp(20), dp(2), dp(20), dp(8)) })
        body.background = Glass.panel(this, night, 20); body.clipToOutline = true
        col.addView(body, (if (h > 0f) lp(-1, 0, 1f) else lp(-1, -2)).apply { leftMargin = dp(12); rightMargin = dp(12) })
        if (actions.isNotEmpty()) col.addView(LinearLayout(this).apply {
            gravity = Gravity.END; setPadding(dp(8), dp(6), dp(8), dp(6))
            for ((l, f) in actions) addView(TextView(context).apply {
                text = l; setTextColor(cAccent); textSize = 14f; typeface = MED
                setPadding(dp(14), dp(10), dp(14), dp(10)); background = Glass.panel(context, night, 20)
                setOnClickListener { f() } }, lp(-2, -2).apply { leftMargin = dp(8) })
        })
        d.setContentView(col)
        d.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT)); setGravity(Gravity.BOTTOM)
            setLayout(-1, if (h > 0f) (resources.displayMetrics.heightPixels * h).toInt() else -2)
            setWindowAnimations(android.R.style.Animation_InputMethod)
        }
        Glass.blur(d); d.show(); return d
    }

    internal fun emptyText(s: String) = TextView(this).apply {
        text = s; setTextColor(cSub); gravity = Gravity.CENTER; setPadding(0, dp(40), 0, dp(40)) }

    internal fun glassField(h: String, value: String) = EditText(this).apply {
        hint = h; setText(value); setTextColor(cText); setHintTextColor(cSub); setSingleLine(); textSize = 15f
        background = Glass.panel(context, night, 14); setPadding(dp(14), dp(12), dp(14), dp(12))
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

    private fun tabsDialog() {
        var d: Dialog? = null
        val rows = tabs.mapIndexed { i, w ->
            val u = if (w in homeTabs) "Beranda" else (urlOf[w] ?: pending[w] ?: "Beranda")
            val t = (if (w === cur) "● " else "") +
                (if (w in homeTabs) "Tab baru" else (w.title?.takeIf { it.isNotBlank() } ?: u))
            Row(0, t, u, { d?.dismiss(); closeTab(i); tabsDialog() }, { d?.dismiss(); show(w) })
        }
        d = sheet("Tab (${tabs.size})", rowList(rows),
            listOf(act("Tab baru") { d?.dismiss(); newTab(null) }, act("Tutup") { d?.dismiss() }), 0.6f)
    }

    // ---------- menu utama ----------
    private fun menu() {
        var d: Dialog? = null
        val desk = cur.tag == true
        fun r(ic: Int, t: String, sub: String? = null, f: () -> Unit) = Row(ic, t, sub, null) { d?.dismiss(); f() }
        val items = listOf(
            r(R.drawable.ic_add, "Tab baru") { newTab(null) },
            r(R.drawable.ic_star_border, "Tambah bookmark") {
                val u = urlOf[cur] ?: ""
                if (cur !in homeTabs && u.startsWith("http")) { push("bookmarks", cur.title ?: u, u); toast("Disimpan") } },
            r(R.drawable.ic_star, "Bookmark") { showList("Bookmark", "bookmarks", R.drawable.ic_star) },
            r(R.drawable.ic_lock, "Akun", "Simpan akun, isi login, keluar") { accountsSheet() },
            r(R.drawable.ic_history, "Riwayat") { showList("Riwayat", "history", R.drawable.ic_history) },
            r(R.drawable.ic_download, "Unduhan") { showList("Unduhan", "downloads", R.drawable.ic_download) },
            r(R.drawable.ic_search, "Cari di halaman") { findSheet() },
            r(R.drawable.ic_home, "Tambah ke layar utama", "Ikon situs muncul di layar HP") { addToHome() },
            r(R.drawable.ic_desktop, "Situs desktop: ${if (desk) "aktif" else "mati"}") {
                cur.tag = !desk; cur.settings.userAgentString = if (!desk) DESKTOP_UA else null
                if (cur !in homeTabs) cur.reload() },
            r(R.drawable.ic_share, "Bagikan halaman") {
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, fullUrl()), "Bagikan")) },
            r(R.drawable.ic_extension, "Ekstensi", "Script & CSS buatan sendiri per situs") { extSheet() },
            r(R.drawable.ic_code, "DevTools", "Konsol, elemen HTML, info, dan JavaScript") { devtoolsSheet() },
            r(R.drawable.ic_settings, "Pengaturan", "Tema, blokir iklan, mode hemat, dll") { settingsSheet() }
        )
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; items.forEach { addView(rowView(it)) } }
        d = sheet(null, ScrollView(this).apply { addView(list) }, h = 0.7f)
    }

    // ---------- pengaturan ----------
    private fun settingsSheet() {
        var d: Dialog? = null
        fun on(b: Boolean) = if (b) "aktif" else "mati"
        fun r(ic: Int, t: String, sub: String? = null, reopen: Boolean = true, f: () -> Unit) =
            Row(ic, t, sub, null) { d?.dismiss(); f(); if (reopen) settingsSheet() }
        val themeName = arrayOf("Otomatis", "Terang", "Gelap")[prefs.getInt("theme", 0)]
        val items = listOf(
            r(R.drawable.ic_contrast, "Tema: $themeName", "Otomatis, terang, atau gelap", false) {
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
            r(R.drawable.ic_delete, "Hapus data penjelajahan", "Cache dan riwayat. Akun tetap masuk") {
                // Cookie & penyimpanan situs sengaja dipertahankan; logout hanya lewat Akun > Keluar
                cur.clearCache(true); tabs.forEach { it.clearHistory(); it.clearFormData() }
                prefs.edit().remove("history").apply(); toast("Riwayat dihapus, akun tetap masuk") },
            r(0, "Perangkat", "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", false) { }
        )
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; items.forEach { addView(rowView(it)) } }
        d = sheet("Pengaturan", ScrollView(this).apply { addView(list) }, h = 0.75f)
    }

    // ---------- cari di halaman ----------
    private fun findSheet() {
        if (cur in homeTabs) { toast("Buka situs dulu"); return }
        var d: Dialog? = null
        val info = TextView(this).apply { setTextColor(cSub); textSize = 12f; setPadding(dp(4), dp(6), dp(4), dp(4)) }
        val input = EditText(this).apply {
            hint = "Cari teks di halaman"; setTextColor(cText); setHintTextColor(cSub)
            background = rect(cBg, 12, cLine); setPadding(dp(12), dp(10), dp(12), dp(10))
            setSingleLine(); textSize = 15f; imeOptions = EditorInfo.IME_ACTION_SEARCH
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
    private data class Ext(val name: String, val host: String, val css: String, val js: String, val on: Boolean)

    private fun defaultExts() = listOf(
        Ext("Mode gelap paksa", "", "html{filter:invert(1) hue-rotate(180deg)} img,video,picture{filter:invert(1) hue-rotate(180deg)}", "", false),
        Ext("Sembunyikan banner cookie", "", "[id*=cookie i],[class*=cookie i],[id*=consent i],[class*=consent i]{display:none !important}", "", false),
        Ext("Contoh JS: judul berawalan [VX]", "", "", "if(!document.title.startsWith('[VX] ')) document.title='[VX] '+document.title;", false)
    )

    private fun loadExts(): MutableList<Ext> {
        val raw = prefs.getString("exts", null) ?: return defaultExts().toMutableList().also { saveExts(it) }
        val a = JSONArray(raw)
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Ext(o.getString("name"), o.optString("host"), o.optString("css"), o.optString("js"), o.optBoolean("on", true))
        }.toMutableList()
    }

    private fun saveExts(list: List<Ext>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("name", it.name).put("host", it.host)
            .put("css", it.css).put("js", it.js).put("on", it.on)) }
        prefs.edit().putString("exts", a.toString()).apply()
    }

    private fun extMatch(e: Ext, u: String): Boolean {
        if (e.host.isBlank()) return true
        val h = Uri.parse(u).host ?: return false
        return h == e.host || h.endsWith("." + e.host)
    }

    private fun injectExtensions(v: WebView, u: String) {
        if (!u.startsWith("http")) return
        for (e in loadExts()) {
            if (!e.on || !extMatch(e, u)) continue
            if (e.css.isNotBlank()) v.evaluateJavascript(
                "(function(){var s=document.createElement('style');s.textContent=" + JSONObject.quote(e.css) +
                    ";(document.head||document.documentElement).appendChild(s)})();", null)
            if (e.js.isNotBlank()) v.evaluateJavascript("(function(){\n" + e.js + "\n})();", null)
        }
    }

    private fun extSheet() {
        var d: Dialog? = null
        val list = loadExts()
        val rows = list.mapIndexed { i, e ->
            Row(R.drawable.ic_extension, (if (e.on) "● " else "○ ") + e.name,
                (if (e.host.isBlank()) "Semua situs" else e.host) +
                    (if (e.css.isNotBlank()) " · CSS" else "") + (if (e.js.isNotBlank()) " · JS" else ""),
                { list.removeAt(i); saveExts(list); d?.dismiss(); extSheet() },
                { list[i] = e.copy(on = !e.on); saveExts(list); d?.dismiss(); extSheet()
                  if (cur !in homeTabs) cur.reload() })
        }
        val body: View = if (rows.isEmpty()) TextView(this).apply {
            text = "Belum ada ekstensi"; setTextColor(cSub); gravity = Gravity.CENTER; setPadding(0, dp(40), 0, dp(40)) }
        else rowList(rows)
        d = sheet("Ekstensi", body, listOf(
            act("Tambah") { d?.dismiss(); extEditor() },
            act("Tutup") { d?.dismiss() }), 0.7f)
    }

    private fun extEditor() {
        var d: Dialog? = null
        fun field(h: String, lines: Int = 1) = EditText(this).apply {
            hint = h; setTextColor(cText); setHintTextColor(cSub); background = rect(cBg, 12, cLine)
            setPadding(dp(12), dp(10), dp(12), dp(10)); textSize = 14f; typeface = Typeface.MONOSPACE
            minLines = lines; if (lines == 1) setSingleLine()
            if (lines > 1) gravity = Gravity.TOP
        }
        val nameF = field("Nama ekstensi")
        val hostF = field("Situs (mis. youtube.com, kosong = semua)")
        val cssF = field("CSS (opsional)", 3)
        val jsF = field("JavaScript (opsional)", 4)
        val body = ScrollView(this).apply {
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(4), dp(20), dp(4))
                addView(nameF, lp(-1, -2))
                addView(hostF, lp(-1, -2).apply { topMargin = dp(8) })
                addView(cssF, lp(-1, -2).apply { topMargin = dp(8) })
                addView(jsF, lp(-1, -2).apply { topMargin = dp(8) })
            })
        }
        d = sheet("Ekstensi baru", body, listOf(
            act("Batal") { d?.dismiss(); extSheet() },
            act("Simpan") {
                val n = nameF.text.toString().trim()
                if (n.isEmpty()) { toast("Isi nama dulu"); return@act }
                val h = hostF.text.toString().trim().lowercase().removePrefix("https://").removePrefix("http://")
                    .removePrefix("www.").trimEnd('/')
                val list = loadExts()
                list.add(Ext(n, h, cssF.text.toString(), jsF.text.toString(), true))
                saveExts(list); d?.dismiss(); toast("Ekstensi disimpan"); extSheet()
            }), 0.8f)
    }

    // ---------- DevTools ----------
    private fun addConsole(level: String, msg: String) {
        synchronized(consoleMsgs) {
            consoleMsgs.add("[$level] $msg")
            if (consoleMsgs.size > 300) consoleMsgs.removeAt(0)
        }
    }

    private fun devtoolsSheet() {
        var d: Dialog? = null
        val rows = listOf(
            Row(R.drawable.ic_code, "Konsol", "${synchronized(consoleMsgs) { consoleMsgs.size }} pesan", null) { d?.dismiss(); consoleSheet() },
            Row(R.drawable.ic_code, "Elemen", "HTML halaman yang sedang dibuka", null) { d?.dismiss(); htmlSheet() },
            Row(R.drawable.ic_info, "Info halaman", "URL, mesin web, status fitur", null) { d?.dismiss(); infoSheet() },
            Row(R.drawable.ic_code, "Jalankan JavaScript", "Eval kode di halaman aktif", null) { d?.dismiss(); evalSheet() }
        )
        d = sheet("DevTools", rowList(rows), listOf(act("Tutup") { d?.dismiss() }), 0.6f)
    }

    private fun mono(): TextView = TextView(this).apply {
        setTextColor(cText); typeface = Typeface.MONOSPACE; textSize = 12f; setTextIsSelectable(true)
        setPadding(dp(16), dp(8), dp(16), dp(8)) }

    private fun consoleSheet() {
        var d: Dialog? = null
        val tv = mono()
        fun fill() {
            val snap = synchronized(consoleMsgs) { consoleMsgs.toList() }
            tv.text = if (snap.isEmpty()) "Konsol kosong. Pesan console.log dari halaman akan muncul di sini." else snap.joinToString("\n\n")
        }
        fill()
        d = sheet("Konsol", ScrollView(this).apply { addView(tv) }, listOf(
            act("Hapus") { synchronized(consoleMsgs) { consoleMsgs.clear() }; d?.dismiss(); consoleSheet() },
            act("Muat ulang") { d?.dismiss(); consoleSheet() },
            act("Tutup") { d?.dismiss() }), 0.75f)
    }

    private fun decodeJs(raw: String?): String = try {
        if (raw == null || raw == "null") "" else JSONArray("[$raw]").getString(0)
    } catch (e: Exception) { raw ?: "" }

    private fun htmlSheet() {
        if (cur in homeTabs) { toast("Buka situs dulu"); return }
        var d: Dialog? = null
        val tv = mono().apply { text = "Memuat HTML..." }
        var html = ""
        cur.evaluateJavascript("document.documentElement.outerHTML.slice(0, 40000)") { raw ->
            html = decodeJs(raw); tv.text = html.ifEmpty { "HTML tidak tersedia" }
        }
        d = sheet("Elemen (HTML)", ScrollView(this).apply { addView(tv) }, listOf(
            act("Salin") {
                (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                    .setPrimaryClip(android.content.ClipData.newPlainText("html", html))
                toast("HTML disalin") },
            act("Tutup") { d?.dismiss() }), 0.8f)
    }

    private fun infoSheet() {
        val c = cur
        val text = listOf(
            "URL: " + (c.url ?: "-"),
            "Judul: " + (c.title ?: "-"),
            "Mesin web: Chrome $wvVer",
            "User-Agent: " + WebSettings.getDefaultUserAgent(this),
            "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            "JavaScript: " + (if (jsOn) "aktif" else "mati"),
            "Blokir iklan: " + (if (adblock) "aktif" else "mati"),
            "Mode hemat: " + (if (lite) "aktif" else "mati"),
            "Remote debugging: " + (if (remoteDbg) "aktif" else "mati"),
            "Tab terbuka: ${tabs.size}",
            "Ekstensi aktif: ${loadExts().count { it.on }}"
        ).joinToString("\n\n")
        var d: Dialog? = null
        d = sheet("Info halaman", ScrollView(this).apply { addView(mono().apply { this.text = text }) },
            listOf(act("Tutup") { d?.dismiss() }), 0.7f)
    }

    private fun evalSheet() {
        if (cur in homeTabs) { toast("Buka situs dulu"); return }
        var d: Dialog? = null
        val out = mono().apply { text = "Hasil akan muncul di sini" }
        val input = EditText(this).apply {
            hint = "contoh: document.title"; setTextColor(cText); setHintTextColor(cSub)
            background = rect(cBg, 12, cLine); setPadding(dp(12), dp(10), dp(12), dp(10))
            typeface = Typeface.MONOSPACE; textSize = 13f; minLines = 3; gravity = Gravity.TOP
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), 0, dp(16), 0)
            addView(input, lp(-1, -2))
            addView(ScrollView(context).apply { addView(out) }, lp(-1, 0, 1f).apply { topMargin = dp(8) })
        }
        d = sheet("Jalankan JavaScript", body, listOf(
            act("Jalankan") {
                val code = input.text.toString()
                if (code.isBlank()) return@act
                cur.evaluateJavascript(code) { res -> out.text = "Hasil: " + (if (res == "null") "undefined/null" else res) }
            },
            act("Tutup") { d?.dismiss() }), 0.8f)
    }

    // ---------- beranda native ----------
    private fun buildHome(): View {
        val sv = ScrollView(this).apply { background = Glass.Aurora(night); isFillViewport = true }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(16)) }
        val banner = FrameLayout(this).apply {
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, o: Outline) { o.setRoundRect(0, 0, v.width, v.height, dp(18).toFloat()) } }
            clipToOutline = true
        }
        banner.addView(ImageView(this).apply { setImageResource(R.drawable.banner); scaleType = ImageView.ScaleType.CENTER_CROP },
            FrameLayout.LayoutParams(-1, -1))
        fun tv(t: String, sz: Float, c: Int, top: Int = 0) = TextView(this).apply {
            text = t; textSize = sz; setTextColor(c); setPadding(0, top, 0, 0) }
        val txt = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(36), dp(14), dp(12))
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x00000000, 0xCC000000.toInt()))
            addView(tv("VOXEN", 22f, Color.WHITE).apply { typeface = MED; letterSpacing = 0.2f })
            addView(tv("Browser ringan & cepat. Multi-tab, riwayat, bookmark, unduhan, blokir iklan, tema terang/gelap.", 12f, 0xCCFFFFFF.toInt(), dp(2)))
            addView(tv("by honysepele x devnsepele", 11f, 0xFF9CC4FF.toInt(), dp(6)))
        }
        banner.addView(txt, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        col.addView(banner, lp(-1, dp(150)))

        val sites = listOf(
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
        for (r in 0 until 3) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (c in 0 until 4) {
                val (n, u) = sites[r * 4 + c]
                val item = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(0, dp(10), 0, dp(6)); ripple(this, false); setOnClickListener { openUrl(u) }
                }
                val circle = FrameLayout(this).apply {
                    background = Glass.panel(context, night, 17)
                }
                val letter = TextView(this).apply {
                    text = n.substring(0, 1); textSize = 18f; typeface = MED
                    setTextColor(cAccent); gravity = Gravity.CENTER
                }
                val img = ImageView(this).apply {
                    visibility = View.GONE; scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(dp(9), dp(9), dp(9), dp(9))
                }
                circle.addView(letter, FrameLayout.LayoutParams(-1, -1))
                circle.addView(img, FrameLayout.LayoutParams(-1, -1))
                item.addView(circle, lp(dp(54), dp(54)))
                item.addView(TextView(this).apply { text = n; textSize = 11f; setTextColor(cSub); gravity = Gravity.CENTER
                    maxLines = 1; setPadding(0, dp(6), 0, 0) }, lp(-2, -2))
                // Logo situs (favicon) menggantikan huruf bila berhasil diambil
                loadIcon(Uri.parse(u).host ?: n) { bmp ->
                    img.setImageBitmap(bmp); img.visibility = View.VISIBLE; letter.visibility = View.GONE
                }
                row.addView(item, lp(0, -2, 1f))
            }
            col.addView(row, lp(-1, -2).apply { topMargin = if (r == 0) dp(14) else 0 })
        }
        sv.addView(col)
        return sv
    }
}

package com.voxen.browser

import android.app.AlertDialog
import android.app.Dialog
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.text.InputType
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject

private const val WIPE_JS = "try{localStorage.clear();sessionStorage.clear();" +
    "if(indexedDB.databases)indexedDB.databases().then(function(l){l.forEach(function(d){indexedDB.deleteDatabase(d.name)})})}catch(e){}"

private const val FIND_JS = "var seen=function(e){return e.offsetParent!==null&&!e.disabled&&!e.readOnly};" +
    "var all=Array.prototype.slice.call(document.querySelectorAll('input')).filter(seen);" +
    "var p=all.filter(function(e){return e.type==='password'})[0];" +
    "var t=all.filter(function(e){return /^(text|email|tel)$/.test(e.type)});" +
    "var u=t.filter(function(e){return /user|email|login|phone|identifier/i.test(e.name+' '+e.id+' '+e.autocomplete)})[0];" +
    "if(!u&&p)u=t.filter(function(e){return e.compareDocumentPosition(p)&4}).pop();"

private fun sameSite(pageHost: String?, host: String): Boolean {
    val h = pageHost?.lowercase() ?: return false
    return host.isNotEmpty() && (h == host || h.endsWith(".$host"))
}

internal fun MainActivity.accountsSheet() {
    var d: Dialog? = null
    val list = accounts.all()
    val body: View = if (list.isEmpty()) emptyText("Belum ada akun tersimpan")
    else rowList(list.map { a ->
        Row(R.drawable.ic_lock, a.name, listOf(a.user, a.host).filter { it.isNotEmpty() }.joinToString(" · "), null) {
            d?.dismiss(); accountDetail(a)
        }
    })
    d = sheet("Akun", body, listOf(
        act("Tambah") { d?.dismiss(); accountEditor(null) },
        act("Dari halaman ini") { d?.dismiss(); accountFromPage() },
        act("Tutup") { d?.dismiss() }), 0.7f)
}

private fun MainActivity.accountDetail(a: Account) {
    var d: Dialog? = null
    fun r(ic: Int, t: String, sub: String? = null, f: () -> Unit) = Row(ic, t, sub, null) { d?.dismiss(); f() }
    val rows = mutableListOf<Row>()
    if (a.host.isNotEmpty()) {
        rows.add(r(R.drawable.ic_forward, "Buka situs", "Kolom login diisi otomatis jika belum masuk") {
            pendingFill = a.id to System.currentTimeMillis(); openUrl(a.url) })
        rows.add(r(R.drawable.ic_lock, "Isi di halaman ini") { fillAccount(a, true) })
    }
    if (a.user.isNotEmpty()) rows.add(r(R.drawable.ic_share, "Salin username") { copy(a.user, false) })
    if (a.secret.isNotEmpty()) rows.add(r(R.drawable.ic_share, "Salin password") {
        accounts.open(a.secret)?.let { copy(it, true) } ?: toast("Password tidak bisa dibuka, simpan ulang") })
    rows.add(r(R.drawable.ic_settings, "Ubah") { accountEditor(a) })
    if (a.host.isNotEmpty()) rows.add(r(R.drawable.ic_close, "Keluar", "Akhiri sesi login di ${a.host}") {
        confirm("Keluar dari ${a.host}?", "Semua sesi login di situs ini akan diakhiri.", "Keluar") { logout(a) } })
    rows.add(r(R.drawable.ic_delete, "Hapus dari daftar", "Sesi login di situs tidak ikut keluar") {
        confirm("Hapus ${a.name}?", "Data akun tersimpan ini akan dihapus.", "Hapus") {
            accounts.delete(a.id); accountsSheet() } })
    d = sheet(a.name, rowList(rows), listOf(act("Kembali") { d?.dismiss(); accountsSheet() }), 0.7f)
}

private fun MainActivity.confirm(title: String, msg: String, yes: String, f: () -> Unit) {
    AlertDialog.Builder(this).setTitle(title).setMessage(msg)
        .setPositiveButton(yes) { _, _ -> f() }.setNegativeButton("Batal", null).show()
}

private fun MainActivity.copy(s: String, sensitive: Boolean) {
    val clip = ClipData.newPlainText("akun", s)
    if (sensitive && Build.VERSION.SDK_INT >= 24) clip.description.extras =
        PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
    toast("Disalin")
}

private fun MainActivity.accountFromPage() {
    val page = fullUrl()
    if (!page.startsWith("http")) { toast("Buka halaman login dulu"); accountsSheet(); return }
    val host = AccountStore.hostOf(page)
    cur.evaluateJavascript("(function(){$FIND_JS return JSON.stringify([u?u.value:'',p?p.value:''])})()") { raw ->
        var user = ""; var pass = ""
        try {
            val v = JSONArray(JSONArray("[$raw]").getString(0)); user = v.getString(0); pass = v.getString(1)
        } catch (e: Exception) {}
        accountEditor(null, host, page, user, pass)
    }
}

private fun MainActivity.accountEditor(
    old: Account?, name: String = "", url: String = "", user: String = "", pass: String = ""
) {
    var d: Dialog? = null
    val nameF = glassField("Nama akun (mis. Gmail kantor)", old?.name ?: name)
    val urlF = glassField("Alamat situs (boleh kosong)", old?.url ?: url)
    val userF = glassField("Username / email / nomor", old?.user ?: user)
    val passF = glassField(
        if (Build.VERSION.SDK_INT < 23) "Password tidak disimpan di Android 5"
        else if (old?.secret?.isNotEmpty() == true) "Password (kosong = tidak diubah)" else "Password (opsional)", pass)
    passF.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    passF.isEnabled = Build.VERSION.SDK_INT >= 23
    val body = ScrollView(this).apply {
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(4), dp(16), dp(4))
            for (f in listOf(nameF, urlF, userF, passF)) addView(f, lp(-1, -2).apply { bottomMargin = dp(8) })
        })
    }
    d = sheet(if (old == null) "Akun baru" else "Ubah akun", body, listOf(
        act("Batal") { d?.dismiss(); accountsSheet() },
        act("Simpan") {
            val n = nameF.text.toString().trim()
            if (n.isEmpty()) { toast("Isi nama dulu"); return@act }
            var u = urlF.text.toString().trim()
            if (u.isNotEmpty() && !u.contains("://")) u = "https://$u"
            val p = passF.text.toString()
            var secret = old?.secret ?: ""
            if (p.isNotEmpty()) secret = accounts.seal(p) ?: run { toast("Password gagal dienkripsi"); return@act }
            accounts.put(Account(old?.id ?: System.currentTimeMillis(), n, u, userF.text.toString().trim(), secret))
            d?.dismiss(); toast("Akun disimpan"); accountsSheet()
        }), 0.8f)
}

/** Isi form login. Hanya pada halaman HTTPS milik situs akun tersebut. */
internal fun MainActivity.fillAccount(a: Account, manual: Boolean, wv: WebView = cur) {
    val page = Uri.parse(wv.url ?: "")
    if (page.scheme != "https" || !sameSite(page.host, a.host)) {
        if (manual) toast("Halaman ini bukan situs ${a.host} (HTTPS)")
        return
    }
    if (!wv.settings.javaScriptEnabled) { if (manual) toast("Aktifkan JavaScript dulu"); return }
    val pass = accounts.open(a.secret) ?: ""
    val js = "(function(){if(location.hostname!==" + JSONObject.quote(page.host) + ")return 0;$FIND_JS" +
        "var set=function(e,v){if(!e||!v)return 0;" +
        "Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set.call(e,v);" +
        "e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}));return 1};" +
        "var a=set(u," + JSONObject.quote(a.user) + "),b=set(p," + JSONObject.quote(pass) + ");return b?2:a})()"
    wv.evaluateJavascript(js) { r ->
        if (r == "2") pendingFill = null
        if (manual && r == "0") toast("Kolom login tidak ditemukan")
    }
}

/** Satu-satunya jalan aplikasi mengakhiri sesi: tombol Keluar. */
private fun MainActivity.logout(a: Account) {
    val host = a.host
    pendingFill = null
    val open = tabs.filter { sameSite(Uri.parse(it.url ?: "").host, host) }
    open.forEach { it.stopLoading(); it.evaluateJavascript(WIPE_JS, null) }
    for (h in listOf(host, "www.$host")) {
        WebStorage.getInstance().deleteOrigin("https://$h")
        // WebView sementara dengan origin situs, untuk mengosongkan localStorage walau tidak ada tab terbuka
        val w = WebView(this)
        w.settings.javaScriptEnabled = true; w.settings.domStorageEnabled = true
        w.loadDataWithBaseURL("https://$h/", "<script>$WIPE_JS</script>", "text/html", "utf-8", null)
        box.postDelayed({ w.destroy() }, 3000)
    }
    box.postDelayed({
        expireCookies(listOf(a.url, "https://$host/", "https://www.$host/") + open.mapNotNull { it.url })
        open.filter { it in tabs }.forEach { it.reload() }
        toast("Sudah keluar dari $host")
    }, 500)
}

private fun expireCookies(urls: List<String>) {
    val cm = CookieManager.getInstance()
    for (u in urls.distinct()) {
        val h = Uri.parse(u).host ?: continue
        val parts = h.split(".")
        val domains = listOf("") + (0..parts.size - 2).map { "; Domain=." + parts.drop(it).joinToString(".") }
        cm.getCookie(u)?.split(";")?.forEach { c ->
            val n = c.substringBefore("=").trim()
            for (dom in domains) cm.setCookie(u, "$n=; Max-Age=0; Path=/; Secure$dom")
        }
    }
    cm.flush()
}

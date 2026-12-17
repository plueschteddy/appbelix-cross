package appbelix.cross

/*
 * Appbelix Cross: Android-Banner (Version 1). Eine Datei, keine Abhängigkeiten, nur Android-Standardklassen.
 * Benötigt in der Manifest-Datei: <uses-permission android:name="android.permission.INTERNET" />
 *
 * Einbau (Views, XML):   <appbelix.cross.CrossBannerView android:layout_width="match_parent" android:layout_height="wrap_content" />
 * Einbau (Compose):      AndroidView(factory = { CrossBannerView(it) }, modifier = Modifier.fillMaxWidth())
 *
 * Die Paketkennung deiner App wird automatisch erkannt. Der Banner bleibt unsichtbar, bis Werbung da ist.
 * Datenschutz: nichts wird auf dem Gerät gespeichert, keine Werbe-ID, keine Gerätekennung.
 * Klick öffnet nur die offizielle Play-Seite (URL wird hier aus der Paketkennung gebaut).
 */

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.Executors

class CrossBannerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    /** Platz im Layout, nur zur Auswertung (z. B. "main", "footer"). */
    var slot: String = "main"

    private class Ad(val id: String, val name: String, val text: String, val icon: String, val token: String)
    private class Pending(val ad: String, val token: String, val type: String, var n: Int)

    private val ui = Handler(Looper.getMainLooper())
    private val host: String = context.packageName
    private val lang: String = Locale.getDefault().language.ifEmpty { "de" }
    // Beschriftung „Anzeige“ und Knopf in der Gerätesprache, sonst Englisch. Android meldet teils "iw" und "in".
    private val labels: Pair<String, String> = LABELS[when (lang) { "iw" -> "he"; "in" -> "id"; else -> lang }] ?: ("Ad" to "Install")
    private var ads: List<Ad> = emptyList()
    private var idx = 0
    private val pending = LinkedHashMap<String, Pending>()
    private var counted = false
    private var visibleSince = 0L
    private var attached = false
    private var ticks = 0

    init {
        visibility = View.GONE
    }

    // ---------- Ablauf ----------
    private val tick = object : Runnable {
        override fun run() {
            if (!attached) return
            ticks++
            val now = System.currentTimeMillis()
            if (ads.isNotEmpty() && !counted) {
                if (isVisibleEnough()) {
                    if (visibleSince == 0L) visibleSince = now
                    if (now - visibleSince >= MIN_VISIBLE_MS) {
                        counted = true // je Anzeige-Phase genau eine gültige Einblendung
                        addEvent(ads[idx % ads.size], "view")
                    }
                } else {
                    visibleSince = 0L
                }
            }
            if (ticks % ROTATE_TICKS == 0 && ads.size > 1) {
                idx = (idx + 1) % ads.size
                show()
            } else if (ticks % ROTATE_TICKS == 0 && ads.size == 1) {
                counted = false
                visibleSince = 0L
            }
            if (ticks % FLUSH_TICKS == 0) flush()
            if (ticks % REFRESH_TICKS == 0) load()
            ui.postDelayed(this, TICK_MS)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attached = true
        ticks = 0
        load()
        ui.postDelayed(tick, TICK_MS)
    }

    override fun onDetachedFromWindow() {
        attached = false
        ui.removeCallbacks(tick)
        flush()
        super.onDetachedFromWindow()
    }

    private fun isVisibleEnough(): Boolean {
        if (!isShown || !hasWindowFocus() || width == 0 || height == 0) return false
        val r = Rect()
        if (!getGlobalVisibleRect(r)) return false
        return r.width().toLong() * r.height() >= width.toLong() * height / 2
    }

    // ---------- Netz (immer im Hintergrund) ----------
    private fun load() {
        val url = BASE + "/cross/v1/ads?host=" + enc(host) + "&lang=" + enc(lang) + "&slot=" + enc(slot) + "&sdk=" + SDK
        io.execute {
            val list = try {
                val j = JSONObject(httpGet(url))
                val arr: JSONArray = if (j.optBoolean("ok")) j.optJSONArray("ads") ?: JSONArray() else JSONArray()
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val id = o.optString("id")
                    val token = o.optString("token")
                    if (!PKG.matches(id) || token.isEmpty()) null
                    else Ad(id, o.optString("name"), o.optString("text"), o.optString("icon"), token)
                }
            } catch (e: Exception) {
                emptyList()
            }
            ui.post {
                if (!attached) return@post
                ads = list
                idx = 0
                show()
            }
        }
    }

    private fun flush() {
        if (pending.isEmpty()) return
        val events = JSONArray()
        pending.values.forEach {
            events.put(JSONObject().put("ad", it.ad).put("token", it.token).put("type", it.type).put("n", it.n))
        }
        pending.clear()
        val body = JSONObject().put("host", host).put("sdk", SDK).put("slot", slot).put("events", events).toString()
        io.execute {
            try { httpPost("$BASE/cross/v1/events", body) } catch (e: Exception) { /* Meldung geht verloren, kein Absturz */ }
        }
    }

    private fun addEvent(ad: Ad, type: String) {
        val k = ad.id + "|" + type
        val p = pending[k] ?: Pending(ad.id, ad.token, type, 0).also { pending[k] = it }
        p.n += 1
    }

    // ---------- Zeichnen ----------
    private fun dp(v: Int): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
    private fun round(color: Int, radiusDp: Int, stroke: Int? = null): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
        if (stroke != null) setStroke(dp(1), stroke)
    }

    private fun show() {
        removeAllViews()
        if (ads.isEmpty()) { visibility = View.GONE; return }
        visibility = View.VISIBLE
        val ad = ads[idx % ads.size]
        counted = false
        visibleSince = 0L
        val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val bg = if (dark) Color.parseColor("#1F2227") else Color.WHITE
        val bd = if (dark) Color.parseColor("#333842") else Color.parseColor("#DDE0E5")
        val tx = if (dark) Color.parseColor("#ECEEF1") else Color.parseColor("#1C1E21")
        val sub = if (dark) Color.parseColor("#AAB0BB") else Color.parseColor("#555B66")
        val pillBg = if (dark) Color.parseColor("#343944") else Color.parseColor("#E3E6EC")
        val btnBg = if (dark) Color.parseColor("#4C74FF") else Color.parseColor("#2F5BEA")

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            clipToPadding = false
            background = round(bg, 12, bd)
            isClickable = true
            setOnClickListener { open(ad) }
        }

        val iconView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = round(pillBg, 11)
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(dp(60), dp(60)).apply { topMargin = -dp(8); bottomMargin = -dp(8); marginStart = -dp(8) } // ragt in den Rand, Banner wird nicht höher
        }
        card.addView(iconView)
        if (ad.icon.startsWith(ICON_HOST)) {
            io.execute {
                val bmp: Bitmap? = try { URL(ad.icon).openStream().use { BitmapFactory.decodeStream(it) } } catch (e: Exception) { null }
                if (bmp != null) ui.post { if (attached) iconView.setImageBitmap(bmp) }
            }
        }

        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(10); marginEnd = dp(10) }
        }
        val top = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(TextView(context).apply {
            text = ad.name
            setTextColor(tx)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        top.addView(TextView(context).apply {
            text = labels.first
            setTextColor(sub)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setPadding(dp(5), dp(1), dp(5), dp(1))
            background = round(pillBg, 8)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(6) }
        })
        col.addView(top)
        col.addView(TextView(context).apply {
            text = ad.text
            setTextColor(sub)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(2), 0, 0)
        })
        card.addView(col)

        // Der Knopf ist bewusst klein: Titel und Beschreibung bekommen den meisten Platz.
        card.addView(TextView(context).apply {
            text = labels.second
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            setPadding(dp(9), dp(4), dp(9), dp(4))
            background = round(btnBg, 7)
        })
        addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    private fun open(ad: Ad) {
        if (!PKG.matches(ad.id)) return
        addEvent(ad, "click")
        flush()
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + enc(ad.id)))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) { /* kein Browser oder Play Store: nichts tun */ }
    }

    companion object {
        private val LABELS = mapOf(
            "de" to ("Anzeige" to "Installieren"),
            "nl" to ("Advertentie" to "Installeren"),
            "sv" to ("Annons" to "Installera"),
            "fr" to ("Annonce" to "Installer"),
            "es" to ("Anuncio" to "Instalar"),
            "pt" to ("Anúncio" to "Instalar"),
            "id" to ("Iklan" to "Instal"),
            "ru" to ("Реклама" to "Установить"),
            "uk" to ("Реклама" to "Установити"),
            "ro" to ("Reclamă" to "Instalează"),
            "hu" to ("Hirdetés" to "Telepítés"),
            "cs" to ("Reklama" to "Instalovat"),
            "el" to ("Διαφήμιση" to "Εγκατάσταση"),
            "ja" to ("広告" to "インストール"),
            "ar" to ("إعلان" to "تثبيت"),
            "he" to ("מודעה" to "התקנה"),
            "ur" to ("اشتہار" to "انسٹال کریں"),
            "hi" to ("विज्ञापन" to "इंस्टॉल करें"),
            "bn" to ("বিজ্ঞাপন" to "ইনস্টল করুন"),
            "ml" to ("പരസ്യം" to "ഇൻസ്റ്റാൾ"),
            "kn" to ("ಜಾಹೀರಾತು" to "ಇನ್‌ಸ್ಟಾಲ್"),
            "my" to ("ကြော်ငြာ" to "ထည့်သွင်းရန်"),
            "km" to ("ពាណិជ្ជកម្ម" to "ដំឡើង"),
        )
        private const val BASE = "https://promotion-platform-app.web.app"
        private const val SDK = "android-1"
        private const val ICON_HOST = "https://firebasestorage.googleapis.com/"
        private const val TICK_MS = 500L
        private const val MIN_VISIBLE_MS = 1000L // gültige Einblendung: mindestens 1 s sichtbar
        private const val ROTATE_TICKS = 60 // nächste Werbung nach 30 s
        private const val FLUSH_TICKS = 60 // Meldungen höchstens alle 30 s (und beim Verlassen)
        private const val REFRESH_TICKS = 480 // Werbung alle 4 Minuten neu laden (Token gilt 10 Minuten)
        private val PKG = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")
        private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "cross-io").apply { isDaemon = true } }

        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

        private fun httpGet(u: String): String {
            val c = URL(u).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 8000
                c.readTimeout = 8000
                return c.inputStream.bufferedReader().use { it.readText() }
            } finally { c.disconnect() }
        }

        private fun httpPost(u: String, body: String) {
            val c = URL(u).openConnection() as HttpURLConnection
            try {
                c.requestMethod = "POST"
                c.connectTimeout = 8000
                c.readTimeout = 8000
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                c.inputStream.close()
            } finally { c.disconnect() }
        }
    }
}

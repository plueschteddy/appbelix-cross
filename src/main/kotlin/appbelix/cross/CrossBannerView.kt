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

import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.AttributeSet
import android.util.Base64
import android.util.LruCache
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
    private class Pending(val ad: String, var token: String, val type: String, var n: Int)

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
    private var retryAt = 0 // Seit 1.0.5: nach einem Ladefehler früher neu versuchen (Tick, 0 = nichts geplant)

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
            if (ticks % REFRESH_TICKS == 0 || (retryAt in 1..ticks)) { retryAt = 0; load() }
            ui.postDelayed(this, TICK_MS)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attached = true
        ticks = 0
        retryAt = 0
        load()
        ui.postDelayed(tick, TICK_MS)
    }

    override fun onDetachedFromWindow() {
        attached = false
        ui.removeCallbacks(tick)
        flush()
        super.onDetachedFromWindow()
    }

    // Beim Wechsel in den Hintergrund sofort melden: Android kann die App danach anhalten.
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility != View.VISIBLE) flush()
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
            // null = Laden fehlgeschlagen (Netz, Serverfehler): die bisherige Werbung bleibt stehen, nach 30 s neuer Versuch.
            // Leere Liste = der Server hat gerade keine Werbung: Banner bleibt unsichtbar.
            val list: List<Ad>? = try {
                val j = JSONObject(httpGet(url))
                if (!j.optBoolean("ok")) null
                else {
                    val arr: JSONArray = j.optJSONArray("ads") ?: JSONArray()
                    (0 until arr.length()).mapNotNull { i ->
                        val o = arr.optJSONObject(i) ?: return@mapNotNull null
                        val id = o.optString("id")
                        val token = o.optString("token")
                        if (!PKG.matches(id) || token.isEmpty()) null
                        else Ad(id, o.optString("name"), o.optString("text"), o.optString("icon"), token)
                    }
                }
            } catch (e: Exception) {
                null
            }
            ui.post {
                if (!attached) return@post
                if (list == null) {
                    retryAt = ticks + RETRY_TICKS
                    return@post
                }
                ads = list
                idx = 0
                list.forEach { loadIcon(it.icon) } // alle Icons vorladen, damit der Wechsel sofort mit Bild erscheint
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
        p.token = ad.token // immer das neueste Token, sonst läuft es vor der Meldung ab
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

        // Seit 1.0.5: Standardgröße 320 x 50 dp (Höhe fest 50 dp, Breite nach Platz). Das Icon füllt die ganze Höhe randlos,
        // die Ecken des Banners schneiden es zu (clipToOutline). Drei Zeilen: Name, Beschreibung (2 Zeilen). „Anzeige“ steht
        // rechts in der mittleren Zeile, links neben dem Knopf. Seit 0.5.282 ist die ganze View genau 50 dp hoch: Der Reiter
        // „Appbelix Cross“ sitzt innen in der oberen rechten Ecke und ragt nicht mehr über den Rand.
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = round(bg, 12)
            foreground = round(Color.TRANSPARENT, 12, bd) // Rand über dem Icon
            clipToOutline = true
            isClickable = true
            setOnClickListener { open(ad) }
        }

        val iconView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(pillBg)
            layoutParams = LinearLayout.LayoutParams(dp(50), LinearLayout.LayoutParams.MATCH_PARENT)
        }
        card.addView(iconView)
        loadIcon(ad.icon) { iconView.setImageBitmap(it) }

        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(8); marginEnd = dp(5) }
        }
        col.addView(TextView(context).apply {
            text = ad.name
            setTextColor(tx)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(typeface, Typeface.BOLD)
            includeFontPadding = false
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, 0, 0, dp(1))
        })
        // Mittlere Zeile: erste Zeile der Beschreibung, rechts die Blase „Anzeige“.
        val line1 = TextView(context).apply {
            setTextColor(sub)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            includeFontPadding = false
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val pill = TextView(context).apply {
            text = labels.first
            setTextColor(sub)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
            includeFontPadding = false
            maxLines = 1
            setPadding(dp(4), dp(1), dp(4), dp(1))
            background = round(pillBg, 7)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(6) }
        }
        val mid = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(line1)
            addView(pill)
        }
        col.addView(mid)
        // Dritte Zeile: Rest der Beschreibung, bei Bedarf mit „…“.
        val line2 = TextView(context).apply {
            setTextColor(sub)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            includeFontPadding = false
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(1), 0, 0)
        }
        col.addView(line2)
        // Die erste Zeile ist wegen der Blase kürzer: erst wenn die Breite feststeht, wird an einer Wortgrenze geteilt.
        var splitWidth = -1
        col.addOnLayoutChangeListener { _, l, _, r, _, _, _, _, _ ->
            val w = r - l
            if (w <= 0 || w == splitWidth) return@addOnLayoutChangeListener
            splitWidth = w
            pill.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
            val avail = (w - pill.measuredWidth - dp(6)).coerceAtLeast(0)
            val t = ad.text.trim()
            val n = line1.paint.breakText(t, true, avail.toFloat(), null)
            if (n >= t.length) {
                line1.text = t
                line2.visibility = View.GONE
            } else {
                val cut = t.lastIndexOf(' ', n).let { if (it <= 0) n else it }
                line1.text = t.substring(0, cut).trimEnd()
                line2.text = t.substring(cut).trimStart()
                line2.visibility = View.VISIBLE
            }
        }
        card.addView(col)

        // Der Knopf ist bewusst klein: Titel und Beschreibung bekommen den meisten Platz.
        card.addView(TextView(context).apply {
            text = labels.second
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            setPadding(dp(9), dp(5), dp(9), dp(5))
            background = round(btnBg, 7)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(5); topMargin = dp(14) } // 14 dp oben: gleich viel Weiß über (unter dem Reiter) und unter dem Knopf
        })
        addView(card, LayoutParams(LayoutParams.MATCH_PARENT, dp(50)))
        addView(brandTabHit(), LayoutParams(LayoutParams.WRAP_CONTENT, dp(14), Gravity.TOP or Gravity.END))
    }

    /** Icon aus dem Arbeitsspeicher, sonst einmal laden (nichts wird auf dem Gerät gespeichert). Aufruf nur im UI-Thread. */
    private fun loadIcon(url: String, onReady: (Bitmap) -> Unit = {}) {
        if (!url.startsWith(ICON_HOST)) return
        icons.get(url)?.let { onReady(it); return }
        waiting[url]?.let { it.add(onReady); return } // wird schon geladen
        waiting[url] = mutableListOf(onReady)
        iconIo.execute {
            val bmp: Bitmap? = try {
                val c = URL(url).openConnection()
                c.connectTimeout = 8000
                c.readTimeout = 8000
                c.getInputStream().use { BitmapFactory.decodeStream(it) }
            } catch (e: Exception) { null }
            ui.post {
                val callbacks = waiting.remove(url)
                if (bmp != null) {
                    icons.put(url, bmp)
                    callbacks?.forEach { it(bmp) }
                }
            }
        }
    }

    /**
     * Seit 1.0.6: Tippfläche um den Reiter. Unsichtbar (kein Rand, keine Farbe), 16 dp breiter als der Reiter nach links, gleiche Höhe (14 dp).
     * Sie endet am oberen Rand des Knopfs (der beginnt bei 14 dp) und ragt nie in ihn hinein. Ein Tipp öffnet die Cross-Webseite und zählt
     * weder als Klick noch kostet er Credits (kein addEvent). Der übrige Banner öffnet weiter die beworbene App.
     */
    private fun brandTabHit(): FrameLayout = FrameLayout(context).apply {
        setPadding(dp(16), 0, 0, 0)
        isClickable = true
        contentDescription = "Appbelix Cross"
        setOnClickListener { openSite() }
        addView(brandTab(), FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, dp(14)))
    }

    private fun openSite() {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$BASE/cross")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { /* kein Browser: nichts tun */ }
    }

    /**
     * Reiter „Appbelix Cross“ mit grünem Helm in der oberen rechten Ecke des Banners (Markenname, wird nicht übersetzt).
     * 14 dp hoch, bündig oben und rechts; die obere rechte Ecke folgt der Rundung des Banners (12 dp), die untere linke ist 8 dp rund.
     * Der Helm hat einen runden Hintergrund (HELM_ROUND), damit seine Ecken den grünen Rahmen nicht schneiden.
     */
    private fun brandTab(): TextView = TextView(context).apply {
        text = "Appbelix Cross"
        setTextColor(Color.parseColor("#39FF14"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
        setTypeface(typeface, Typeface.BOLD)
        maxLines = 1
        includeFontPadding = false
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(3), 0, dp(5), 0)
        val r12 = dp(12).toFloat()
        val r8 = dp(8).toFloat()
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#06140A"))
            // Reihenfolge: oben links, oben rechts, unten rechts, unten links (je x und y)
            cornerRadii = floatArrayOf(0f, 0f, r12, r12, 0f, 0f, r8, r8)
            setStroke(dp(1), Color.parseColor("#39FF14"))
        }
        HELM_ROUND?.let {
            val icon = BitmapDrawable(resources, it).apply { setBounds(0, 0, dp(11), dp(11)) }
            setCompoundDrawablesRelative(icon, null, null, null)
            compoundDrawablePadding = dp(3)
        }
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
        // Grüner Helm (44 × 44 px) direkt im Code, damit das SDK eine einzige Datei ohne Ressourcen bleibt.
        private val HELM: Bitmap? by lazy {
            val bytes = Base64.decode(HELM_PNG, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
        // Seit 0.5.282: Helm mit rundem statt eckigem Hintergrund (Kreis aus dem 44 × 44 px Bild).
        private val HELM_ROUND: Bitmap? by lazy {
            val src = HELM ?: return@lazy null
            val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            canvas.drawCircle(src.width / 2f, src.height / 2f, minOf(src.width, src.height) / 2f, paint)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            canvas.drawBitmap(src, 0f, 0f, paint)
            out
        }
        private const val HELM_PNG =
            "iVBORw0KGgoAAAANSUhEUgAAACwAAAAsCAMAAAApWqozAAABIFBMVEXR/sW1/qSb/4Wa64l/+2WA5Wx40md2yGdg/EJI+yZX5Dw1" +
            "5hVX1kBVx0I00Rozwxxqu1xMujlfrVNIqjk1tyAktA88piwophZNmEMxmCRFiD0riCEhmxEgkRMehxIbfhEldB8haxwWbBAVZREb" +
            "XhkUXREWVRUPWgwQURAZSxsQSxEPSBEMRg4VQBkNPxAMPhAOOhMKOQ8JNQ4LNBELMhEJMQ8JLhAJLBAHLQ4MKBQIKhAHKRAHJRAE" +
            "JgsGIhAGIRADIQwFHxADHg0FHBAFGxADHA8EGhABGQoFFxEDFhADFRADFBABFQsEEhACExACEhABEwsDERECERACEBECEBAAEQwC" +
            "DxABDxACDhABDRAADQcBCg8ABg4AAg0AAA4AAAiLrrLbAAAEOklEQVR42q3VjW+iSBQAcEVAUBQQQeVDEFZFUaxFsauoS/H83JYt" +
            "Sz2tX///f3Hj7iWLvfQul7sXkiGTX4Z5zMu82PZfROw/4vBm+BiHIILVCxi3m+VHOAj858011qvNvDkMV6ud1doFzz8nn4Iwiv3V" +
            "zJ1OJ84EPDYp+47jS+J+7oHJqevNV8/hLxyuPWdo9yzLuu/etbDMF8v6QtCvzmg4GNhDZ+ot/QheTQa9bsc0jaZerSPwePxlDBff" +
            "ejZYoNcfONP5cwQvHav7Q2qqmEkguVyxiFBKv9ez+v2+PZzMN79wMBvem4ZeVdUym4aRYrHIC0qGXwx7fbtv26OJd4PtjqFr8pVC" +
            "Care6j6MbYZT2gvbtgfDd3g+MIFl01g8Fk/kZFmr6bUiTdPKowMsyHAdRlduVcskBsViV0xROYbhGK6Sp4vDKcCTKPZdS5dZPA5s" +
            "DIJzID+eF4RKq0wyubHjTKbeJrKy1zc0EbvaOIyz9Yevr9/6dbUMcqCLi9Hk/TbMKgvFQUAYnpU0o2tqbJZls3gqqXx13FkUz4ed" +
            "Og3BEARjeJota7rRVNl0Oo1jcQSx3ek7fFdHEBi+WlKUNb2pq4U0joOU4xD/1bnBy+GDABEYjKezZKGsVvVmVRXBujDIOY4uptH/" +
            "HC5HYx7J4nQqy4plGeCapkppDIISiVgcG8699U1tPCopNlvKUBm6ALAGaoRMJRJJKhOHUpYf3QbAbr0gFsQaTyUphinJMk0ASPHt" +
            "YookrV20kECJTjuKJEqvl3kD+CSZTSCU0N5dDlxeK/T3q5t6nrr3FVGUGqe34/GpmKRphF+ezsdLmymY0mC/CqLY9bpKWSzRfGO4" +
            "uCgoR6ONy6IPvkJLnfLoBm/XrmcIUrVSItAk36ugHEO1rWISJYQy2xTe4Y07U/NStdM3eCSRayQ5JmNRiaTUqqZTmjB4jx9LKREc" +
            "XOfhLkm1MxxD9yhqsmqyGCyX7MM6jGJvnIFZtQlOWUaTbQ7EZ6r4zdBYDBJL/Vv8POui8bTcNJuaiKBtjqa5z2jp8QculKzDJroN" +
            "f9lC4ni5aRpVOYM2GgzTaBPKFeMQmbeO0UsGVNI9GsdE3TRrGkdUTufzpUFUABZxKPtXvGAgmKyZ3WZdIJTTy8upQtRcsyqloRTZ" +
            "u8Xh+shjCVw1u6auEMJxuTwphOF2dDkLp3Dr/BTF26fzJzxHi3rHbH0iSoe5d+CJ7sQy1CyBpkbHWxzujo0Myqm6YdQynD9zX3n6" +
            "wbFaAoUy1jEMbnF4OB8VghCqukHTs7m7YvLOqFVCkrXL+Xffj+Dd7toUDqcnIZsv63nS8eduvvBbjSOUt/M+CJ5v8B7w7fb78TyV" +
            "C2JZcvb+RFJVUV2cD9+3YRDcbONPvQ0ArzXvvP3OuzOq7vnw8nfdKvQPh8386Xo7bI6HIPyH1haGu58vuzD8v5vmx/EHdNK7MMeJ" +
            "/+sAAAAASUVORK5CYII="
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
        private const val RETRY_TICKS = 60 // nach einem Ladefehler nach 30 s erneut versuchen
        private const val REFRESH_TICKS = 480 // Werbung alle 4 Minuten neu laden (Token gilt 10 Minuten)
        private val PKG = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")
        private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "cross-io").apply { isDaemon = true } }

        // Eigene Threads für Bilder: Sie warten nicht hinter Laden und Melden.
        private val iconIo = Executors.newFixedThreadPool(3) { r -> Thread(r, "cross-icon").apply { isDaemon = true } }
        private val icons = LruCache<String, Bitmap>(20) // höchstens 20 Icons
        private val waiting = HashMap<String, MutableList<(Bitmap) -> Unit>>() // nur im UI-Thread benutzt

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

/*
 * Seit 1.0.8: Karten-Beschriftungen in 24 Sprachen. Seit 1.0.7: Icon-Karte (zweites Format neben dem Banner). Gleiche Datei, keine Abhängigkeiten, nur Android-Standardklassen.
 *
 * Einbau (Views, XML):   <appbelix.cross.CrossIconView android:id="@+id/crossIcon" android:layout_width="wrap_content" android:layout_height="wrap_content" />
 *                        findViewById<appbelix.cross.CrossIconView>(R.id.crossIcon).slot = "menu"
 * Einbau (Compose):      AndroidView({ CrossIconView(it).apply { slot = "menu" } })
 *
 * Ein kleines Symbol mit der Beschriftung „Empfehlung“ (am Symbol steht kein Text zur App). Erst nach dem Antippen öffnet sich eine
 * Karte („Anzeige“) mit Name, Kurztext und einem Knopf zur offiziellen Play-Seite. Nie von selbst. Nur im Menü, in Einstellungen oder auf
 * Ruhebildschirmen einbauen, nicht während laufender Spielrunden und nicht direkt neben Steuerelementen.
 * Datenschutz: nichts wird auf dem Gerät gespeichert (nur Arbeitsspeicher), keine Werbe-ID, keine Gerätekennung.
 * Das Icon bleibt unsichtbar, bis Werbung und Symbol da sind. Der Banner (CrossBannerView) ist davon unberührt.
 */
class CrossIconView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    /** Platz im Layout, nur zur Auswertung (z. B. "menu", "settings"). */
    var slot: String = "menu"

    private class Ad(val id: String, val name: String, val text: String, val icon: String, val token: String)
    private class Pending(val ad: String, var token: String, val type: String, var n: Int)

    private val ui = Handler(Looper.getMainLooper())
    private val host: String = context.packageName
    private val lang: String = Locale.getDefault().language.ifEmpty { "de" }
    // Beschriftungen in der Gerätesprache (24 Sprachen, siehe ICON_LABELS), sonst Englisch. Android meldet teils "iw" und "in".
    private val txt: List<String> = ICON_LABELS[when (lang) { "iw" -> "he"; "in" -> "id"; else -> lang }] ?: ICON_LABELS.getValue("en")
    private var ad: Ad? = null
    private var bitmap: Bitmap? = null
    private var minDp = 40
    private var cooldownMs = 30000L
    private val pending = LinkedHashMap<String, Pending>()
    private var counted = false
    private var visibleSince = 0L
    private var attached = false
    private var ticks = 0
    private var retryAt = 0
    private var lastOpenAt = 0L // nur Arbeitsspeicher: höchstens eine zählende Kartenöffnung je Cooldown
    private var dialog: Dialog? = null
    private val iconView = ImageView(context)

    private val tick = object : Runnable {
        override fun run() {
            if (!attached) return
            ticks++
            if (retryAt != 0 && ticks >= retryAt) { retryAt = 0; load() }
            else if (ticks % REFRESH_TICKS == 0) load()
            measureView()
            if (ticks % FLUSH_TICKS == 0) flush()
            ui.postDelayed(this, TICK_MS)
        }
    }

    init {
        visibility = View.GONE
        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        val label = TextView(context).apply { text = txt[0]; setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); gravity = Gravity.CENTER; setTextColor(Color.GRAY) }
        iconView.scaleType = ImageView.ScaleType.CENTER_CROP
        iconView.background = round(Color.LTGRAY, 12)
        iconView.clipToOutline = true
        box.addView(label)
        box.addView(iconView, LinearLayout.LayoutParams(dp(ICON_DP), dp(ICON_DP)))
        addView(box, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        isClickable = true
        setOnClickListener { openCard() }
    }

    // ---------- Ablauf ----------
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attached = true
        ticks = 0
        retryAt = 0
        load()
        ui.postDelayed(tick, TICK_MS)
    }

    override fun onDetachedFromWindow() {
        attached = false
        ui.removeCallbacks(tick)
        try { dialog?.dismiss() } catch (e: Exception) { /* schon geschlossen */ }
        dialog = null
        flush()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility != View.VISIBLE) flush()
    }

    // Gültige Einblendung: Icon mindestens 1 s sichtbar, zu mindestens der Hälfte nicht verdeckt, mindestens iconMinDp groß.
    private fun isVisibleEnough(): Boolean {
        if (!isShown || !hasWindowFocus() || width == 0 || height == 0) return false
        if (iconView.width < dp(minDp) || iconView.height < dp(minDp)) return false
        val r = Rect()
        if (!iconView.getGlobalVisibleRect(r)) return false
        return r.width().toLong() * r.height() >= iconView.width.toLong() * iconView.height / 2
    }

    private fun measureView() {
        val a = ad ?: return
        if (isVisibleEnough()) {
            val now = System.currentTimeMillis()
            if (visibleSince == 0L) visibleSince = now
            else if (!counted && now - visibleSince >= MIN_VISIBLE_MS) { counted = true; addEvent(a, "icon_view") }
        } else visibleSince = 0L
    }

    // ---------- Netz (immer im Hintergrund) ----------
    private fun load() {
        val url = BASE + "/cross/v1/ads?host=" + enc(host) + "&lang=" + enc(lang) + "&slot=" + enc(slot) + "&sdk=" + SDK + "&format=icon"
        io.execute {
            // null = Laden fehlgeschlagen; Liste leer = keine Werbung (Icon bleibt unsichtbar). Alter Server ohne Icon-Format liefert nie Icon-Werbung.
            var minFromServer = 40
            var coolFromServer = 30000L
            val list: List<Ad>? = try {
                val j = JSONObject(httpGet(url))
                if (!j.optBoolean("ok")) null
                else {
                    if (j.optString("format") == "icon") {
                        minFromServer = j.optInt("iconMinDp", 40).coerceIn(24, ICON_DP)
                        coolFromServer = j.optInt("cooldownSec", 30).coerceAtLeast(0) * 1000L
                        val arr: JSONArray = j.optJSONArray("ads") ?: JSONArray()
                        (0 until arr.length()).mapNotNull { i ->
                            val o = arr.optJSONObject(i) ?: return@mapNotNull null
                            val id = o.optString("id")
                            val token = o.optString("token")
                            if (!PKG.matches(id) || token.isEmpty()) null
                            else Ad(id, o.optString("name"), o.optString("text"), o.optString("icon"), token)
                        }
                    } else emptyList()
                }
            } catch (e: Exception) { null }
            ui.post {
                if (!attached) return@post
                if (list == null) { retryAt = ticks + RETRY_TICKS; return@post }
                minDp = minFromServer
                cooldownMs = coolFromServer
                val first = list.firstOrNull()
                if (first == null) { ad = null; visibility = View.GONE; return@post }
                if (ad?.id != first.id) { counted = false; visibleSince = 0L }
                else counted = false // neuer Abruf = neues Token, neue Einblendung zählt
                ad = first
                loadIcon(first.icon) { bmp ->
                    if (ad?.id != first.id) return@loadIcon
                    bitmap = bmp
                    iconView.setImageBitmap(bmp)
                    iconView.contentDescription = txt[1] + ": " + first.name
                    visibility = View.VISIBLE
                }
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

    private fun addEvent(a: Ad, type: String) {
        val k = a.id + "|" + type
        val p = pending[k] ?: Pending(a.id, a.token, type, 0).also { pending[k] = it }
        p.token = a.token
        p.n += 1
    }

    // ---------- Karte (nur nach Antippen) ----------
    private fun dp(v: Int): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
    private fun round(color: Int, radiusDp: Int): GradientDrawable = GradientDrawable().apply { setColor(color); cornerRadius = dp(radiusDp).toFloat() }

    private fun openCard() {
        val a = ad ?: return
        if (dialog?.isShowing == true) return
        val now = System.currentTimeMillis()
        // Wiederholungsbremse (Arbeitsspeicher): die Karte öffnet sich immer, gezählt wird höchstens eine Öffnung je Cooldown.
        if (lastOpenAt == 0L || now - lastOpenAt >= cooldownMs) { lastOpenAt = now; addEvent(a, "card_open") }
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val bg = if (night) 0xFF2A2D33.toInt() else Color.WHITE
        val fg = if (night) 0xFFECEEF1.toInt() else 0xFF1C1E21.toInt()
        val sub = if (night) 0xFFB0B5BD.toInt() else 0xFF5A5F66.toInt()
        try {
            val d = Dialog(context)
            d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            val col = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(20), dp(8), dp(20), dp(16))
                background = GradientDrawable().apply { setColor(bg); cornerRadii = floatArrayOf(dp(20).toFloat(), dp(20).toFloat(), dp(20).toFloat(), dp(20).toFloat(), 0f, 0f, 0f, 0f) }
            }
            val top = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            top.addView(TextView(context).apply { text = txt[1]; setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); setTextColor(sub) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            top.addView(TextView(context).apply {
                text = "✕"; setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f); setTextColor(fg); gravity = Gravity.CENTER
                minimumWidth = dp(48); minimumHeight = dp(48)
                contentDescription = txt[4]
                setOnClickListener { d.dismiss() }
            })
            col.addView(top, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            col.addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = round(Color.LTGRAY, 14)
                clipToOutline = true
                bitmap?.let { setImageBitmap(it) }
                contentDescription = txt[1] + ": " + a.name
            }, LinearLayout.LayoutParams(dp(56), dp(56)))
            col.addView(TextView(context).apply { text = a.name; setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f); setTypeface(typeface, Typeface.BOLD); setTextColor(fg); gravity = Gravity.CENTER; setPadding(0, dp(10), 0, dp(4)) })
            col.addView(TextView(context).apply { text = a.text; setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); setTextColor(sub); gravity = Gravity.CENTER; maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
            col.addView(TextView(context).apply {
                text = txt[2]; setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); setTextColor(Color.WHITE); setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER
                background = round(0xFF2F9E5B.toInt(), 24)
                minimumHeight = dp(48)
                setPadding(dp(24), dp(12), dp(24), dp(12))
                isClickable = true
                setOnClickListener { openStore(a); d.dismiss() }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14) })
            col.addView(TextView(context).apply {
                text = txt[3]; setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); setTextColor(sub); gravity = Gravity.CENTER
                minimumHeight = dp(40); setPadding(0, dp(10), 0, 0)
                isClickable = true
                setOnClickListener { openSite() }
            })
            d.setContentView(col)
            d.window?.apply {
                setBackgroundDrawable(GradientDrawable().apply { setColor(Color.TRANSPARENT) })
                setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
                setGravity(Gravity.BOTTOM)
            }
            d.setOnDismissListener { dialog = null; flush() }
            dialog = d
            d.show()
        } catch (e: Exception) { dialog = null /* kein Fenster (z. B. kein Activity-Kontext): nichts tun */ }
    }

    // Öffnet nur die offizielle Play-Seite (URL aus der Paketkennung gebaut und geprüft).
    private fun openStore(a: Ad) {
        if (!PKG.matches(a.id)) return
        addEvent(a, "store_click")
        flush()
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + enc(a.id)))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) { /* kein Browser oder Play Store: nichts tun */ }
    }

    private fun openSite() {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$BASE/cross")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { /* kein Browser: nichts tun */ }
    }

    private fun loadIcon(url: String, onReady: (Bitmap) -> Unit) {
        if (!url.startsWith(ICON_HOST)) return
        iconIo.execute {
            val bmp: Bitmap? = try {
                val c = URL(url).openConnection()
                c.connectTimeout = 8000
                c.readTimeout = 8000
                c.getInputStream().use { BitmapFactory.decodeStream(it) }
            } catch (e: Exception) { null }
            if (bmp != null) ui.post { if (attached) onReady(bmp) }
        }
    }

    companion object {
        private const val BASE = "https://promotion-platform-app.web.app"
        private const val SDK = "android-1"
        private const val ICON_HOST = "https://firebasestorage.googleapis.com/"
        // Beschriftungen der Icon-Karte je Sprache: Empfehlung, Anzeige, Knopf, Über Appbelix Cross, Schließen.
        // „Anzeige“ ist je Sprache dasselbe Wort wie in LABELS (Banner). Rückfall Englisch.
        private val ICON_LABELS = mapOf(
            "de" to listOf("Empfehlung", "Anzeige", "Im Play Store ansehen", "Über Appbelix Cross", "Schließen"),
            "en" to listOf("Recommended", "Ad", "View on Google Play", "About Appbelix Cross", "Close"),
            "nl" to listOf("Aanbevolen", "Advertentie", "Bekijken op Google Play", "Over Appbelix Cross", "Sluiten"),
            "sv" to listOf("Rekommenderas", "Annons", "Visa på Google Play", "Om Appbelix Cross", "Stäng"),
            "fr" to listOf("Recommandé", "Annonce", "Voir sur Google Play", "À propos d’Appbelix Cross", "Fermer"),
            "es" to listOf("Recomendado", "Anuncio", "Ver en Google Play", "Acerca de Appbelix Cross", "Cerrar"),
            "pt" to listOf("Recomendado", "Anúncio", "Ver no Google Play", "Sobre o Appbelix Cross", "Fechar"),
            "id" to listOf("Direkomendasikan", "Iklan", "Lihat di Google Play", "Tentang Appbelix Cross", "Tutup"),
            "ru" to listOf("Рекомендация", "Реклама", "Смотреть в Google Play", "О Appbelix Cross", "Закрыть"),
            "ja" to listOf("おすすめ", "広告", "Google Play で見る", "Appbelix Cross について", "閉じる"),
            "kn" to listOf("ಶಿಫಾರಸು", "ಜಾಹೀರಾತು", "Google Play ನಲ್ಲಿ ನೋಡಿ", "Appbelix Cross ಬಗ್ಗೆ", "ಮುಚ್ಚಿ"),
            "ar" to listOf("توصية", "إعلان", "عرض على Google Play", "حول Appbelix Cross", "إغلاق"),
            "hi" to listOf("सुझाव", "विज्ञापन", "Google Play पर देखें", "Appbelix Cross के बारे में", "बंद करें"),
            "bn" to listOf("সুপারিশ", "বিজ্ঞাপন", "Google Play-তে দেখুন", "Appbelix Cross সম্পর্কে", "বন্ধ করুন"),
            "ur" to listOf("تجویز", "اشتہار", "Google Play پر دیکھیں", "Appbelix Cross کے بارے میں", "بند کریں"),
            "ro" to listOf("Recomandat", "Reclamă", "Vezi în Google Play", "Despre Appbelix Cross", "Închide"),
            "hu" to listOf("Ajánlott", "Hirdetés", "Megtekintés a Google Playen", "Az Appbelix Crossról", "Bezárás"),
            "uk" to listOf("Рекомендація", "Реклама", "Переглянути в Google Play", "Про Appbelix Cross", "Закрити"),
            "cs" to listOf("Doporučení", "Reklama", "Zobrazit v Google Play", "O Appbelix Cross", "Zavřít"),
            "el" to listOf("Σύσταση", "Διαφήμιση", "Προβολή στο Google Play", "Σχετικά με το Appbelix Cross", "Κλείσιμο"),
            "he" to listOf("המלצה", "מודעה", "צפייה ב-Google Play", "על Appbelix Cross", "סגירה"),
            "ml" to listOf("ശുപാർശ", "പരസ്യം", "Google Play-യിൽ കാണുക", "Appbelix Cross-നെക്കുറിച്ച്", "അടയ്ക്കുക"),
            "my" to listOf("အကြံပြုချက်", "ကြော်ငြာ", "Google Play တွင် ကြည့်ရန်", "Appbelix Cross အကြောင်း", "ပိတ်ရန်"),
            "km" to listOf("ការណែនាំ", "ពាណិជ្ជកម្ម", "មើលនៅលើ Google Play", "អំពី Appbelix Cross", "បិទ"),
        )
        private const val ICON_DP = 48
        private const val TICK_MS = 500L
        private const val MIN_VISIBLE_MS = 1000L
        private const val FLUSH_TICKS = 60 // Meldungen höchstens alle 30 s (und beim Verlassen)
        private const val RETRY_TICKS = 60
        private const val REFRESH_TICKS = 480 // alle 4 Minuten neu laden (Token gilt 10 Minuten)
        private val PKG = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")
        private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "cross-icon-io").apply { isDaemon = true } }
        private val iconIo = Executors.newFixedThreadPool(2) { r -> Thread(r, "cross-icon-img").apply { isDaemon = true } }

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

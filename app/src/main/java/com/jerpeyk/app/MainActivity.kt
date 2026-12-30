package com.jerpeyk.app

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.Html
import android.text.method.LinkMovementMethod
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.net.URLEncoder

class MainActivity : AppCompatActivity() {

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private lateinit var resultText: TextView
    private lateinit var progressBar: ProgressBar
    private var lastGpsCoords: Pair<Double, Double>? = null
    private lateinit var openMapBtn: Button

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { analyzeExif(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 48, 36, 36)
            setBackgroundColor(Color.parseColor("#121212"))
        }

        val title = TextView(this).apply {
            text = "🕵️ JERPEYK"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#00E676"))
            setPadding(0, 0, 0, 24)
        }

        val inputField = EditText(this).apply {
            hint = "Ник, IP, домен или +номер..."
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
            textSize = 16f
            setPadding(32, 28, 32, 28)
            setBackgroundColor(Color.parseColor("#1E1E1E"))
        }

        val btnRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 20, 0, 10)
        }

        val btnNick = createButton("👤 Никнейм") {
            val query = inputField.text.toString().trim().removePrefix("@")
            if (query.isNotEmpty()) searchNickname(query)
        }

        val btnIp = createButton("🌐 IP / Домен") {
            val query = inputField.text.toString().trim()
                .removePrefix("https://").removePrefix("http://").substringBefore("/")
            if (query.isNotEmpty()) lookupIpOrDomain(query)
        }

        btnRow1.addView(btnNick)
        btnRow1.addView(btnIp)

        val btnRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, 20)
        }

        val btnPhone = createButton("📱 Телефон") {
            val query = inputField.text.toString().trim()
            if (query.isNotEmpty()) checkPhone(query)
        }

        val btnExif = createButton("📷 Фото EXIF") {
            pickImage.launch("image/*")
        }

        btnRow2.addView(btnPhone)
        btnRow2.addView(btnExif)

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            visibility = ProgressBar.GONE
        }

        openMapBtn = Button(this).apply {
            text = "📍 Открыть GPS на карте"
            visibility = Button.GONE
            setBackgroundColor(Color.parseColor("#2979FF"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                lastGpsCoords?.let { (lat, lon) ->
                    val gmmIntentUri = Uri.parse("geo:$lat,$lon?q=$lat,$lon(Jerpeyk+Location)")
                    startActivity(Intent(Intent.ACTION_VIEW, gmmIntentUri))
                }
            }
        }

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ).apply { topMargin = 20 }
            setBackgroundColor(Color.parseColor("#1A1A1A"))
            setPadding(28, 28, 28, 28)
        }

        resultText = TextView(this).apply {
            text = "Jerpeyk готов. Введи цель выше или выбери фото."
            setTextColor(Color.parseColor("#E0E0E0"))
            textSize = 14f
            movementMethod = LinkMovementMethod.getInstance()
            setLinkTextColor(Color.parseColor("#40C4FF"))
        }

        scroll.addView(resultText)

        root.addView(title)
        root.addView(inputField)
        root.addView(btnRow1)
        root.addView(btnRow2)
        root.addView(progressBar)
        root.addView(openMapBtn)
        root.addView(scroll)

        setContentView(root)
    }

    private fun createButton(label: String, action: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 13f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#2C2C2C"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(8, 0, 8, 0)
            }
            setOnClickListener { action() }
        }
    }

    private fun setHtmlResult(html: String) {
        resultText.text = Html.fromHtml(html.replace("\n", "<br>"), Html.FROM_HTML_MODE_LEGACY)
    }

    private fun searchNickname(nick: String) {
        openMapBtn.visibility = Button.GONE
        progressBar.visibility = ProgressBar.VISIBLE
        setHtmlResult("🔍 Jerpeyk сканирует профили для <b>$nick</b>...")

        val sites = mapOf(
            "GitHub" to "https://github.com/$nick",
            "Telegram" to "https://t.me/$nick",
            "Reddit" to "https://www.reddit.com/user/$nick",
            "Steam" to "https://steamcommunity.com/id/$nick",
            "Pinterest" to "https://www.pinterest.com/$nick/",
            "Medium" to "https://medium.com/@$nick",
            "Habr" to "https://habr.com/ru/users/$nick/",
            "GitLab" to "https://gitlab.com/$nick",
            "SoundCloud" to "https://soundcloud.com/$nick",
            "Twitch" to "https://www.twitch.tv/$nick",
            "Linktree" to "https://linktr.ee/$nick"
        )

        scope.launch {
            val found = mutableListOf<String>()
            val jobs = sites.map { (name, url) ->
                async(Dispatchers.IO) {
                    if (checkUrlExists(url)) {
                        synchronized(found) {
                            found.add("✅ <b>$name</b>: <a href=\"$url\">$url</a>")
                        }
                    }
                }
            }
            jobs.awaitAll()
            progressBar.visibility = ProgressBar.GONE
            if (found.isEmpty()) {
                setHtmlResult("❌ Прямых совпадений по нику <b>$nick</b> не найдено.")
            } else {
                setHtmlResult("<b>Найдено профилей (${found.size}):</b>\n\n" + found.joinToString("\n\n"))
            }
        }
    }

    private fun checkUrlExists(urlStr: String): Boolean {
        return try {
            val conn = URL(urlStr).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
            val code = conn.responseCode
            if (code == 200) {
                val body = conn.inputStream.bufferedReader().use { it.readText().take(2000) }
                if (urlStr.contains("t.me/") && !body.contains("tgme_page_title")) return false
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun lookupIpOrDomain(target: String) {
        openMapBtn.visibility = Button.GONE
        progressBar.visibility = ProgressBar.VISIBLE
        setHtmlResult("🌐 Собираю данные по <b>$target</b>...")

        scope.launch {
            val report = withContext(Dispatchers.IO) {
                try {
                    val ip = InetAddress.getByName(target).hostAddress ?: target
                    val apiJson = URL("http://ip-api.com/json/$ip?fields=66846719").readText()
                    val json = JSONObject(apiJson)

                    if (json.optString("status") == "success") {
                        val lat = json.optDouble("lat")
                        val lon = json.optDouble("lon")
                        lastGpsCoords = Pair(lat, lon)

                        """
                        <b>🎯 Цель:</b> $target
                        <b>🔢 IP:</b> $ip
                        <b>🌍 Страна:</b> ${json.optString("country")} (${json.optString("countryCode")})
                        <b>🏙 Город:</b> ${json.optString("city")}, ${json.optString("regionName")}
                        <b>📡 Провайдер:</b> ${json.optString("isp")}
                        <b>🏢 Организация:</b> ${json.optString("org")}
                        <b>🔗 ASN:</b> ${json.optString("as")}
                        <b>🛡 Прокси/VPN:</b> ${json.optBoolean("proxy")}
                        <b>🖥 Хостинг:</b> ${json.optBoolean("hosting")}
                        <b>📍 Координаты:</b> $lat, $lon

                        🔗 <a href="https://crt.sh/?q=$target">SSL-сертификаты (crt.sh)</a>
                        🔗 <a href="https://www.shodan.io/host/$ip">Открыть в Shodan</a>
                        """.trimIndent()
                    } else {
                        "Ошибка API: ${json.optString("message")}"
                    }
                } catch (e: Exception) {
                    "Ошибка анализа: ${e.message}"
                }
            }
            progressBar.visibility = ProgressBar.GONE
            if (lastGpsCoords != null) openMapBtn.visibility = Button.VISIBLE
            setHtmlResult(report)
        }
    }

    private fun checkPhone(rawPhone: String) {
        openMapBtn.visibility = Button.GONE
        val clean = rawPhone.replace(Regex("[^0-9+]"), "")
        val digitsOnly = clean.removePrefix("+")
        val encoded = URLEncoder.encode("\"$clean\"", "UTF-8")

        val report = """
            <b>📱 Анализ номера:</b> $clean

            <b>Прямые проверки:</b>
            💬 <a href="https://t.me/+$digitsOnly">Открыть в Telegram</a>
            🟢 <a href="https://wa.me/$digitsOnly">Открыть чат в WhatsApp</a>

            <b>Поисковые дорки:</b>
            🔎 <a href="https://www.google.com/search?q=$encoded">Точное совпадение в Google</a>
            📄 <a href="https://www.google.com/search?q=$encoded+filetype:pdf+OR+filetype:xls">Упоминания в PDF/XLS</a>
        """.trimIndent()

        setHtmlResult(report)
    }

    private fun analyzeExif(uri: Uri) {
        openMapBtn.visibility = Button.GONE
        lastGpsCoords = null
        try {
            contentResolver.openInputStream(uri)?.use { inputStream ->
                val exif = ExifInterface(inputStream)
                val make = exif.getAttribute(ExifInterface.TAG_MAKE) ?: "Неизвестно"
                val model = exif.getAttribute(ExifInterface.TAG_MODEL) ?: "Неизвестно"
                val date = exif.getAttribute(ExifInterface.TAG_DATETIME) ?: "Нет данных"
                val software = exif.getAttribute(ExifInterface.TAG_SOFTWARE) ?: "Нет данных"
                val width = exif.getAttribute(ExifInterface.TAG_IMAGE_WIDTH) ?: "?"
                val height = exif.getAttribute(ExifInterface.TAG_IMAGE_LENGTH) ?: "?"

                val latLong = exif.latLong
                val gpsStr = if (latLong != null) {
                    lastGpsCoords = Pair(latLong[0], latLong[1])
                    openMapBtn.visibility = Button.VISIBLE
                    "${latLong[0]}, ${latLong[1]}"
                } else {
                    "Отсутствуют"
                }

                val report = """
                    <b>📷 Метаданные изображения (EXIF):</b>

                    <b>📱 Устройство:</b> $make $model
                    <b>📅 Дата съемки:</b> $date
                    <b>🛠 Софт:</b> $software
                    <b>📐 Разрешение:</b> ${width}x${height}
                    <b>📍 GPS:</b> $gpsStr
                """.trimIndent()

                setHtmlResult(report)
            }
        } catch (e: Exception) {
            setHtmlResult("❌ Ошибка чтения EXIF: ${e.message}")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}

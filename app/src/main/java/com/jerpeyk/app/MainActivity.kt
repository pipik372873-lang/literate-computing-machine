package com.jerpeyk.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.Html
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private lateinit var cardsContainer: LinearLayout
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView
    private lateinit var copyAllBtn: Button
    private var lastFullReport = StringBuilder()

    private lateinit var panelNick: LinearLayout
    private lateinit var panelFio: LinearLayout
    private lateinit var panelEmail: LinearLayout
    private lateinit var panelNet: LinearLayout

    private val tabButtons = mutableListOf<Button>()

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { analyzeExif(it) }
    }

    data class PlatformRule(
        val name: String,
        val urlTemplate: String,
        val missingMarkers: List<String> = emptyList(),
        val useApi: String? = null
    )

    data class ProfileResult(
        val site: String,
        val nick: String,
        val url: String,
        val displayName: String? = null,
        val bio: String? = null,
        val stats: String? = null,
        val extra: String? = null
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 36, 28, 24)
            setBackgroundColor(Color.parseColor("#0A0D12"))
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4, 0, 4, 20)
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val title = TextView(this).apply {
            text = "JERPEYK"
            textSize = 24f
            letterSpacing = 0.08f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#00E676"))
        }

        val subtitle = TextView(this).apply {
            text = "OSINT RECON ENGINE • v1.3 (ПОЧТА+)"
            textSize = 11f
            setTextColor(Color.parseColor("#607D8B"))
        }

        titleCol.addView(title)
        titleCol.addView(subtitle)

        copyAllBtn = Button(this).apply {
            text = "📋 Копия"
            textSize = 12f
            visibility = View.GONE
            setTextColor(Color.parseColor("#E0F2F1"))
            background = makeRoundBg("#16202A", "#263238", 24f)
            setPadding(28, 12, 28, 12)
            setOnClickListener {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Jerpeyk OSINT", lastFullReport.toString()))
                Toast.makeText(this@MainActivity, "Весь отчёт скопирован!", Toast.LENGTH_SHORT).show()
            }
        }

        headerRow.addView(titleCol)
        headerRow.addView(copyAllBtn)

        val tabsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, 18)
        }

        val tabs = listOf("👤 Ник", "🪪 ФИО", "📧 Почта+", "🌐 Сеть/Фото")
        tabs.forEachIndexed { idx, label ->
            val btn = Button(this).apply {
                text = label
                textSize = 11.5f
                isAllCaps = false
                setTypeface(null, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                    setMargins(4, 0, 4, 0)
                }
                setOnClickListener { switchTab(idx) }
            }
            tabButtons.add(btn)
            tabsRow.addView(btn)
        }

        panelNick = buildNickPanel()
        panelFio = buildFioPanel()
        panelEmail = buildEmailPanel()
        panelNet = buildNetPanel()

        statusText = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#00E676"))
            visibility = View.GONE
            setPadding(6, 12, 6, 6)
        }

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = false
            max = 100
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(6)
            ).apply { bottomMargin = 10 }
        }

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ).apply { topMargin = 8 }
            isVerticalScrollBarEnabled = false
        }

        cardsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 4, 0, 40)
        }

        scroll.addView(cardsContainer)

        root.addView(headerRow)
        root.addView(tabsRow)
        root.addView(panelNick)
        root.addView(panelFio)
        root.addView(panelEmail)
        root.addView(panelNet)
        root.addView(statusText)
        root.addView(progressBar)
        root.addView(scroll)

        setContentView(root)
        switchTab(0)
        showWelcomeCard()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun makeRoundBg(fillHex: String, strokeHex: String, radiusDp: Float): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * resources.displayMetrics.density
            setColor(Color.parseColor(fillHex))
            setStroke(dp(1), Color.parseColor(strokeHex))
        }
    }

    private fun switchTab(index: Int) {
        panelNick.visibility = if (index == 0) View.VISIBLE else View.GONE
        panelFio.visibility = if (index == 1) View.VISIBLE else View.GONE
        panelEmail.visibility = if (index == 2) View.VISIBLE else View.GONE
        panelNet.visibility = if (index == 3) View.VISIBLE else View.GONE

        tabButtons.forEachIndexed { idx, btn ->
            if (idx == index) {
                btn.background = makeRoundBg("#00E676", "#00E676", 12f)
                btn.setTextColor(Color.parseColor("#0A0D12"))
            } else {
                btn.background = makeRoundBg("#141922", "#232D3B", 12f)
                btn.setTextColor(Color.parseColor("#B0BEC5"))
            }
        }
    }

    private fun createStyledInput(hintText: String): EditText {
        return EditText(this).apply {
            hint = hintText
            setHintTextColor(Color.parseColor("#546E7A"))
            setTextColor(Color.WHITE)
            textSize = 14f
            background = makeRoundBg("#131820", "#263238", 12f)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
    }

    private fun createPrimaryBtn(label: String, action: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 13.5f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#0A0D12"))
            background = makeRoundBg("#00E676", "#00E676", 12f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(46)
            ).apply { topMargin = dp(2) }
            setOnClickListener { action() }
        }
    }

    private fun buildNickPanel(): LinearLayout {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val nick1 = createStyledInput("Основной никнейм (обязательно)...")
        val nick2 = createStyledInput("Второй username для кросс-поиска (опционально)...")
        val btn = createPrimaryBtn("🔍 Найти профили и вытянуть био") {
            val n1 = nick1.text.toString().trim().removePrefix("@")
            val n2 = nick2.text.toString().trim().removePrefix("@")
            if (n1.isEmpty()) {
                Toast.makeText(this@MainActivity, "Введи основной ник!", Toast.LENGTH_SHORT).show()
            } else {
                searchNicknames(listOfNotNull(n1, n2.ifEmpty { null }).distinct())
            }
        }
        box.addView(nick1)
        box.addView(nick2)
        box.addView(btn)
        return box
    }

    private fun buildFioPanel(): LinearLayout {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val fioInput = createStyledInput("ФИО (обязательно, напр: Иванов Иван Иванович)...")
        val cityInput = createStyledInput("Город / Область (необязательно)...")
        val workInput = createStyledInput("Работа / ВУЗ / Компания (необязательно)...")
        val extraInput = createStyledInput("Год рождения / Доп. слово (необязательно)...")
        val btn = createPrimaryBtn("🪪 Собрать досье по ФИО") {
            val fio = fioInput.text.toString().trim()
            if (fio.isEmpty()) {
                Toast.makeText(this@MainActivity, "Поле ФИО обязательно!", Toast.LENGTH_SHORT).show()
            } else {
                searchFio(fio, cityInput.text.toString().trim(), workInput.text.toString().trim(), extraInput.text.toString().trim())
            }
        }
        box.addView(fioInput)
        box.addView(cityInput)
        box.addView(workInput)
        box.addView(extraInput)
        box.addView(btn)
        return box
    }

    private fun buildEmailPanel(): LinearLayout {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val emailInput = createStyledInput("Email или Gmail (напр: target@gmail.com)...")
        val btn = createPrimaryBtn("📧 Пробив по почте+ (Утечки, Gravatar, Документы)") {
            val email = emailInput.text.toString().trim().lowercase()
            if (!email.contains("@") || !email.substringAfter("@").contains(".")) {
                Toast.makeText(this@MainActivity, "Введи корректный Email!", Toast.LENGTH_SHORT).show()
            } else {
                checkEmailPlus(email)
            }
        }
        box.addView(emailInput)
        box.addView(btn)
        return box
    }

    private fun buildNetPanel(): LinearLayout {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val targetInput = createStyledInput("IP-адрес, домен или +номер телефона...")
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        val btnIp = Button(this).apply {
            text = "🌐 IP / Домен"
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = makeRoundBg("#16202A", "#2979FF", 12f)
            layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(0, 0, 6, 0) }
            setOnClickListener {
                val q = targetInput.text.toString().trim().removePrefix("https://").removePrefix("http://").substringBefore("/")
                if (q.isNotEmpty()) lookupIpOrDomain(q)
            }
        }

        val btnPhone = Button(this).apply {
            text = "📱 Телефон"
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = makeRoundBg("#16202A", "#00E676", 12f)
            layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(6, 0, 6, 0) }
            setOnClickListener {
                val q = targetInput.text.toString().trim()
                if (q.isNotEmpty()) checkPhone(q)
            }
        }

        val btnExif = Button(this).apply {
            text = "📷 EXIF Фото"
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = makeRoundBg("#16202A", "#FF9100", 12f)
            layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(6, 0, 0, 0) }
            setOnClickListener { pickImage.launch("image/*") }
        }

        row.addView(btnIp)
        row.addView(btnPhone)
        row.addView(btnExif)
        box.addView(targetInput)
        box.addView(row)
        return box
    }

    private fun clearResults() {
        cardsContainer.removeAllViews()
        lastFullReport = StringBuilder()
        copyAllBtn.visibility = View.GONE
    }

    private fun showWelcomeCard() {
        addResultCard(
            badge = "SYSTEM READY",
            badgeColor = "#00E676",
            header = "Добро пожаловать в Jerpeyk v1.3",
            body = "Добавлен режим «Пробив по почте+»: проверка публичных инцидентов, Gravatar, коммитов GitHub, поиск по открытым документам/пастбинам и кросс-чек логина почты по платформам.\n\n⚠️ Мы не несём ответственность за действия, содеянные людьми, которые не имеют отношение к Нам. Приложение создано исключительно в развлекательных целях, а также в целях науки о безопасности.",
            actionUrl = null
        )
    }

    private fun addResultCard(
        badge: String,
        badgeColor: String,
        header: String,
        body: String,
        actionUrl: String?,
        actionLabel: String = "Открыть ↗"
    ) {
        lastFullReport.append("[$badge] $header\n$body\n${actionUrl ?: ""}\n\n")
        copyAllBtn.visibility = View.VISIBLE

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeRoundBg("#121721", "#222C3A", 14f)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(6))
        }

        val badgeView = TextView(this).apply {
            text = badge.uppercase()
            textSize = 10.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#0A0D12"))
            background = makeRoundBg(badgeColor, badgeColor, 6f)
            setPadding(dp(8), dp(2), dp(8), dp(2))
        }

        val headerView = TextView(this).apply {
            text = "  $header"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        topRow.addView(badgeView)
        topRow.addView(headerView)
        card.addView(topRow)

        val bodyView = TextView(this).apply {
            text = body
            textSize = 13f
            setLineSpacing(4f, 1.1f)
            setTextColor(Color.parseColor("#CFD8DC"))
        }
        card.addView(bodyView)

        if (!actionUrl.isNullOrEmpty()) {
            val openBtn = Button(this).apply {
                text = actionLabel
                textSize = 12f
                isAllCaps = false
                setTextColor(Color.parseColor("#40C4FF"))
                background = makeRoundBg("#182230", "#2979FF", 10f)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(38)
                ).apply { topMargin = dp(10) }
                setOnClickListener {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(actionUrl)))
                    } catch (e: Exception) {
                        Toast.makeText(this@MainActivity, "Не удалось открыть ссылку", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            card.addView(openBtn)
        }

        cardsContainer.addView(card)
    }

    private fun checkEmailPlus(email: String) {
        clearResults()
        progressBar.visibility = View.VISIBLE
        statusText.visibility = View.VISIBLE
        progressBar.progress = 15
        statusText.text = "Запуск Почта+: Gravatar, базы инцидентов, GitHub и кросс-чек..."

        val cleanEmail = email.trim().lowercase()
        val localPart = cleanEmail.substringBefore("@")
        val domainPart = cleanEmail.substringAfter("@")

        val md5 = MessageDigest.getInstance("MD5")
            .digest(cleanEmail.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val sha256 = MessageDigest.getInstance("SHA-256")
            .digest(cleanEmail.toByteArray())
            .joinToString("") { "%02x".format(it) }

        val encExact = URLEncoder.encode("\"$cleanEmail\"", "UTF-8")
        val encDocs = URLEncoder.encode(
            "\"$cleanEmail\" (filetype:pdf OR filetype:doc OR filetype:docx OR filetype:xls OR filetype:xlsx OR filetype:csv OR filetype:txt)",
            "UTF-8"
        )
        val encPastes = URLEncoder.encode(
            "\"$cleanEmail\" (site:pastebin.com OR site:gist.github.com OR site:rentry.co OR site:telegra.ph OR site:trello.com)",
            "UTF-8"
        )
        val encSocial = URLEncoder.encode(
            "\"$cleanEmail\" (site:linkedin.com OR site:facebook.com OR site:vk.com OR site:instagram.com OR site:habr.com OR site:reddit.com)",
            "UTF-8"
        )

        scope.launch {
            withContext(Dispatchers.IO) {
                try {
                    val gConn = URL("https://en.gravatar.com/$md5.json").openConnection() as HttpURLConnection
                    gConn.setRequestProperty("User-Agent", "Jerpeyk-OSINT")
                    gConn.connectTimeout = 5000
                    if (gConn.responseCode == 200) {
                        val entry = JSONObject(gConn.inputStream.bufferedReader().readText())
                            .getJSONArray("entry").getJSONObject(0)
                        val name = entry.optString("displayName", "Не указано")
                        val prefUser = entry.optString("preferredUsername", "")
                        val loc = entry.optString("currentLocation", "")
                        val about = entry.optString("aboutMe", "")
                        val urlsArr = entry.optJSONArray("urls")
                        val links = if (urlsArr != null && urlsArr.length() > 0) {
                            (0 until urlsArr.length()).joinToString(", ") { urlsArr.getJSONObject(it).optString("value") }
                        } else ""

                        withContext(Dispatchers.Main) {
                            addResultCard(
                                "GRAVATAR НАЙДЕН", "#00E676",
                                if (prefUser.isNotEmpty()) "$name (@$prefUser)" else name,
                                listOfNotNull(
                                    loc.takeIf { it.isNotEmpty() }?.let { "📍 Локация: $it" },
                                    about.takeIf { it.isNotEmpty() }?.let { "📝 Био: $it" },
                                    links.takeIf { it.isNotEmpty() }?.let { "🔗 Ссылки: $links" },
                                    "🔑 MD5: $md5"
                                ).joinToString("\n"),
                                "https://en.gravatar.com/$md5",
                                "Открыть карточку Gravatar ↗"
                            )
                        }
                    } else {
                        withContext(Dispatchers.Main) {
                            addResultCard("GRAVATAR", "#607D8B", "Профиль не привязан", "MD5-хэш: $md5", null)
                        }
                    }
                } catch (_: Exception) {}

                withContext(Dispatchers.Main) { progressBar.progress = 45 }

                try {
                    val xConn = URL("https://api.xposedornot.com/v1/check-email/$cleanEmail").openConnection() as HttpURLConnection
                    xConn.setRequestProperty("User-Agent", "Jerpeyk-OSINT")
                    xConn.connectTimeout = 6000
                    if (xConn.responseCode == 200) {
                        val xJson = JSONObject(xConn.inputStream.bufferedReader().readText())
                        val breaches = xJson.optJSONArray("breaches")
                        val names = mutableListOf<String>()
                        if (breaches != null && breaches.length() > 0) {
                            val arr = breaches.optJSONArray(0)
                            if (arr != null) {
                                for (i in 0 until arr.length()) names.add(arr.getString(i))
                            }
                        }
                        withContext(Dispatchers.Main) {
                            if (names.isNotEmpty()) {
                                addResultCard(
                                    "ЛЕГАЛЬНЫЕ УТЕЧКИ", "#FF5252", "Засвечен в ${names.size} инцидентах",
                                    "Базы / сервисы: ${names.joinToString(", ")}",
                                    "https://xposedornot.com/",
                                    "Проверить детали в XposedOrNot ↗"
                                )
                            } else {
                                addResultCard("ЛЕГАЛЬНЫЕ УТЕЧКИ", "#00E676", "Чисто в XposedOrNot", "В публичных списках инцидентов адрес не найден.", null)
                            }
                        }
                    }
                } catch (_: Exception) {}

                withContext(Dispatchers.Main) { progressBar.progress = 70 }

                try {
                    val ghConn = URL("https://api.github.com/search/users?q=${URLEncoder.encode(cleanEmail, "UTF-8")}").openConnection() as HttpURLConnection
                    ghConn.setRequestProperty("User-Agent", "Jerpeyk-OSINT")
                    ghConn.connectTimeout = 5000
                    if (ghConn.responseCode == 200) {
                        val items = JSONObject(ghConn.inputStream.bufferedReader().readText()).optJSONArray("items")
                        if (items != null && items.length() > 0) {
                            val userObj = items.getJSONObject(0)
                            val login = userObj.optString("login")
                            val htmlUrl = userObj.optString("html_url")
                            withContext(Dispatchers.Main) {
                                addResultCard(
                                    "GITHUB АККАУНТ", "#00E676", "Найден разработчик: $login",
                                    "Почта напрямую привязана к публичному профилю GitHub.",
                                    htmlUrl,
                                    "Открыть GitHub @$login ↗"
                                )
                            }
                        }
                    }
                } catch (_: Exception) {}
            }

            progressBar.progress = 90

            addResultCard(
                "ОТКРЫТЫЕ ДОКУМЕНТЫ", "#FF9100", "PDF, Word, Excel, CSV, TXT",
                "Поиск точного упоминания $cleanEmail в публичных таблицах, ведомостях и резюме.",
                "https://www.google.com/search?q=$encDocs",
                "Искать документы в Google ↗"
            )
            addResultCard(
                "ПАСТБИНЫ И АРХИВЫ", "#E040FB", "Pastebin, Gist, Rentry, Telegraph",
                "Проверка публичных текстовых вставок и открытых досок Trello.",
                "https://www.google.com/search?q=$encPastes",
                "Искать в пастах ↗"
            )
            addResultCard(
                "СОЦСЕТИ И УПОМИНАНИЯ", "#2979FF", "Прямые следы в сети",
                "Поиск почты в индексируемых профилях и постах + коммитах кода.",
                "https://www.google.com/search?q=$encSocial",
                "Искать упоминания ↗"
            )
            addResultCard(
                "GOOGLE ID / EPIEOS", "#00B0FF", "Анализ Google-сервисов ($domainPart)",
                "Проверка отзывов на Картах, Google ID и привязок почты.\nSHA-256: ${sha256.take(24)}...",
                "https://epieos.com/?q=$cleanEmail",
                "Открыть в Epieos ↗"
            )
            addResultCard(
                "GITHUB COMMITS", "#00E676", "Утечки почты в заголовках Git",
                "Поиск $cleanEmail внутри истории коммитов открытых репозиториев.",
                "https://github.com/search?q=$encExact&type=commits",
                "Искать в коммитах ↗"
            )

            if (localPart.length >= 3) {
                addResultCard(
                    "КРОСС-ЧЕК ЛОГИНА", "#FFD740", "Проверить ник «$localPart» по 30+ сайтам?",
                    "Часто владелец почты использует её первую часть ($localPart) как никнейм в соцсетях и играх.",
                    null
                )
                val crossBtn = Button(this@MainActivity).apply {
                    text = "🚀 Запустить скан ника «$localPart» прямо сейчас"
                    textSize = 13f
                    isAllCaps = false
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.parseColor("#0A0D12"))
                    background = makeRoundBg("#FFD740", "#FFD740", 12f)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(44)
                    ).apply { bottomMargin = dp(12) }
                    setOnClickListener {
                        switchTab(0)
                        searchNicknames(listOf(localPart))
                    }
                }
                cardsContainer.addView(crossBtn)
            }

            progressBar.visibility = View.GONE
            statusText.visibility = View.GONE
        }
    }

    private fun getPlatformRules(): List<PlatformRule> = listOf(
        PlatformRule("GitHub", "https://github.com/%s", useApi = "github"),
        PlatformRule("Reddit", "https://www.reddit.com/user/%s", useApi = "reddit"),
        PlatformRule("Chess.com", "https://www.chess.com/member/%s", useApi = "chess"),
        PlatformRule("Lichess", "https://lichess.org/@/%s", useApi = "lichess"),
        PlatformRule("Telegram", "https://t.me/%s", missingMarkers = listOf("tgme_page_icon_user")),
        PlatformRule("Steam", "https://steamcommunity.com/id/%s", missingMarkers = listOf("The specified profile could not be found", "error_ctn")),
        PlatformRule("YouTube", "https://www.youtube.com/@%s", missingMarkers = listOf("404 Not Found")),
        PlatformRule("TikTok", "https://www.tiktok.com/@%s", missingMarkers = listOf("Couldn't find this account", "\"statusCode\":10202")),
        PlatformRule("Habr", "https://habr.com/ru/users/%s/", missingMarkers = listOf("Страница не найдена")),
        PlatformRule("Pikabu", "https://pikabu.ru/@%s", missingMarkers = listOf("Пользователь не найден", "404")),
        PlatformRule("GitLab", "https://gitlab.com/%s", missingMarkers = listOf("Sign in · GitLab", "404")),
        PlatformRule("Medium", "https://medium.com/@%s", missingMarkers = listOf("PAGE NOT FOUND", "404")),
        PlatformRule("Dev.to", "https://dev.to/%s", missingMarkers = listOf("This page does not exist")),
        PlatformRule("Keybase", "https://keybase.io/%s", missingMarkers = listOf("Not Found")),
        PlatformRule("Twitch", "https://www.twitch.tv/%s", missingMarkers = listOf("Sorry. Unless you’ve got a time machine")),
        PlatformRule("SoundCloud", "https://soundcloud.com/%s", missingMarkers = listOf("We can’t find that user")),
        PlatformRule("Pinterest", "https://www.pinterest.com/%s/", missingMarkers = listOf("User not found", "\"resource_response\":{\"status\":\"failure\"")),
        PlatformRule("Linktree", "https://linktr.ee/%s", missingMarkers = listOf("The page you’re looking for doesn’t exist")),
        PlatformRule("Pastebin", "https://pastebin.com/u/%s", missingMarkers = listOf("Not Found (#404)")),
        PlatformRule("HuggingFace", "https://huggingface.co/%s", missingMarkers = listOf("Sorry, we can't find the page")),
        PlatformRule("Replit", "https://replit.com/@%s", missingMarkers = listOf("Not Found")),
        PlatformRule("CodePen", "https://codepen.io/%s", missingMarkers = listOf("404")),
        PlatformRule("Behance", "https://www.behance.net/%s", missingMarkers = listOf("Oops! We can’t find that page")),
        PlatformRule("DeviantArt", "https://www.deviantart.com/%s", missingMarkers = listOf("Llama Not Found")),
        PlatformRule("ArtStation", "https://www.artstation.com/%s", missingMarkers = listOf("404")),
        PlatformRule("Patreon", "https://www.patreon.com/%s", missingMarkers = listOf("This page could not be found")),
        PlatformRule("About.me", "https://about.me/%s", missingMarkers = listOf("Page not found")),
        PlatformRule("Drive2", "https://www.drive2.ru/users/%s/", missingMarkers = listOf("Страница не найдена")),
        PlatformRule("MyAnimeList", "https://myanimelist.net/profile/%s", missingMarkers = listOf("404 Not Found")),
        PlatformRule("Letterboxd", "https://letterboxd.com/%s/", missingMarkers = listOf("Sorry, we can’t find the page")),
        PlatformRule("Roblox", "https://www.roblox.com/user.aspx?username=%s", missingMarkers = listOf("Page cannot be found"))
    )

    private fun searchNicknames(nicks: List<String>) {
        clearResults()
        progressBar.visibility = View.VISIBLE
        statusText.visibility = View.VISIBLE
        progressBar.progress = 0

        val rules = getPlatformRules()
        val tasks = nicks.flatMap { nick -> rules.map { rule -> Pair(nick, rule) } }
        val total = tasks.size
        var checked = 0
        var foundCount = 0

        statusText.text = "Запуск глубокого сканирования ($total целей)..."

        scope.launch {
            val semaphore = Semaphore(12)
            val jobs = tasks.map { (nick, rule) ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        val res = fetchRichProfile(nick, rule)
                        withContext(Dispatchers.Main) {
                            checked++
                            val pct = (checked * 100) / total
                            progressBar.progress = pct
                            statusText.text = "Проверено: $checked / $total • Найдено: $foundCount"

                            if (res != null) {
                                foundCount++
                                renderProfileCard(res)
                            }
                        }
                    }
                }
            }
            jobs.awaitAll()
            progressBar.visibility = View.GONE
            statusText.text = "Готово! Проверено $total площадок, найдено профилей: $foundCount"
            if (foundCount == 0) {
                addResultCard("ПУСТО", "#FF5252", "Аккаунты не найдены", "По заданным никнеймам не удалось найти подтверждённых публичных профилей.", null)
            }
        }
    }

    private fun renderProfileCard(p: ProfileResult) {
        val sb = StringBuilder()
        if (!p.displayName.isNullOrEmpty()) sb.append("👤 Имя: ${p.displayName}\n")
        if (!p.stats.isNullOrEmpty()) sb.append("📊 Инфо: ${p.stats}\n")
        if (!p.bio.isNullOrEmpty()) sb.append("📝 Био: ${p.bio}\n")
        if (!p.extra.isNullOrEmpty()) sb.append("🔎 Детали: ${p.extra}")
        val body = sb.toString().trim().ifEmpty { "Подтверждённый публичный профиль (${p.url})" }

        addResultCard(
            badge = "${p.site} • ${p.nick}",
            badgeColor = "#00E676",
            header = p.displayName ?: p.nick,
            body = body,
            actionUrl = p.url,
            actionLabel = "Открыть профиль ↗"
        )
    }

    private fun cleanHtmlText(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString().replace(Regex("\\s+"), " ").trim()
    }

    private fun fetchRichProfile(nick: String, rule: PlatformRule): ProfileResult? {
        val profileUrl = String.format(rule.urlTemplate, nick)
        return try {
            when (rule.useApi) {
                "github" -> {
                    val conn = URL("https://api.github.com/users/$nick").openConnection() as HttpURLConnection
                    conn.setRequestProperty("User-Agent", "Jerpeyk-OSINT-App")
                    conn.connectTimeout = 6000
                    if (conn.responseCode != 200) return null
                    val j = JSONObject(conn.inputStream.bufferedReader().readText())
                    val name = j.optString("name").takeIf { it != "null" && it.isNotEmpty() }
                    val bio = j.optString("bio").takeIf { it != "null" && it.isNotEmpty() }
                    val loc = j.optString("location").takeIf { it != "null" && it.isNotEmpty() }
                    val repos = j.optInt("public_repos", 0)
                    val followers = j.optInt("followers", 0)
                    val created = j.optString("created_at").take(10)

                    var repoNames = ""
                    if (repos > 0) {
                        val rConn = URL("https://api.github.com/users/$nick/repos?sort=updated&per_page=3").openConnection() as HttpURLConnection
                        rConn.setRequestProperty("User-Agent", "Jerpeyk-OSINT-App")
                        if (rConn.responseCode == 200) {
                            val arr = JSONArray(rConn.inputStream.bufferedReader().readText())
                            val list = (0 until arr.length()).map { arr.getJSONObject(it).optString("name") }
                            if (list.isNotEmpty()) repoNames = "Репозитории: ${list.joinToString(", ")}"
                        }
                    }
                    ProfileResult(
                        site = "GitHub",
                        nick = nick,
                        url = profileUrl,
                        displayName = name,
                        bio = bio,
                        stats = "Репо: $repos | Подписчики: $followers | Создан: $created",
                        extra = listOfNotNull(loc?.let { "Город: $it" }, repoNames.ifEmpty { null }).joinToString(" • ")
                    )
                }

                "reddit" -> {
                    val conn = URL("https://www.reddit.com/user/$nick/about.json").openConnection() as HttpURLConnection
                    conn.setRequestProperty("User-Agent", "android:com.jerpeyk.app:v1.3")
                    conn.connectTimeout = 6000
                    if (conn.responseCode != 200) return null
                    val data = JSONObject(conn.inputStream.bufferedReader().readText()).optJSONObject("data") ?: return null
                    if (data.optBoolean("is_suspended", false)) return null
                    val sub = data.optJSONObject("subreddit")
                    val title = sub?.optString("title")?.takeIf { it.isNotEmpty() }
                    val bio = sub?.optString("public_description")?.takeIf { it.isNotEmpty() }
                    val karma = data.optInt("total_karma", 0)
                    val createdUtc = data.optLong("created_utc", 0L)
                    val dateStr = if (createdUtc > 0) SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(createdUtc * 1000)) else "?"
                    ProfileResult(
                        site = "Reddit",
                        nick = nick,
                        url = profileUrl,
                        displayName = title ?: nick,
                        bio = bio,
                        stats = "Карма: $karma | Создан: $dateStr"
                    )
                }

                "chess" -> {
                    val conn = URL("https://api.chess.com/pub/player/$nick").openConnection() as HttpURLConnection
                    conn.setRequestProperty("User-Agent", "Jerpeyk-OSINT")
                    if (conn.responseCode != 200) return null
                    val j = JSONObject(conn.inputStream.bufferedReader().readText())
                    val name = j.optString("name").takeIf { it.isNotEmpty() }
                    val country = j.optString("country").substringAfterLast("/")
                    val status = j.optString("status")
                    ProfileResult(
                        site = "Chess.com",
                        nick = nick,
                        url = profileUrl,
                        displayName = name,
                        stats = "Статус: $status | Страна: $country"
                    )
                }

                "lichess" -> {
                    val conn = URL("https://lichess.org/api/user/$nick").openConnection() as HttpURLConnection
                    if (conn.responseCode != 200) return null
                    val j = JSONObject(conn.inputStream.bufferedReader().readText())
                    if (j.optBoolean("disabled", false)) return null
                    val profile = j.optJSONObject("profile")
                    val bio = profile?.optString("bio")?.takeIf { it.isNotEmpty() }
                    val country = profile?.optString("country")?.takeIf { it.isNotEmpty() }
                    ProfileResult(
                        site = "Lichess",
                        nick = nick,
                        url = profileUrl,
                        bio = bio,
                        stats = country?.let { "Страна: $it" }
                    )
                }

                else -> {
                    val conn = URL(profileUrl).openConnection() as HttpURLConnection
                    conn.requestMethod = "GET"
                    conn.connectTimeout = 6000
                    conn.readTimeout = 6000
                    conn.instanceFollowRedirects = true
                    conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36")
                    conn.setRequestProperty("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7")

                    val code = conn.responseCode
                    if (code != 200) return null

                    val html = conn.inputStream.bufferedReader().use { it.readText().take(25000) }
                    for (marker in rule.missingMarkers) {
                        if (html.contains(marker, ignoreCase = true)) return null
                    }

                    if (rule.name == "Telegram") {
                        val tgName = Regex("<div class=\"tgme_page_title\"[^>]*>(.*?)</div>", RegexOption.DOT_MATCHES_ALL)
                            .find(html)?.groupValues?.get(1)?.let { cleanHtmlText(it) }
                        if (tgName.isNullOrEmpty()) return null
                        val tgBio = Regex("<div class=\"tgme_page_description\"[^>]*>(.*?)</div>", RegexOption.DOT_MATCHES_ALL)
                            .find(html)?.groupValues?.get(1)?.let { cleanHtmlText(it) }
                        val tgExtra = Regex("<div class=\"tgme_page_extra\"[^>]*>(.*?)</div>", RegexOption.DOT_MATCHES_ALL)
                            .find(html)?.groupValues?.get(1)?.let { cleanHtmlText(it) }

                        return ProfileResult(
                            site = "Telegram",
                            nick = nick,
                            url = profileUrl,
                            displayName = tgName,
                            bio = tgBio?.takeIf { it.isNotEmpty() },
                            stats = tgExtra?.takeIf { it.isNotEmpty() }
                        )
                    }

                    val ogTitle = Regex("<meta[^>]+property=[\"']og:title[\"'][^>]+content=[\"'](.*?)[\"']", RegexOption.IGNORE_CASE)
                        .find(html)?.groupValues?.get(1)?.let { cleanHtmlText(it) }
                    val titleTag = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                        .find(html)?.groupValues?.get(1)?.let { cleanHtmlText(it) }
                    val ogDesc = Regex("<meta[^>]+(?:name|property)=[\"'](?:og:)?description[\"'][^>]+content=[\"'](.*?)[\"']", RegexOption.IGNORE_CASE)
                        .find(html)?.groupValues?.get(1)?.let { cleanHtmlText(it) }

                    val bestTitle = (ogTitle ?: titleTag)?.take(90)
                    val bestBio = ogDesc?.takeIf { it != bestTitle && it.length > 3 }?.take(180)

                    ProfileResult(
                        site = rule.name,
                        nick = nick,
                        url = profileUrl,
                        displayName = bestTitle,
                        bio = bestBio
                    )
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun searchFio(fio: String, city: String, work: String, extra: String) {
        clearResults()
        val parts = mutableListOf("\"$fio\"")
        if (city.isNotEmpty()) parts.add("\"$city\"")
        if (work.isNotEmpty()) parts.add("\"$work\"")
        if (extra.isNotEmpty()) parts.add("\"$extra\"")

        val baseQuery = parts.joinToString(" ")
        val encBase = URLEncoder.encode(baseQuery, "UTF-8")
        val encDocs = URLEncoder.encode("$baseQuery (filetype:pdf OR filetype:doc OR filetype:docx OR filetype:xls OR filetype:xlsx)", "UTF-8")
        val encSocial = URLEncoder.encode("$baseQuery (site:linkedin.com OR site:facebook.com OR site:vk.com OR site:instagram.com OR site:habr.com)", "UTF-8")
        val encRegistries = URLEncoder.encode("$baseQuery (ФОП OR ИП OR ООО OR ТОВ OR суд OR резюме OR выпускник)", "UTF-8")

        addResultCard("GOOGLE DORK", "#00E676", "Точный поиск по всей сети", "Запрос: $baseQuery", "https://www.google.com/search?q=$encBase", "Искать в Google ↗")
        addResultCard("ДОКУМЕНТЫ", "#FF9100", "Слитые ведомости, резюме и списки", "Поиск по файлам PDF, Word, Excel с упоминанием ФИО", "https://www.google.com/search?q=$encDocs", "Искать документы ↗")
        addResultCard("СОЦСЕТИ", "#2979FF", "Профили в LinkedIn, Facebook, VK, Habr", "Поиск страниц с реальными именем и фамилией", "https://www.google.com/search?q=$encSocial", "Искать в соцсетях ↗")
        addResultCard("РЕЕСТРЫ", "#E040FB", "Бизнес-базы, ФОП/ИП, суды", "Поиск официальных упоминаний и карточек", "https://www.google.com/search?q=$encRegistries", "Проверить реестры ↗")
    }

    private fun lookupIpOrDomain(target: String) {
        clearResults()
        progressBar.visibility = View.VISIBLE
        statusText.visibility = View.VISIBLE
        progressBar.progress = 50
        statusText.text = "Запрашиваю DNS и гео-данные..."

        scope.launch {
            val data = withContext(Dispatchers.IO) {
                try {
                    val ip = InetAddress.getByName(target).hostAddress ?: target
                    val apiJson = URL("http://ip-api.com/json/$ip?fields=status,message,country,countryCode,regionName,city,lat,lon,isp,org,as,proxy,hosting").readText()
                    Pair(ip, JSONObject(apiJson))
                } catch (e: Exception) {
                    null
                }
            }
            progressBar.visibility = View.GONE
            statusText.visibility = View.GONE

            if (data == null || data.second.optString("status") != "success") {
                addResultCard("ОШИБКА", "#FF5252", "Не удалось пробить цель", "Проверь правильность домена или IP-адреса.", null)
                return@launch
            }

            val (ip, json) = data
            val lat = json.optDouble("lat")
            val lon = json.optDouble("lon")
            val info = """
                🔢 IP: $ip
                🌍 Локация: ${json.optString("country")} (${json.optString("city")}, ${json.optString("regionName")})
                📡 Провайдер: ${json.optString("isp")}
                🏢 Организация: ${json.optString("org")}
                🔗 ASN: ${json.optString("as")}
                🛡 VPN/Proxy: ${json.optBoolean("proxy")} | 🖥 Хостинг: ${json.optBoolean("hosting")}
                📍 Координаты: $lat, $lon
            """.trimIndent()

            addResultCard("GEO & ASN", "#00E676", "$target ($ip)", info, "geo:$lat,$lon?q=$lat,$lon($target)", "Открыть точку на карте 📍")
            addResultCard("SHODAN & SSL", "#2979FF", "Открытые порты и сертификаты", "Проверка инфраструктуры сервера и поддоменов", "https://www.shodan.io/host/$ip", "Открыть в Shodan ↗")
        }
    }

    private fun checkPhone(rawPhone: String) {
        clearResults()
        val clean = rawPhone.replace(Regex("[^0-9+]"), "")
        val digitsOnly = clean.removePrefix("+")
        val encoded = URLEncoder.encode("\"$clean\"", "UTF-8")

        addResultCard("TELEGRAM", "#2979FF", "Проверка аккаунта по номеру", "Прямой переход в профиль / чат: $clean", "https://t.me/+$digitsOnly", "Открыть в Telegram ↗")
        addResultCard("WHATSAPP", "#00E676", "Проверка регистрации в WhatsApp", "Открыть диалог с номером $clean", "https://wa.me/$digitsOnly", "Открыть в WhatsApp ↗")
        addResultCard("GOOGLE DORKS", "#FF9100", "Упоминания номера в сети и PDF", "Точный поиск номера в документах и объявлениях", "https://www.google.com/search?q=$encoded", "Искать в Google ↗")
    }

    private fun analyzeExif(uri: Uri) {
        clearResults()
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
                val mapUrl = if (latLong != null) "geo:${latLong[0]},${latLong[1]}?q=${latLong[0]},${latLong[1]}(Photo+GPS)" else null
                val gpsStr = if (latLong != null) "${latLong[0]}, ${latLong[1]}" else "Отсутствуют"

                val info = """
                    📱 Камера: $make $model
                    📅 Дата: $date
                    🛠 Редактор/ПО: $software
                    📐 Размер: ${width}x${height}
                    📍 GPS: $gpsStr
                """.trimIndent()

                addResultCard("EXIF МЕТАДАННЫЕ", "#FF9100", "Результат анализа фото", info, mapUrl, "Открыть GPS на карте 📍")
            }
        } catch (e: Exception) {
            addResultCard("ОШИБКА EXIF", "#FF5252", "Не удалось прочитать метаданные", "${e.message}", null)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}

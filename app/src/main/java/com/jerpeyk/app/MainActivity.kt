package com.jerpeyk.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.Html
import android.text.method.LinkMovementMethod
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

class MainActivity : AppCompatActivity() {

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private lateinit var resultText: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView
    private lateinit var openMapBtn: Button
    private lateinit var copyBtn: Button
    private var lastGpsCoords: Pair<Double, Double>? = null
    private var lastPlainReport: String = ""

    private lateinit var panelNick: LinearLayout
    private lateinit var panelFio: LinearLayout
    private lateinit var panelEmail: LinearLayout
    private lateinit var panelTools: LinearLayout

    private lateinit var inputNick1: EditText
    private lateinit var inputNick2: EditText

    private lateinit var inputFioName: EditText
    private lateinit var inputFioCity: EditText
    private lateinit var inputFioWork: EditText
    private lateinit var inputFioExtra: EditText

    private lateinit var inputEmail: EditText
    private lateinit var inputTools: EditText

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { analyzeExif(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 42, 32, 32)
            setBackgroundColor(Color.parseColor("#0F1115"))
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, 18)
        }

        val title = TextView(this).apply {
            text = "🕵️ JERPEYK v1.1"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#00E676"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        copyBtn = Button(this).apply {
            text = "📋 Копия"
            textSize = 12f
            visibility = View.GONE
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#263238"))
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Jerpeyk Report", lastPlainReport))
                Toast.makeText(this@MainActivity, "Отчёт скопирован!", Toast.LENGTH_SHORT).show()
            }
        }

        headerRow.addView(title)
        headerRow.addView(copyBtn)

        val navRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, 16)
        }

        val tabNick = createTabButton("👤 Ник") { switchTab(0) }
        val tabFio = createTabButton("🪪 ФИО") { switchTab(1) }
        val tabEmail = createTabButton("📧 Почта") { switchTab(2) }
        val tabTools = createTabButton("🌐 IP/Тел/EXIF") { switchTab(3) }

        navRow.addView(tabNick)
        navRow.addView(tabFio)
        navRow.addView(tabEmail)
        navRow.addView(tabTools)

        panelNick = buildNickPanel()
        panelFio = buildFioPanel()
        panelEmail = buildEmailPanel()
        panelTools = buildToolsPanel()

        statusText = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#80CBC4"))
            visibility = View.GONE
            setPadding(0, 8, 0, 4)
        }

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            visibility = View.GONE
        }

        openMapBtn = Button(this).apply {
            text = "📍 Открыть GPS на карте"
            visibility = View.GONE
            setBackgroundColor(Color.parseColor("#2979FF"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                lastGpsCoords?.let { (lat, lon) ->
                    val gmmIntentUri = Uri.parse("geo:$lat,$lon?q=$lat,$lon(Jerpeyk+Target)")
                    startActivity(Intent(Intent.ACTION_VIEW, gmmIntentUri))
                }
            }
        }

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ).apply { topMargin = 14 }
            setBackgroundColor(Color.parseColor("#161920"))
            setPadding(24, 24, 24, 24)
        }

        resultText = TextView(this).apply {
            text = "Jerpeyk v1.1 готов к работе. Выбери режим сверху."
            setTextColor(Color.parseColor("#E0E0E0"))
            textSize = 14f
            movementMethod = LinkMovementMethod.getInstance()
            setLinkTextColor(Color.parseColor("#40C4FF"))
        }

        scroll.addView(resultText)

        root.addView(headerRow)
        root.addView(navRow)
        root.addView(panelNick)
        root.addView(panelFio)
        root.addView(panelEmail)
        root.addView(panelTools)
        root.addView(statusText)
        root.addView(progressBar)
        root.addView(openMapBtn)
        root.addView(scroll)

        setContentView(root)
        switchTab(0)
    }

    private fun switchTab(index: Int) {
        panelNick.visibility = if (index == 0) View.VISIBLE else View.GONE
        panelFio.visibility = if (index == 1) View.VISIBLE else View.GONE
        panelEmail.visibility = if (index == 2) View.VISIBLE else View.GONE
        panelTools.visibility = if (index == 3) View.VISIBLE else View.GONE
        openMapBtn.visibility = View.GONE
    }

    private fun createTabButton(label: String, action: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 11f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#1F242D"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(4, 0, 4, 0)
            }
            setOnClickListener { action() }
        }
    }

    private fun createInput(hintText: String): EditText {
        return EditText(this).apply {
            hint = hintText
            setHintTextColor(Color.parseColor("#757575"))
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(24, 20, 24, 20)
            setBackgroundColor(Color.parseColor("#1C2029"))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 10 }
        }
    }

    private fun createActionButton(label: String, colorHex: String = "#00C853", action: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.parseColor(colorHex))
            setOnClickListener { action() }
        }
    }

    private fun buildNickPanel(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            inputNick1 = createInput("Основной никнейм (обязательно)")
            inputNick2 = createInput("Второй Username (по желанию)")
            val btnSearch = createActionButton("🔍 Сканировать 60+ платформ + Парсинг") {
                val n1 = inputNick1.text.toString().trim().removePrefix("@")
                val n2 = inputNick2.text.toString().trim().removePrefix("@")
                if (n1.isEmpty()) {
                    Toast.makeText(this@MainActivity, "Введи основной ник!", Toast.LENGTH_SHORT).show()
                } else {
                    val targets = listOfNotNull(n1, n2.takeIf { it.isNotEmpty() && it != n1 })
                    runDeepNicknameSearch(targets)
                }
            }
            addView(inputNick1)
            addView(inputNick2)
            addView(btnSearch)
        }
    }

    private fun buildFioPanel(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            inputFioName = createInput("ФИО (обязательно, напр: Иванов Иван)")
            inputFioCity = createInput("Город / Регион (необязательно)")
            inputFioWork = createInput("Работа / ВУЗ / Компания (необязательно)")
            inputFioExtra = createInput("Год рождения / Ник / Тел (необязательно)")
            val btnFio = createActionButton("🪪 Сформировать OSINT-досье по ФИО") {
                val fio = inputFioName.text.toString().trim()
                if (fio.isEmpty()) {
                    Toast.makeText(this@MainActivity, "Поле ФИО обязательно!", Toast.LENGTH_SHORT).show()
                } else {
                    runFioSearch(
                        fio,
                        inputFioCity.text.toString().trim(),
                        inputFioWork.text.toString().trim(),
                        inputFioExtra.text.toString().trim()
                    )
                }
            }
            addView(inputFioName)
            addView(inputFioCity)
            addView(inputFioWork)
            addView(inputFioExtra)
            addView(btnFio)
        }
    }

    private fun buildEmailPanel(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            inputEmail = createInput("Введи Email или Gmail...")
            val btnEmail = createActionButton("📧 Проверить почту, Gravatar и утечки") {
                val mail = inputEmail.text.toString().trim().lowercase()
                if (mail.isEmpty() || !mail.contains("@")) {
                    Toast.makeText(this@MainActivity, "Введи корректный Email!", Toast.LENGTH_SHORT).show()
                } else {
                    runEmailOsint(mail)
                }
            }
            addView(inputEmail)
            addView(btnEmail)
        }
    }

    private fun buildToolsPanel(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            inputTools = createInput("IP, домен или +номер телефона...")
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

            val btnIp = Button(this@MainActivity).apply {
                text = "🌐 IP/Домен"
                textSize = 12f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#263238"))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(0, 0, 6, 0) }
                setOnClickListener {
                    val q = inputTools.text.toString().trim().removePrefix("https://").removePrefix("http://").substringBefore("/")
                    if (q.isNotEmpty()) lookupIpOrDomain(q)
                }
            }

            val btnPhone = Button(this@MainActivity).apply {
                text = "📱 Телефон"
                textSize = 12f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#263238"))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(6, 0, 6, 0) }
                setOnClickListener {
                    val q = inputTools.text.toString().trim()
                    if (q.isNotEmpty()) checkPhone(q)
                }
            }

            val btnExif = Button(this@MainActivity).apply {
                text = "📷 Фото EXIF"
                textSize = 12f
                setTextColor(Color.BLACK)
                setBackgroundColor(Color.parseColor("#00E676"))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(6, 0, 0, 0) }
                setOnClickListener { pickImage.launch("image/*") }
            }

            row.addView(btnIp)
            row.addView(btnPhone)
            row.addView(btnExif)

            addView(inputTools)
            addView(row)
        }
    }

    private fun setHtmlResult(html: String) {
        val spanned = Html.fromHtml(html.replace("\n", "<br>"), Html.FROM_HTML_MODE_LEGACY)
        resultText.text = spanned
        lastPlainReport = spanned.toString()
        copyBtn.visibility = View.VISIBLE
    }

    // ==================== 1. DEEP NICKNAME OSINT ====================
    private fun runDeepNicknameSearch(nicks: List<String>) {
        openMapBtn.visibility = View.GONE
        progressBar.visibility = View.VISIBLE
        statusText.visibility = View.VISIBLE
        statusText.text = "Запуск глубокого сканирования..."
        setHtmlResult("🔍 Ищу профили и парсю открытые данные для: <b>${nicks.joinToString(", ")}</b>...")

        val platforms = listOf(
            "Telegram" to "https://t.me/%s",
            "YouTube" to "https://www.youtube.com/@%s",
            "Reddit" to "https://www.reddit.com/user/%s",
            "Steam" to "https://steamcommunity.com/id/%s",
            "Pinterest" to "https://www.pinterest.com/%s/",
            "Medium" to "https://medium.com/@%s",
            "Habr" to "https://habr.com/ru/users/%s/",
            "Pikabu" to "https://pikabu.ru/@%s",
            "GitLab" to "https://gitlab.com/%s",
            "SoundCloud" to "https://soundcloud.com/%s",
            "Twitch" to "https://www.twitch.tv/%s",
            "Linktree" to "https://linktr.ee/%s",
            "Pastebin" to "https://pastebin.com/u/%s",
            "Dev.to" to "https://dev.to/%s",
            "Codepen" to "https://codepen.io/%s",
            "Behance" to "https://www.behance.net/%s",
            "Dribbble" to "https://dribbble.com/%s",
            "Vimeo" to "https://vimeo.com/%s",
            "Flickr" to "https://www.flickr.com/people/%s/",
            "DeviantArt" to "https://www.deviantart.com/%s",
            "ArtStation" to "https://www.artstation.com/%s",
            "Wattpad" to "https://www.wattpad.com/user/%s",
            "About.me" to "https://about.me/%s",
            "Keybase" to "https://keybase.io/%s",
            "HackerOne" to "https://hackerone.com/%s",
            "TryHackMe" to "https://tryhackme.com/p/%s",
            "Replit" to "https://replit.com/@%s",
            "Kaggle" to "https://www.kaggle.com/%s",
            "DockerHub" to "https://hub.docker.com/u/%s",
            "PyPI" to "https://pypi.org/user/%s/",
            "NPM" to "https://www.npmjs.com/~%s",
            "SourceForge" to "https://sourceforge.net/u/%s/profile",
            "Bitbucket" to "https://bitbucket.org/%s/",
            "Patreon" to "https://www.patreon.com/%s",
            "BuyMeACoffee" to "https://www.buymeacoffee.com/%s",
            "Ko-fi" to "https://ko-fi.com/%s",
            "Boosty" to "https://boosty.to/%s",
            "Bandcamp" to "https://%s.bandcamp.com",
            "Last.fm" to "https://www.last.fm/user/%s",
            "Mixcloud" to "https://www.mixcloud.com/%s/",
            "Letterboxd" to "https://letterboxd.com/%s/",
            "MyAnimeList" to "https://myanimelist.net/profile/%s",
            "Chess.com" to "https://www.chess.com/member/%s",
            "Lichess" to "https://lichess.org/@/%s",
            "Roblox" to "https://www.roblox.com/user.aspx?username=%s",
            "Scratch" to "https://scratch.mit.edu/users/%s/",
            "Instructables" to "https://www.instructables.com/member/%s/",
            "Thingiverse" to "https://www.thingiverse.com/%s/designs",
            "Disqus" to "https://disqus.com/by/%s/",
            "Gravatar" to "https://en.gravatar.com/%s",
            "WordPress" to "https://%s.wordpress.com",
            "Tumblr" to "https://%s.tumblr.com",
            "Blogger" to "https://%s.blogspot.com",
            "LiveJournal" to "https://%s.livejournal.com",
            "Ask.fm" to "https://ask.fm/%s",
            "VK" to "https://vk.com/%s",
            "OK.ru" to "https://ok.ru/%s",
            "Drive2" to "https://www.drive2.ru/users/%s/",
            "DTF" to "https://dtf.ru/u/%s",
            "VC.ru" to "https://vc.ru/u/%s"
        )

        scope.launch {
            val semaphore = Semaphore(18)
            val allBlocks = mutableListOf<String>()
            var checkedCount = 0
            val totalChecks = nicks.size * (platforms.size + 1)

            for (nick in nicks) {
                val nickResults = mutableListOf<String>()

                val ghJob = async(Dispatchers.IO) {
                    val ghData = fetchGithubDeep(nick)
                    if (ghData != null) {
                        synchronized(nickResults) { nickResults.add(0, ghData) }
                    }
                    checkedCount++
                    withContext(Dispatchers.Main) {
                        statusText.text = "Проверено: $checkedCount / $totalChecks"
                    }
                }

                val siteJobs = platforms.map { (siteName, pattern) ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            val url = String.format(pattern, nick)
                            val scrapedInfo = scrapeProfile(siteName, url)
                            if (scrapedInfo != null) {
                                synchronized(nickResults) {
                                    nickResults.add(scrapedInfo)
                                }
                            }
                            checkedCount++
                            if (checkedCount % 5 == 0 || checkedCount == totalChecks) {
                                withContext(Dispatchers.Main) {
                                    statusText.text = "Проверено: $checkedCount / $totalChecks"
                                }
                            }
                        }
                    }
                }

                ghJob.await()
                siteJobs.awaitAll()

                if (nickResults.isEmpty()) {
                    allBlocks.add("<b>👤 Ник [$nick]:</b> совпадений не найдено.")
                } else {
                    allBlocks.add("<b>👤 Ник [$nick] — найдено (${nickResults.size}):</b>\n\n" + nickResults.joinToString("\n\n"))
                }
            }

            progressBar.visibility = View.GONE
            statusText.visibility = View.GONE
            setHtmlResult(allBlocks.joinToString("\n<hr>\n"))
        }
    }

    private fun fetchGithubDeep(nick: String): String? {
        return try {
            val conn = URL("https://api.github.com/users/$nick").openConnection() as HttpURLConnection
            conn.setRequestProperty("User-Agent", "Jerpeyk-OSINT")
            conn.connectTimeout = 5000
            if (conn.responseCode != 200) return null

            val json = JSONObject(conn.inputStream.bufferedReader().readText())
            val name = json.optString("name").takeIf { it.isNotEmpty() && it != "null" } ?: nick
            val bio = json.optString("bio").takeIf { it.isNotEmpty() && it != "null" }
            val location = json.optString("location").takeIf { it.isNotEmpty() && it != "null" }
            val company = json.optString("company").takeIf { it.isNotEmpty() && it != "null" }
            val blog = json.optString("blog").takeIf { it.isNotEmpty() && it != "null" }
            val reposCount = json.optInt("public_repos", 0)
            val created = json.optString("created_at").take(10)

            val repoNames = mutableListOf<String>()
            if (reposCount > 0) {
                val rConn = URL("https://api.github.com/users/$nick/repos?sort=updated&per_page=3").openConnection() as HttpURLConnection
                rConn.setRequestProperty("User-Agent", "Jerpeyk-OSINT")
                if (rConn.responseCode == 200) {
                    val arr = JSONArray(rConn.inputStream.bufferedReader().readText())
                    for (i in 0 until arr.length()) {
                        val r = arr.getJSONObject(i)
                        val rName = r.optString("name")
                        val lang = r.optString("language").takeIf { it != "null" && it.isNotEmpty() } ?: "?"
                        repoNames.add("$rName ($lang)")
                    }
                }
            }

            val sb = StringBuilder()
            sb.append("✅ <b>GitHub (Deep):</b> <a href=\"https://github.com/$nick\">github.com/$nick</a>\n")
            sb.append("   • Имя: <b>$name</b> | Рега: $created | Репо: $reposCount\n")
            if (bio != null) sb.append("   • Био: <i>$bio</i>\n")
            if (location != null) sb.append("   • Локация: $location\n")
            if (company != null) sb.append("   • Компания: $company\n")
            if (blog != null) sb.append("   • Сайт: $blog\n")
            if (repoNames.isNotEmpty()) sb.append("   • Свежие репо: ${repoNames.joinToString(", ")}")
            sb.toString().trimEnd()
        } catch (_: Exception) {
            null
        }
    }

    private fun scrapeProfile(siteName: String, urlStr: String): String? {
        return try {
            val conn = URL(urlStr).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 4500
            conn.readTimeout = 4500
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            conn.setRequestProperty("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8")

            val code = conn.responseCode
            if (code != 200) return null

            val html = conn.inputStream.bufferedReader().use { it.readText().take(18000) }
            val lowerHtml = html.lowercase()

            if (siteName == "Telegram" && !html.contains("tgme_page_title")) return null
            if (siteName == "YouTube" && (lowerHtml.contains("404 not found") || !lowerHtml.contains("og:title"))) return null
            if (siteName == "Reddit" && lowerHtml.contains("nobody on reddit goes by that name")) return null
            if (siteName == "Steam" && lowerHtml.contains("the specified profile could not be found")) return null
            if (siteName == "TikTok" && !lowerHtml.contains("og:title")) return null
            if (lowerHtml.contains("page not found") || lowerHtml.contains("страница не найдена")) return null

            val ogTitle = extractMeta(html, "og:title") ?: extractTitle(html)
            val ogDesc = extractMeta(html, "og:description") ?: extractMeta(html, "description")

            val sb = StringBuilder()
            sb.append("✅ <b>$siteName:</b> <a href=\"$urlStr\">$urlStr</a>")
            if (!ogTitle.isNullOrBlank()) {
                val cleanTitle = ogTitle.replace("\\s+".toRegex(), " ").take(80)
                sb.append("\n   • Заголовок: <b>$cleanTitle</b>")
            }
            if (!ogDesc.isNullOrBlank() && ogDesc != ogTitle) {
                val cleanDesc = ogDesc.replace("\\s+".toRegex(), " ").take(130)
                sb.append("\n   • Инфо: <i>$cleanDesc</i>")
            }
            sb.toString()
        } catch (_: Exception) {
            null
        }
    }

    private fun extractMeta(html: String, propertyName: String): String? {
        val q = "[\"']"
        val regex1 = Regex("<meta[^>]+(?:property|name)=$q$propertyName$q[^>]+content=$q([^\"']+)$q", RegexOption.IGNORE_CASE)
        val regex2 = Regex("<meta[^>]+content=$q([^\"']+)$q[^>]+(?:property|name)=$q$propertyName$q", RegexOption.IGNORE_CASE)
        val raw = regex1.find(html)?.groupValues?.get(1) ?: regex2.find(html)?.groupValues?.get(1) ?: return null
        return Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString().trim()
    }

    private fun extractTitle(html: String): String? {
        val regex = Regex("<title[^>]*>([^<]+)</title>", RegexOption.IGNORE_CASE)
        val raw = regex.find(html)?.groupValues?.get(1) ?: return null
        return Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString().trim()
    }

    // ==================== 2. FIO OSINT ====================
    private fun runFioSearch(fio: String, city: String, work: String, extra: String) {
        openMapBtn.visibility = View.GONE
        progressBar.visibility = View.GONE
        statusText.visibility = View.GONE

        val parts = mutableListOf("\"$fio\"")
        if (city.isNotEmpty()) parts.add("\"$city\"")
        if (work.isNotEmpty()) parts.add("\"$work\"")
        if (extra.isNotEmpty()) parts.add("\"$extra\"")

        val baseQuery = parts.joinToString(" ")
        val qEncoded = URLEncoder.encode(baseQuery, "UTF-8")
        val fioOnlyEncoded = URLEncoder.encode("\"$fio\"", "UTF-8")

        val docsQuery = URLEncoder.encode("$baseQuery (filetype:pdf OR filetype:xlsx OR filetype:docx OR filetype:txt)", "UTF-8")
        val socialQuery = URLEncoder.encode("$baseQuery (site:linkedin.com OR site:habr.com OR site:vk.com OR site:ok.ru OR site:facebook.com OR site:instagram.com)", "UTF-8")
        val registryUaQuery = URLEncoder.encode("$baseQuery (site:opendatabot.ua OR site:youcontrol.com.ua OR site:clarity-project.info OR site:court.gov.ua)", "UTF-8")
        val leaksPastesQuery = URLEncoder.encode("$baseQuery (site:pastebin.com OR site:github.com OR site:gist.github.com OR site:trello.com)", "UTF-8")

        val report = """
            <b>🪪 OSINT-разведка по ФИО:</b> $fio
            <b>🎯 Собранный фильтр:</b> <code>$baseQuery</code>

            <b>1. Глобальный поиск и документы:</b>
            🔎 <a href="https://www.google.com/search?q=$qEncoded">Google: Точное совпадение со всеми фильтрами</a>
            🦆 <a href="https://duckduckgo.com/?q=$qEncoded">DuckDuckGo: Поиск без цензуры выдачи</a>
            📄 <a href="https://www.google.com/search?q=$docsQuery">Слитые документы, списки и ведомости (PDF/XLS/DOC)</a>

            <b>2. Соцсети, резюме и пастбины:</b>
            👥 <a href="https://www.google.com/search?q=$socialQuery">Профили в соцсетях и карьерных базах</a>
            📋 <a href="https://www.google.com/search?q=$leaksPastesQuery">Упоминания в GitHub, Pastebin и Trello</a>

            <b>3. Открытые реестры (Бизнес / Суды):</b>
            ⚖️ <a href="https://www.google.com/search?q=$registryUaQuery">Проверка по открытым реестрам (ФОП / Суды)</a>
            🏢 <a href="https://opendatabot.ua/c?q=$fioOnlyEncoded">Прямой поиск в OpenDataBot</a>
        """.trimIndent()

        setHtmlResult(report)
    }

    // ==================== 3. EMAIL & PROTO-LEAKS OSINT ====================
    private fun runEmailOsint(email: String) {
        openMapBtn.visibility = View.GONE
        progressBar.visibility = View.VISIBLE
        statusText.visibility = View.VISIBLE
        statusText.text = "Проверяю Gravatar, утечки и следы в сети..."
        setHtmlResult("📧 Анализирую почту <b>$email</b>...")

        val md5 = md5Hex(email)
        val nickPart = email.substringBefore("@")
        val encodedMail = URLEncoder.encode("\"$email\"", "UTF-8")

        scope.launch {
            val gravatarInfo = withContext(Dispatchers.IO) { checkGravatar(md5) }
            val breachInfo = withContext(Dispatchers.IO) { checkXposedOrNot(email) }
            val ghCommitInfo = withContext(Dispatchers.IO) { checkGithubEmailCommits(email) }

            progressBar.visibility = View.GONE
            statusText.visibility = View.GONE

            val report = """
                <b>📧 Досье на Email:</b> $email
                <b>🔑 MD5-хэш:</b> <code>$md5</code>

                <b>1. Профиль Gravatar (публичные данные):</b>
                $gravatarInfo

                <b>2. Проверка публичных инцидентов и баз (Прото-утечки):</b>
                $breachInfo

                <b>3. Следы в коде (GitHub Commits):</b>
                $ghCommitInfo

                <b>4. Прямые OSINT-проверки по этой почте:</b>
                🔎 <a href="https://www.google.com/search?q=$encodedMail">Поиск точной почты в Google</a>
                📄 <a href="https://www.google.com/search?q=$encodedMail+filetype:txt+OR+filetype:csv+OR+filetype:xls">Поиск почты в текстовых базах и таблицах</a>
                👤 <a href="https://epieos.com/?q=$email">Открыть в Epieos (Google ID / Карты / Отзывы)</a>
                🕵️ <a href="https://intelx.io/?s=$email">Проверить в Intelligence X (Архивы / Даркнет)</a>
                💡 <i>Совет: проверь логин <b>$nickPart</b> во вкладке «Ник»!</i>
            """.trimIndent()

            setHtmlResult(report)
        }
    }

    private fun checkGravatar(md5: String): String {
        return try {
            val conn = URL("https://en.gravatar.com/$md5.json").openConnection() as HttpURLConnection
            conn.setRequestProperty("User-Agent", "Jerpeyk-OSINT")
            conn.connectTimeout = 5000
            if (conn.responseCode != 200) return "❌ Профиль Gravatar не привязан."

            val json = JSONObject(conn.inputStream.bufferedReader().readText())
            val entry = json.getJSONArray("entry").getJSONObject(0)
            val displayName = entry.optString("displayName", "Не указано")
            val location = entry.optString("currentLocation", "Не указана")
            val about = entry.optString("aboutMe", "")
            val profileUrl = entry.optString("profileUrl", "https://gravatar.com/$md5")

            val sb = StringBuilder()
            sb.append("✅ <b>Найден профиль!</b> (<a href=\"$profileUrl\">Открыть</a>)\n")
            sb.append("   • Имя: <b>$displayName</b> | Город: $location")
            if (about.isNotEmpty()) sb.append("\n   • О себе: <i>$about</i>")
            sb.toString()
        } catch (_: Exception) {
            "❌ Профиль Gravatar не найден."
        }
    }

    private fun checkXposedOrNot(email: String): String {
        return try {
            val conn = URL("https://api.xposedornot.com/v1/check-email/$email").openConnection() as HttpURLConnection
            conn.setRequestProperty("User-Agent", "Jerpeyk-OSINT")
            conn.connectTimeout = 6000
            val code = conn.responseCode
            if (code == 404) return "✅ В открытых базах инцидентов XposedOrNot не засвечен."
            if (code != 200) return "⚠️ API проверки временно недоступен (код $code)."

            val json = JSONObject(conn.inputStream.bufferedReader().readText())
            val breachesArr = json.optJSONArray("breaches")?.optJSONArray(0)
            if (breachesArr != null && breachesArr.length() > 0) {
                val list = mutableListOf<String>()
                for (i in 0 until breachesArr.length()) {
                    list.add(breachesArr.getString(i))
                }
                "⚠️ <b>Засвечен в базах (${list.size}):</b> ${list.joinToString(", ")}"
            } else {
                "✅ Упоминаний в публичных утечках не найдено."
            }
        } catch (_: Exception) {
            "⚠️ Не удалось связаться с базой утечек."
        }
    }

    private fun checkGithubEmailCommits(email: String): String {
        return try {
            val encoded = URLEncoder.encode(email, "UTF-8")
            val conn = URL("https://api.github.com/search/commits?q=author-email:$encoded&per_page=1").openConnection() as HttpURLConnection
            conn.setRequestProperty("User-Agent", "Jerpeyk-OSINT")
            conn.setRequestProperty("Accept", "application/vnd.github.cloak-preview+json")
            conn.connectTimeout = 5000
            if (conn.responseCode != 200) return "❌ Публичных коммитов с этой почтой не найдено."

            val json = JSONObject(conn.inputStream.bufferedReader().readText())
            val total = json.optInt("total_count", 0)
            if (total > 0) {
                val item = json.getJSONArray("items").getJSONObject(0)
                val author = item.optJSONObject("author")
                val login = author?.optString("login") ?: "неизвестен"
                val repo = item.optJSONObject("repository")?.optString("full_name") ?: ""
                "✅ <b>Найдено коммитов: $total</b> | Аккаунт GitHub: <b>$login</b> (репо: $repo)"
            } else {
                "❌ Публичных коммитов с этой почтой не найдено."
            }
        } catch (_: Exception) {
            "❌ Не удалось проверить GitHub Commits."
        }
    }

    private fun md5Hex(input: String): String {
        val md = MessageDigest.getInstance("MD5")
        val digest = md.digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    // ==================== 4. IP / PHONE / EXIF ====================
    private fun lookupIpOrDomain(target: String) {
        openMapBtn.visibility = View.GONE
        progressBar.visibility = View.VISIBLE
        setHtmlResult("🌐 Собираю данные по <b>$target</b>...")

        scope.launch {
            val report = withContext(Dispatchers.IO) {
                try {
                    val ip = InetAddress.getByName(target).hostAddress ?: target
                    val apiJson = URL("http://ip-api.com/json/$ip?fields=status,message,country,countryCode,regionName,city,lat,lon,isp,org,as,proxy,hosting").readText()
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
            progressBar.visibility = View.GONE
            if (lastGpsCoords != null) openMapBtn.visibility = View.VISIBLE
            setHtmlResult(report)
        }
    }

    private fun checkPhone(rawPhone: String) {
        openMapBtn.visibility = View.GONE
        val clean = rawPhone.replace(Regex("[^0-9+]"), "")
        val digitsOnly = clean.removePrefix("+")
        val encoded = URLEncoder.encode("\"$clean\"", "UTF-8")

        val report = """
            <b>📱 Анализ номера:</b> $clean

            <b>Прямые проверки:</b>
            💬 <a href="https://t.me/+$digitsOnly">Открыть в Telegram</a>
            🟢 <a href="https://wa.me/$digitsOnly">Открыть чат в WhatsApp</a>
            🟣 <a href="viber://chat?number=%2B$digitsOnly">Открыть в Viber</a>

            <b>Поисковые дорки:</b>
            🔎 <a href="https://www.google.com/search?q=$encoded">Точное совпадение в Google</a>
            📄 <a href="https://www.google.com/search?q=$encoded+filetype:pdf+OR+filetype:xls">Упоминания в PDF/XLS</a>
        """.trimIndent()

        setHtmlResult(report)
    }

    private fun analyzeExif(uri: Uri) {
        openMapBtn.visibility = View.GONE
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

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
    private var lastGpsCoords: Pair<Double, Double>? = null
    private lateinit var openMapBtn: Button
    private lateinit var copyBtn: Button
    private var lastPlainReport: String = ""

    private lateinit var panelNick: LinearLayout
    private lateinit var panelFio: LinearLayout
    private lateinit var panelEmail: LinearLayout
    private lateinit var panelNet: LinearLayout

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { analyzeExif(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 40, 32, 28)
            setBackgroundColor(Color.parseColor("#121212"))
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, 16)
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
            setBackgroundColor(Color.parseColor("#2C2C2C"))
            setOnClickListener {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Jerpeyk Report", lastPlainReport))
                Toast.makeText(this@MainActivity, "Отчёт скопирован!", Toast.LENGTH_SHORT).show()
            }
        }

        headerRow.addView(title)
        headerRow.addView(copyBtn)

        val tabsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, 16)
        }

        val tabNick = createTabButton("👤 Ник") { switchTab(0) }
        val tabFio = createTabButton("🪪 ФИО") { switchTab(1) }
        val tabEmail = createTabButton("📧 Почта") { switchTab(2) }
        val tabNet = createTabButton("🌐 IP/Тел/EXIF") { switchTab(3) }

        tabsRow.addView(tabNick)
        tabsRow.addView(tabFio)
        tabsRow.addView(tabEmail)
        tabsRow.addView(tabNet)

        panelNick = buildNickPanel()
        panelFio = buildFioPanel()
        panelEmail = buildEmailPanel()
        panelNet = buildNetPanel()

        statusText = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#80CBC4"))
            visibility = View.GONE
            setPadding(0, 8, 0, 4)
        }

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = false
            max = 100
            visibility = View.GONE
        }

        openMapBtn = Button(this).apply {
            text = "📍 Открыть GPS на карте"
            visibility = View.GONE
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
            ).apply { topMargin = 14 }
            setBackgroundColor(Color.parseColor("#1A1A1A"))
            setPadding(24, 24, 24, 24)
        }

        resultText = TextView(this).apply {
            text = "Jerpeyk v1.1 готов к работе.\n\n⚠️ Мы не несём ответственность за действия, содеянные людьми, которые не имеют отношение к Нам. Приложение создано исключительно в развлекательных целях, а также в целях науки о безопасности."
            setTextColor(Color.parseColor("#E0E0E0"))
            textSize = 13.5f
            movementMethod = LinkMovementMethod.getInstance()
            setLinkTextColor(Color.parseColor("#40C4FF"))
        }

        scroll.addView(resultText)

        root.addView(headerRow)
        root.addView(tabsRow)
        root.addView(panelNick)
        root.addView(panelFio)
        root.addView(panelEmail)
        root.addView(panelNet)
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
        panelNet.visibility = if (index == 3) View.VISIBLE else View.GONE
    }

    private fun createTabButton(label: String, action: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 11.5f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#252525"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(4, 0, 4, 0)
            }
            setOnClickListener { action() }
        }
    }

    private fun createInput(hintText: String): EditText {
        return EditText(this).apply {
            hint = hintText
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(24, 20, 24, 20)
            setBackgroundColor(Color.parseColor("#1E1E1E"))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 10 }
        }
    }

    private fun createActionButton(label: String, bgColor: String = "#00C853", action: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.parseColor(bgColor))
            setOnClickListener { action() }
        }
    }

    private fun buildNickPanel(): LinearLayout {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val nick1 = createInput("Основной Никнейм (обязательно)...")
        val nick2 = createInput("Второй Username (необязательно)...")
        val btn = createActionButton("🔍 Сканировать 60+ платформ + Парсинг") {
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
        val fioInput = createInput("ФИО (обязательно, напр: Иванов Иван Иванович)...")
        val cityInput = createInput("Город / Регион (необязательно)...")
        val workInput = createInput("Работа / ВУЗ / Компания (необязательно)...")
        val extraInput = createInput("Год рождения / Доп. слово (необязательно)...")
        val btn = createActionButton("🪪 Сформировать OSINT-поиск по ФИО") {
            val fio = fioInput.text.toString().trim()
            if (fio.isEmpty()) {
                Toast.makeText(this@MainActivity, "Поле ФИО обязательно!", Toast.LENGTH_SHORT).show()
            } else {
                searchFio(
                    fio,
                    cityInput.text.toString().trim(),
                    workInput.text.toString().trim(),
                    extraInput.text.toString().trim()
                )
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
        val emailInput = createInput("Email или Gmail (напр: target@gmail.com)...")
        val btn = createActionButton("📧 Пробить Email / Утечки / Gravatar") {
            val email = emailInput.text.toString().trim().lowercase()
            if (!email.contains("@")) {
                Toast.makeText(this@MainActivity, "Введи корректный Email!", Toast.LENGTH_SHORT).show()
            } else {
                checkEmail(email)
            }
        }
        box.addView(emailInput)
        box.addView(btn)
        return box
    }

    private fun buildNetPanel(): LinearLayout {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val targetInput = createInput("IP, домен или +номер телефона...")
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        val btnIp = Button(this).apply {
            text = "🌐 IP/Домен"
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#2C2C2C"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(4, 0, 4, 0) }
            setOnClickListener {
                val q = targetInput.text.toString().trim().removePrefix("https://").removePrefix("http://").substringBefore("/")
                if (q.isNotEmpty()) lookupIpOrDomain(q)
            }
        }

        val btnPhone = Button(this).apply {
            text = "📱 Телефон"
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#2C2C2C"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(4, 0, 4, 0) }
            setOnClickListener {
                val q = targetInput.text.toString().trim()
                if (q.isNotEmpty()) checkPhone(q)
            }
        }

        val btnExif = Button(this).apply {
            text = "📷 EXIF Фото"
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#2C2C2C"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(4, 0, 4, 0) }
            setOnClickListener { pickImage.launch("image/*") }
        }

        row.addView(btnIp)
        row.addView(btnPhone)
        row.addView(btnExif)
        box.addView(targetInput)
        box.addView(row)
        return box
    }

    private fun setHtmlResult(html: String) {
        val spanned = Html.fromHtml(html.replace("\n", "<br>"), Html.FROM_HTML_MODE_LEGACY)
        resultText.text = spanned
        lastPlainReport = spanned.toString()
        copyBtn.visibility = View.VISIBLE
    }

    private fun getPlatforms(u: String): List<Pair<String, String>> = listOf(
        "GitHub" to "https://github.com/$u",
        "Telegram" to "https://t.me/$u",
        "Reddit" to "https://www.reddit.com/user/$u",
        "Steam" to "https://steamcommunity.com/id/$u",
        "YouTube" to "https://www.youtube.com/@$u",
        "TikTok" to "https://www.tiktok.com/@$u",
        "Pinterest" to "https://www.pinterest.com/$u/",
        "Medium" to "https://medium.com/@$u",
        "Habr" to "https://habr.com/ru/users/$u/",
        "Pikabu" to "https://pikabu.ru/@$u",
        "GitLab" to "https://gitlab.com/$u",
        "Bitbucket" to "https://bitbucket.org/$u/",
        "SoundCloud" to "https://soundcloud.com/$u",
        "Twitch" to "https://www.twitch.tv/$u",
        "Linktree" to "https://linktr.ee/$u",
        "Pastebin" to "https://pastebin.com/u/$u",
        "Dev.to" to "https://dev.to/$u",
        "Keybase" to "https://keybase.io/$u",
        "HackerOne" to "https://hackerone.com/$u",
        "Bugcrowd" to "https://bugcrowd.com/$u",
        "CodePen" to "https://codepen.io/$u",
        "Replit" to "https://replit.com/@$u",
        "Kaggle" to "https://www.kaggle.com/$u",
        "HuggingFace" to "https://huggingface.co/$u",
        "DockerHub" to "https://hub.docker.com/u/$u",
        "NPM" to "https://www.npmjs.com/~$u",
        "PyPI" to "https://pypi.org/user/$u/",
        "Patreon" to "https://www.patreon.com/$u",
        "BuyMeACoffee" to "https://www.buymeacoffee.com/$u",
        "Ko-fi" to "https://ko-fi.com/$u",
        "Behance" to "https://www.behance.net/$u",
        "Dribbble" to "https://dribbble.com/$u",
        "DeviantArt" to "https://www.deviantart.com/$u",
        "ArtStation" to "https://www.artstation.com/$u",
        "Flickr" to "https://www.flickr.com/people/$u/",
        "500px" to "https://500px.com/p/$u",
        "Vimeo" to "https://vimeo.com/$u",
        "Dailymotion" to "https://www.dailymotion.com/$u",
        "Bandcamp" to "https://$u.bandcamp.com",
        "Mixcloud" to "https://www.mixcloud.com/$u/",
        "Last.fm" to "https://www.last.fm/user/$u",
        "Genius" to "https://genius.com/$u",
        "Letterboxd" to "https://letterboxd.com/$u/",
        "MyAnimeList" to "https://myanimelist.net/profile/$u",
        "Chess.com" to "https://www.chess.com/member/$u",
        "Lichess" to "https://lichess.org/@/$u",
        "Roblox" to "https://www.roblox.com/user.aspx?username=$u",
        "Minecraft (NameMC)" to "https://namemc.com/profile/$u",
        "Speedrun.com" to "https://www.speedrun.com/users/$u",
        "Instructables" to "https://www.instructables.com/member/$u/",
        "Thingiverse" to "https://www.thingiverse.com/$u",
        "Gravatar" to "https://en.gravatar.com/$u",
        "About.me" to "https://about.me/$u",
        "Carrd" to "https://$u.carrd.co",
        "Tumblr" to "https://$u.tumblr.com",
        "WordPress" to "https://$u.wordpress.com",
        "Blogger" to "https://$u.blogspot.com",
        "Substack" to "https://substack.com/@$u",
        "Mastodon.social" to "https://mastodon.social/@$u",
        "Threads" to "https://www.threads.net/@$u",
        "Bluesky" to "https://bsky.app/profile/$u.bsky.social",
        "Drive2" to "https://www.drive2.ru/users/$u/",
        "4PDA" to "https://4pda.to/forum/index.php?act=findpost&user=$u"
    )

    private fun searchNicknames(nicks: List<String>) {
        openMapBtn.visibility = View.GONE
        progressBar.visibility = View.VISIBLE
        statusText.visibility = View.VISIBLE
        progressBar.progress = 0

        val allTasks = nicks.flatMap { nick ->
            getPlatforms(nick).map { (site, url) -> Triple(nick, site, url) }
        }
        val total = allTasks.size
        var checked = 0

        setHtmlResult("🔍 Запускаю глубокое сканирование ($total проверок) для: <b>${nicks.joinToString(", ")}</b>...")

        scope.launch {
            val foundCards = mutableListOf<String>()
            val semaphore = Semaphore(20)

            val jobs = allTasks.map { (nick, site, url) ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        val details = scrapeProfileDetails(site, nick, url)
                        synchronized(this@MainActivity) {
                            checked++
                            val pct = (checked * 100) / total
                            launch(Dispatchers.Main) {
                                progressBar.progress = pct
                                statusText.text = "Проверено: $checked / $total ($pct%)"
                            }
                        }
                        if (details != null) {
                            synchronized(foundCards) {
                                foundCards.add(details)
                            }
                        }
                    }
                }
            }

            jobs.awaitAll()
            progressBar.visibility = View.GONE
            statusText.visibility = View.GONE

            if (foundCards.isEmpty()) {
                setHtmlResult("❌ Прямых профилей не найдено.")
            } else {
                setHtmlResult("<b>🎯 Найдено аккаунтов (${foundCards.size}):</b>\n\n" + foundCards.joinToString("\n────────────────────\n"))
            }
        }
    }

    private fun scrapeProfileDetails(site: String, nick: String, urlStr: String): String? {
        return try {
            if (site == "GitHub") {
                val apiConn = URL("https://api.github.com/users/$nick").openConnection() as HttpURLConnection
                apiConn.setRequestProperty("User-Agent", "Jerpeyk-OSINT")
                apiConn.connectTimeout = 5000
                if (apiConn.responseCode == 200) {
                    val json = JSONObject(apiConn.inputStream.bufferedReader().readText())
                    val name = json.optString("name", "Не указано")
                    val bio = json.optString("bio", "").replace("null", "")
                    val loc = json.optString("location", "").replace("null", "")
                    val repos = json.optInt("public_repos", 0)
                    val created = json.optString("created_at", "").take(10)

                    var repoList = ""
                    if (repos > 0) {
                        val rConn = URL("https://api.github.com/users/$nick/repos?sort=updated&per_page=3").openConnection() as HttpURLConnection
                        rConn.setRequestProperty("User-Agent", "Jerpeyk-OSINT")
                        if (rConn.responseCode == 200) {
                            val arr = JSONArray(rConn.inputStream.bufferedReader().readText())
                            val names = mutableListOf<String>()
                            for (i in 0 until arr.length()) {
                                val rObj = arr.getJSONObject(i)
                                val lang = rObj.optString("language", "").replace("null", "")
                                names.add("${rObj.optString("name")}${if (lang.isNotEmpty()) " [$lang]" else ""}")
                            }
                            if (names.isNotEmpty()) repoList = "\n📦 <b>Свежие репо:</b> ${names.joinToString(", ")}"
                        }
                    }

                    return "✅ <b>GitHub</b> [$nick]: <a href=\"$urlStr\">$urlStr</a>\n" +
                            "👤 Имя: $name | 📅 Создан: $created | 📂 Репо: $repos" +
                            (if (loc.isNotEmpty()) "\n📍 Локация: $loc" else "") +
                            (if (bio.isNotEmpty()) "\n📝 Био: $bio" else "") +
                            repoList
                }
                return null
            }

            val conn = URL(urlStr).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")

            val code = conn.responseCode
            if (code != 200) return null

            val html = conn.inputStream.bufferedReader().use { it.readText().take(12000) }

            if (site == "Telegram" && !html.contains("tgme_page_title")) return null
            if (site == "Reddit" && html.contains("Sorry, nobody on Reddit goes by that name")) return null
            if (site == "Steam" && html.contains("The specified profile could not be found")) return null
            if (site == "Pastebin" && html.contains("Not Found (#404)")) return null

            val titleMatch = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(html)
            val pageTitle = titleMatch?.groupValues?.get(1)?.replace(Regex("\\s+"), " ")?.trim()?.take(80) ?: ""

            val descMatch = Regex("<meta[^>]+(?:name|property)=[\"'](?:og:)?description[\"'][^>]+content=[\"'](.*?)[\"']", RegexOption.IGNORE_CASE).find(html)
            val pageDesc = descMatch?.groupValues?.get(1)?.replace(Regex("\\s+"), " ")?.trim()?.take(140) ?: ""

            val extraInfo = buildString {
                if (pageTitle.isNotEmpty()) append("\n🏷 <i>$pageTitle</i>")
                if (pageDesc.isNotEmpty() && pageDesc != pageTitle) append("\n📝 $pageDesc")
            }

            "✅ <b>$site</b> [$nick]: <a href=\"$urlStr\">$urlStr</a>$extraInfo"
        } catch (_: Exception) {
            null
        }
    }

    private fun searchFio(fio: String, city: String, work: String, extra: String) {
        openMapBtn.visibility = View.GONE
        val parts = mutableListOf("\"$fio\"")
        if (city.isNotEmpty()) parts.add("\"$city\"")
        if (work.isNotEmpty()) parts.add("\"$work\"")
        if (extra.isNotEmpty()) parts.add("\"$extra\"")

        val baseQuery = parts.joinToString(" ")
        val encBase = URLEncoder.encode(baseQuery, "UTF-8")
        val encDocs = URLEncoder.encode("$baseQuery (filetype:pdf OR filetype:doc OR filetype:docx OR filetype:xls OR filetype:xlsx)", "UTF-8")
        val encSocial = URLEncoder.encode("$baseQuery (site:linkedin.com OR site:facebook.com OR site:vk.com OR site:instagram.com OR site:habr.com)", "UTF-8")
        val encRegistries = URLEncoder.encode("$baseQuery (ФОП OR ИП OR ООО OR ТОВ OR суд OR резюме OR выпускник)", "UTF-8")

        val report = """
            <b>🪪 OSINT-разведка по ФИО:</b>
            <b>Запрос:</b> <code>$baseQuery</code>

            <b>1. Глубокий веб-поиск:</b>
            🔎 <a href="https://www.google.com/search?q=$encBase">Точное совпадение в Google</a>
            🦆 <a href="https://duckduckgo.com/?q=$encBase">Поиск без цензуры (DuckDuckGo)</a>

            <b>2. Слитые и публичные документы (ведомости, списки, резюме):</b>
            📄 <a href="https://www.google.com/search?q=$encDocs">Поиск по PDF / Word / Excel</a>

            <b>3. Профессиональные и соцсети:</b>
            👥 <a href="https://www.google.com/search?q=$encSocial">LinkedIn / Facebook / VK / Habr</a>

            <b>4. Открытые реестры и упоминания:</b>
            ⚖️ <a href="https://www.google.com/search?q=$encRegistries">Бизнес-реестры / Суды / Резюме</a>
        """.trimIndent()

        setHtmlResult(report)
    }

    private fun checkEmail(email: String) {
        openMapBtn.visibility = View.GONE
        progressBar.visibility = View.VISIBLE
        statusText.visibility = View.VISIBLE
        progressBar.progress = 30
        statusText.text = "Проверяю Gravatar, базы утечек и GitHub..."

        scope.launch {
            val report = withContext(Dispatchers.IO) {
                val sb = StringBuilder("<b>📧 Досье по Email:</b> $email\n\n")

                try {
                    val md5 = MessageDigest.getInstance("MD5").digest(email.toByteArray()).joinToString("") { "%02x".format(it) }
                    val gUrl = "https://en.gravatar.com/$md5.json"
                    val gConn = URL(gUrl).openConnection() as HttpURLConnection
                    gConn.connectTimeout = 5000
                    if (gConn.responseCode == 200) {
                        val gJson = JSONObject(gConn.inputStream.bufferedReader().readText())
                        val entry = gJson.getJSONArray("entry").getJSONObject(0)
                        val displayName = entry.optString("displayName", "Не указано")
                        val prefUser = entry.optString("preferredUsername", "")
                        val loc = entry.optString("currentLocation", "")
                        val about = entry.optString("aboutMe", "")
                        sb.append("🟢 <b>Gravatar профиль найден!</b>\n")
                        sb.append("👤 Имя: $displayName ($prefUser)\n")
                        if (loc.isNotEmpty()) sb.append("📍 Город: $loc\n")
                        if (about.isNotEmpty()) sb.append("📝 О себе: $about\n")
                        sb.append("🔗 <a href=\"https://en.gravatar.com/$md5\">Открыть карточку Gravatar</a>\n\n")
                    } else {
                        sb.append("⚪ <b>Gravatar:</b> профиль не привязан.\n\n")
                    }
                } catch (_: Exception) {
                    sb.append("⚪ <b>Gravatar:</b> недоступен.\n\n")
                }

                try {
                    val xUrl = "https://api.xposedornot.com/v1/check-email/$email"
                    val xConn = URL(xUrl).openConnection() as HttpURLConnection
                    xConn.setRequestProperty("User-Agent", "Jerpeyk-OSINT")
                    xConn.connectTimeout = 6000
                    if (xConn.responseCode == 200) {
                        val xJson = JSONObject(xConn.inputStream.bufferedReader().readText())
                        val breaches = xJson.optJSONArray("breaches")
                        if (breaches != null && breaches.length() > 0) {
                            val list = breaches.getJSONArray(0)
                            val names = mutableListOf<String>()
                            for (i in 0 until list.length()) names.add(list.getString(i))
                            sb.append("🚨 <b>Публичные инциденты (XposedOrNot):</b>\nНайдено в базах (${names.size}): <b>${names.joinToString(", ")}</b>\n\n")
                        } else {
                            sb.append("✅ <b>Публичные утечки:</b> в открытых списках не найдено.\n\n")
                        }
                    } else {
                        sb.append("✅ <b>Публичные утечки:</b> чисто.\n\n")
                    }
                } catch (_: Exception) {
                    sb.append("⚠️ <b>Проверка утечек:</b> таймаут API.\n\n")
                }

                val encEmail = URLEncoder.encode("\"$email\"", "UTF-8")
                sb.append("<b>Дополнительные инструменты:</b>\n")
                sb.append("🕵️ <a href=\"https://epieos.com/?q=$email\">Пробить через Epieos (Google ID / Карты)</a>\n")
                sb.append("💻 <a href=\"https://github.com/search?q=$encEmail&type=commits\">Поиск почты в коммитах GitHub</a>\n")
                sb.append("🔎 <a href=\"https://www.google.com/search?q=$encEmail\">Точное упоминание в Google</a>")

                sb.toString()
            }

            progressBar.visibility = View.GONE
            statusText.visibility = View.GONE
            setHtmlResult(report)
        }
    }

    private fun lookupIpOrDomain(target: String) {
        openMapBtn.visibility = View.GONE
        progressBar.visibility = View.VISIBLE
        statusText.visibility = View.VISIBLE
        progressBar.progress = 50
        statusText.text = "Запрашиваю DNS и гео-данные..."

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
            statusText.visibility = View.GONE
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

            <b>Поисковые дорки:</b>
            🔎 <a href="https://www.google.com/search?q=$encoded">Точное совпадение в Google</a>
            📄 <a href="https://www.google.com/search?q=$encoded+filetype:pdf">Упоминания в PDF</a>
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
                    openMapBtn.visibility = View.VISIBLE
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

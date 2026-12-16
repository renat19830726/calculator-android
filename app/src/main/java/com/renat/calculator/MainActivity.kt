package com.renat.calculator

import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.util.Base64
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var display: TextView
    private lateinit var preview: TextView
    private val expression = StringBuilder()
    private var justEvaluated = false
    private var fetchingTemp = false
    private var recognizing = false
    private var photoUri: Uri? = null
    private var ocrRecognizer: TextRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsChinese = false
    private var lastSpokenChars = ""
    private var lastSpokenPinyin = ""

    private val takePhoto = registerForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val uri = photoUri
        if (saved && uri != null) recognizeFromPhoto(uri) else recognizing = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.parseColor("#0C0E13")
        window.navigationBarColor = Color.parseColor("#0C0E13")

        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val result = tts?.setLanguage(Locale.CHINA)
                ttsChinese = result == TextToSpeech.LANG_AVAILABLE ||
                    result == TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE
            }
        }

        display = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 46f)
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setSingleLine()
            setHorizontallyScrolling(true)
            text = "0"
            setPadding(dp(24), dp(16), dp(24), dp(8))
        }

        preview = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(Color.parseColor("#9AA3B5"))
            gravity = Gravity.END
            text = ""
            visibility = View.GONE
            setPadding(dp(24), 0, dp(24), dp(10))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                orientation = GradientDrawable.Orientation.TL_BR
                colors = intArrayOf(Color.parseColor("#171A22"), Color.parseColor("#0C0E13"))
            }
            setPadding(dp(12), 0, dp(12), dp(18))
        }

        val charRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(
            charRow,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52)).apply {
                topMargin = dp(8)
            }
        )
        val charButton = Button(this).apply {
            text = "中文 · иероглиф"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            isAllCaps = false
            stateListAnimator = null
            setTextColor(Color.WHITE)
            background = RippleDrawable(
                ColorStateList.valueOf(0x33FFFFFF),
                GradientDrawable().apply {
                    orientation = GradientDrawable.Orientation.TOP_BOTTOM
                    colors = intArrayOf(Color.parseColor("#E63946"), Color.parseColor("#A61B12"))
                    cornerRadius = dp(18).toFloat()
                    setStroke(dp(1), Color.parseColor("#F4A08C"))
                },
                null
            )
        }
        charButton.setOnClickListener { showRandomCharacter() }

        val cameraButton = Button(this).apply {
            text = "камера · фото"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            isAllCaps = false
            stateListAnimator = null
            setTextColor(Color.WHITE)
            background = RippleDrawable(
                ColorStateList.valueOf(0x33FFFFFF),
                GradientDrawable().apply {
                    orientation = GradientDrawable.Orientation.TOP_BOTTOM
                    colors = intArrayOf(Color.parseColor("#38BDF8"), Color.parseColor("#0284C7"))
                    cornerRadius = dp(18).toFloat()
                    setStroke(dp(1), Color.parseColor("#7DD3FC"))
                },
                null
            )
        }
        cameraButton.setOnClickListener { launchCamera() }

        val repeatButton = Button(this).apply {
            text = "повтор"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            isAllCaps = false
            stateListAnimator = null
            setTextColor(Color.WHITE)
            background = RippleDrawable(
                ColorStateList.valueOf(0x33FFFFFF),
                GradientDrawable().apply {
                    orientation = GradientDrawable.Orientation.TOP_BOTTOM
                    colors = intArrayOf(Color.parseColor("#34D399"), Color.parseColor("#059669"))
                    cornerRadius = dp(18).toFloat()
                    setStroke(dp(1), Color.parseColor("#6EE7B7"))
                },
                null
            )
        }
        repeatButton.setOnClickListener {
            if (lastSpokenChars.isEmpty()) {
                preview.text = "сначала выбери или сфотографируй иероглиф"
                preview.visibility = View.VISIBLE
            } else {
                speakLast()
            }
        }

        val buttonParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
            setMargins(dp(5), 0, dp(5), 0)
        }
        val repeatParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.72f).apply {
            setMargins(dp(5), 0, dp(5), 0)
        }
        charRow.addView(charButton, buttonParams)
        charRow.addView(cameraButton, buttonParams)
        charRow.addView(repeatButton, repeatParams)

        root.addView(
            display,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.3f)
        )
        root.addView(
            preview,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.END }
        )

        val rows = listOf(
            listOf("C", "(", ")", "\u00F7"),
            listOf("7", "8", "9", "\u00D7"),
            listOf("4", "5", "6", "\u2212"),
            listOf("1", "2", "3", "+"),
            listOf(".", "0", "\u232B", "=")
        )

        for (row in rows) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            root.addView(
                rowLayout,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            )
            for (key in row) {
                val button = makeKey(key)
                button.setOnClickListener { onKey(key) }
                rowLayout.addView(
                    button,
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                        setMargins(dp(7), dp(7), dp(7), dp(7))
                    }
                )
            }
        }

        val tempRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(
            tempRow,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(60)).apply {
                topMargin = dp(4)
            }
        )
        val tempButton = Button(this).apply {
            text = "\u00B0C \u0432\u043E \u0412\u043B\u0430\u0434\u0438\u0432\u043E\u0441\u0442\u043E\u043A\u0435"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            isAllCaps = false
            stateListAnimator = null
            setTextColor(Color.WHITE)
            background = RippleDrawable(
                ColorStateList.valueOf(0x33FFFFFF),
                GradientDrawable().apply {
                    orientation = GradientDrawable.Orientation.TOP_BOTTOM
                    colors = intArrayOf(Color.parseColor("#2FB573"), Color.parseColor("#1E8E5A"))
                    cornerRadius = dp(18).toFloat()
                    setStroke(dp(1), Color.parseColor("#4CD695"))
                },
                null
            )
        }
        tempButton.setOnClickListener { fetchTemperature() }
        tempRow.addView(
            tempButton,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT)
        )

        setContentView(root)
    }

    private fun makeKey(key: String): Button {
        val button = Button(this)
        button.text = key
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
        button.isAllCaps = false
        button.stateListAnimator = null

        val bgColors: IntArray
        val textColor: Int
        val strokeColor: Int?
        when {
            key == "=" -> {
                bgColors = intArrayOf(Color.parseColor("#8B5CF6"), Color.parseColor("#6366F1"))
                textColor = Color.WHITE
                strokeColor = null
            }
            key == "C" || key == "\u232B" -> {
                bgColors = intArrayOf(Color.parseColor("#3A2530"))
                textColor = Color.parseColor("#FF8A80")
                strokeColor = Color.parseColor("#7C4650")
            }
            key == "." || (key.length == 1 && key[0].isDigit()) -> {
                bgColors = intArrayOf(Color.parseColor("#232836"))
                textColor = Color.parseColor("#F2F4F8")
                strokeColor = Color.parseColor("#39415A")
            }
            else -> {
                bgColors = intArrayOf(Color.parseColor("#272E45"))
                textColor = Color.parseColor("#BFA9FF")
                strokeColor = Color.parseColor("#4A5480")
            }
        }

        val background = GradientDrawable().apply {
            if (bgColors.size > 1) {
                orientation = GradientDrawable.Orientation.TOP_BOTTOM
                colors = bgColors
            } else {
                setColor(bgColors[0])
            }
            cornerRadius = dp(18).toFloat()
        }
        button.background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), background, null)
        if (strokeColor != null) background.setStroke(dp(1), strokeColor)
        button.setTextColor(ColorStateList.valueOf(textColor))

        return button
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun onKey(key: String) {
        when (key) {
            "C" -> {
                expression.setLength(0)
                justEvaluated = false
                updateDisplay()
            }
            "\u232B" -> {
                if (expression.isNotEmpty()) expression.deleteCharAt(expression.length - 1)
                justEvaluated = false
                updateDisplay()
            }
            "=" -> evaluate()
            else -> {
                if (justEvaluated && (key == "(" || key == "." || key[0].isDigit())) {
                    expression.setLength(0)
                }
                expression.append(key)
                justEvaluated = false
                updateDisplay()
            }
        }
    }

    private fun evaluate() {
        val text = expression.toString().filterNot { it.isWhitespace() }
        if (text.isEmpty()) return
        try {
            val result = Parser(text).parse().stripTrailingZeros().toPlainString()
            expression.setLength(0)
            expression.append(result)
            justEvaluated = true
            updateDisplay()
        } catch (e: Exception) {
            display.text = "\u041E\u0448\u0438\u0431\u043A\u0430"
            preview.visibility = View.GONE
        }
    }

    private fun updateDisplay() {
        val text = if (expression.isEmpty()) "0" else expression.toString()
        display.text = text
        updatePreview(text)
    }

    private fun updatePreview(current: String) {
        if (justEvaluated || current == "0") {
            preview.visibility = View.GONE
            return
        }
        val result = try {
            Parser(current).parse().stripTrailingZeros().toPlainString()
        } catch (e: Exception) {
            null
        }
        if (result != null && result != current) {
            preview.text = "= $result"
            preview.visibility = View.VISIBLE
        } else {
            preview.visibility = View.GONE
        }
    }

    private fun showRandomCharacter() {
        val (char, pinyin, translation) = CHARACTERS.random()
        display.text = char
        preview.text = "$pinyin · $translation"
        preview.visibility = View.VISIBLE
        speakCharacter(char, pinyin)
    }

    private fun launchCamera() {
        if (recognizing) return
        try {
            val dir = File(cacheDir, "images")
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, "photo_" + System.currentTimeMillis() + ".jpg")
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            photoUri = uri
            takePhoto.launch(uri)
        } catch (e: Exception) {
            preview.text = "Камера недоступна"
            preview.visibility = View.VISIBLE
        }
    }

    private fun recognizeFromPhoto(uri: Uri) {
        if (recognizing) return
        recognizing = true
        preview.text = "Распознавание…"
        preview.visibility = View.VISIBLE
        val recognizer = ocrRecognizer
            ?: TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build()).also { ocrRecognizer = it }
        Executors.newSingleThreadExecutor().execute {
            if (BuildConfig.VISION_API_KEY.isBlank()) {
                recognizeLocal(recognizer, uri, " · офлайн без ключа")
            } else {
                val cloudText = tryCloudOcr(uri)
                if (cloudText != null) {
                    Handler(Looper.getMainLooper()).post { onOcrResult(cloudText, " · облако") }
                } else {
                    recognizeLocal(recognizer, uri, " · офлайн, облако не сработало")
                }
            }
        }
    }

    private fun recognizeLocal(recognizer: TextRecognizer, uri: Uri, srcTag: String) {
        val bitmap = try { decodePhotoForOcr(uri, 2048) } catch (e: Exception) { null }
        Handler(Looper.getMainLooper()).post {
            if (bitmap == null) {
                showOcrError("Не удалось открыть фото")
                return@post
            }
            recognizer.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { text -> bitmap.recycle(); onOcrResult(text.text, srcTag) }
                .addOnFailureListener { e -> bitmap.recycle(); showOcrError("Ошибка распознавания") }
        }
    }

    private fun tryCloudOcr(uri: Uri): String? {
        val bitmap = decodePhotoForOcr(uri, 1024) ?: return null
        try {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
            val base64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            val request = JSONObject()
                .put("image", JSONObject().put("content", base64))
                .put("features", JSONArray().put(JSONObject().put("type", "TEXT_DETECTION")))
            val payload = JSONObject().put("requests", JSONArray().put(request)).toString()
            val url = URL("https://vision.googleapis.com/v1/images:annotate?key=" + BuildConfig.VISION_API_KEY)
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.connectTimeout = 8000
            connection.readTimeout = 20000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            val json = try {
                connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                if (connection.responseCode != 200) return null
                connection.inputStream.bufferedReader().use { it.readText() }
            } finally {
                connection.disconnect()
            }
            val responses = JSONObject(json).optJSONArray("responses") ?: return null
            val item = responses.optJSONObject(0) ?: return null
            if (item.has("error")) return null
            val full = item.optJSONObject("fullTextAnnotation")?.optString("text")
            if (!full.isNullOrBlank()) return full
            val annotations = item.optJSONArray("textAnnotations")
            if (annotations != null && annotations.length() > 0) {
                val description = annotations.getJSONObject(0).optString("description")
                if (description.isNotBlank()) return description
            }
            return null
        } catch (e: Exception) {
            return null
        } finally {
            bitmap.recycle()
        }
    }

    private fun showOcrError(message: String) {
        recognizing = false
        preview.text = message
        preview.visibility = View.VISIBLE
    }

    private fun decodePhotoForOcr(uri: Uri, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        val orientation = try {
            contentResolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
                ?: ExifInterface.ORIENTATION_NORMAL
        } catch (e: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) return bitmap
        val matrix = Matrix().apply { postRotate(degrees) }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated != bitmap) bitmap.recycle()
        return rotated
    }

    private fun onOcrResult(raw: String, srcTag: String) {
        recognizing = false
        val cjk = raw.filter { it.code in 0x4E00..0x9FFF }
        if (cjk.isEmpty()) {
            display.text = "?"
            preview.text = "Текст не распознан"
            preview.visibility = View.VISIBLE
            return
        }
        val hits = CHARACTERS.filter { cjk.contains(it.first) }
        if (hits.isEmpty()) {
            val shown = cjk.substring(0, minOf(cjk.length, 6))
            display.text = shown
            preview.text = "распознано · нет в словаре" + srcTag
            preview.visibility = View.VISIBLE
            speakCharacter(shown, "")
            return
        }
        val first = hits[0]
        display.text = hits.take(3).joinToString(" ") { it.first }
        preview.text = "${first.second} · ${first.third}" + srcTag
        preview.visibility = View.VISIBLE
        speakCharacter(first.first, first.second)
    }

    private fun speakCharacter(char: String, pinyin: String) {
        lastSpokenChars = char
        lastSpokenPinyin = pinyin
        val engine = tts ?: return
        if (ttsChinese) {
            engine.speak(char, TextToSpeech.QUEUE_FLUSH, null, "char")
        } else {
            val spoken = Normalizer.normalize(pinyin, Normalizer.Form.NFD).filter { it.isLetter() && it.code < 128 }
            if (spoken.isNotEmpty()) engine.speak(spoken, TextToSpeech.QUEUE_FLUSH, null, "pinyin")
        }
    }

    private fun speakLast() {
        if (lastSpokenChars.isEmpty()) return
        speakCharacter(lastSpokenChars, lastSpokenPinyin)
    }

    override fun onDestroy() {
        tts?.shutdown()
        super.onDestroy()
    }

    private fun fetchTemperature() {
        if (fetchingTemp) return
        fetchingTemp = true
        preview.text = "\u0417\u0430\u0433\u0440\u0443\u0437\u043A\u0430\u2026"
        preview.visibility = View.VISIBLE
        Executors.newSingleThreadExecutor().execute {
            val text = try {
                val connection = URL(TEMP_URL).openConnection() as HttpURLConnection
                connection.connectTimeout = 8000
                connection.readTimeout = 8000
                val json = connection.inputStream.bufferedReader().use { it.readText() }
                formatTemperature(json) ?: "\u041D\u0435 \u0443\u0434\u0430\u043B\u043E\u0441\u044C \u043F\u043E\u043B\u0443\u0447\u0438\u0442\u044C"
            } catch (e: Exception) {
                "\u041D\u0435\u0442 \u0441\u0435\u0442\u0438"
            }
            Handler(Looper.getMainLooper()).post {
                fetchingTemp = false
                preview.text = text
                preview.visibility = View.VISIBLE
            }
        }
    }

    private fun formatTemperature(json: String): String? {
        val block = json.indexOf("\"current_weather\":{")
        if (block < 0) return null
        val key = "\"temperature\":"
        val start = json.indexOf(key, block)
        if (start < 0) return null
        var i = start + key.length
        while (i < json.length && json[i] == ' ') i++
        var end = i
        while (end < json.length && (json[end].isDigit() || json[end] == '-' || json[end] == '.')) end++
        val value = json.substring(i, end).toDoubleOrNull() ?: return null
        val whole = if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
        val sign = if (value > 0) "+" else ""
        return "\u0412\u043B\u0430\u0434\u0438\u0432\u043E\u0441\u0442\u043E\u043A: $sign$whole\u00B0C"
    }

    companion object {
        private const val TEMP_URL =
            "https://api.open-meteo.com/v1/forecast?latitude=43.1155&longitude=131.8855&current_weather=true"

        private val CHARACTERS = listOf(
            Triple("我", "wǒ", "я"),
            Triple("你", "nǐ", "ты"),
            Triple("他", "tā", "он"),
            Triple("她", "tā", "она"),
            Triple("好", "hǎo", "хороший"),
            Triple("是", "shì", "быть, являться"),
            Triple("不", "bù", "не (отрицание)"),
            Triple("中", "zhōng", "середина; китайский"),
            Triple("国", "guó", "страна"),
            Triple("人", "rén", "человек"),
            Triple("大", "dà", "большой"),
            Triple("小", "xiǎo", "маленький"),
            Triple("上", "shàng", "вверх; наверху"),
            Triple("下", "xià", "вниз; внизу"),
            Triple("多", "duō", "много"),
            Triple("少", "shǎo", "мало"),
            Triple("学", "xué", "учиться"),
            Triple("爱", "ài", "любить; любовь"),
            Triple("吃", "chī", "есть, кушать"),
            Triple("喝", "hē", "пить"),
            Triple("看", "kàn", "смотреть, читать"),
            Triple("听", "tīng", "слушать"),
            Triple("说", "shuō", "говорить"),
            Triple("读", "dú", "читать"),
            Triple("写", "xiě", "писать"),
            Triple("水", "shuǐ", "вода"),
            Triple("米", "mǐ", "рис; зерно"),
            Triple("茶", "chá", "чай"),
            Triple("猫", "māo", "кошка"),
            Triple("狗", "gǒu", "собака"),
            Triple("天", "tiān", "небо; день"),
            Triple("日", "rì", "солнце; день"),
            Triple("月", "yuè", "луна; месяц"),
            Triple("山", "shān", "гора"),
            Triple("河", "hé", "река"),
            Triple("家", "jiā", "дом; семья"),
            Triple("钱", "qián", "деньги"),
            Triple("快", "kuài", "быстрый; скоро"),
            Triple("慢", "màn", "медленный"),
            Triple("谢", "xiè", "благодарить"),
            Triple("一", "yī", "один"),
            Triple("二", "èr", "два"),
            Triple("三", "sān", "три"),
            Triple("四", "sì", "четыре"),
            Triple("五", "wǔ", "пять"),
            Triple("六", "liù", "шесть"),
            Triple("七", "qī", "семь"),
            Triple("八", "bā", "восемь"),
            Triple("九", "jiǔ", "девять"),
            Triple("十", "shí", "десять"),
            Triple("零", "líng", "ноль"),
            Triple("我们", "wǒmen", "мы"),
            Triple("你们", "nǐmen", "вы"),
            Triple("他们", "tāmen", "они"),
            Triple("妈妈", "māma", "мама"),
            Triple("爸爸", "bàba", "папа"),
            Triple("哥哥", "gēge", "старший брат"),
            Triple("姐姐", "jiějie", "старшая сестра"),
            Triple("妹妹", "mèimei", "младшая сестра"),
            Triple("朋友", "péngyou", "друг"),
            Triple("孩子", "háizi", "ребёнок"),
            Triple("老师", "lǎoshī", "учитель"),
            Triple("学生", "xuésheng", "ученик; студент"),
            Triple("医生", "yīshēng", "врач"),
            Triple("有", "yǒu", "иметь"),
            Triple("去", "qù", "идти; ехать"),
            Triple("来", "lái", "приходить"),
            Triple("做", "zuò", "делать"),
            Triple("坐", "zuò", "сидеть"),
            Triple("买", "mǎi", "покупать"),
            Triple("找", "zhǎo", "искать; находить"),
            Triple("住", "zhù", "жить; проживать"),
            Triple("睡", "shuì", "спать"),
            Triple("想", "xiǎng", "хотеть; думать"),
            Triple("知道", "zhīdào", "знать"),
            Triple("能", "néng", "мочь; уметь"),
            Triple("会", "huì", "уметь"),
            Triple("要", "yào", "хотеть; нужно"),
            Triple("工作", "gōngzuò", "работа; работать"),
            Triple("学习", "xuéxí", "учиться; изучать"),
            Triple("开", "kāi", "открывать"),
            Triple("走", "zǒu", "идти; гулять"),
            Triple("回", "huí", "возвращаться"),
            Triple("飞", "fēi", "летать"),
            Triple("帮", "bāng", "помогать"),
            Triple("玩", "wán", "играть"),
            Triple("跑", "pǎo", "бегать"),
            Triple("跳", "tiào", "прыгать"),
            Triple("笑", "xiào", "смеяться; улыбаться"),
            Triple("哭", "kū", "плакать"),
            Triple("站", "zhàn", "стоять; станция"),
            Triple("穿", "chuān", "надеть; носить"),
            Triple("高", "gāo", "высокий"),
            Triple("新", "xīn", "новый"),
            Triple("热", "rè", "горячий; жарко"),
            Triple("冷", "lěng", "холодный"),
            Triple("忙", "máng", "занятый"),
            Triple("累", "lèi", "усталый"),
            Triple("漂亮", "piàoliang", "красивый"),
            Triple("开心", "kāixīn", "весёлый; радостный"),
            Triple("高兴", "gāoxìng", "радостный; довольный"),
            Triple("远", "yuǎn", "далёкий"),
            Triple("近", "jìn", "близкий"),
            Triple("年", "nián", "год"),
            Triple("现在", "xiànzài", "сейчас"),
            Triple("今天", "jīntiān", "сегодня"),
            Triple("明天", "míngtiān", "завтра"),
            Triple("昨天", "zuótiān", "вчера"),
            Triple("夜", "yè", "ночь"),
            Triple("星期", "xīngqī", "неделя"),
            Triple("分钟", "fēnzhōng", "минута"),
            Triple("早", "zǎo", "рано; ранний"),
            Triple("晚", "wǎn", "поздний"),
            Triple("饭", "fàn", "еда; рис"),
            Triple("菜", "cài", "блюдо; овощи"),
            Triple("面包", "miànbāo", "хлеб; булочка"),
            Triple("水果", "shuǐguǒ", "фрукты"),
            Triple("苹果", "píngguǒ", "яблоко"),
            Triple("牛奶", "niúnǎi", "молоко"),
            Triple("咖啡", "kāfēi", "кофе"),
            Triple("酒", "jiǔ", "алкоголь; вино"),
            Triple("衣服", "yīfu", "одежда"),
            Triple("树", "shù", "дерево"),
            Triple("花", "huā", "цветок"),
            Triple("鸟", "niǎo", "птица"),
            Triple("鱼", "yú", "рыба"),
            Triple("马", "mǎ", "лошадь"),
            Triple("牛", "niú", "корова; бык"),
            Triple("羊", "yáng", "овца"),
            Triple("太阳", "tàiyáng", "солнце"),
            Triple("风", "fēng", "ветер"),
            Triple("雨", "yǔ", "дождь"),
            Triple("雪", "xuě", "снег"),
            Triple("海", "hǎi", "море"),
            Triple("手", "shǒu", "рука; кисть"),
            Triple("脚", "jiǎo", "нога"),
            Triple("脸", "liǎn", "лицо"),
            Triple("头", "tóu", "голова"),
            Triple("东", "dōng", "восток"),
            Triple("西", "xī", "запад"),
            Triple("南", "nán", "юг"),
            Triple("北", "běi", "север"),
            Triple("里", "lǐ", "внутри"),
            Triple("外", "wài", "снаружи"),
            Triple("前", "qián", "перед; перёд"),
            Triple("后", "hòu", "позади; после"),
            Triple("门", "mén", "дверь"),
            Triple("窗", "chuāng", "окно"),
            Triple("学校", "xuéxiào", "школа"),
            Triple("医院", "yīyuàn", "больница"),
            Triple("商店", "shāngdiàn", "магазин"),
            Triple("电话", "diànhuà", "телефон"),
            Triple("电脑", "diànnǎo", "компьютер"),
            Triple("手机", "shǒujī", "мобильный телефон"),
            Triple("车", "chē", "машина; транспорт"),
            Triple("飞机", "fēijī", "самолёт"),
            Triple("火车", "huǒchē", "поезд"),
            Triple("路", "lù", "дорога; путь"),
            Triple("银行", "yínháng", "банк"),
            Triple("公园", "gōngyuán", "парк"),
            Triple("机场", "jīchǎng", "аэропорт"),
            Triple("餐厅", "cāntīng", "ресторан; столовая"),
            Triple("超市", "chāoshì", "супермаркет"),
            Triple("地铁", "dìtiě", "метро"),
            Triple("拍", "pāi", "фотографировать; хлопать"),
            Triple("照片", "zhàopiàn", "фотография"),
            Triple("图片", "túpiàn", "картинка; изображение"),
            Triple("中文", "zhōngwén", "китайский язык"),
            Triple("汉字", "hànzì", "китайские иероглифы"),
            Triple("什么", "shénme", "что"),
            Triple("谁", "shéi", "кто"),
            Triple("哪里", "nǎlǐ", "где; куда"),
            Triple("怎么", "zěnme", "как"),
            Triple("这里", "zhèli", "здесь"),
            Triple("那里", "nàlǐ", "там"),
            Triple("很", "hěn", "очень"),
            Triple("太", "tài", "слишком"),
            Triple("也", "yě", "тоже"),
            Triple("都", "dōu", "все; всё"),
            Triple("对", "duì", "правильно; верно"),
            Triple("疼", "téng", "болеть"),
            Triple("病", "bìng", "болезнь; больной"),
            Triple("药", "yào", "лекарство"),
            Triple("红", "hóng", "красный"),
            Triple("白", "bái", "белый"),
            Triple("黑", "hēi", "чёрный"),
            Triple("黄", "huáng", "жёлтый"),
            Triple("蓝", "lán", "синий"),
            Triple("绿", "lǜ", "зелёный"),
            Triple("在", "zài", "находиться; в"),
            Triple("从", "cóng", "из; от; с"),
            Triple("到", "dào", "прибывать; до"),
            Triple("向", "xiàng", "к; направление"),
            Triple("跟", "gēn", "с; за; следом"),
            Triple("和", "hé", "и; с; мир"),
            Triple("或", "huò", "или; возможно"),
            Triple("但", "dàn", "но; однако"),
            Triple("被", "bèi", "пассив; пострадать"),
            Triple("比", "bǐ", "сравнивать; чем"),
            Triple("最", "zuì", "самый"),
            Triple("更", "gèng", "ещё более"),
            Triple("越", "yuè", "превосходить; тем более"),
            Triple("还", "hái", "ещё; всё ещё"),
            Triple("再", "zài", "снова; ещё"),
            Triple("又", "yòu", "опять; и; с"),
            Triple("才", "cái", "только; лишь; талант"),
            Triple("就", "jiù", "тогда; именно; близко"),
            Triple("可", "kě", "можно; может быть"),
            Triple("应", "yīng", "следует; должен"),
            Triple("该", "gāi", "должен; свой"),
            Triple("需", "xū", "нуждаться; потребность"),
            Triple("敢", "gǎn", "осмелиться; решиться"),
            Triple("已经", "yǐjīng", "уже"),
            Triple("可以", "kěyǐ", "можно; может"),
            Triple("应该", "yīnggāi", "должен; следует"),
            Triple("非常", "fēicháng", "очень; крайне"),
            Triple("特别", "tèbié", "особенный; особенно"),
            Triple("比较", "bǐjiào", "сравнительно; довольно"),
            Triple("原来", "yuánlái", "исходный; оказывается"),
            Triple("其实", "qíshí", "на самом деле"),
            Triple("当然", "dāngrán", "конечно; разумеется"),
            Triple("一起", "yīqǐ", "вместе"),
            Triple("正在", "zhèngzài", "как раз; сейчас"),
            Triple("让", "ràng", "уступать; позволять"),
            Triple("给", "gěi", "давать"),
            Triple("叫", "jiào", "звать; называть"),
            Triple("讲", "jiǎng", "говорить; объяснять"),
            Triple("问", "wèn", "спрашивать"),
            Triple("答", "dá", "отвечать; ответ"),
            Triple("见", "jiàn", "видеть; встречать"),
            Triple("望", "wàng", "глядеть; надеяться"),
            Triple("卖", "mài", "продавать"),
            Triple("用", "yòng", "использовать; нужен"),
            Triple("完", "wán", "кончить; весь"),
            Triple("成", "chéng", "становиться; достигать"),
            Triple("发", "fā", "высылать; издавать"),
            Triple("出", "chū", "выходить; наружу"),
            Triple("入", "rù", "входить"),
            Triple("进", "jìn", "входить; продвигаться"),
            Triple("过", "guò", "проходить; через"),
            Triple("打", "dǎ", "бить; ударять"),
            Triple("关", "guān", "закрывать; выключать"),
            Triple("干", "gān", "сухой; голый"),
            Triple("生", "shēng", "рождаться; сырой"),
            Triple("点", "diǎn", "час; точка"),
            Triple("号", "hào", "число; номер"),
            Triple("分", "fēn", "минута; делить"),
            Triple("秒", "miǎo", "секунда"),
            Triple("周", "zhōu", "неделя; круг"),
            Triple("上午", "shàngwǔ", "утро; до полудня"),
            Triple("下午", "xiàwǔ", "после полудня"),
            Triple("中午", "zhōngwǔ", "полдень"),
            Triple("去年", "qùnián", "прошлый год"),
            Triple("今年", "jīnnián", "этот год"),
            Triple("明年", "míngnián", "следующий год"),
            Triple("小时", "xiǎoshí", "час; часовой"),
            Triple("儿子", "érzi", "сын"),
            Triple("女儿", "nǚér", "дочь"),
            Triple("弟弟", "dìdi", "младший брат"),
            Triple("爷爷", "yéye", "дедушка"),
            Triple("奶奶", "nǎinai", "бабушка"),
            Triple("先生", "xiānsheng", "господин; муж"),
            Triple("太太", "tàitai", "госпожа; жена"),
            Triple("男", "nán", "мужской"),
            Triple("女", "nǚ", "женский"),
            Triple("老", "lǎo", "старый"),
            Triple("公司", "gōngsī", "компания; фирма"),
            Triple("工厂", "gōngchǎng", "завод; фабрика"),
            Triple("市场", "shìchǎng", "рынок"),
            Triple("饭店", "fàndiàn", "ресторан; гостиница"),
            Triple("房子", "fángzi", "дом; здание"),
            Triple("房间", "fángjiān", "комната"),
            Triple("厕所", "cèsuǒ", "туалет"),
            Triple("电梯", "diàntī", "лифт"),
            Triple("公共汽车", "gōnggòngqìchē", "автобус"),
            Triple("城市", "chéngshì", "город"),
            Triple("市", "shì", "город; рынок"),
            Triple("肉", "ròu", "мясо"),
            Triple("鸡", "jī", "курица"),
            Triple("蛋", "dàn", "яйцо"),
            Triple("糖", "táng", "сахар; конфета"),
            Triple("盐", "yán", "соль"),
            Triple("油", "yóu", "масло; жир"),
            Triple("天气", "tiānqì", "погода"),
            Triple("云", "yún", "облако"),
            Triple("下雨", "xiàyǔ", "идёт дождь"),
            Triple("春", "chūn", "весна"),
            Triple("夏", "xià", "лето"),
            Triple("秋", "qiū", "осень"),
            Triple("冬", "dōng", "зима"),
            Triple("草", "cǎo", "трава; трава"),
            Triple("眼", "yǎn", "глаз"),
            Triple("耳", "ěr", "ухо"),
            Triple("鼻", "bí", "нос"),
            Triple("嘴", "zuǐ", "рот; клюв"),
            Triple("牙", "yá", "зуб"),
            Triple("百", "bǎi", "сто"),
            Triple("千", "qiān", "тысяча"),
            Triple("万", "wàn", "десять тысяч"),
            Triple("两", "liǎng", "два; пара"),
            Triple("半", "bàn", "половина"),
            Triple("个", "gè", "штука; предмет"),
            Triple("桌子", "zhuōzi", "стол"),
            Triple("椅子", "yǐzi", "стул"),
            Triple("包", "bāo", "сумка; пакет"),
            Triple("元", "yuán", "юань; доллар"),
            Triple("块", "kuài", "кусок; отрезок"),
            Triple("本", "běn", "тетрадь; том"),
            Triple("书", "shū", "книга"),
            Triple("纸", "zhǐ", "бумага; лист"),
            Triple("笔", "bǐ", "ручка; кисть"),
            Triple("胖", "pàng", "толстый; полный"),
            Triple("瘦", "shòu", "худой; тонкий"),
            Triple("长", "cháng", "длинный"),
            Triple("短", "duǎn", "короткий"),
            Triple("坏", "huài", "плохой; сломанный"),
            Triple("错", "cuò", "неверный; ошибка"),
            Triple("真", "zhēn", "настоящий; действительно"),
            Triple("难", "nán", "трудный; сложный"),
            Triple("假", "jià", "каникулы; отпуск"),
            Triple("脏", "zāng", "грязный"),
            Triple("静", "jìng", "тихий; спокойный"),
            Triple("吵", "chǎo", "шумный; ссориться"),
            Triple("明", "míng", "яркий; светлый"),
            Triple("暗", "àn", "тёмный"),
            Triple("香", "xiāng", "ароматный; пахнущий"),
            Triple("甜", "tián", "сладкий"),
            Triple("苦", "kǔ", "горький"),
            Triple("辣", "là", "острый; жгучий"),
            Triple("困", "kùn", "сонный; уставший"),
            Triple("低", "dī", "низкий"),
            Triple("丑", "chǒu", "некрасивый"),
            Triple("贵", "guì", "дорогой"),
            Triple("温", "wēn", "тёплый"),
            Triple("凉", "liáng", "прохладный"),
            Triple("旧", "jiù", "старый; ветхий"),
            Triple("满", "mǎn", "полный"),
            Triple("破", "pò", "сломанный; рваный"),
            Triple("喜欢", "xǐhuan", "нравиться; любить"),
            Triple("讨厌", "tǎoyàn", "ненавидеть; противный"),
            Triple("觉得", "juéde", "считать; чувствовать"),
            Triple("容易", "róngyì", "лёгкий; нетрудный"),
            Triple("简单", "jiǎndān", "простой"),
            Triple("干净", "gānjìng", "чистый"),
            Triple("好吃", "hǎochī", "вкусный"),
            Triple("便宜", "piányi", "дешёвый"),
            Triple("问题", "wèntí", "вопрос; проблема"),
            Triple("事情", "shìqing", "дело; событие"),
            Triple("时间", "shíjiān", "время"),
            Triple("开始", "kāishǐ", "начинать; начало"),
            Triple("准备", "zhǔnbèi", "готовиться; подготовка"),
            Triple("休息", "xiūxi", "отдыхать; перерыв"),
            Triple("旅游", "lǚyóu", "путешествовать"),
            Triple("网络", "wǎngluò", "интернет; сеть"),
            Triple("颜色", "yánsè", "цвет"),
            Triple("吗", "ma", "вопросительная частица"),
            Triple("吧", "ba", "частица предложения; давай"),
            Triple("呢", "ne", "частица вопроса"),
            Triple("服", "fú", "одежда; принимать"),
            Triple("急", "jí", "спешить; срочный"),
            Triple("送", "sòng", "дарить; провожать"),
            Triple("收", "shōu", "получать; собирать"),
            Triple("舒", "shū", "приятный; удобный"),
            Triple("达", "dá", "достигать; доходивший"),
            Triple("话", "huà", "слово; речь"),
            Triple("早上", "zǎoshang", "раннее утро"),
            Triple("晚上", "wǎnshang", "вечер"),
            Triple("睡觉", "shuìjiào", "спать"),
            Triple("起床", "qǐchuáng", "вставать с постели"),
            Triple("吃饭", "chīfàn", "есть пищу; кушать"),
            Triple("帮助", "bāngzhù", "помогать; помощь"),
            Triple("运动", "yùndòng", "спорт; движение"),
            Triple("希望", "xīwàng", "надеяться; надежда"),
            Triple("国家", "guójiā", "страна; государство"),
            Triple("汉语", "hànyǔ", "китайский язык"),
            Triple("英语", "yīngyǔ", "английский язык"),
            Triple("你好", "nǐhǎo", "привет; здравствуйте"),
            Triple("您好", "nínháo", "здравствуйте (вежливая форма)"),
            Triple("谢谢", "xièxie", "спасибо"),
            Triple("不客气", "bú kèqi", "не за что; пожалуйста"),
            Triple("对不起", "duìbuqǐ", "извините; простите"),
            Triple("没关系", "méi guānxi", "ничего страшного"),
            Triple("再见", "zàijiàn", "до свидания"),
            Triple("请", "qǐng", "просить; пожалуйста"),
            Triple("请问", "qǐngwèn", "позвольте спросить"),
            Triple("早上好", "zǎoshang hǎo", "доброе утро"),
            Triple("晚上好", "wǎnshang hǎo", "добрый вечер"),
            Triple("你好吗", "nǐ hǎo ma", "как дела?"),
            Triple("多少钱", "duōshao qián", "сколько стоит?"),
            Triple("太贵了", "tài guì le", "слишком дорого"),
            Triple("打电话", "dǎ diànhuà", "звонить по телефону"),
            Triple("看电视", "kàn diànshì", "смотреть телевизор"),
            Triple("听音乐", "tīng yīnyuè", "слушать музыку"),
            Triple("上班", "shàngbān", "идти на работу; работать"),
            Triple("下班", "xiàbān", "заканчивать работу; с работы"),
            Triple("回家", "huí jiā", "возвращаться домой"),
            Triple("一点", "yīdiǎn", "немного; чуть-чуть"),
            Triple("一些", "yīxiē", "несколько; некоторые"),
            Triple("大家", "dàjiā", "все; каждый"),
            Triple("自己", "zìjǐ", "сам; себя"),
            Triple("明天见", "míngtiān jiàn", "до завтра; увидимся завтра"),
            Triple("经常", "jīngcháng", "часто"),
            Triple("因为", "yīnwèi", "потому что"),
            Triple("所以", "suǒyǐ", "поэтому; значит"),
            Triple("如果", "rúguǒ", "если"),
            Triple("结束", "jiéshù", "заканчивать(ся); конец"),
            Triple("几", "jǐ", "сколько; несколько"),
            Triple("您", "nín", "вы (вежливая форма)"),
            Triple("岁", "suì", "год; лет (о возрасте)"),
            Triple("爸", "bà", "папа"),
            Triple("妈", "mā", "мама"),
            Triple("没", "méi", "не; нет"),
            Triple("没有", "méiyǒu", "нет; не иметь"),
            Triple("每", "měi", "каждый"),
            Triple("别", "bié", "не; другой"),
            Triple("心", "xīn", "сердце"),
            Triple("主", "zhǔ", "главный; основной"),
            Triple("客", "kè", "гость; посетитель"),
            Triple("电", "diàn", "электричество"),
            Triple("音", "yīn", "звук"),
            Triple("乐", "lè", "весёлый; радость"),
            Triple("生日", "shēngrì", "день рождения"),
            Triple("名字", "míngzi", "имя"),
            Triple("同学", "tóngxué", "одноклассник; однокурсник"),
            Triple("快乐", "kuàilè", "весёлый; счастливый"),
            Triple("生日快乐", "shēngrìkuàilè", "с днём рождения"),
            Triple("作业", "zuòyè", "домашнее задание"),
            Triple("考试", "kǎoshì", "экзамен; тест"),
            Triple("电影", "diànyǐng", "фильм"),
            Triple("东西", "dōngxi", "вещь; предмет"),
            Triple("米饭", "mǐfàn", "рис; варёный рис"),
            Triple("鸡蛋", "jīdàn", "куриное яйцо"),
            Triple("杯子", "bēizi", "стакан; чашка"),
            Triple("筷子", "kuàizi", "палочки для еды"),
            Triple("身体", "shēntǐ", "тело; здоровье"),
            Triple("时候", "shíhou", "момент; пора"),
            Triple("火车站", "huǒchēzhàn", "вокзал; ж/д станция"),
            Triple("出租车", "chūzūchē", "такси"),
            Triple("安", "ān", "покой; безопасность"),
            Triple("的", "de", "частица принадлежности"),
            Triple("机", "jī", "машина; аппарат"),
            Triple("双", "shuāng", "пара; счётное слово для пар"),
            Triple("次", "cì", "раз (кратность); следующий"),
            Triple("为", "wèi", "для; ради; чтобы"),
            Triple("以", "yǐ", "с помощью; при помощи; чтобы")
        )
    }
}

private class Parser(private val input: String) {

    companion object {
        private val MC = MathContext(28, RoundingMode.HALF_UP)
    }

    private var pos = 0

    fun parse(): BigDecimal {
        val value = expr()
        if (pos != input.length) throw IllegalArgumentException("unexpected characters at position $pos")
        return value
    }

    private fun expr(): BigDecimal {
        var value = term()
        while (true) {
            when (peek()) {
                '+' -> { pos++; value += term() }
                '-', '\u2212' -> { pos++; value -= term() }
                else -> return value
            }
        }
    }

    private fun term(): BigDecimal {
        var value = factor()
        while (true) {
            when (peek()) {
                '*', '\u00D7' -> { pos++; value *= factor() }
                '/', '\u00F7' -> {
                    pos++
                    val divisor = factor()
                    if (divisor.signum() == 0) throw ArithmeticException("division by zero")
                    value = value.divide(divisor, MC)
                }
                else -> return value
            }
        }
    }

    private fun factor(): BigDecimal {
        when (peek()) {
            '-', '\u2212' -> { pos++; return factor().negate() }
            '+' -> { pos++; return factor() }
            else -> return primary()
        }
    }

    private fun primary(): BigDecimal {
        val c = peek() ?: throw IllegalArgumentException("unexpected end of input")
        if (c == '(') {
            pos++
            val value = expr()
            if (peek() != ')') throw IllegalArgumentException("expected ')'")
            pos++
            return value
        }
        return number()
    }

    private fun number(): BigDecimal {
        val start = pos
        var dotSeen = false
        while (pos < input.length) {
            val c = input[pos]
            if (c.isDigit()) {
                pos++
            } else if (c == '.' && !dotSeen) {
                dotSeen = true
                pos++
            } else {
                break
            }
        }
        var token = input.substring(start, pos)
        if (token.endsWith(".")) token = token.dropLast(1)
        if (token.isEmpty()) throw IllegalArgumentException("expected number")
        return try {
            BigDecimal(token)
        } catch (e: NumberFormatException) {
            throw IllegalArgumentException("invalid number: $token")
        }
    }

    private fun peek(): Char? = if (pos < input.length) input[pos] else null
}
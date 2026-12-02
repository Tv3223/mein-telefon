package de.meintelefon.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

/**
 * Sehr große Tastatur: Buchstaben nach dem Alphabet (wie bei der bisherigen Tastatur des Onkels),
 * schwarzer Hintergrund, weiße Schrift, 7 Tasten pro Reihe.
 * Oben ein großer Knopf zum Diktieren (Deutsch oder Türkisch).
 */
class BigKeyboard : InputMethodService() {

    private var root: LinearLayout? = null
    private var numbers = false
    private var shift = false
    private var capsLock = false
    private var lastShiftTap = 0L
    private var listening = false
    private var status = ""
    private var builtKey = ""
    private var recognizer: SpeechRecognizer? = null
    private val h = Handler(Looper.getMainLooper())
    private val rebuild = Runnable { render(force = false) }

    private val lang get() = Store.lang(this)
    private val auto get() = Store.autoLang(this)
    private val locale get() = if (lang == "tr") Locale.forLanguageTag("tr-TR") else Locale.GERMANY

    /** Sprache, die beim Diktat zuletzt erkannt wurde ("de" / "tr"). */
    private var heard = "de"
    private val heardLocale get() = if (heard == "tr") Locale.forLanguageTag("tr-TR") else Locale.GERMANY

    private val COLS = 7
    private val ROW = 80            // Tastenhöhe in dp
    private val KEY = Color.BLACK
    private val BORDER = 0xFF9E9E9E.toInt()

    private val lettersDe = "a b c d e f g h i j k l m n o p q r s t u v w x y z ä ö ü ß".split(" ")
    private val lettersTr = "a b c ç d e f g ğ h ı i j k l m n o ö p r s ş t u ü v y z".split(" ")

    override fun onCreateInputView(): View {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            // Nicht unter die Navigationsleiste (Zurück / Home) rutschen
            setOnApplyWindowInsetsListener { v, ins ->
                val nav = ins.getInsets(WindowInsets.Type.navigationBars() or WindowInsets.Type.tappableElement())
                v.setPadding(dp(2), dp(4), dp(2), nav.bottom + dp(4))
                ins
            }
        }
        builtKey = ""
        render(force = true)
        return root!!
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        numbers = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE
        capsLock = false
        status = ""
        autoShift()
        refresh()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        stopListening()
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        recognizer = null
        super.onDestroy()
    }

    // ---------- Aufbau ----------

    /** Neu zeichnen – aber erst nach dem aktuellen Tastendruck, nie mittendrin. */
    private fun refresh() {
        h.removeCallbacks(rebuild)
        h.post(rebuild)
    }

    private fun render(force: Boolean) {
        val r = root ?: return
        val key = "$numbers|$lang|$auto|$shift|$capsLock|$listening|$status"
        if (!force && key == builtKey) return
        builtKey = key
        r.removeAllViews()

        // Obere Leiste: Diktat, Sprache, Tastatur schließen
        val bar = row()
        bar.addView(
            key(if (listening) "● Ich höre zu – fertig" else "🎤 Sprechen", if (listening) C.RED else C.GREEN, 30f, filled = true) {
                toggleListening()
            }, weight(2.6f)
        )
        // Reihenfolge: DE → TR → AUTO (erkennt beides) → DE
        bar.addView(key(if (auto) "AUTO" else if (lang == "tr") "TR" else "DE", if (auto) C.PURPLE else C.BLUE, 30f, filled = true) {
            when {
                auto -> { Store.setAutoLang(this, false); Store.setLang(this, "de") }
                lang == "de" -> Store.setLang(this, "tr")
                else -> Store.setAutoLang(this, true)
            }
            stopListening()
            refresh()
        }, weight(1f))
        bar.addView(key("⌄", BORDER, 34f) { requestHideSelf(0) }, weight(0.8f))
        r.addView(bar, rowLp(76))

        if (status.isNotEmpty()) {
            r.addView(TextView(this).apply {
                text = status
                setTextColor(C.YELLOW)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(MATCH, WRAP))
        }

        if (numbers) renderNumbers(r) else renderLetters(r)
    }

    private fun renderLetters(r: LinearLayout) {
        val letters = (if (lang == "tr") lettersTr else lettersDe) + listOf(",", ".")
        val rows = letters.chunked(COLS)
        rows.forEachIndexed { i, line ->
            val row = row()
            val last = i == rows.size - 1
            if (last) row.addView(key(if (capsLock) "⇪" else "⇧", if (shift || capsLock) C.BLUE else BORDER, 34f, filled = shift || capsLock) { onShift() }, weight(1.3f))
            line.forEach { ch ->
                val shown = if (shift || capsLock) ch.uppercase(locale) else ch
                row.addView(key(shown, BORDER, 42f) { type(shown) }, weight(1f))
            }
            if (last) row.addView(backspace(), weight(1.6f))
            r.addView(row, rowLp(ROW))
        }
        val bottom = row()
        bottom.addView(key("123", BORDER, 28f) { numbers = true; refresh() }, weight(1.3f))
        bottom.addView(key("Leertaste", BORDER, 26f) { type(" ") }, weight(4f))
        bottom.addView(key("⏎", C.GREEN, 36f, filled = true) { enter() }, weight(1.7f))
        r.addView(bottom, rowLp(ROW))
    }

    private fun renderNumbers(r: LinearLayout) {
        listOf("1 2 3 +", "4 5 6 ,", "7 8 9 .", "? 0 ! @").forEach { line ->
            val row = row()
            line.split(" ").forEach { k -> row.addView(key(k, BORDER, 44f) { type(k) }, weight(1f)) }
            r.addView(row, rowLp(ROW))
        }
        val bottom = row()
        bottom.addView(key("ABC", BORDER, 28f) { numbers = false; autoShift(); refresh() }, weight(1.2f))
        bottom.addView(key("Leertaste", BORDER, 26f) { type(" ") }, weight(2.4f))
        bottom.addView(backspace(), weight(1.2f))
        bottom.addView(key("⏎", C.GREEN, 36f, filled = true) { enter() }, weight(1.2f))
        r.addView(bottom, rowLp(ROW))
    }

    private fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    private fun weight(w: Float) = LinearLayout.LayoutParams(0, MATCH, w).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
    private fun rowLp(hDp: Int) = LinearLayout.LayoutParams(MATCH, dp(hDp))

    /** Taste: schwarz mit hellem Rand und weißer Schrift – oder farbig gefüllt mit schwarzer Schrift. */
    private fun key(label: String, color: Int, sp: Float, filled: Boolean = false, onClick: () -> Unit) = TextView(this).apply {
        text = label
        setTextColor(if (filled) Color.BLACK else Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        maxLines = 1
        includeFontPadding = false
        setAutoSizeTextTypeUniformWithConfiguration(14, sp.toInt(), 1, TypedValue.COMPLEX_UNIT_SP)
        background = android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x66FFFFFF),
            if (filled) Ui.shape(color, dp(10).toFloat())
            else Ui.shape(KEY, dp(10).toFloat(), color, dp(2)),
            null
        )
        isClickable = true
        setOnClickListener {
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            onClick()
        }
    }

    /** Löschtaste: tippen löscht ein Zeichen, gedrückt halten löscht weiter. */
    private fun backspace(): View {
        val v = key("⌫", C.ORANGE, 38f) {}
        val repeat = object : Runnable {
            override fun run() {
                deleteOne(); h.postDelayed(this, 90)
            }
        }
        v.setOnClickListener(null)
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    view.isPressed = true
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    deleteOne()
                    h.postDelayed(repeat, 500)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.isPressed = false
                    h.removeCallbacks(repeat)
                    autoShift()
                    refresh()
                }
            }
            true
        }
        return v
    }

    // ---------- Eingabe ----------

    private fun type(s: String) {
        val ic = currentInputConnection ?: return
        ic.commitText(s, 1)
        status = ""
        if (shift && !capsLock) shift = false
        if (s == " " || s == "." || s == "!" || s == "?") autoShift()
        refresh()
    }

    private fun deleteOne() {
        val ic = currentInputConnection ?: return
        val sel = ic.getSelectedText(0)
        if (!sel.isNullOrEmpty()) ic.commitText("", 1)
        else {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
        }
    }

    private fun enter() {
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo
        val action = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        val noEnterAction = ((info?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        val multiLine = ((info?.inputType ?: 0) and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        if (!multiLine && !noEnterAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action)
        } else {
            ic.commitText("\n", 1)
        }
        autoShift(); refresh()
    }

    private fun onShift() {
        val now = System.currentTimeMillis()
        when {
            capsLock -> { capsLock = false; shift = false }
            shift && now - lastShiftTap < 400 -> capsLock = true
            else -> shift = !shift
        }
        lastShiftTap = now
        refresh()
    }

    /** Am Satzanfang automatisch Großbuchstaben. */
    private fun autoShift() {
        if (capsLock || numbers) return
        val info = currentInputEditorInfo ?: return
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        shift = cls == InputType.TYPE_CLASS_TEXT &&
            (currentInputConnection?.getCursorCapsMode(info.inputType) ?: 0) != 0
    }

    // ---------- Diktat ----------

    private fun toggleListening() {
        if (listening) {
            recognizer?.stopListening(); return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            status = "Mikrofon nicht erlaubt – in „Mein Telefon“ › Einstellungen erlauben."
            refresh(); return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status = "Spracherkennung ist auf diesem Handy nicht verfügbar."
            refresh(); return
        }
        val rec = recognizer ?: SpeechRecognizer.createSpeechRecognizer(this).also {
            it.setRecognitionListener(listener)
            recognizer = it
        }
        val tag = if (lang == "tr") "tr-TR" else "de-DE"
        val other = if (lang == "tr") "de-DE" else "tr-TR"
        heard = lang
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
        if (auto) {
            // Älterer, inoffizieller Weg der Google-Spracherkennung: zusätzliche Sprache
            intent.putExtra("android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES", arrayOf(other))
            // Test: die offizielle Erkennung (Android 14+) lieferte Englisch – vorerst aus
            if (false && android.os.Build.VERSION.SDK_INT >= 34) {
                // Offizieller Weg ab Android 14: Sprache erkennen und mitten im Diktat wechseln
                val both = arrayListOf("de-DE", "tr-TR")
                intent.putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true)
                    .putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES, both)
                    .putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_BALANCED)
                    .putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES, both)
            }
        }
        listening = true
        status = if (auto) "Bitte sprechen … / Konuşun …" else if (lang == "tr") "Konuşun …" else "Bitte sprechen …"
        refresh()
        try {
            rec.startListening(intent)
        } catch (e: Exception) {
            listening = false
            status = "Diktat konnte nicht starten."
            refresh()
        }
    }

    private fun stopListening() {
        if (listening) {
            recognizer?.cancel()
            currentInputConnection?.finishComposingText()
            listening = false
        }
    }

    /** Leerzeichen davor, falls nötig; Großbuchstabe am Satzanfang. */
    private fun prefixFor(text: String): String {
        val ic = currentInputConnection ?: return ""
        val before = ic.getTextBeforeCursor(2, 0)?.toString() ?: ""
        return if (before.isNotEmpty() && !before.last().isWhitespace()) " " else ""
    }

    private fun capitalize(t: String): String {
        val ic = currentInputConnection ?: return t
        val info = currentInputEditorInfo ?: return t
        val caps = ic.getCursorCapsMode(info.inputType) != 0
        return if (caps && t.isNotEmpty()) t.substring(0, 1).uppercase(locale) + t.substring(1) else t
    }

    private var prefix: String? = null
    private var capsAtStart = false

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            prefix = prefixFor("")
            capsAtStart = capitalize("a") == "A"
        }

        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {
            status = if (lang == "tr") "İşleniyor …" else "Wird verarbeitet …"
            refresh()
        }

        /** Ohne Meldung vom Handy: an typischen Buchstaben erkennen, welche Sprache es war. */
        private fun guess(t: String) {
            if (t.any { it in "çğışÇĞŞİ" }) heard = "tr"
            else if (t.any { it in "äßÄ" }) heard = "de"
        }

        private fun shape(t: String): String {
            if (auto) guess(t)
            val loc = if (auto) heardLocale else locale
            return (prefix ?: "") + if (capsAtStart && t.isNotEmpty()) t.substring(0, 1).uppercase(loc) + t.substring(1) else t
        }

        override fun onLanguageDetection(results: Bundle) {
            val l = results.getString(SpeechRecognizer.DETECTED_LANGUAGE) ?: return
            heard = if (l.startsWith("tr")) "tr" else "de"
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: return
            if (t.isBlank()) return
            currentInputConnection?.setComposingText(shape(t), 1)
        }

        override fun onResults(results: Bundle?) {
            val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            val ic = currentInputConnection
            if (!t.isNullOrBlank() && ic != null) ic.setComposingText(shape(t), 1)
            ic?.finishComposingText()
            listening = false
            status = if (auto && !t.isNullOrBlank()) (if (heard == "tr") "Erkannt: Türkçe" else "Erkannt: Deutsch") else ""
            autoShift()
            refresh()
        }

        override fun onError(error: Int) {
            currentInputConnection?.finishComposingText()
            listening = false
            status = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                    if (lang == "tr") "Anlaşılamadı – tekrar deneyin." else "Nichts verstanden – bitte nochmal."
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Keine Internetverbindung."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Mikrofon nicht erlaubt."
                SpeechRecognizer.ERROR_CLIENT -> ""
                else -> "Diktat-Fehler ($error) – bitte nochmal."
            }
            refresh()
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}

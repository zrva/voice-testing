package com.voicequick

import android.Manifest
import android.animation.ValueAnimator
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowInsets
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private var recognizer: SpeechRecognizer? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingAutoStart = false
    private var startupRetryUsed = false

    private var pendingFireRunnable: Runnable? = null
    private var countdownAnimator: ValueAnimator? = null
    private var pendingAction: (() -> Unit)? = null

    private lateinit var rootContainer: FrameLayout
    private lateinit var sheetCard: LinearLayout
    private lateinit var badgeView: TextView
    private lateinit var waveRow: LinearLayout
    private val waveBars = mutableListOf<View>()
    private lateinit var primaryText: TextView
    private lateinit var secondaryText: TextView
    private lateinit var progressTrack: FrameLayout
    private lateinit var progressFill: View
    private lateinit var buttonRow: LinearLayout
    private lateinit var secondaryBtn: TextView
    private lateinit var primaryBtn: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildBottomSheetUi()
        animateSheetEntrance()
        scheduleListenWhenFocused()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        cancelPendingAction()
        mainHandler.removeCallbacksAndMessages(null)
        scheduleListenWhenFocused()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && pendingAutoStart) {
            pendingAutoStart = false
            mainHandler.postDelayed({ ensurePermissionAndListen() }, 140)
        }
    }

    private fun scheduleListenWhenFocused() {
        startupRetryUsed = false
        if (hasWindowFocus()) {
            pendingAutoStart = false
            mainHandler.postDelayed({ ensurePermissionAndListen() }, 140)
        } else {
            pendingAutoStart = true
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    private fun haptic(constant: Int) {
        if (::rootContainer.isInitialized) {
            rootContainer.performHapticFeedback(constant, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
        }
    }

    private fun buildBottomSheetUi() {
        rootContainer = FrameLayout(this).apply {
            setOnClickListener {
                cancelPendingAction()
                finish()
            }
        }

        val cardBg = GradientDrawable().apply {
            setColor(COLOR_SURFACE)
            cornerRadius = dp(28).toFloat()
            setStroke(dp(1), COLOR_BORDER)
        }

        sheetCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = cardBg
            elevation = dp(16).toFloat()
            setPadding(dp(22), dp(14), dp(22), dp(22))
            isClickable = true
        }

        // Top drag handle
        val handle = View(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#353C4D"))
                cornerRadius = dp(4).toFloat()
            }
        }
        sheetCard.addView(handle, LinearLayout.LayoutParams(dp(36), dp(4)).apply {
            bottomMargin = dp(16)
        })

        // Status / category pill badge
        badgeView = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.08f
            setPadding(dp(12), dp(5), dp(12), dp(5))
        }
        styleBadge("OFFLINE · LISTENING", COLOR_CYAN)
        sheetCard.addView(badgeView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dp(14)
        })

        // 5-bar live voice level waveform
        waveRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        waveBars.clear()
        val barWeights = floatArrayOf(0.45f, 0.75f, 1.0f, 0.75f, 0.45f)
        for (i in barWeights.indices) {
            val bar = View(this).apply {
                background = GradientDrawable().apply {
                    setColor(COLOR_CYAN)
                    cornerRadius = dp(3).toFloat()
                }
            }
            val lp = LinearLayout.LayoutParams(dp(4), dp(8)).apply {
                if (i > 0) marginStart = dp(5)
            }
            waveRow.addView(bar, lp)
            waveBars.add(bar)
        }
        sheetCard.addView(waveRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            dp(28)
        ).apply {
            bottomMargin = dp(10)
        })

        // Primary text (live transcript / parsed command / math answer)
        primaryText = TextView(this).apply {
            text = "Speak now..."
            textSize = 22f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(COLOR_TEXT_PRIMARY)
            gravity = Gravity.CENTER
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        sheetCard.addView(primaryText, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dp(6)
        })

        // Secondary text (hint / raw quote / expression)
        secondaryText = TextView(this).apply {
            text = "Alarm · Timer · Reminder · Calendar · Note · Math"
            textSize = 13f
            setTextColor(COLOR_TEXT_MUTED)
            gravity = Gravity.CENTER
        }
        sheetCard.addView(secondaryText, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dp(14)
        })

        // 2-second undo countdown bar
        progressTrack = FrameLayout(this).apply {
            visibility = View.GONE
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#232836"))
                cornerRadius = dp(3).toFloat()
            }
        }
        progressFill = View(this).apply {
            background = GradientDrawable().apply {
                setColor(COLOR_CYAN)
                cornerRadius = dp(3).toFloat()
            }
        }
        progressTrack.addView(progressFill, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        sheetCard.addView(progressTrack, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(4)
        ).apply {
            bottomMargin = dp(16)
        })

        // Action buttons row
        buttonRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
        }

        secondaryBtn = makePillButton("Retry", COLOR_BTN_SECONDARY, COLOR_TEXT_PRIMARY)
        primaryBtn = makePillButton("Set now", COLOR_CYAN, Color.parseColor("#0B1017"))

        buttonRow.addView(secondaryBtn, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
            marginEnd = dp(10)
        })
        buttonRow.addView(primaryBtn, LinearLayout.LayoutParams(0, dp(44), 1f))
        sheetCard.addView(buttonRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        val cardParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        ).apply {
            leftMargin = dp(12)
            rightMargin = dp(12)
            bottomMargin = dp(16)
        }
        rootContainer.addView(sheetCard, cardParams)

        // Respect navigation bar insets on Android 12+
        rootContainer.setOnApplyWindowInsetsListener { _, insets ->
            val navBottom = insets.getInsets(WindowInsets.Type.systemBars()).bottom
            val lp = sheetCard.layoutParams as FrameLayout.LayoutParams
            lp.bottomMargin = navBottom + dp(14)
            sheetCard.layoutParams = lp
            insets
        }

        setContentView(rootContainer)
    }

    private fun makePillButton(label: String, bgColor: Int, textColor: Int): TextView {
        return TextView(this).apply {
            text = label
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textColor)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = dp(22).toFloat()
            }
        }
    }

    private fun styleBadge(label: String, accentColor: Int) {
        badgeView.text = label
        badgeView.setTextColor(accentColor)
        val tint = Color.argb(
            36,
            Color.red(accentColor),
            Color.green(accentColor),
            Color.blue(accentColor)
        )
        badgeView.background = GradientDrawable().apply {
            setColor(tint)
            cornerRadius = dp(12).toFloat()
        }
    }

    private fun animateSheetEntrance() {
        sheetCard.translationY = dp(48).toFloat()
        sheetCard.alpha = 0f
        sheetCard.animate()
            .translationY(0f)
            .alpha(1f)
            .setDuration(190)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun updateWaveform(rmsdB: Float) {
        val norm = ((rmsdB + 2f) / 12f).coerceIn(0.12f, 1.0f)
        val weights = floatArrayOf(0.45f, 0.78f, 1.0f, 0.78f, 0.45f)
        val maxH = dp(26)
        val minH = dp(6)
        for (i in waveBars.indices) {
            val h = (minH + (maxH - minH) * norm * weights[i]).roundToInt()
            val lp = waveBars[i].layoutParams
            if (lp.height != h) {
                lp.height = h
                waveBars[i].layoutParams = lp
            }
        }
    }

    private fun ensurePermissionAndListen() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
        } else {
            startListening()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_MIC &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        ) {
            startListening()
        } else {
            showError("Microphone permission required")
        }
    }

    private fun startListening() {
        cancelPendingAction()
        buttonRow.visibility = View.GONE
        progressTrack.visibility = View.GONE
        waveRow.visibility = View.VISIBLE
        updateWaveform(-2f)

        styleBadge("OFFLINE · LISTENING", COLOR_CYAN)
        primaryText.text = "Speak now..."
        primaryText.setTextColor(COLOR_TEXT_MUTED)
        secondaryText.text = "Alarm · Timer · Reminder · Calendar · Note · Math"
        secondaryText.visibility = View.VISIBLE

        recognizer?.destroy()
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            showError("Offline speech pack unavailable")
            return
        }
        recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(this)

        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                haptic(HapticFeedbackConstants.CLOCK_TICK)
                styleBadge("OFFLINE · SPEAK NOW", COLOR_CYAN)
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {
                updateWaveform(rmsdB)
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                styleBadge("PROCESSING", COLOR_CYAN)
                updateWaveform(-2f)
            }
            override fun onError(error: Int) {
                val isTransient = error == SpeechRecognizer.ERROR_AUDIO ||
                    error == SpeechRecognizer.ERROR_CLIENT ||
                    error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                if (isTransient && !startupRetryUsed) {
                    startupRetryUsed = true
                    mainHandler.postDelayed({ startListening() }, 250)
                    return
                }
                showError("Didn't catch that (code $error)")
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                if (!partial.isNullOrBlank()) {
                    primaryText.setTextColor(COLOR_TEXT_PRIMARY)
                    primaryText.text = partial
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onResults(results: Bundle?) {
                val spoken = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                if (spoken.isNullOrEmpty()) {
                    showError("No speech detected")
                    return
                }
                primaryText.setTextColor(COLOR_TEXT_PRIMARY)
                primaryText.text = spoken
                handleCommand(spoken)
            }
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        recognizer?.startListening(intent)
    }

    private fun handleCommand(spoken: String) {
        recognizer?.destroy()
        recognizer = null

        when (val cmd = CommandParser.parse(spoken)) {
            is ParsedCommand.Alarm -> {
                val alarmIntent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                    putExtra(AlarmClock.EXTRA_HOUR, cmd.hour24)
                    putExtra(AlarmClock.EXTRA_MINUTES, cmd.minute)
                    if (cmd.label.isNotBlank()) {
                        putExtra(AlarmClock.EXTRA_MESSAGE, cmd.label)
                    }
                    putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                }
                val detail = formatAlarmDetail(cmd.hour24, cmd.minute, cmd.label)
                scheduleActionWithUndo(
                    badgeLabel = "ALARM",
                    accentColor = COLOR_CYAN,
                    headline = detail,
                    subtitle = "\"$spoken\"",
                    confirmLabel = "Set now",
                    action = { launchClockIntent(alarmIntent, "✓ ALARM SET", detail) }
                )
            }

            is ParsedCommand.Timer -> {
                val timerIntent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                    putExtra(AlarmClock.EXTRA_LENGTH, cmd.seconds)
                    if (cmd.label.isNotBlank()) {
                        putExtra(AlarmClock.EXTRA_MESSAGE, cmd.label)
                    }
                    putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                }
                val durStr = formatDuration(cmd.seconds)
                val detail = if (cmd.label.isNotBlank()) "$durStr · ${cmd.label}" else durStr
                scheduleActionWithUndo(
                    badgeLabel = "TIMER",
                    accentColor = COLOR_AMBER,
                    headline = detail,
                    subtitle = "\"$spoken\"",
                    confirmLabel = "Start now",
                    action = { launchClockIntent(timerIntent, "✓ TIMER STARTED", detail) }
                )
            }

            is ParsedCommand.Reminder -> {
                val timerIntent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                    putExtra(AlarmClock.EXTRA_LENGTH, cmd.secondsFromNow)
                    putExtra(AlarmClock.EXTRA_MESSAGE, "Reminder: ${cmd.message}")
                    putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                }
                val timeStr = String.format(Locale.getDefault(), "%02d:%02d", cmd.hour24, cmd.minute)
                val detail = "$timeStr · ${cmd.message}"
                scheduleActionWithUndo(
                    badgeLabel = "REMINDER",
                    accentColor = COLOR_PURPLE,
                    headline = detail,
                    subtitle = "\"$spoken\"",
                    confirmLabel = "Set now",
                    action = { launchClockIntent(timerIntent, "✓ REMINDER SET", detail) }
                )
            }

            is ParsedCommand.CalendarEvent -> {
                val calIntent = Intent(Intent.ACTION_INSERT).apply {
                    data = CalendarContract.Events.CONTENT_URI
                    putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, cmd.startMillis)
                    putExtra(CalendarContract.EXTRA_EVENT_END_TIME, cmd.endMillis)
                    putExtra(CalendarContract.Events.TITLE, cmd.title)
                }
                scheduleActionWithUndo(
                    badgeLabel = "CALENDAR",
                    accentColor = COLOR_GREEN,
                    headline = cmd.title,
                    subtitle = cmd.displayTime,
                    confirmLabel = "Open now",
                    action = { launchExternalIntent(calIntent, "No Calendar app found") }
                )
            }

            is ParsedCommand.Note -> {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, cmd.content)
                }
                val chooser = Intent.createChooser(sendIntent, "Save note to")
                scheduleActionWithUndo(
                    badgeLabel = "QUICK NOTE",
                    accentColor = COLOR_PURPLE,
                    headline = cmd.content,
                    subtitle = "Opening share sheet...",
                    confirmLabel = "Save now",
                    action = { launchExternalIntent(chooser, "No Notes app found") }
                )
            }

            is ParsedCommand.Answer -> {
                showInstantAnswer(cmd.expression, cmd.result)
            }

            is ParsedCommand.TooFar -> {
                showError("Timer limit is 24 hours")
            }

            is ParsedCommand.Unknown -> {
                showError("Couldn't understand that")
            }
        }
    }

    private fun scheduleActionWithUndo(
        badgeLabel: String,
        accentColor: Int,
        headline: String,
        subtitle: String,
        confirmLabel: String,
        action: () -> Unit
    ) {
        cancelPendingAction()
        haptic(HapticFeedbackConstants.KEYBOARD_TAP)

        waveRow.visibility = View.GONE
        styleBadge(badgeLabel, accentColor)
        primaryText.setTextColor(COLOR_TEXT_PRIMARY)
        primaryText.text = headline
        secondaryText.text = subtitle
        secondaryText.visibility = View.VISIBLE

        (progressFill.background as? GradientDrawable)?.setColor(accentColor)
        progressFill.pivotX = 0f
        progressFill.scaleX = 1f
        progressTrack.visibility = View.VISIBLE
        buttonRow.visibility = View.VISIBLE

        secondaryBtn.visibility = View.VISIBLE
        secondaryBtn.text = "Retry"
        secondaryBtn.setOnClickListener {
            haptic(HapticFeedbackConstants.KEYBOARD_TAP)
            startListening()
        }

        primaryBtn.visibility = View.VISIBLE
        primaryBtn.text = confirmLabel
        primaryBtn.setTextColor(Color.parseColor("#0B1017"))
        (primaryBtn.background as? GradientDrawable)?.setColor(accentColor)
        primaryBtn.setOnClickListener {
            executePendingAction()
        }

        pendingAction = action
        val fireRunnable = Runnable { executePendingAction() }
        pendingFireRunnable = fireRunnable
        mainHandler.postDelayed(fireRunnable, UNDO_WINDOW_MS)

        countdownAnimator = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = UNDO_WINDOW_MS
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                progressFill.scaleX = anim.animatedValue as Float
            }
            start()
        }
    }

    private fun executePendingAction() {
        val action = pendingAction ?: return
        cancelPendingAction()
        action.invoke()
    }

    private fun cancelPendingAction() {
        pendingFireRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingFireRunnable = null
        countdownAnimator?.cancel()
        countdownAnimator = null
        pendingAction = null
    }

    private fun launchClockIntent(intent: Intent, successBadge: String, detail: String) {
        try {
            startActivity(intent)
            haptic(HapticFeedbackConstants.CONFIRM)
            waveRow.visibility = View.GONE
            progressTrack.visibility = View.GONE
            buttonRow.visibility = View.GONE
            styleBadge(successBadge, COLOR_GREEN)
            primaryText.setTextColor(COLOR_TEXT_PRIMARY)
            primaryText.text = detail
            secondaryText.visibility = View.GONE
            mainHandler.postDelayed({ finish() }, 750)
        } catch (e: Exception) {
            showError("No Clock app found")
        }
    }

    private fun launchExternalIntent(intent: Intent, fallbackError: String) {
        try {
            haptic(HapticFeedbackConstants.CONFIRM)
            startActivity(intent)
            finish()
        } catch (e: Exception) {
            showError(fallbackError)
        }
    }

    private fun showInstantAnswer(expression: String, result: String) {
        cancelPendingAction()
        haptic(HapticFeedbackConstants.CONFIRM)

        waveRow.visibility = View.GONE
        progressTrack.visibility = View.GONE
        styleBadge("ANSWER", COLOR_GREEN)
        primaryText.setTextColor(COLOR_TEXT_PRIMARY)
        primaryText.text = result
        secondaryText.text = expression
        secondaryText.visibility = View.VISIBLE

        buttonRow.visibility = View.VISIBLE
        secondaryBtn.visibility = View.VISIBLE
        secondaryBtn.text = "Ask again"
        secondaryBtn.setOnClickListener {
            haptic(HapticFeedbackConstants.KEYBOARD_TAP)
            startListening()
        }

        primaryBtn.visibility = View.VISIBLE
        primaryBtn.text = "Copy"
        primaryBtn.setTextColor(Color.parseColor("#0B1017"))
        (primaryBtn.background as? GradientDrawable)?.setColor(COLOR_GREEN)
        primaryBtn.setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("VoiceQuick", result))
            haptic(HapticFeedbackConstants.CLOCK_TICK)
            primaryBtn.text = "Copied ✓"
        }
    }

    private fun showError(msg: String) {
        cancelPendingAction()
        haptic(HapticFeedbackConstants.REJECT)

        waveRow.visibility = View.GONE
        progressTrack.visibility = View.GONE
        styleBadge("TRY AGAIN", COLOR_RED)
        primaryText.setTextColor(COLOR_TEXT_PRIMARY)
        primaryText.text = msg
        secondaryText.visibility = View.GONE

        buttonRow.visibility = View.VISIBLE
        secondaryBtn.visibility = View.GONE
        primaryBtn.visibility = View.VISIBLE
        primaryBtn.text = "Tap to Retry"
        (primaryBtn.background as? GradientDrawable)?.setColor(COLOR_BTN_SECONDARY)
        primaryBtn.setTextColor(COLOR_TEXT_PRIMARY)
        primaryBtn.setOnClickListener {
            primaryBtn.setTextColor(Color.parseColor("#0B1017"))
            startListening()
        }
    }

    private fun formatAlarmDetail(hour24: Int, minute: Int, label: String): String {
        val timeStr = String.format(Locale.getDefault(), "%02d:%02d", hour24, minute)
        return if (label.isNotBlank()) "$timeStr · $label" else timeStr
    }

    private fun formatDuration(totalSeconds: Int): String {
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return buildList {
            if (h > 0) add("${h}h")
            if (m > 0) add("${m}m")
            if (s > 0) add("${s}s")
        }.joinToString(" ")
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            cancelPendingAction()
            mainHandler.removeCallbacksAndMessages(null)
            recognizer?.destroy()
            recognizer = null
            if (!isFinishing) finish()
        }
    }

    override fun onDestroy() {
        cancelPendingAction()
        mainHandler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        recognizer = null
        super.onDestroy()
    }

    companion object {
        private const val REQ_MIC = 101
        private const val UNDO_WINDOW_MS = 2000L

        private val COLOR_SURFACE = Color.parseColor("#14171F")
        private val COLOR_BORDER = Color.parseColor("#262C3A")
        private val COLOR_BTN_SECONDARY = Color.parseColor("#232836")
        private val COLOR_TEXT_PRIMARY = Color.parseColor("#F3F6FC")
        private val COLOR_TEXT_MUTED = Color.parseColor("#8D96A8")

        private val COLOR_CYAN = Color.parseColor("#58C4F6")
        private val COLOR_GREEN = Color.parseColor("#66BB6A")
        private val COLOR_AMBER = Color.parseColor("#FFB74D")
        private val COLOR_PURPLE = Color.parseColor("#B388FF")
        private val COLOR_RED = Color.parseColor("#EF5350")
    }
}

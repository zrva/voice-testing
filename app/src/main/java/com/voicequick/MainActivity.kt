package com.voicequick

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.Locale

class MainActivity : Activity() {

    private var recognizer: SpeechRecognizer? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingAutoStart = false
    private var startupRetryUsed = false
    private lateinit var statusView: TextView
    private lateinit var transcriptView: TextView
    private lateinit var retryButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildBottomSheetUi()
        scheduleListenWhenFocused()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        mainHandler.removeCallbacksAndMessages(null)
        scheduleListenWhenFocused()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && pendingAutoStart) {
            pendingAutoStart = false
            mainHandler.postDelayed({ ensurePermissionsAndListen() }, 150)
        }
    }

    private fun scheduleListenWhenFocused() {
        startupRetryUsed = false
        if (hasWindowFocus()) {
            pendingAutoStart = false
            mainHandler.postDelayed({ ensurePermissionsAndListen() }, 150)
        } else {
            pendingAutoStart = true
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun buildBottomSheetUi() {
        val root = FrameLayout(this).apply {
            setOnClickListener { finish() }
        }

        val sheetBg = GradientDrawable().apply {
            setColor(Color.parseColor("#181B22"))
            val r = dp(24).toFloat()
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        }

        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = sheetBg
            setPadding(dp(24), dp(14), dp(24), dp(32))
            isClickable = true
        }

        val handle = View(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#444A58"))
                cornerRadius = dp(4).toFloat()
            }
        }
        sheet.addView(handle, LinearLayout.LayoutParams(dp(40), dp(4)).apply {
            bottomMargin = dp(18)
        })

        statusView = TextView(this).apply {
            text = "Listening..."
            textSize = 18f
            setTextColor(Color.parseColor("#4FC3F7"))
            gravity = Gravity.CENTER
        }

        transcriptView = TextView(this).apply {
            text = "Say an alarm or reminder"
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(16))
        }

        retryButton = Button(this).apply {
            text = "Tap to Retry"
            visibility = View.GONE
            setOnClickListener { startListening() }
        }

        sheet.addView(statusView)
        sheet.addView(transcriptView)
        sheet.addView(retryButton)

        val params = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        )
        root.addView(sheet, params)
        setContentView(root)
    }

    private fun ensurePermissionsAndListen() {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        if (needed.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toTypedArray(), REQ_PERMS)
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
        if (requestCode == REQ_PERMS &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startListening()
        } else {
            showError("Mic permission required")
        }
    }

    private fun startListening() {
        retryButton.visibility = View.GONE
        statusView.setTextColor(Color.parseColor("#4FC3F7"))
        statusView.text = "Listening (Offline)..."
        transcriptView.text = ""

        recognizer?.destroy()
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            showError("Offline speech engine unavailable")
            return
        }
        recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(this)

        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                statusView.text = "Speak now..."
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                statusView.text = "Processing..."
            }
            override fun onError(error: Int) {
                val isTransient = error == SpeechRecognizer.ERROR_AUDIO ||
                    error == SpeechRecognizer.ERROR_CLIENT ||
                    error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                if (isTransient && !startupRetryUsed) {
                    startupRetryUsed = true
                    statusView.text = "Listening (Offline)..."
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
                    transcriptView.text = partial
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
                transcriptView.text = spoken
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
                try {
                    startActivity(alarmIntent)
                    val timeStr = String.format(Locale.getDefault(), "%02d:%02d", cmd.hour24, cmd.minute)
                    val detail = if (cmd.label.isNotBlank()) "$timeStr · ${cmd.label}" else timeStr
                    showSuccessAndClose("✓ Alarm set", detail)
                } catch (e: Exception) {
                    showError("No Clock app found")
                }
            }

            is ParsedCommand.Reminder -> {
                val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
                val reqId = (System.currentTimeMillis() % Int.MAX_VALUE).toInt()
                val receiverIntent = Intent(this, ReminderReceiver::class.java).apply {
                    putExtra(ReminderReceiver.EXTRA_MESSAGE, cmd.message)
                    putExtra(ReminderReceiver.EXTRA_ID, reqId)
                }
                val pending = PendingIntent.getBroadcast(
                    this,
                    reqId,
                    receiverIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                if (alarmManager.canScheduleExactAlarms()) {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        cmd.triggerAtMillis,
                        pending
                    )
                } else {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        cmd.triggerAtMillis,
                        pending
                    )
                }
                val timeStr = String.format(Locale.getDefault(), "%02d:%02d", cmd.hour24, cmd.minute)
                showSuccessAndClose("✓ Reminder set · $timeStr", cmd.message)
            }

            is ParsedCommand.Unknown -> {
                showError("Couldn't find a time")
            }
        }
    }

    private fun showSuccessAndClose(headline: String, detail: String) {
        statusView.setTextColor(Color.parseColor("#66BB6A"))
        statusView.text = headline
        transcriptView.text = detail
        retryButton.visibility = View.GONE
        mainHandler.postDelayed({ finish() }, 1300)
    }

    private fun showError(msg: String) {
        statusView.setTextColor(Color.parseColor("#EF5350"))
        statusView.text = msg
        retryButton.visibility = View.VISIBLE
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        recognizer = null
        super.onDestroy()
    }

    companion object {
        private const val REQ_PERMS = 101
    }
}

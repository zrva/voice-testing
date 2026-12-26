package com.voicequick

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.AlarmClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.Locale

class MainActivity : Activity() {

    private var recognizer: SpeechRecognizer? = null
    private lateinit var statusView: TextView
    private lateinit var transcriptView: TextView
    private lateinit var retryButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildMinimalUi()
        ensurePermissionsAndListen()
    }

    private fun buildMinimalUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#111317"))
            setPadding(64, 64, 64, 64)
        }

        statusView = TextView(this).apply {
            text = "Listening..."
            textSize = 24f
            setTextColor(Color.parseColor("#4FC3F7"))
            gravity = Gravity.CENTER
        }

        transcriptView = TextView(this).apply {
            text = "Say an alarm or reminder"
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 32, 0, 48)
        }

        retryButton = Button(this).apply {
            text = "Tap to Listen Again"
            visibility = Button.GONE
            setOnClickListener { startListening() }
        }

        root.addView(statusView)
        root.addView(transcriptView)
        root.addView(retryButton)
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
            statusView.text = "Mic permission required"
            retryButton.visibility = Button.VISIBLE
        }
    }

    private fun startListening() {
        retryButton.visibility = Button.GONE
        statusView.text = "Listening (Offline)..."
        transcriptView.text = ""

        recognizer?.destroy()
        recognizer = if (SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
        } else {
            SpeechRecognizer.createSpeechRecognizer(this)
        }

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
                statusView.text = "Didn't catch that (code $error)"
                retryButton.visibility = Button.VISIBLE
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
                    statusView.text = "No speech detected"
                    retryButton.visibility = Button.VISIBLE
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
                    Toast.makeText(this, "Alarm set: $timeStr", Toast.LENGTH_SHORT).show()
                    finish()
                } catch (e: Exception) {
                    statusView.text = "No Clock app found"
                    retryButton.visibility = Button.VISIBLE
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
                Toast.makeText(this, "Reminder ($timeStr): ${cmd.message}", Toast.LENGTH_LONG).show()
                finish()
            }

            is ParsedCommand.Unknown -> {
                statusView.text = "No time found"
                retryButton.visibility = Button.VISIBLE
            }
        }
    }

    override fun onDestroy() {
        recognizer?.destroy()
        recognizer = null
        super.onDestroy()
    }

    companion object {
        private const val REQ_PERMS = 101
    }
}

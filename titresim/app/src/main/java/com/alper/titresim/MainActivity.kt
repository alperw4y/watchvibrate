package com.alper.titresim

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

private class Step(val ms: Int, val level: Int)

private class Pattern(val name: String, val steps: List<Step>)

private fun sosSteps(): List<Step> {
    val s = ArrayList<Step>()
    repeat(3) { s.add(Step(150, 100)); s.add(Step(150, 0)) }
    repeat(3) { s.add(Step(450, 100)); s.add(Step(150, 0)) }
    repeat(3) { s.add(Step(150, 100)); s.add(Step(150, 0)) }
    s.add(Step(900, 0))
    return s
}

class MainActivity : Activity() {

    private val patterns = listOf(
        Pattern("Sürekli", listOf(Step(1000, 100))),
        Pattern("Nabız", listOf(Step(250, 100), Step(250, 0))),
        Pattern("Kalp atışı", listOf(Step(90, 100), Step(110, 0), Step(90, 100), Step(700, 0))),
        Pattern("Tık tık", listOf(Step(40, 100), Step(80, 0))),
        Pattern("Dalga", listOf(20, 40, 60, 80, 100, 80, 60, 40, 20).map { Step(120, it) } + Step(300, 0)),
        Pattern("SOS", sosSteps())
    )

    private val durations = listOf(
        0 to "Sınırsız",
        10 to "10 sn",
        30 to "30 sn",
        60 to "1 dk",
        300 to "5 dk"
    )

    private lateinit var vibrator: Vibrator
    private lateinit var prefs: SharedPreferences
    private val handler = Handler(Looper.getMainLooper())
    private val stopRunnable = Runnable { stopVibration() }

    private var running = false
    private var strength = 70        // 1..100
    private var tempoProgress = 4    // 0..20 -> x0.5 .. x3.0
    private var patternIndex = 0
    private var durationIndex = 0

    private lateinit var strengthLabel: TextView
    private lateinit var tempoLabel: TextView
    private lateinit var patternBtn: Button
    private lateinit var durationBtn: Button
    private lateinit var toggleBtn: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vibrator = getVibrator()
        prefs = getSharedPreferences("ayar", Context.MODE_PRIVATE)
        strength = prefs.getInt("strength", 70).coerceIn(1, 100)
        tempoProgress = prefs.getInt("tempo", 4).coerceIn(0, 20)
        patternIndex = prefs.getInt("pattern", 0).coerceIn(0, patterns.size - 1)
        durationIndex = prefs.getInt("duration", 0).coerceIn(0, durations.size - 1)
        buildUi()
        updateUi()
    }

    @Suppress("DEPRECATION")
    private fun getVibrator(): Vibrator {
        return if (Build.VERSION.SDK_INT >= 31) {
            val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator
        } else {
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
    }

    override fun onPause() {
        super.onPause()
        // Arka planda Android titreşimi zaten keser; tutarlı olsun diye biz durduruyoruz.
        stopVibration()
    }

    override fun onDestroy() {
        vibrator.cancel()
        handler.removeCallbacks(stopRunnable)
        super.onDestroy()
    }

    // ---------- Titreşim mantığı ----------

    private fun tempoFactor(): Float = 0.5f + tempoProgress * 0.125f

    private fun startVibration() {
        if (!vibrator.hasVibrator()) {
            Toast.makeText(this, "Titreşim motoru yok", Toast.LENGTH_SHORT).show()
            return
        }
        val pattern = patterns[patternIndex]
        val factor = tempoFactor()
        val timings = LongArray(pattern.steps.size) { i ->
            (pattern.steps[i].ms / factor).toLong().coerceAtLeast(15L)
        }
        val amps = IntArray(pattern.steps.size) { i ->
            val level = pattern.steps[i].level
            if (level == 0) {
                0
            } else {
                ((strength / 100f) * (level / 100f) * 255f).toInt().coerceIn(1, 255)
            }
        }
        val effect = VibrationEffect.createWaveform(timings, amps, 0)
        vibrator.cancel()
        vibrator.vibrate(effect)
        running = true
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        handler.removeCallbacks(stopRunnable)
        val secs = durations[durationIndex].first
        if (secs > 0) handler.postDelayed(stopRunnable, secs * 1000L)
        updateUi()
    }

    private fun stopVibration() {
        vibrator.cancel()
        running = false
        handler.removeCallbacks(stopRunnable)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        updateUi()
    }

    private fun restartIfRunning() {
        if (running) startVibration()
    }

    private fun save() {
        prefs.edit()
            .putInt("strength", strength)
            .putInt("tempo", tempoProgress)
            .putInt("pattern", patternIndex)
            .putInt("duration", durationIndex)
            .apply()
    }

    // ---------- Arayüz ----------

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(22).toFloat()
    }

    private fun label(t: String, size: Float, color: Int, bold: Boolean = false): TextView {
        val tv = TextView(this)
        tv.text = t
        tv.textSize = size
        tv.setTextColor(color)
        tv.gravity = Gravity.CENTER
        if (bold) tv.setTypeface(tv.typeface, Typeface.BOLD)
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(8)
        tv.layoutParams = lp
        return tv
    }

    private fun button(onClick: () -> Unit): Button {
        val b = Button(this)
        b.isAllCaps = false
        b.setTextColor(Color.WHITE)
        b.textSize = 14f
        b.background = rounded(Color.parseColor("#37474F"))
        b.setOnClickListener { onClick() }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44))
        lp.topMargin = dp(8)
        b.layoutParams = lp
        return b
    }

    private fun buildUi() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.gravity = Gravity.CENTER_HORIZONTAL
        root.setPadding(dp(26), dp(40), dp(26), dp(56))

        root.addView(label("Titreşim", 18f, Color.WHITE, true))

        if (!vibrator.hasAmplitudeControl()) {
            root.addView(label("Bu cihazda şiddet ayarı desteklenmiyor", 11f, Color.parseColor("#FFB74D")))
        }

        // Şiddet
        strengthLabel = label("", 14f, Color.WHITE)
        root.addView(strengthLabel)
        val strengthBar = SeekBar(this)
        strengthBar.max = 99
        strengthBar.progress = strength - 1
        strengthBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                strength = p + 1
                updateLabels()
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {}

            override fun onStopTrackingTouch(sb: SeekBar?) {
                save()
                restartIfRunning()
            }
        })
        root.addView(strengthBar)

        // Hız
        tempoLabel = label("", 14f, Color.WHITE)
        root.addView(tempoLabel)
        val tempoBar = SeekBar(this)
        tempoBar.max = 20
        tempoBar.progress = tempoProgress
        tempoBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                tempoProgress = p
                updateLabels()
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {}

            override fun onStopTrackingTouch(sb: SeekBar?) {
                save()
                restartIfRunning()
            }
        })
        root.addView(tempoBar)

        // Desen
        patternBtn = button {
            patternIndex = (patternIndex + 1) % patterns.size
            save()
            restartIfRunning()
            updateUi()
        }
        root.addView(patternBtn)

        // Süre
        durationBtn = button {
            durationIndex = (durationIndex + 1) % durations.size
            save()
            restartIfRunning()
            updateUi()
        }
        root.addView(durationBtn)

        // Başlat / Durdur
        toggleBtn = button {
            if (running) stopVibration() else startVibration()
        }
        toggleBtn.textSize = 16f
        root.addView(toggleBtn)

        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Color.BLACK)
        scroll.isVerticalScrollBarEnabled = false
        scroll.addView(root)
        setContentView(scroll)
    }

    private fun updateLabels() {
        strengthLabel.text = "Şiddet: $strength%"
        tempoLabel.text = "Hız: x" + String.format("%.1f", tempoFactor())
    }

    private fun updateUi() {
        updateLabels()
        patternBtn.text = "Desen: " + patterns[patternIndex].name
        durationBtn.text = "Süre: " + durations[durationIndex].second
        toggleBtn.text = if (running) "DURDUR" else "BAŞLAT"
        toggleBtn.background = rounded(
            Color.parseColor(if (running) "#C62828" else "#2E7D32")
        )
    }
}

package com.hachazo.app

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.hachazo.app.data.AutoShutoff
import com.hachazo.app.data.PowerMode
import com.hachazo.app.data.Prefs
import com.hachazo.app.data.Sensitivity
import com.hachazo.app.sensor.ChopDetector
import com.hachazo.app.service.ChopListenerService
import com.hachazo.app.torch.TorchController
import com.hachazo.app.util.HapticHelper
import java.util.Locale

class MainActivity : Activity() {

    private companion object {
        const val REQ_NOTIFICATIONS = 101
        const val STATE_WAITING_NOTIF_PERM = "waiting_notification_permission"
        const val TRIGGERED_UI_HOLD_MS = 2500L
    }

    private lateinit var dotServiceStatus: View
    private lateinit var dotTorchStatus: View
    private lateinit var txtServiceStatus: TextView
    private lateinit var txtTorchStatus: TextView
    private lateinit var txtSensorInfo: TextView
    private lateinit var btnToggleService: Button
    private lateinit var btnToggleTorch: Button

    private lateinit var cardBrightness: View
    private lateinit var txtBrightnessValue: TextView
    private lateinit var seekBrightness: SeekBar

    private lateinit var btnSensLow: Button
    private lateinit var btnSensMed: Button
    private lateinit var btnSensHigh: Button
    private lateinit var progressChopMeter: ProgressBar
    private lateinit var txtChopMeter: TextView

    private lateinit var btnPowerSmart: Button
    private lateinit var btnPowerScreen: Button
    private lateinit var btnPowerAlways: Button
    private lateinit var txtPowerDesc: TextView

    private lateinit var btnShutoffOff: Button
    private lateinit var btnShutoff2m: Button
    private lateinit var btnShutoff5m: Button
    private lateinit var btnShutoff10m: Button

    private lateinit var rowPocketGuard: View
    private lateinit var rowHaptic: View
    private lateinit var rowBoot: View
    private lateinit var switchPocketGuard: Switch
    private lateinit var switchHaptic: Switch
    private lateinit var switchBoot: Switch
    private lateinit var txtBatteryStatus: TextView
    private lateinit var txtHideListenerNotif: TextView
    private lateinit var txtFooterInfo: TextView

    private lateinit var torchController: TorchController
    private var isRenderingOptions = false
    private var isTrackingBrightness = false
    private var lastAppliedStrengthLevel = -1
    private var lastTriggeredUiElapsedMs = 0L
    private var waitingNotificationPermission = false

    private val torchStateListener: (Boolean) -> Unit = {
        runOnUiThread { if (!isDestroyed) renderStatus() }
    }

    private val serviceStateListener: () -> Unit = {
        runOnUiThread { if (!isDestroyed) renderStatus() }
    }

    private val telemetryListener: (ChopDetector.Telemetry) -> Unit = { telemetry ->
        runOnUiThread { if (!isDestroyed) renderTelemetry(telemetry) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        setupEdgeToEdgeInsets()

        torchController = TorchController.getInstance(this)
        waitingNotificationPermission =
            savedInstanceState?.getBoolean(STATE_WAITING_NOTIF_PERM, false) == true

        bindViews()
        setupListeners()

        if (Prefs.consumeFirstLaunch(this)) {
            startListenerWithPermissionCheck()
        } else if (
            !waitingNotificationPermission &&
            Prefs.isServiceEnabled(this) &&
            !ChopListenerService.isRunning
        ) {
            startListenerOrNotify()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_WAITING_NOTIF_PERM, waitingNotificationPermission)
    }

    override fun onStart() {
        super.onStart()
        torchController.addListener(torchStateListener)
        ChopListenerService.addStateListener(serviceStateListener)
        ChopListenerService.addTelemetryListener(telemetryListener)
        renderAll()
    }

    override fun onStop() {
        ChopListenerService.removeTelemetryListener(telemetryListener)
        ChopListenerService.removeStateListener(serviceStateListener)
        torchController.removeListener(torchStateListener)
        super.onStop()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIFICATIONS) {
            waitingNotificationPermission = false
            startListenerOrNotify()
        }
    }

    private fun setupEdgeToEdgeInsets() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false

        val container = findViewById<View>(R.id.contentContainer)
        val baseLeft = container.paddingLeft
        val baseTop = container.paddingTop
        val baseRight = container.paddingRight
        val baseBottom = container.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(container) { view, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(
                baseLeft + insets.left,
                baseTop + insets.top,
                baseRight + insets.right,
                baseBottom + insets.bottom
            )
            windowInsets
        }
        ViewCompat.requestApplyInsets(container)
    }

    private fun bindViews() {
        dotServiceStatus = findViewById(R.id.dotServiceStatus)
        dotTorchStatus = findViewById(R.id.dotTorchStatus)
        txtServiceStatus = findViewById(R.id.txtServiceStatus)
        txtTorchStatus = findViewById(R.id.txtTorchStatus)
        txtSensorInfo = findViewById(R.id.txtSensorInfo)
        btnToggleService = findViewById(R.id.btnToggleService)
        btnToggleTorch = findViewById(R.id.btnToggleTorch)

        cardBrightness = findViewById(R.id.cardBrightness)
        txtBrightnessValue = findViewById(R.id.txtBrightnessValue)
        seekBrightness = findViewById(R.id.seekBrightness)

        btnSensLow = findViewById(R.id.btnSensLow)
        btnSensMed = findViewById(R.id.btnSensMed)
        btnSensHigh = findViewById(R.id.btnSensHigh)
        progressChopMeter = findViewById(R.id.progressChopMeter)
        txtChopMeter = findViewById(R.id.txtChopMeter)

        btnPowerSmart = findViewById(R.id.btnPowerSmart)
        btnPowerScreen = findViewById(R.id.btnPowerScreen)
        btnPowerAlways = findViewById(R.id.btnPowerAlways)
        txtPowerDesc = findViewById(R.id.txtPowerDesc)

        btnShutoffOff = findViewById(R.id.btnShutoffOff)
        btnShutoff2m = findViewById(R.id.btnShutoff2m)
        btnShutoff5m = findViewById(R.id.btnShutoff5m)
        btnShutoff10m = findViewById(R.id.btnShutoff10m)

        rowPocketGuard = findViewById(R.id.rowPocketGuard)
        rowHaptic = findViewById(R.id.rowHaptic)
        rowBoot = findViewById(R.id.rowBoot)
        switchPocketGuard = findViewById(R.id.switchPocketGuard)
        switchHaptic = findViewById(R.id.switchHaptic)
        switchBoot = findViewById(R.id.switchBoot)
        txtBatteryStatus = findViewById(R.id.txtBatteryStatus)
        txtHideListenerNotif = findViewById(R.id.txtHideListenerNotif)
        txtFooterInfo = findViewById(R.id.txtFooterInfo)
    }

    private fun setupListeners() {
        btnToggleService.setOnClickListener {
            if (ChopListenerService.isRunning) {
                ChopListenerService.stop(this)
            } else {
                startListenerWithPermissionCheck()
            }
            renderStatus()
        }

        btnToggleTorch.setOnClickListener {
            if (torchController.toggleTorch()) {
                HapticHelper.vibrateToggle(this, torchController.isTorchOn)
            } else {
                Toast.makeText(this, R.string.torch_toggle_failed, Toast.LENGTH_SHORT).show()
            }
            renderStatus()
        }

        seekBrightness.min = 10
        seekBrightness.max = 100
        seekBrightness.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val percent = progress.coerceIn(10, 100)
                if (fromUser) {
                    val level = torchController.percentToStrengthLevel(percent)
                    if (!isTrackingBrightness) {
                        Prefs.setBrightnessPercent(this@MainActivity, percent)
                        if (level != lastAppliedStrengthLevel) {
                            lastAppliedStrengthLevel = level
                            torchController.applyLiveBrightness(percent)
                        }
                        torchController.requestTileUpdate()
                    } else if (level != lastAppliedStrengthLevel) {
                        lastAppliedStrengthLevel = level
                        Prefs.setBrightnessPercent(this@MainActivity, percent)
                        torchController.applyLiveBrightness(percent)
                    }
                }
                renderBrightnessLabel(percent)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                isTrackingBrightness = true
                val percent = (seekBar?.progress ?: 10).coerceIn(10, 100)
                lastAppliedStrengthLevel = torchController.percentToStrengthLevel(percent)
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                isTrackingBrightness = false
                val percent = (seekBar?.progress ?: 10).coerceIn(10, 100)
                val level = torchController.percentToStrengthLevel(percent)
                Prefs.setBrightnessPercent(this@MainActivity, percent)
                if (level != lastAppliedStrengthLevel) {
                    lastAppliedStrengthLevel = level
                    torchController.applyLiveBrightness(percent)
                }
                torchController.requestTileUpdate()
            }
        })

        btnSensLow.setOnClickListener { selectSensitivity(Sensitivity.LOW) }
        btnSensMed.setOnClickListener { selectSensitivity(Sensitivity.MEDIUM) }
        btnSensHigh.setOnClickListener { selectSensitivity(Sensitivity.HIGH) }

        btnPowerSmart.setOnClickListener { selectPowerMode(PowerMode.SMART_WAKE) }
        btnPowerScreen.setOnClickListener { selectPowerMode(PowerMode.SCREEN_ON_ONLY) }
        btnPowerAlways.setOnClickListener { selectPowerMode(PowerMode.ALWAYS_ON) }

        btnShutoffOff.setOnClickListener { selectAutoShutoff(AutoShutoff.OFF) }
        btnShutoff2m.setOnClickListener { selectAutoShutoff(AutoShutoff.TWO_MIN) }
        btnShutoff5m.setOnClickListener { selectAutoShutoff(AutoShutoff.FIVE_MIN) }
        btnShutoff10m.setOnClickListener { selectAutoShutoff(AutoShutoff.TEN_MIN) }

        rowPocketGuard.setOnClickListener { switchPocketGuard.toggle() }
        rowHaptic.setOnClickListener { switchHaptic.toggle() }
        rowBoot.setOnClickListener { switchBoot.toggle() }

        switchPocketGuard.setOnCheckedChangeListener { _, checked ->
            if (isRenderingOptions) return@setOnCheckedChangeListener
            Prefs.setPocketGuardEnabled(this, checked)
            ChopListenerService.refreshConfig(this)
        }
        switchHaptic.setOnCheckedChangeListener { _, checked ->
            if (isRenderingOptions) return@setOnCheckedChangeListener
            Prefs.setHapticEnabled(this, checked)
        }
        switchBoot.setOnCheckedChangeListener { _, checked ->
            if (isRenderingOptions) return@setOnCheckedChangeListener
            Prefs.setStartOnBoot(this, checked)
        }

        txtBatteryStatus.setOnClickListener {
            val appDetails = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", packageName, null)
            )
            val batteryFallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            openSettingsSafely(appDetails, batteryFallback)
        }

        txtHideListenerNotif.setOnClickListener {
            ChopListenerService.ensureListenerChannel(this)
            val channelIntent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                putExtra(Settings.EXTRA_CHANNEL_ID, ChopListenerService.LISTENER_CHANNEL_ID)
            }
            val appNotifFallback = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            }
            openSettingsSafely(channelIntent, appNotifFallback)
        }
    }

    private fun openSettingsSafely(primary: Intent, fallback: Intent? = null) {
        try {
            startActivity(primary)
        } catch (_: ActivityNotFoundException) {
            if (fallback != null) {
                try {
                    startActivity(fallback)
                    return
                } catch (_: ActivityNotFoundException) {
                }
            }
            Toast.makeText(this, R.string.settings_open_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun startListenerWithPermissionCheck() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                waitingNotificationPermission = true
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATIONS)
                return
            }
        }
        startListenerOrNotify()
    }

    private fun startListenerOrNotify() {
        if (!ChopListenerService.start(this)) {
            Toast.makeText(this, R.string.service_start_failed, Toast.LENGTH_SHORT).show()
        }
        renderStatus()
    }

    private fun selectSensitivity(sensitivity: Sensitivity) {
        Prefs.setSensitivity(this, sensitivity)
        ChopListenerService.refreshConfig(this)
        renderSensitivity()
    }

    private fun selectPowerMode(mode: PowerMode) {
        Prefs.setPowerMode(this, mode)
        ChopListenerService.refreshConfig(this)
        renderPowerMode()
    }

    private fun selectAutoShutoff(shutoff: AutoShutoff) {
        Prefs.setAutoShutoff(this, shutoff)
        torchController.rescheduleAutoShutoff()
        ChopListenerService.refreshConfig(this)
        renderAutoShutoff()
    }

    private fun renderAll() {
        renderStatus()
        renderBrightness()
        renderSensitivity()
        renderPowerMode()
        renderAutoShutoff()
        renderOptions()
        renderFooter()
    }

    private fun renderStatus() {
        val running = ChopListenerService.isRunning
        dotServiceStatus.backgroundTintList = ColorStateList.valueOf(
            getColor(if (running) R.color.status_active else R.color.text_secondary)
        )
        txtServiceStatus.setText(
            if (running) R.string.status_service_running else R.string.status_service_stopped
        )
        btnToggleService.setText(
            if (running) R.string.btn_stop_listener else R.string.btn_start_listener
        )
        btnToggleService.setBackgroundResource(
            if (running) R.drawable.bg_button_subtle else R.drawable.bg_button_primary
        )
        btnToggleService.setTextColor(
            getColor(if (running) R.color.text_primary else R.color.accent_dark_text)
        )
        btnToggleService.setTypeface(null, if (running) Typeface.NORMAL else Typeface.BOLD)

        txtSensorInfo.setText(
            when {
                !running -> R.string.sensor_info_paused
                ChopListenerService.usingLinearAcceleration && ChopListenerService.usingGyroscope ->
                    R.string.sensor_info_linear_gyro
                ChopListenerService.usingLinearAcceleration -> R.string.sensor_info_linear
                ChopListenerService.usingGyroscope -> R.string.sensor_info_raw_gyro
                else -> R.string.sensor_info_raw
            }
        )

        if (!running) {
            lastTriggeredUiElapsedMs = 0L
            progressChopMeter.progress = 0
            renderChopMeterIdle()
        }

        if (!torchController.hasTorch()) {
            dotTorchStatus.backgroundTintList = ColorStateList.valueOf(getColor(R.color.text_secondary))
            txtTorchStatus.setText(R.string.status_no_torch)
            txtTorchStatus.setTextColor(getColor(R.color.text_secondary))
            txtTorchStatus.setTypeface(null, Typeface.NORMAL)
            btnToggleTorch.isEnabled = false
            btnToggleTorch.alpha = 0.45f
            btnToggleTorch.setBackgroundResource(R.drawable.bg_button_subtle)
            btnToggleTorch.setTextColor(getColor(R.color.text_primary))
            btnToggleTorch.setTypeface(null, Typeface.NORMAL)
        } else {
            btnToggleTorch.isEnabled = true
            btnToggleTorch.alpha = 1.0f
            val on = torchController.isTorchOn
            dotTorchStatus.backgroundTintList = ColorStateList.valueOf(
                getColor(if (on) R.color.accent_torch_on else R.color.text_secondary)
            )
            txtTorchStatus.setText(
                if (on) R.string.status_torch_on else R.string.status_torch_off
            )
            txtTorchStatus.setTextColor(
                getColor(if (on) R.color.accent_torch_on else R.color.text_secondary)
            )
            txtTorchStatus.setTypeface(null, if (on) Typeface.BOLD else Typeface.NORMAL)
            btnToggleTorch.setText(
                if (on) R.string.btn_turn_off_torch else R.string.btn_turn_on_torch
            )
            btnToggleTorch.setBackgroundResource(
                if (on) R.drawable.bg_button_torch_on else R.drawable.bg_button_subtle
            )
            btnToggleTorch.setTextColor(
                getColor(if (on) R.color.accent_dark_text else R.color.text_primary)
            )
            btnToggleTorch.setTypeface(null, if (on) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun renderBrightness() {
        if (!torchController.supportsBrightness) {
            cardBrightness.visibility = View.GONE
            return
        }
        cardBrightness.visibility = View.VISIBLE
        val percent = Prefs.getBrightnessPercent(this)
        seekBrightness.progress = percent
        renderBrightnessLabel(percent)
    }

    private fun renderBrightnessLabel(percent: Int) {
        val level = torchController.percentToStrengthLevel(percent)
        txtBrightnessValue.text = getString(
            R.string.brightness_value_format,
            percent,
            level,
            torchController.maxStrengthLevel
        )
    }

    private fun renderSensitivity() {
        val current = Prefs.getSensitivity(this)
        styleChoice(btnSensLow, current == Sensitivity.LOW)
        styleChoice(btnSensMed, current == Sensitivity.MEDIUM)
        styleChoice(btnSensHigh, current == Sensitivity.HIGH)
        if (!ChopListenerService.isRunning) {
            renderChopMeterIdle(current)
        }
    }

    private fun renderChopMeterIdle(sensitivity: Sensitivity = Prefs.getSensitivity(this)) {
        txtChopMeter.text = getString(
            R.string.chop_meter_idle,
            String.format(Locale.US, "%.1f", sensitivity.thresholdXMs2)
        )
    }

    private fun renderTelemetry(telemetry: ChopDetector.Telemetry) {
        val ratio = ((telemetry.currentAbsXMs2 / telemetry.thresholdXMs2) * 100f)
            .toInt()
            .coerceIn(0, 100)
        progressChopMeter.progress = ratio

        val xStr = String.format(Locale.US, "%.1f", telemetry.recentPeakXMs2)
        val yStr = String.format(Locale.US, "%.1f", telemetry.recentPeakYMs2)
        val zStr = String.format(Locale.US, "%.1f", telemetry.recentPeakZMs2)
        val gzStr = String.format(Locale.US, "%.1f", telemetry.recentPeakGyroZRadS)
        val threshStr = String.format(Locale.US, "%.1f", telemetry.thresholdXMs2)

        val nowElapsed = SystemClock.elapsedRealtime()
        if (telemetry.triggeredNow) {
            lastTriggeredUiElapsedMs = nowElapsed
        }
        val showTriggered = telemetry.triggeredNow ||
            (lastTriggeredUiElapsedMs > 0L &&
                nowElapsed - lastTriggeredUiElapsedMs <= TRIGGERED_UI_HOLD_MS &&
                (telemetry.phase == ChopDetector.Phase.COOLDOWN ||
                    (telemetry.phase == ChopDetector.Phase.IDLE &&
                        telemetry.lastRejectReason == ChopDetector.RejectReason.NONE)))

        val status = when {
            showTriggered -> getString(R.string.chop_meter_triggered)
            telemetry.phase == ChopDetector.Phase.CHOP1_WAIT_BRAKE ->
                getString(R.string.chop_meter_chop1_brake)
            telemetry.phase == ChopDetector.Phase.WAIT_CHOP2 ->
                getString(R.string.chop_meter_wait_chop2)
            telemetry.phase == ChopDetector.Phase.CHOP2_WAIT_BRAKE ->
                getString(R.string.chop_meter_chop2_brake)
            telemetry.lastRejectReason == ChopDetector.RejectReason.WRONG_AXIS_Z ->
                getString(R.string.chop_reject_z)
            telemetry.lastRejectReason == ChopDetector.RejectReason.WRONG_AXIS_Y ->
                getString(R.string.chop_reject_y)
            telemetry.lastRejectReason == ChopDetector.RejectReason.LOW_GYRO_Z ->
                getString(R.string.chop_reject_low_gyro)
            telemetry.lastRejectReason == ChopDetector.RejectReason.WRONG_GYRO_TWIST ->
                getString(R.string.chop_reject_twist)
            telemetry.lastRejectReason == ChopDetector.RejectReason.WRONG_GYRO_PITCH ->
                getString(R.string.chop_reject_pitch)
            else -> getString(R.string.chop_meter_ready, threshStr)
        }

        txtChopMeter.text = getString(
            R.string.chop_meter_detail,
            status,
            xStr,
            yStr,
            zStr,
            gzStr
        )
    }

    private fun renderPowerMode() {
        val mode = Prefs.getPowerMode(this)
        styleChoice(btnPowerSmart, mode == PowerMode.SMART_WAKE)
        styleChoice(btnPowerScreen, mode == PowerMode.SCREEN_ON_ONLY)
        styleChoice(btnPowerAlways, mode == PowerMode.ALWAYS_ON)
        txtPowerDesc.setText(
            when (mode) {
                PowerMode.SMART_WAKE -> if (ChopListenerService.hasSignificantMotionSensor(this)) {
                    R.string.power_desc_smart
                } else {
                    R.string.power_desc_smart_unavailable
                }
                PowerMode.SCREEN_ON_ONLY -> R.string.power_desc_screen_on
                PowerMode.ALWAYS_ON -> R.string.power_desc_always
            }
        )
    }

    private fun renderAutoShutoff() {
        val shutoff = Prefs.getAutoShutoff(this)
        styleChoice(btnShutoffOff, shutoff == AutoShutoff.OFF)
        styleChoice(btnShutoff2m, shutoff == AutoShutoff.TWO_MIN)
        styleChoice(btnShutoff5m, shutoff == AutoShutoff.FIVE_MIN)
        styleChoice(btnShutoff10m, shutoff == AutoShutoff.TEN_MIN)
    }

    private fun renderOptions() {
        rowPocketGuard.visibility =
            if (ChopListenerService.hasProximitySensor(this)) View.VISIBLE else View.GONE

        isRenderingOptions = true
        try {
            switchPocketGuard.isChecked = Prefs.isPocketGuardEnabled(this)
            switchHaptic.isChecked = Prefs.isHapticEnabled(this)
            switchBoot.isChecked = Prefs.isStartOnBoot(this)
        } finally {
            isRenderingOptions = false
        }

        val pm = getSystemService(POWER_SERVICE) as PowerManager
        val exempt = pm.isIgnoringBatteryOptimizations(packageName)
        txtBatteryStatus.setText(
            if (exempt) R.string.battery_exempt_ok else R.string.battery_exempt_hint
        )
        txtBatteryStatus.setTextColor(
            getColor(if (exempt) R.color.status_active else R.color.status_warn)
        )
    }

    private fun renderFooter() {
        txtFooterInfo.text = getString(R.string.footer_offline_format, BuildConfig.VERSION_NAME)
    }

    private fun styleChoice(button: Button, selected: Boolean) {
        button.isSelected = selected
        button.setBackgroundResource(
            if (selected) R.drawable.bg_button_primary else R.drawable.bg_button_subtle
        )
        button.setTextColor(
            getColor(if (selected) R.color.accent_dark_text else R.color.text_primary)
        )
    }
}

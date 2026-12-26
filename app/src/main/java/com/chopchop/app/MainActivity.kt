package com.chopchop.app

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.chopchop.app.data.AutoShutoff
import com.chopchop.app.data.PowerMode
import com.chopchop.app.data.Prefs
import com.chopchop.app.service.ChopListenerService
import com.chopchop.app.torch.TorchController
import com.chopchop.app.ui.BottomHairlineView
import com.chopchop.app.ui.PillSliderView
import com.chopchop.app.ui.TabPagerLayout
import com.chopchop.app.ui.TorchBeamSliderView
import com.chopchop.app.ui.TorchPowerButton
import com.chopchop.app.util.HapticHelper
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private companion object {
        const val STATE_SHOWING_SETTINGS = "showing_settings"
    }

    private lateinit var tabPager: TabPagerLayout
    private lateinit var bottomHairline: BottomHairlineView
    private lateinit var btnTabControl: Button
    private lateinit var btnTabSettings: Button

    private lateinit var btnBatteryBanner: TextView
    private lateinit var torchBeamSlider: TorchBeamSliderView
    private lateinit var btnTorchPower: TorchPowerButton
    private lateinit var txtNoTorch: TextView
    private lateinit var pillChopToggle: View
    private lateinit var switchChopListener: Switch
    private lateinit var pillShutoffCycle: View
    private lateinit var txtQuickShutoffValue: TextView

    private lateinit var txtSensitivityValue: TextView
    private lateinit var sliderSensitivity: PillSliderView
    private lateinit var btnShutoffMinus: Button
    private lateinit var btnShutoffPlus: Button
    private lateinit var txtAutoShutoffValue: TextView

    private lateinit var btnPowerSmart: Button
    private lateinit var btnPowerScreen: Button
    private lateinit var btnPowerAlways: Button
    private lateinit var txtPowerDesc: TextView

    private lateinit var rowPocketGuard: View
    private lateinit var rowHaptic: View
    private lateinit var rowBoot: View
    private lateinit var switchPocketGuard: Switch
    private lateinit var switchHaptic: Switch
    private lateinit var switchBoot: Switch
    private lateinit var txtBatteryStatus: TextView
    private lateinit var txtVersion: TextView

    private lateinit var torchController: TorchController
    private var showingSettings = false
    private var hasRenderedInitialTabs = false
    private var isRenderingControls = false
    private var hasRenderedInitialControl = false
    private var lastAppliedStrengthLevel = -1
    private var pendingServiceState: Boolean? = null
    private var backCallback: Any? = null
    private var backCallbackRegistered = false
    private var tabActiveColor = 0
    private var tabInactiveColor = 0

    private val torchStateListener: (Boolean) -> Unit = {
        runOnUiThread { if (!isDestroyed) renderControlState() }
    }

    private val serviceStateListener: () -> Unit = {
        runOnUiThread {
            if (!isDestroyed) {
                val failedAsyncStart = pendingServiceState == true && !ChopListenerService.isRunning
                pendingServiceState = null
                if (failedAsyncStart) {
                    Toast.makeText(this, R.string.service_start_failed, Toast.LENGTH_SHORT).show()
                }
                renderControlState()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        setupEdgeToEdgeInsets()

        torchController = TorchController.getInstance(this)
        tabActiveColor = getColor(R.color.text_active_warm)
        tabInactiveColor = getColor(R.color.text_tab_inactive)
        showingSettings = savedInstanceState?.getBoolean(STATE_SHOWING_SETTINGS, false) == true

        bindViews()
        setupListeners()

        if (Prefs.consumeFirstLaunch(this) ||
            (Prefs.isServiceEnabled(this) && !ChopListenerService.isRunning)
        ) {
            startListenerOrNotify(renderImmediately = false)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_SHOWING_SETTINGS, showingSettings)
    }

    override fun onStart() {
        super.onStart()
        torchController.addListener(torchStateListener)
        ChopListenerService.addStateListener(serviceStateListener)
        renderAll()
    }

    override fun onResume() {
        super.onResume()
        renderBatteryStatus()
    }

    override fun onStop() {
        pendingServiceState = null
        ChopListenerService.removeStateListener(serviceStateListener)
        torchController.removeListener(torchStateListener)
        super.onStop()
    }

    override fun onDestroy() {
        unregisterSettingsBackCallback()
        super.onDestroy()
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        if (showingSettings) {
            showingSettings = false
            renderTabs()
            return
        }
        super.onBackPressed()
    }

    private fun syncSettingsBackCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (showingSettings) {
            if (!backCallbackRegistered) {
                val callback = (backCallback as? OnBackInvokedCallback) ?: OnBackInvokedCallback {
                    showingSettings = false
                    renderTabs()
                }.also { backCallback = it }
                onBackInvokedDispatcher.registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    callback
                )
                backCallbackRegistered = true
            }
        } else {
            unregisterSettingsBackCallback()
        }
    }

    private fun unregisterSettingsBackCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val callback = backCallback as? OnBackInvokedCallback ?: return
        if (backCallbackRegistered) {
            onBackInvokedDispatcher.unregisterOnBackInvokedCallback(callback)
            backCallbackRegistered = false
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
        tabPager = findViewById(R.id.tabPager)
        bottomHairline = findViewById(R.id.bottomHairline)
        btnTabControl = findViewById(R.id.btnTabControl)
        btnTabSettings = findViewById(R.id.btnTabSettings)

        btnBatteryBanner = findViewById(R.id.btnBatteryBanner)
        torchBeamSlider = findViewById(R.id.torchBeamSlider)
        btnTorchPower = findViewById(R.id.btnTorchPower)
        txtNoTorch = findViewById(R.id.txtNoTorch)
        pillChopToggle = findViewById(R.id.pillChopToggle)
        switchChopListener = findViewById(R.id.switchChopListener)
        pillShutoffCycle = findViewById(R.id.pillShutoffCycle)
        txtQuickShutoffValue = findViewById(R.id.txtQuickShutoffValue)

        txtSensitivityValue = findViewById(R.id.txtSensitivityValue)
        sliderSensitivity = findViewById(R.id.sliderSensitivity)
        btnShutoffMinus = findViewById(R.id.btnShutoffMinus)
        btnShutoffPlus = findViewById(R.id.btnShutoffPlus)
        txtAutoShutoffValue = findViewById(R.id.txtAutoShutoffValue)

        btnPowerSmart = findViewById(R.id.btnPowerSmart)
        btnPowerScreen = findViewById(R.id.btnPowerScreen)
        btnPowerAlways = findViewById(R.id.btnPowerAlways)
        txtPowerDesc = findViewById(R.id.txtPowerDesc)

        rowPocketGuard = findViewById(R.id.rowPocketGuard)
        rowHaptic = findViewById(R.id.rowHaptic)
        rowBoot = findViewById(R.id.rowBoot)
        switchPocketGuard = findViewById(R.id.switchPocketGuard)
        switchHaptic = findViewById(R.id.switchHaptic)
        switchBoot = findViewById(R.id.switchBoot)
        txtBatteryStatus = findViewById(R.id.txtBatteryStatus)
        txtVersion = findViewById(R.id.txtVersion)
    }

    private fun setupListeners() {
        tabPager.onScrollProgressChanged = { progress ->
            bottomHairline.setTabProgress(progress)
            renderBottomTabProgress(progress)
        }
        tabPager.onPageSelected = { page ->
            showingSettings = page == 1
            syncSettingsBackCallback()
        }

        btnTabControl.setOnClickListener {
            showingSettings = false
            renderTabs()
        }
        btnTabSettings.setOnClickListener {
            showingSettings = true
            renderTabs()
        }

        btnTorchPower.onToggleListener = { toggleTorchWithFeedback() }

        torchBeamSlider.listener = object : TorchBeamSliderView.Listener {
            override fun onBrightnessChanged(percent: Int) {
                if (torchController.isTorchOn) {
                    val level = torchController.percentToStrengthLevel(percent)
                    if (level != lastAppliedStrengthLevel &&
                        torchController.applyLiveBrightness(percent)
                    ) {
                        lastAppliedStrengthLevel = level
                    }
                }
            }

            override fun onBrightnessFinished(percent: Int) {
                Prefs.setBrightnessPercent(this@MainActivity, percent)
                if (torchController.isTorchOn) {
                    val level = torchController.percentToStrengthLevel(percent)
                    if (level != lastAppliedStrengthLevel &&
                        torchController.applyLiveBrightness(percent)
                    ) {
                        lastAppliedStrengthLevel = level
                    }
                }
                torchController.requestTileUpdate()
            }
        }

        configureToggleRowAccessibility(pillChopToggle, switchChopListener)
        pillChopToggle.setOnClickListener { switchChopListener.toggle() }
        switchChopListener.setOnCheckedChangeListener { _, checked ->
            if (isRenderingControls) return@setOnCheckedChangeListener
            if (checked) {
                startListenerOrNotify(renderImmediately = true)
            } else {
                pendingServiceState = false
                ChopListenerService.stop(this)
            }
        }

        pillShutoffCycle.setOnClickListener {
            val entries = AutoShutoff.entries
            val nextIndex = (Prefs.getAutoShutoff(this).ordinal + 1) % entries.size
            applyAutoShutoff(entries[nextIndex])
        }

        sliderSensitivity.minValue = 0
        sliderSensitivity.maxValue = 100
        sliderSensitivity.listener = object : PillSliderView.Listener {
            override fun onChanged(value: Int, fromUser: Boolean) {
                renderSensitivityLabel(value)
            }

            override fun onDragFinished(value: Int) {
                Prefs.setSensitivityPercent(this@MainActivity, value)
                ChopListenerService.refreshConfig(this@MainActivity)
            }
        }

        btnShutoffMinus.setOnClickListener { stepAutoShutoff(-1) }
        btnShutoffPlus.setOnClickListener { stepAutoShutoff(1) }

        btnPowerSmart.setOnClickListener { selectPowerMode(PowerMode.SMART_WAKE) }
        btnPowerScreen.setOnClickListener { selectPowerMode(PowerMode.SCREEN_ON_ONLY) }
        btnPowerAlways.setOnClickListener { selectPowerMode(PowerMode.ALWAYS_ON) }

        configureToggleRowAccessibility(rowPocketGuard, switchPocketGuard)
        configureToggleRowAccessibility(rowHaptic, switchHaptic)
        configureToggleRowAccessibility(rowBoot, switchBoot)
        rowPocketGuard.setOnClickListener { switchPocketGuard.toggle() }
        rowHaptic.setOnClickListener { switchHaptic.toggle() }
        rowBoot.setOnClickListener { switchBoot.toggle() }

        switchPocketGuard.setOnCheckedChangeListener { _, checked ->
            if (isRenderingControls) return@setOnCheckedChangeListener
            Prefs.setPocketGuardEnabled(this, checked)
            ChopListenerService.refreshConfig(this)
        }
        switchHaptic.setOnCheckedChangeListener { _, checked ->
            if (isRenderingControls) return@setOnCheckedChangeListener
            Prefs.setHapticEnabled(this, checked)
        }
        switchBoot.setOnCheckedChangeListener { _, checked ->
            if (isRenderingControls) return@setOnCheckedChangeListener
            Prefs.setStartOnBoot(this, checked)
        }

        val openBatterySettings: (View) -> Unit = {
            val appDetails = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", packageName, null)
            )
            val batteryFallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            openSettingsSafely(appDetails, batteryFallback)
        }
        btnBatteryBanner.setOnClickListener(openBatterySettings)
        txtBatteryStatus.setOnClickListener(openBatterySettings)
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

    private fun toggleTorchWithFeedback() {
        if (torchController.toggleTorch()) {
            HapticHelper.vibrateToggle(this, torchController.isTorchOn)
        } else {
            Toast.makeText(this, R.string.torch_toggle_failed, Toast.LENGTH_SHORT).show()
            renderControlState()
        }
    }

    private fun startListenerOrNotify(renderImmediately: Boolean) {
        if (ChopListenerService.start(this)) {
            pendingServiceState = true
        } else {
            pendingServiceState = null
            Toast.makeText(this, R.string.service_start_failed, Toast.LENGTH_SHORT).show()
        }
        if (renderImmediately) {
            renderControlState()
        }
    }

    private fun stepAutoShutoff(delta: Int) {
        val currentIdx = Prefs.getAutoShutoff(this).ordinal
        val next = AutoShutoff.fromSliderIndex(currentIdx + delta)
        applyAutoShutoff(next)
    }

    private fun applyAutoShutoff(shutoff: AutoShutoff) {
        Prefs.setAutoShutoff(this, shutoff)
        torchController.rescheduleAutoShutoff()
        ChopListenerService.refreshConfig(this)
        renderAutoShutoff()
    }

    private fun selectPowerMode(mode: PowerMode) {
        Prefs.setPowerMode(this, mode)
        ChopListenerService.refreshConfig(this)
        renderPowerMode()
    }

    private fun renderAll() {
        renderTabs()
        renderControlState()
        renderSensitivity()
        renderAutoShutoff()
        renderPowerMode()
        renderOptions()
        renderVersion()
    }

    private fun renderTabs() {
        val animate = hasRenderedInitialTabs
        hasRenderedInitialTabs = true
        val targetPage = if (showingSettings) 1 else 0
        tabPager.setCurrentPage(targetPage, animate = animate)
        if (!animate) {
            val progress = targetPage.toFloat()
            bottomHairline.setTabProgress(progress)
            renderBottomTabProgress(progress)
        }
        syncSettingsBackCallback()
    }

    private fun renderBottomTabProgress(progress: Float) {
        val p = progress.coerceIn(0f, 1f)
        val controlSelected = p < 0.5f
        val settingsSelected = !controlSelected
        if (btnTabControl.isSelected != controlSelected) {
            btnTabControl.isSelected = controlSelected
            btnTabControl.setTypeface(null, if (controlSelected) Typeface.BOLD else Typeface.NORMAL)
        }
        if (btnTabSettings.isSelected != settingsSelected) {
            btnTabSettings.isSelected = settingsSelected
            btnTabSettings.setTypeface(null, if (settingsSelected) Typeface.BOLD else Typeface.NORMAL)
        }
        btnTabControl.setTextColor(blendColor(tabActiveColor, tabInactiveColor, p))
        btnTabSettings.setTextColor(blendColor(tabInactiveColor, tabActiveColor, p))
    }

    private fun blendColor(from: Int, to: Int, ratio: Float): Int {
        val t = ratio.coerceIn(0f, 1f)
        val a = (Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * t).roundToInt()
        val r = (Color.red(from) + (Color.red(to) - Color.red(from)) * t).roundToInt()
        val g = (Color.green(from) + (Color.green(to) - Color.green(from)) * t).roundToInt()
        val b = (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t).roundToInt()
        return Color.argb(a, r, g, b)
    }

    private fun renderControlState() {
        val hasTorch = torchController.hasTorch()
        val torchOn = hasTorch && torchController.isTorchOn
        val percent = Prefs.getBrightnessPercent(this)
        val animate = hasRenderedInitialControl
        hasRenderedInitialControl = true
        lastAppliedStrengthLevel = torchController.percentToStrengthLevel(percent)

        torchBeamSlider.hasTorchHardware = hasTorch
        torchBeamSlider.supportsBrightness = torchController.supportsBrightness
        torchBeamSlider.brightnessPercent = percent
        if (animate) {
            torchBeamSlider.isTorchOn = torchOn
        } else {
            torchBeamSlider.setTorchOnImmediate(torchOn)
        }

        btnTorchPower.isEnabled = hasTorch
        btnTorchPower.alpha = if (hasTorch) 1.0f else 0.4f
        btnTorchPower.setTorchOn(torchOn, animate = animate)
        txtNoTorch.visibility = if (hasTorch) View.GONE else View.VISIBLE

        isRenderingControls = true
        try {
            switchChopListener.isChecked = pendingServiceState ?: ChopListenerService.isRunning
        } finally {
            isRenderingControls = false
        }
    }

    private fun renderSensitivity() {
        val percent = Prefs.getSensitivityPercent(this)
        sliderSensitivity.progress = percent
        renderSensitivityLabel(percent)
    }

    private fun renderSensitivityLabel(percent: Int) {
        txtSensitivityValue.text = getString(R.string.percent_format, percent)
    }

    private fun renderAutoShutoff() {
        val shutoff = Prefs.getAutoShutoff(this)
        val label = if (shutoff == AutoShutoff.OFF) {
            getString(R.string.shutoff_off)
        } else {
            getString(R.string.shutoff_minutes_format, shutoff.minutes)
        }
        txtQuickShutoffValue.text = label
        txtAutoShutoffValue.text = label
        btnShutoffMinus.isEnabled = shutoff.ordinal > 0
        btnShutoffMinus.alpha = if (btnShutoffMinus.isEnabled) 1f else 0.38f
        btnShutoffPlus.isEnabled = shutoff.ordinal < AutoShutoff.entries.lastIndex
        btnShutoffPlus.alpha = if (btnShutoffPlus.isEnabled) 1f else 0.38f
    }

    private fun renderPowerMode() {
        val mode = Prefs.getPowerMode(this)
        styleSegmentedButton(btnPowerSmart, mode == PowerMode.SMART_WAKE)
        styleSegmentedButton(btnPowerScreen, mode == PowerMode.SCREEN_ON_ONLY)
        styleSegmentedButton(btnPowerAlways, mode == PowerMode.ALWAYS_ON)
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

    private fun renderOptions() {
        rowPocketGuard.visibility =
            if (ChopListenerService.hasProximitySensor(this)) View.VISIBLE else View.GONE

        isRenderingControls = true
        try {
            switchPocketGuard.isChecked = Prefs.isPocketGuardEnabled(this)
            switchHaptic.isChecked = Prefs.isHapticEnabled(this)
            switchBoot.isChecked = Prefs.isStartOnBoot(this)
        } finally {
            isRenderingControls = false
        }

        renderBatteryStatus()
    }

    private fun renderBatteryStatus() {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        val exempt = pm.isIgnoringBatteryOptimizations(packageName)
        btnBatteryBanner.visibility = if (exempt) View.GONE else View.VISIBLE
        txtBatteryStatus.setText(
            if (exempt) R.string.battery_exempt_ok else R.string.battery_exempt_hint
        )
        txtBatteryStatus.setTextColor(
            getColor(if (exempt) R.color.status_active else R.color.status_warn)
        )
    }

    private fun renderVersion() {
        txtVersion.text = getString(R.string.version_format, BuildConfig.VERSION_NAME)
    }

    private fun configureToggleRowAccessibility(row: View, switch: Switch) {
        row.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Switch::class.java.name
                info.isCheckable = true
                info.isChecked = switch.isChecked
            }
        }
    }

    private fun styleSegmentedButton(button: Button, selected: Boolean) {
        button.isSelected = selected
        button.setBackgroundResource(
            if (selected) R.drawable.bg_button_primary else R.drawable.bg_row_ripple
        )
        button.setTextColor(
            getColor(if (selected) R.color.accent_dark_text else R.color.text_secondary)
        )
        button.setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
    }
}

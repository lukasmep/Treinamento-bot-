package com.treinabot.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.Switch
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class TreinaAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: TreinaAccessibilityService? = null

        fun showHudIfConnected(): Boolean {
            val svc = instance ?: return false
            svc.handler.post {
                if (Settings.canDrawOverlays(svc)) {
                    svc.showFloatingHud()
                }
            }
            return true
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var hudView: View? = null
    private var hudParams: WindowManager.LayoutParams? = null

    // HUD Views
    private var tvStatus: TextView? = null
    private var tvGabarito: TextView? = null
    private var btnToggle: Button? = null
    private var btnMode: Button? = null
    private var etPassword: EditText? = null
    private var btnTogglePassEye: TextView? = null
    private var btnSavePass: Button? = null
    private var isPasswordVisible = false
    private var swSpeed: Switch? = null
    private var tvTitle: TextView? = null
    private var btnResetRef: Button? = null
    private var btnRowRef: LinearLayout? = null
    private var passRowRef: LinearLayout? = null
    private var contentContainer: LinearLayout? = null
    private var btnMinimize: TextView? = null
    private var isMinimized = false
    private var hudScale = 1.0f // 0.8f to 1.5f
    private var isTurboSpeed = true

    // Bot State
    @Volatile
    private var isRunning = false
    private var runAllMode = true // true = Todos pendentes (padrão), false = 1 Teste
    private var isBusy = false

    // Quiz Solving State
    private var totalQuestions = 0
    private var currentTrialOption = 0 // 0=A, 1=B, 2=C, 3=D
    private var maxOptionsObserved = 4
    private val gabarito = mutableMapOf<Int, Int>() // questionIndex(0-based) -> optionIndex(0-based)
    private var lastAnsweredQuestion = -1
        questionRetryCount = 0
    private var questionRetryCount = 0
    private var lastResultProcessedKey = ""
    private var nextAllowedActionTime = 0L
    private var activeCardKey = ""
    private var consecutiveScrolls = 0
    private var isVerifyingPass = false
    private var verifyUpSwipesRemaining = 0
    private var savedSignPassword = ""
    private var passwordFilledTime = 0L

    private val PASS_PREFS = "treinabot_sign_prefs"
    private val PASS_KEY = "sign_password"
    private val SCALE_KEY = "hud_scale"
    private val SPEED_KEY = "turbo_speed"

    // Dynamic timing based on speed switch (Normal vs Turbo)
    private fun loopDelayMs(): Long = if (isTurboSpeed) 120L else 380L
    private fun tapDurationMs(): Long = if (isTurboSpeed) 25L else 50L
    private fun optionToNextDelayMs(): Long = if (isTurboSpeed) 95L else 260L
    private fun questionCooldownMs(): Long = if (isTurboSpeed) 240L else 480L

    private val loopRunnable = object : Runnable {
        override fun run() {
            if (isRunning && !isBusy) {
                try {
                    processCurrentScreen()
                } catch (e: Exception) {
                    updateHudStatus("Erro: ${e.message?.take(35)}")
                }
            }
            if (isRunning) {
                handler.postDelayed(this, loopDelayMs())
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        val prefs = getSharedPreferences(PASS_PREFS, Context.MODE_PRIVATE)
        savedSignPassword = prefs.getString(PASS_KEY, "") ?: ""
        hudScale = prefs.getFloat(SCALE_KEY, 1.0f).coerceIn(0.8f, 1.5f)
        isTurboSpeed = prefs.getBoolean(SPEED_KEY, true)
        if (Settings.canDrawOverlays(this)) {
            showFloatingHud()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // State machine runs on fast controlled polling loop for stability
    }

    override fun onInterrupt() {
        stopBot("Interrompido")
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
        stopBot("Serviço encerrado")
        removeFloatingHud()
    }

    // ==================== FLOATING HUD ====================

    private fun showFloatingHud() {
        if (hudView != null) return
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EB09090B"))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.parseColor("#3F3F46"))
            }
        }

        // Top Bar (Draggable)
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        tvTitle = TextView(this).apply {
            text = "100Treinamento"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#FAFAFA"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val btnZoomOut = TextView(this).apply {
            text = " A- "
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#A1A1AA"))
            setPadding(dp(4), dp(2), dp(4), dp(2))
            setOnClickListener {
                hudScale = (hudScale - 0.12f).coerceIn(0.8f, 1.5f)
                applyHudScale()
            }
        }

        val btnZoomIn = TextView(this).apply {
            text = " A+ "
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#FAFAFA"))
            setPadding(dp(4), dp(2), dp(4), dp(2))
            setOnClickListener {
                hudScale = (hudScale + 0.12f).coerceIn(0.8f, 1.5f)
                applyHudScale()
            }
        }

        btnMinimize = TextView(this).apply {
            text = " ▬ "
            textSize = 13f
            setTextColor(Color.WHITE)
            setPadding(dp(4), dp(2), dp(4), dp(2))
            setOnClickListener {
                isMinimized = !isMinimized
                contentContainer?.visibility = if (isMinimized) View.GONE else View.VISIBLE
                text = if (isMinimized) " ✚ " else " ▬ "
            }
        }

        val btnClose = TextView(this).apply {
            text = " ✕ "
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#F87171"))
            setPadding(dp(4), dp(2), dp(2), dp(2))
            setOnClickListener {
                stopBot("HUD fechado")
                removeFloatingHud()
                Toast.makeText(
                    this@TreinaAccessibilityService,
                    "HUD fechado. Abra o 100Treinamento para reabrir.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        topBar.addView(tvTitle)
        topBar.addView(btnZoomOut)
        topBar.addView(btnZoomIn)
        topBar.addView(btnMinimize)
        topBar.addView(btnClose)

        // Content container
        contentContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, 0)
        }

        tvStatus = TextView(this).apply {
            text = "Pronto (Turbo)"
            textSize = 11f
            setTextColor(Color.parseColor("#D4D4D8"))
        }

        tvGabarito = TextView(this).apply {
            text = "Gabarito: -"
            textSize = 11f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(Color.parseColor("#A1A1AA"))
            setPadding(0, dp(2), 0, dp(6))
        }

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        btnToggle = Button(this).apply {
            text = "▶ Iniciar"
            isAllCaps = false
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#09090B"))
            setPadding(dp(8), 0, dp(8), 0)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E4E4E7"))
                cornerRadius = dp(8).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply {
                rightMargin = dp(4)
            }
            setOnClickListener {
                if (isRunning) {
                    stopBot("Pausado")
                } else {
                    startBot()
                }
            }
        }

        val btnReset = Button(this).apply {
            text = "↺ Reset"
            isAllCaps = false
            textSize = 11f
            setTextColor(Color.WHITE)
            setPadding(dp(6), 0, dp(6), 0)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#27272A"))
                cornerRadius = dp(8).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(dp(68), dp(34))
            setOnClickListener {
                resetQuizMemory()
                activeCardKey = ""
                updateHudStatus("Memória limpa")
            }
        }

        btnRow.addView(btnToggle)
        btnRow.addView(btnReset)
        btnRowRef = btnRow
        btnResetRef = btnReset

        btnMode = Button(this).apply {
            text = "Modo: Todos Pendentes"
            isAllCaps = false
            textSize = 11f
            setTextColor(Color.parseColor("#D4D4D8"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#18181B"))
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), Color.parseColor("#3F3F46"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(30)
            ).apply {
                topMargin = dp(6)
            }
            setOnClickListener {
                runAllMode = !runAllMode
                text = if (runAllMode) "Modo: Todos Pendentes" else "Modo: 1 Teste"
            }
        }

        // Password row (Senha) for auto-signing
        val passRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(32)
            ).apply {
                topMargin = dp(6)
            }
        }

        etPassword = EditText(this).apply {
            hint = "Senha (assinar)"
            setText(savedSignPassword)
            textSize = 11f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#71717A"))
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setPadding(dp(8), dp(2), dp(8), dp(2))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#09090B"))
                cornerRadius = dp(6).toFloat()
                setStroke(dp(1), Color.parseColor("#3F3F46"))
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f).apply {
                rightMargin = dp(4)
            }
            setOnTouchListener { v, event ->
                if (event.action == MotionEvent.ACTION_DOWN) {
                    setHudFocusable(true)
                    v.requestFocus()
                    val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                    imm.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT)
                }
                false
            }
        }

        isPasswordVisible = false
        btnTogglePassEye = TextView(this).apply {
            text = "👁"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#A1A1AA"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#18181B"))
                cornerRadius = dp(6).toFloat()
                setStroke(dp(1), Color.parseColor("#3F3F46"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32)).apply {
                rightMargin = dp(4)
            }
            setOnClickListener {
                isPasswordVisible = !isPasswordVisible
                etPassword?.let { et ->
                    val sel = et.selectionEnd.coerceAtLeast(0)
                    et.inputType = if (isPasswordVisible) {
                        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    } else {
                        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                    }
                    et.setSelection(sel.coerceAtMost(et.text?.length ?: 0))
                }
                text = if (isPasswordVisible) "🙈" else "👁"
                setTextColor(
                    Color.parseColor(if (isPasswordVisible) "#FAFAFA" else "#A1A1AA")
                )
                (background as? GradientDrawable)?.setColor(
                    Color.parseColor(if (isPasswordVisible) "#27272A" else "#18181B")
                )
            }
        }

        btnSavePass = Button(this).apply {
            text = "OK"
            isAllCaps = false
            textSize = 10f
            setTextColor(Color.WHITE)
            setPadding(dp(4), 0, dp(4), 0)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#27272A"))
                cornerRadius = dp(6).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(32))
            setOnClickListener {
                savePasswordFromHud()
                updateHudStatus(
                    if (savedSignPassword.isNotEmpty()) "Senha salva ✓" else "Auto-assinar OFF"
                )
            }
        }

        passRow.addView(etPassword)
        passRow.addView(btnTogglePassEye)
        passRow.addView(btnSavePass)
        passRowRef = passRow

        // Speed selector Switch (Normal vs Turbo)
        swSpeed = Switch(this).apply {
            text = if (isTurboSpeed) "Vel: Turbo ⚡" else "Vel: Normal"
            isChecked = isTurboSpeed
            textSize = 11f
            setTextColor(Color.parseColor("#D4D4D8"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6)
            }
            setOnCheckedChangeListener { _, checked ->
                isTurboSpeed = checked
                text = if (checked) "Vel: Turbo ⚡" else "Vel: Normal"
                getSharedPreferences(PASS_PREFS, Context.MODE_PRIVATE).edit()
                    .putBoolean(SPEED_KEY, checked)
                    .apply()
            }
        }

        contentContainer?.addView(tvStatus)
        contentContainer?.addView(tvGabarito)
        contentContainer?.addView(btnRow)
        contentContainer?.addView(btnMode)
        contentContainer?.addView(swSpeed)
        contentContainer?.addView(passRow)

        root.addView(topBar)
        root.addView(contentContainer)

        val params = WindowManager.LayoutParams(
            dp(200),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(90)
        }

        // Dragging support on topBar
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        topBar.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - initialTouchX).toInt()
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    windowManager?.updateViewLayout(root, params)
                    true
                }
                else -> false
            }
        }

        hudView = root
        hudParams = params
        windowManager?.addView(root, params)
        applyHudScale()
    }

    private fun applyHudScale() {
        val s = hudScale.coerceIn(0.8f, 1.5f)
        getSharedPreferences(PASS_PREFS, Context.MODE_PRIVATE).edit()
            .putFloat(SCALE_KEY, s)
            .apply()

        tvTitle?.textSize = 13f * s
        tvStatus?.textSize = 11f * s
        tvGabarito?.textSize = 11f * s
        btnToggle?.textSize = 11f * s
        btnResetRef?.textSize = 11f * s
        btnMode?.textSize = 11f * s
        swSpeed?.textSize = 11f * s
        etPassword?.textSize = 11f * s
        btnTogglePassEye?.textSize = 12f * s
        btnSavePass?.textSize = 10f * s

        val btnH = dp((34 * s).toInt())
        (btnToggle?.layoutParams as? LinearLayout.LayoutParams)?.height = btnH
        (btnResetRef?.layoutParams as? LinearLayout.LayoutParams)?.apply {
            height = btnH
            width = dp((68 * s).toInt())
        }
        (btnMode?.layoutParams as? LinearLayout.LayoutParams)?.height = dp((30 * s).toInt())
        (passRowRef?.layoutParams as? LinearLayout.LayoutParams)?.height = dp((32 * s).toInt())
        (etPassword?.layoutParams as? LinearLayout.LayoutParams)?.height = dp((32 * s).toInt())
        (btnTogglePassEye?.layoutParams as? LinearLayout.LayoutParams)?.apply {
            height = dp((32 * s).toInt())
            width = dp((32 * s).toInt())
        }
        (btnSavePass?.layoutParams as? LinearLayout.LayoutParams)?.apply {
            height = dp((32 * s).toInt())
            width = dp((44 * s).toInt())
        }

        val params = hudParams ?: return
        val root = hudView ?: return
        params.width = dp((244 * s).toInt())
        try {
            windowManager?.updateViewLayout(root, params)
        } catch (_: Exception) {
        }
    }

    private fun setHudFocusable(focusable: Boolean) {
        val params = hudParams ?: return
        val root = hudView ?: return
        val baseFlags = params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        val newFlags = if (focusable) {
            baseFlags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        } else {
            baseFlags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        if (params.flags != newFlags) {
            params.flags = newFlags
            try {
                windowManager?.updateViewLayout(root, params)
            } catch (_: Exception) {
            }
        }
    }

    private fun savePasswordFromHud() {
        val typed = etPassword?.text?.toString() ?: ""
        savedSignPassword = typed
        getSharedPreferences(PASS_PREFS, Context.MODE_PRIVATE).edit()
            .putString(PASS_KEY, typed)
            .apply()
        etPassword?.clearFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        etPassword?.windowToken?.let { imm.hideSoftInputFromWindow(it, 0) }
        setHudFocusable(false)
    }

    private fun removeFloatingHud() {
        hudView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {
            }
        }
        hudView = null
        isMinimized = false
    }

    private fun startBot() {
        savePasswordFromHud()
        val key = LicenseManager.getSavedKey(this)
        if (key.isEmpty()) {
            updateHudStatus("🔒 Ative sua chave no app")
            return
        }
        updateHudStatus("Validando licença...")
        LicenseManager.validateLicenseAsync(this, key) { result ->
            handler.post {
                if (!result.valid) {
                    stopBot("🔒 ${result.message.take(26)}")
                    return@post
                }
                isRunning = true
                isBusy = false
                lastAnsweredQuestion = -1
        questionRetryCount = 0
                lastResultProcessedKey = ""
                consecutiveScrolls = 0
                isVerifyingPass = false
                verifyUpSwipesRemaining = 0
                nextAllowedActionTime = 0L
                btnToggle?.text = "⏸ Pausar"
                btnToggle?.setTextColor(Color.parseColor("#FAFAFA"))
                (btnToggle?.background as? GradientDrawable)?.setColor(Color.parseColor("#3F3F46"))
                updateHudStatus("Turbo (Rodada ${optionLetter(currentTrialOption)})")
                handler.removeCallbacks(loopRunnable)
                handler.post(loopRunnable)
            }
        }
    }

    private fun stopBot(reason: String) {
        isRunning = false
        isBusy = false
        handler.removeCallbacks(loopRunnable)
        handler.post {
            btnToggle?.text = "▶ Iniciar"
            btnToggle?.setTextColor(Color.parseColor("#09090B"))
            (btnToggle?.background as? GradientDrawable)?.setColor(Color.parseColor("#E4E4E7"))
            updateHudStatus(reason)
        }
    }

    private fun resetQuizMemory() {
        totalQuestions = 0
        currentTrialOption = 0
        gabarito.clear()
        lastAnsweredQuestion = -1
        questionRetryCount = 0
        lastResultProcessedKey = ""
        updateGabaritoDisplay()
    }

    private fun updateHudStatus(msg: String) {
        handler.post {
            tvStatus?.text = msg
        }
    }

    private fun updateGabaritoDisplay() {
        handler.post {
            if (totalQuestions <= 0) {
                tvGabarito?.text = "Gabarito: -"
            } else {
                val summary = (0 until totalQuestions).joinToString(" ") { idx ->
                    val ans = gabarito[idx]
                    "${idx + 1}:${if (ans != null) optionLetter(ans) else "?"}"
                }
                tvGabarito?.text = "Gab: $summary"
            }
        }
    }

    private fun optionLetter(index: Int): String = when (index) {
        0 -> "A"
        1 -> "B"
        2 -> "C"
        3 -> "D"
        4 -> "E"
        else -> "${index + 1}"
    }

    private fun cooldown(ms: Long) {
        nextAllowedActionTime = System.currentTimeMillis() + ms
    }

    // ==================== CORE STATE MACHINE ====================

    private fun processCurrentScreen() {
        val root = rootInActiveWindow ?: return
        if (System.currentTimeMillis() < nextAllowedActionTime) return

        val allNodes = collectAllNodes(root)
        val allTexts = allNodes.mapNotNull { it.text?.toString()?.trim() }.filter { it.isNotEmpty() }

        // 1. Check for Loading Popup ("CARREGANDO...")
        if (allTexts.any { it.equals("CARREGANDO...", ignoreCase = true) || it.contains("CARREGANDO", ignoreCase = true) }) {
            updateHudStatus("Carregando...")
            return
        }

        // 1B. Check for SUCESSO popup ("TREINAMENTO ASSINADO COM SUCESSO.")
        val hasSucesso = allTexts.any {
            it.contains("ASSINADO COM SUCESSO", ignoreCase = true) ||
                it.equals("SUCESSO", ignoreCase = true)
        }
        val okBtn = findButtonByText(allNodes, "OK")
        if (hasSucesso && okBtn != null) {
            passwordFilledTime = 0L
            updateHudStatus("Assinado! Confirmando OK...")
            cooldown(350L)
            tapNode(okBtn)
            return
        }

        // 1C. Check for wrong password error popup
        if (allTexts.any {
                it.contains("SENHA INCORRETA", ignoreCase = true) ||
                    it.contains("SENHA INVÁLIDA", ignoreCase = true) ||
                    it.contains("SENHA INVALIDA", ignoreCase = true)
            }) {
            stopBot("Senha incorreta! ❌")
            return
        }

        // 1D. Check for CONFIRMAR SENHA modal
        val isConfirmPasswordModal = allTexts.any { it.equals("CONFIRMAR SENHA", ignoreCase = true) } ||
            (allTexts.any { it.equals("SUA SENHA", ignoreCase = true) } && findButtonByText(allNodes, "CONFIRMAR") != null)
        if (isConfirmPasswordModal) {
            handleConfirmPasswordModal(allNodes)
            return
        }

        val hasFinalizar = findButtonByText(allNodes, "FINALIZAR") != null
        val hasAvaliar = findButtonByText(allNodes, "AVALIAR") != null

        // 2. Check for RESULTADO screen (must have FINALIZAR and NOT AVALIAR)
        val isResultScreen = hasFinalizar && !hasAvaliar && (
            allTexts.any { it.equals("RESULTADO DO TESTE", ignoreCase = true) } ||
                allTexts.any { it.startsWith("RESPOSTA:", ignoreCase = true) }
            )

        if (isResultScreen) {
            handleResultScreen(allNodes)
            return
        }

        // 3. Check for QUESTION screen (has "QUESTÃO X" + "X/Y" + CONTINUAR or FINALIZAR)
        val progressMatch = allTexts.firstNotNullOfOrNull { Regex("^(\\d+)\\s*/\\s*(\\d+)$").find(it) }
        val hasQuestaoHeader = allTexts.any { Regex("^QUEST[ÃA]O\\s+\\d+$", RegexOption.IGNORE_CASE).matches(it) }
        val actionBtn = findButtonByText(allNodes, "CONTINUAR") ?: findButtonByText(allNodes, "FINALIZAR")

        if (progressMatch != null && hasQuestaoHeader && actionBtn != null) {
            consecutiveScrolls = 0
            val qNum = progressMatch.groupValues[1].toInt()
            val qTotal = progressMatch.groupValues[2].toInt()
            handleQuestionScreen(allNodes, qNum, qTotal, actionBtn)
            return
        }

        // 4. Check for TREINAMENTOS PENDENTES screen
        if (hasAvaliar) {
            handleTrainingsListScreen(allNodes)
            return
        }

        updateHudStatus("Aguardando tela do teste...")
    }

    // ==================== MODAL: CONFIRMAR SENHA ====================

    private fun handleConfirmPasswordModal(allNodes: List<AccessibilityNodeInfo>) {
        if (savedSignPassword.isEmpty()) {
            stopBot("Digite sua senha no HUD!")
            return
        }

        val confirmarBtn = findButtonByText(allNodes, "CONFIRMAR") ?: return
        val now = System.currentTimeMillis()

        // If we already filled the password recently, tap CONFIRMAR
        if (passwordFilledTime > 0L && (now - passwordFilledTime) < 4000L) {
            updateHudStatus("Confirmando assinatura...")
            passwordFilledTime = 0L
            cooldown(450L)
            tapNode(confirmarBtn)
            return
        }

        // Find the password EditText
        val editNode = allNodes.firstOrNull {
            it.isEditable || (it.className?.toString()?.contains("EditText", ignoreCase = true) == true)
        }

        if (editNode == null) {
            updateHudStatus("Campo de senha não achado")
            return
        }

        updateHudStatus("Preenchendo senha...")
        editNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                savedSignPassword
            )
        }
        val setOk = editNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

        if (!setOk) {
            // Fallback: copy to clipboard and paste
            try {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("pass", savedSignPassword))
                editNode.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            } catch (_: Exception) {
            }
        }

        passwordFilledTime = System.currentTimeMillis()
        cooldown(220L)
    }

    // ==================== SCREEN 1: TREINAMENTOS PENDENTES ====================

    private fun handleTrainingsListScreen(allNodes: List<AccessibilityNodeInfo>) {
        lastAnsweredQuestion = -1
        questionRetryCount = 0
        lastResultProcessedKey = ""

        val avaliarButtons = allNodes.filter {
            it.text?.toString()?.trim().equals("AVALIAR", ignoreCase = true)
        }.map { Pair(it, nodeRect(it)) }
            .filter { it.second.width() > 0 && it.second.height() > 0 }
            .sortedBy { it.second.top }

        if (avaliarButtons.isEmpty()) {
            updateHudStatus("Nenhum botão AVALIAR")
            return
        }

        val percentNodes = allNodes.filter {
            val t = it.text?.toString()?.trim() ?: ""
            t.equals("100%", ignoreCase = true)
        }.map { nodeRect(it) }

        val textItems = allNodes.mapNotNull { n ->
            val t = n.text?.toString()?.trim()
            if (!t.isNullOrEmpty()) Pair(t, nodeRect(n)) else null
        }

        fun getCardKey(btnRect: Rect): String {
            val cardTexts = textItems.filter { (t, r) ->
                r.top < btnRect.top &&
                    (btnRect.top - r.top) < dp(260) &&
                    t.length >= 6 &&
                    !t.equals("SITUAÇÃO ASSINATURA", ignoreCase = true) &&
                    !t.equals("RESULTADO DO TESTE", ignoreCase = true) &&
                    !t.equals("DATA CADASTRO", ignoreCase = true) &&
                    !t.equals("PENDENTE", ignoreCase = true)
            }.sortedBy { it.second.top }
            return cardTexts.firstOrNull()?.first ?: "card-${btnRect.top / dp(100)}"
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            isBusy = true
            updateHudStatus("Checando ✓ verde...")
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val assinarButtons = allNodes.filter {
                            it.text?.toString()?.trim().equals("ASSINAR", ignoreCase = true)
                        }.map { Pair(it, nodeRect(it)) }
                            .filter { it.second.width() > 0 && it.second.height() > 0 }

                        var targetPair: Pair<AccessibilityNodeInfo, Rect>? = null
                        var targetKey = ""
                        var signTargetRect: Rect? = null

                        try {
                            val hwBitmap = Bitmap.wrapHardwareBuffer(
                                screenshot.hardwareBuffer,
                                screenshot.colorSpace
                            )
                            val bmp = hwBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                            hwBitmap?.recycle()
                            screenshot.hardwareBuffer.close()

                            if (bmp != null) {
                                for ((btn, btnRect) in avaliarButtons) {
                                    val has100 = percentNodes.any { pRect ->
                                        pRect.top < btnRect.top && (btnRect.top - pRect.top) < dp(240)
                                    }
                                    val hasGreenCheck = hasGreenCheckInCard(bmp, btnRect)

                                    // If approved (green check or 100%) and password is set -> click ASSINAR on this card!
                                    if ((has100 || hasGreenCheck) && savedSignPassword.isNotEmpty()) {
                                        val matchingAssinar = assinarButtons.firstOrNull { (_, aRect) ->
                                            abs(aRect.centerY() - btnRect.centerY()) < dp(35)
                                        }
                                        if (matchingAssinar != null) {
                                            signTargetRect = matchingAssinar.second
                                            break
                                        }
                                    }

                                    if (!has100 && !hasGreenCheck && targetPair == null) {
                                        targetPair = Pair(btn, btnRect)
                                        targetKey = getCardKey(btnRect)
                                    }
                                }
                                bmp.recycle()
                            }
                        } catch (e: Exception) {
                            updateHudStatus("Erro verde: ${e.message?.take(25)}")
                        } finally {
                            isBusy = false
                        }

                        // If we are scrolling back to the top to start the final verification pass
                        if (verifyUpSwipesRemaining > 0) {
                            verifyUpSwipesRemaining--
                            updateHudStatus("Verificando topo (${3 - verifyUpSwipesRemaining}/3)...")
                            cooldown(320L)
                            scrollUpList()
                            return
                        }

                        // Priority: sign any approved card first!
                        if (signTargetRect != null) {
                            consecutiveScrolls = 0
                            isVerifyingPass = false
                            resetQuizMemory()
                            activeCardKey = ""
                            passwordFilledTime = 0L
                            updateHudStatus("Clicando ASSINAR...")
                            cooldown(350L)
                            tapCoordinates(
                                signTargetRect!!.centerX().toFloat(),
                                signTargetRect!!.centerY().toFloat()
                            )
                            return
                        }

                        if (targetPair == null) {
                            if (consecutiveScrolls < 3 && runAllMode) {
                                consecutiveScrolls++
                                val label = if (isVerifyingPass) "Verificando lista..." else "Rolando lista..."
                                updateHudStatus(label)
                                cooldown(350L)
                                scrollDownList()
                            } else if (runAllMode && !isVerifyingPass) {
                                // First pass finished: scroll all the way up and do a full verification pass
                                isVerifyingPass = true
                                consecutiveScrolls = 0
                                verifyUpSwipesRemaining = 3
                                updateHudStatus("Revisando todos do topo...")
                                cooldown(350L)
                                scrollUpList()
                            } else {
                                isVerifyingPass = false
                                stopBot("Verificado: 100% concluído! ✅")
                            }
                            return
                        }

                        consecutiveScrolls = 0
                        isVerifyingPass = false

                        if (activeCardKey.isNotEmpty() && activeCardKey != targetKey) {
                            if (!runAllMode) {
                                resetQuizMemory()
                                activeCardKey = ""
                                stopBot("Teste aprovado (✓ verde)! ✅")
                                return
                            }
                            resetQuizMemory()
                        }

                        activeCardKey = targetKey
                        updateHudStatus("Abrindo (Rodada ${optionLetter(currentTrialOption)})")
                        cooldown(280L)
                        tapCoordinates(
                            targetPair!!.second.centerX().toFloat(),
                            targetPair!!.second.centerY().toFloat()
                        )
                    }

                    override fun onFailure(errorCode: Int) {
                        isBusy = false
                        updateHudStatus("Falha captura lista ($errorCode)")
                    }
                }
            )
        } else {
            val fallback = avaliarButtons.firstOrNull { (_, btnRect) ->
                percentNodes.none { pRect ->
                    pRect.top < btnRect.top && (btnRect.top - pRect.top) < dp(240)
                }
            }
            if (fallback == null) {
                stopBot("Todos os testes em 100%! ✅")
                return
            }
            updateHudStatus("Abrindo (Rodada ${optionLetter(currentTrialOption)})")
            cooldown(280L)
            tapCoordinates(fallback.second.centerX().toFloat(), fallback.second.centerY().toFloat())
        }
    }

    private fun hasGreenCheckInCard(bmp: Bitmap, avaliarRect: Rect): Boolean {
        val left = (bmp.width * 0.68f).toInt().coerceIn(0, bmp.width - 1)
        val right = (bmp.width * 0.96f).toInt().coerceIn(left + 1, bmp.width)
        val top = max(0, avaliarRect.top - dp(190))
        val bottom = max(top + 1, avaliarRect.top - dp(12)).coerceAtMost(bmp.height)

        var greenPixels = 0
        var y = top
        while (y < bottom) {
            var x = left
            while (x < right) {
                val p = bmp.getPixel(x, y)
                val r = Color.red(p)
                val g = Color.green(p)
                val b = Color.blue(p)
                if (g > 110 && (g - r) > 25 && (g - b) > 35) {
                    greenPixels++
                    if (greenPixels >= 25) return true
                }
                x += 3
            }
            y += 3
        }
        return false
    }

    private fun scrollDownList() {
        val dm = resources.displayMetrics
        val cx = dm.widthPixels * 0.5f
        val startY = dm.heightPixels * 0.72f
        val endY = dm.heightPixels * 0.25f
        val path = Path().apply {
            moveTo(cx, startY)
            lineTo(cx, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 200L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    private fun scrollUpList() {
        val dm = resources.displayMetrics
        val cx = dm.widthPixels * 0.5f
        val startY = dm.heightPixels * 0.28f
        val endY = dm.heightPixels * 0.78f
        val path = Path().apply {
            moveTo(cx, startY)
            lineTo(cx, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 200L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    // ==================== SCREEN 2: QUESTÃO X (TURBO COMBO) ====================

    private fun handleQuestionScreen(
        allNodes: List<AccessibilityNodeInfo>,
        qNum: Int,
        qTotal: Int,
        actionBtn: AccessibilityNodeInfo
    ) {
        if (totalQuestions != qTotal) {
            totalQuestions = qTotal
            updateGabaritoDisplay()
        }

        val qIndex = qNum - 1
        val targetOption = gabarito[qIndex] ?: currentTrialOption
        val actionRect = nodeRect(actionBtn)

        // Safety net: if we already tapped this question and it hasn't advanced yet:
        // 1st retry -> tap CONTINUAR/FINALIZAR; 2nd+ retry -> re-select the option + tap CONTINUAR
        if (lastAnsweredQuestion == qIndex) {
            questionRetryCount++
            if (questionRetryCount == 1) {
                updateHudStatus("Q$qNum/$qTotal → Avançando")
                cooldown(320L)
                tapRect(actionRect, actionBtn)
                return
            } else {
                // Option tap probably missed during screen transition; fall through to re-tap option!
                questionRetryCount = 0
                lastAnsweredQuestion = -1
            }
        } else {
            questionRetryCount = 0
        }

        val questionStmtNode = allNodes.firstOrNull {
            val t = it.text?.toString()?.trim() ?: ""
            Regex("^\\d+\\)\\s+.+").matches(t)
        } ?: allNodes.firstOrNull {
            val t = it.text?.toString()?.trim() ?: ""
            Regex("^QUEST[ÃA]O\\s+\\d+$", RegexOption.IGNORE_CASE).matches(t)
        }

        val minY = if (questionStmtNode != null) nodeRect(questionStmtNode).bottom + dp(6) else dp(220)
        val maxY = actionRect.top - dp(12)

        val options = extractOptionRects(allNodes, minY, maxY)
        if (options.isEmpty()) {
            updateHudStatus("Q$qNum: opções não achadas")
            return
        }

        maxOptionsObserved = max(maxOptionsObserved, options.size)
        val safeOptionIdx = targetOption.coerceIn(0, options.size - 1)
        val chosenRect = options[safeOptionIdx]

        val sourceLabel = if (gabarito.containsKey(qIndex)) "salva" else "teste"
        updateHudStatus("Q$qNum/$qTotal: ${optionLetter(safeOptionIdx)} ($sourceLabel) ⚡")

        lastAnsweredQuestion = qIndex
        // Combo: tap option immediately, then tap CONTINUAR/FINALIZAR 95ms later
        cooldown(questionCooldownMs())
        tapCoordinates(chosenRect.centerX().toFloat(), chosenRect.centerY().toFloat())
        handler.postDelayed({
            if (isRunning) {
                tapCoordinates(actionRect.centerX().toFloat(), actionRect.centerY().toFloat())
            }
        }, optionToNextDelayMs())
    }

    private fun extractOptionRects(
        allNodes: List<AccessibilityNodeInfo>,
        minY: Int,
        maxY: Int
    ): List<Rect> {
        val checkables = allNodes.filter { node ->
            val r = nodeRect(node)
            node.isCheckable && r.width() > 0 && r.height() > 0 && r.top >= minY && r.bottom <= maxY
        }.map { nodeRect(it) }.sortedBy { it.top }

        if (checkables.size in 2..6) {
            return deduplicateRows(checkables)
        }

        val textRects = allNodes.filter { node ->
            val t = node.text?.toString()?.trim() ?: ""
            val r = nodeRect(node)
            t.length >= 2 &&
                r.width() > dp(40) &&
                r.height() > dp(10) &&
                r.top >= minY &&
                r.bottom <= maxY &&
                !t.equals("VOLTAR", ignoreCase = true) &&
                !t.equals("CONTINUAR", ignoreCase = true) &&
                !t.equals("FINALIZAR", ignoreCase = true)
        }.map { nodeRect(it) }.sortedBy { it.top }

        return deduplicateRows(textRects)
    }

    private fun deduplicateRows(rects: List<Rect>): List<Rect> {
        val result = mutableListOf<Rect>()
        val minGap = dp(24)
        for (r in rects) {
            val overlapping = result.indexOfFirst { existing ->
                abs(existing.centerY() - r.centerY()) < minGap ||
                    (r.top <= existing.bottom && r.bottom >= existing.top)
            }
            if (overlapping == -1) {
                result.add(Rect(r))
            } else {
                result[overlapping].union(r)
            }
        }
        return result.sortedBy { it.top }
    }

    // ==================== SCREEN 3: RESULTADO ====================

    private fun handleResultScreen(allNodes: List<AccessibilityNodeInfo>) {
        val scoreNode = allNodes.firstOrNull {
            val t = it.text?.toString()?.trim() ?: ""
            Regex("^(\\d+)\\s*/\\s*(\\d+)$").matches(t)
        }
        val finalizarBtn = findButtonByText(allNodes, "FINALIZAR") ?: return
        val finalizarRect = nodeRect(finalizarBtn)

        val scoreText = scoreNode?.text?.toString()?.trim() ?: ""
        val match = Regex("^(\\d+)\\s*/\\s*(\\d+)$").find(scoreText)
        val acertos = match?.groupValues?.get(1)?.toInt() ?: -1
        val total = match?.groupValues?.get(2)?.toInt() ?: totalQuestions

        if (total > 0) {
            totalQuestions = total
        }

        val screenKey = "$acertos/$total-round-$currentTrialOption"
        if (lastResultProcessedKey == screenKey) {
            cooldown(250L)
            tapRect(finalizarRect, finalizarBtn)
            return
        }

        // Case A: 100% achieved!
        if (acertos > 0 && acertos == total) {
            for (i in 0 until total) {
                if (!gabarito.containsKey(i)) {
                    gabarito[i] = currentTrialOption
                }
            }
            updateGabaritoDisplay()
            lastResultProcessedKey = screenKey
            cooldown(280L)
            tapRect(finalizarRect, finalizarBtn)

            if (runAllMode) {
                updateHudStatus("100% ($acertos/$total)! Próximo...")
                handler.postDelayed({
                    resetQuizMemory()
                    activeCardKey = ""
                }, 300L)
            } else {
                stopBot("Concluído $acertos/$total! ✅")
            }
            return
        }

        // Case B: 0 correct -> advance to next option directly
        if (acertos == 0) {
            lastResultProcessedKey = screenKey
            advanceToNextOption()
            updateHudStatus("0/$total → Próx: ${optionLetter(currentTrialOption)}")
            cooldown(280L)
            tapRect(finalizarRect, finalizarBtn)
            return
        }

        // Case C: Partial score (0 < acertos < total) -> inspect ✓ vs X icons via screenshot
        val questaoNodes = allNodes.mapNotNull { node ->
            val t = node.text?.toString()?.trim() ?: ""
            val m = Regex("^QUEST[ÃA]O\\s+(\\d+)$", RegexOption.IGNORE_CASE).find(t)
            if (m != null) {
                Pair(m.groupValues[1].toInt() - 1, nodeRect(node))
            } else null
        }.distinctBy { it.first }.sortedBy { it.first }

        if (questaoNodes.isEmpty()) {
            updateHudStatus("Lendo resultado...")
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            isBusy = true
            updateHudStatus("Lendo ✓/X ($acertos/$total)...")
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        try {
                            val hwBitmap = Bitmap.wrapHardwareBuffer(
                                screenshot.hardwareBuffer,
                                screenshot.colorSpace
                            )
                            val bmp = hwBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                            hwBitmap?.recycle()
                            screenshot.hardwareBuffer.close()

                            if (bmp != null) {
                                val scored = questaoNodes.map { (qIdx, rect) ->
                                    val score = classifyCheckVsX(bmp, rect)
                                    Pair(qIdx, score)
                                }.sortedByDescending { it.second }

                                bmp.recycle()

                                val correctIndices = if (acertos > 0) {
                                    scored.take(acertos).map { it.first }.toSet()
                                } else {
                                    scored.filter { it.second > 0.0 }.map { it.first }.toSet()
                                }

                                for (qIdx in correctIndices) {
                                    if (!gabarito.containsKey(qIdx)) {
                                        gabarito[qIdx] = currentTrialOption
                                    }
                                }

                                updateGabaritoDisplay()
                                lastResultProcessedKey = screenKey
                                advanceToNextOption()
                                updateHudStatus("Salvo ($acertos/$total) → Próx: ${optionLetter(currentTrialOption)}")
                            }
                        } catch (e: Exception) {
                            updateHudStatus("Erro leitura: ${e.message?.take(25)}")
                        } finally {
                            isBusy = false
                            cooldown(280L)
                            tapCoordinates(
                                finalizarRect.centerX().toFloat(),
                                finalizarRect.centerY().toFloat()
                            )
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        isBusy = false
                        updateHudStatus("Falha captura ($errorCode)")
                    }
                }
            )
        } else {
            stopBot("Requer Android 11+ para ler ✓/X")
        }
    }

    private fun classifyCheckVsX(bmp: Bitmap, questaoRect: Rect): Double {
        val h = max(questaoRect.height(), dp(18))
        val searchLeft = max(0, questaoRect.left - (h * 2.8f).toInt())
        val searchRight = max(searchLeft + 1, questaoRect.left - dp(2))
        val searchTop = max(0, questaoRect.top - (h * 0.4f).toInt())
        val searchBottom = min(bmp.height - 1, questaoRect.bottom + (h * 0.6f).toInt())

        var minX = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var minY = Int.MAX_VALUE
        var maxY = Int.MIN_VALUE

        for (y in searchTop..searchBottom) {
            for (x in searchLeft until searchRight) {
                if (isDarkPixel(bmp.getPixel(x, y))) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        if (minX >= maxX || minY >= maxY) return -999.0

        val w = (maxX - minX + 1).toDouble()
        val bh = (maxY - minY + 1).toDouble()

        fun density(nx1: Double, ny1: Double, nx2: Double, ny2: Double): Double {
            val x1 = (minX + nx1 * w).toInt().coerceIn(minX, maxX)
            val x2 = (minX + nx2 * w).toInt().coerceIn(x1, maxX)
            val y1 = (minY + ny1 * bh).toInt().coerceIn(minY, maxY)
            val y2 = (minY + ny2 * bh).toInt().coerceIn(y1, maxY)
            var dark = 0
            var count = 0
            for (y in y1..y2) {
                for (x in x1..x2) {
                    count++
                    if (isDarkPixel(bmp.getPixel(x, y))) dark++
                }
            }
            return if (count > 0) dark.toDouble() / count else 0.0
        }

        val topMid = density(0.35, 0.0, 0.65, 0.22)
        val bottomMid = density(0.35, 0.78, 0.65, 1.0)
        val leftMid = density(0.0, 0.35, 0.22, 0.65)
        val rightMid = density(0.78, 0.35, 1.0, 0.65)

        val topLeft = density(0.0, 0.0, 0.24, 0.24)
        val bottomLeft = density(0.0, 0.76, 0.24, 1.0)
        val bottomRight = density(0.76, 0.76, 1.0, 1.0)

        val cardinalScore = topMid + bottomMid + leftMid + rightMid
        val cornerScore = topLeft + bottomLeft + bottomRight

        return (cardinalScore * 2.0) - (cornerScore * 1.5)
    }

    private fun isDarkPixel(pixel: Int): Boolean {
        val r = Color.red(pixel)
        val g = Color.green(pixel)
        val b = Color.blue(pixel)
        val lum = (r * 299 + g * 587 + b * 114) / 1000
        return lum < 180
    }

    private fun advanceToNextOption() {
        currentTrialOption++
        if (currentTrialOption >= maxOptionsObserved) {
            currentTrialOption = maxOptionsObserved - 1
        }
    }

    // ==================== ACCESSIBILITY HELPERS ====================

    private fun collectAllNodes(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val list = mutableListOf<AccessibilityNodeInfo>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            list.add(current)
            for (i in 0 until current.childCount) {
                current.getChild(i)?.let { queue.add(it) }
            }
        }
        return list
    }

    private fun findButtonByText(
        nodes: List<AccessibilityNodeInfo>,
        label: String
    ): AccessibilityNodeInfo? {
        return nodes.firstOrNull {
            it.text?.toString()?.trim().equals(label, ignoreCase = true)
        }
    }

    private fun nodeRect(node: AccessibilityNodeInfo): Rect {
        val r = Rect()
        node.getBoundsInScreen(r)
        return r
    }

    private fun tapNode(node: AccessibilityNodeInfo) {
        val r = nodeRect(node)
        tapRect(r, node)
    }

    private fun tapRect(r: Rect, fallbackNode: AccessibilityNodeInfo) {
        if (r.width() > 0 && r.height() > 0) {
            tapCoordinates(r.centerX().toFloat(), r.centerY().toFloat())
        } else {
            fallbackNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
    }

    private fun tapCoordinates(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, tapDurationMs())
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}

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
import android.os.Build
import android.os.Handler
import android.os.Looper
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
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class TreinaAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var hudView: View? = null
    private var hudParams: WindowManager.LayoutParams? = null

    // HUD Views
    private var tvStatus: TextView? = null
    private var tvGabarito: TextView? = null
    private var btnToggle: Button? = null
    private var btnMode: Button? = null
    private var contentContainer: LinearLayout? = null
    private var btnMinimize: TextView? = null
    private var isMinimized = false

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
    private var lastResultProcessedKey = ""
    private var lastActionTime = 0L
    private var activeCardKey = ""
    private var consecutiveScrolls = 0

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
                handler.postDelayed(this, 650L)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (Settings.canDrawOverlays(this)) {
            showFloatingHud()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // State machine runs on controlled polling loop for stability
    }

    override fun onInterrupt() {
        stopBot("Interrompido")
    }

    override fun onDestroy() {
        super.onDestroy()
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
                setColor(Color.parseColor("#E60F172A"))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.parseColor("#38BDF8"))
            }
        }

        // Top Bar (Draggable)
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = "TreinaBot"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#38BDF8"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        btnMinimize = TextView(this).apply {
            text = " ▬ "
            textSize = 13f
            setTextColor(Color.WHITE)
            setPadding(dp(6), dp(2), dp(6), dp(2))
            setOnClickListener {
                isMinimized = !isMinimized
                contentContainer?.visibility = if (isMinimized) View.GONE else View.VISIBLE
                text = if (isMinimized) " ✚ " else " ▬ "
            }
        }

        topBar.addView(title)
        topBar.addView(btnMinimize)

        // Content container
        contentContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, 0)
        }

        tvStatus = TextView(this).apply {
            text = "Pronto"
            textSize = 11f
            setTextColor(Color.parseColor("#E2E8F0"))
        }

        tvGabarito = TextView(this).apply {
            text = "Gabarito: -"
            textSize = 11f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(Color.parseColor("#4ADE80"))
            setPadding(0, dp(2), 0, dp(6))
        }

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        btnToggle = Button(this).apply {
            text = "▶ Iniciar"
            isAllCaps = false
            textSize = 11f
            setTextColor(Color.WHITE)
            setPadding(dp(8), 0, dp(8), 0)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#16A34A"))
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
                setColor(Color.parseColor("#475569"))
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

        btnMode = Button(this).apply {
            text = "Modo: Todos Pendentes"
            isAllCaps = false
            textSize = 11f
            setTextColor(Color.parseColor("#E2E8F0"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E293B"))
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), Color.parseColor("#475569"))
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

        contentContainer?.addView(tvStatus)
        contentContainer?.addView(tvGabarito)
        contentContainer?.addView(btnRow)
        contentContainer?.addView(btnMode)

        root.addView(topBar)
        root.addView(contentContainer)

        val params = WindowManager.LayoutParams(
            dp(200),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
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
    }

    private fun removeFloatingHud() {
        hudView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {
            }
        }
        hudView = null
    }

    private fun startBot() {
        isRunning = true
        isBusy = false
        lastAnsweredQuestion = -1
        lastResultProcessedKey = ""
        consecutiveScrolls = 0
        btnToggle?.text = "⏸ Pausar"
        (btnToggle?.background as? GradientDrawable)?.setColor(Color.parseColor("#DC2626"))
        updateHudStatus("Rodando (Rodada ${optionLetter(currentTrialOption)})")
        handler.removeCallbacks(loopRunnable)
        handler.post(loopRunnable)
    }

    private fun stopBot(reason: String) {
        isRunning = false
        isBusy = false
        handler.removeCallbacks(loopRunnable)
        handler.post {
            btnToggle?.text = "▶ Iniciar"
            (btnToggle?.background as? GradientDrawable)?.setColor(Color.parseColor("#16A34A"))
            updateHudStatus(reason)
        }
    }

    private fun resetQuizMemory() {
        totalQuestions = 0
        currentTrialOption = 0
        gabarito.clear()
        lastAnsweredQuestion = -1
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

    // ==================== CORE STATE MACHINE ====================

    private fun processCurrentScreen() {
        val root = rootInActiveWindow ?: return
        val now = System.currentTimeMillis()
        if (now - lastActionTime < 550L) return

        val allNodes = collectAllNodes(root)
        val allTexts = allNodes.mapNotNull { it.text?.toString()?.trim() }.filter { it.isNotEmpty() }

        // 1. Check for Loading Popup ("CARREGANDO...")
        if (allTexts.any { it.equals("CARREGANDO...", ignoreCase = true) || it.contains("CARREGANDO", ignoreCase = true) }) {
            updateHudStatus("Aguardando carregar...")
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

    // ==================== SCREEN 1: TREINAMENTOS PENDENTES ====================

    private fun handleTrainingsListScreen(allNodes: List<AccessibilityNodeInfo>) {
        lastAnsweredQuestion = -1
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

        // Collect 100% labels as fallback
        val percentNodes = allNodes.filter {
            val t = it.text?.toString()?.trim() ?: ""
            t.equals("100%", ignoreCase = true)
        }.map { nodeRect(it) }

        // Collect card title candidates to identify which card is which
        val textItems = allNodes.mapNotNull { n ->
            val t = n.text?.toString()?.trim()
            if (!t.isNullOrEmpty()) Pair(t, nodeRect(n)) else null
        }

        fun getCardKey(btnRect: Rect): String {
            // Pick the topmost meaningful text inside the card above the AVALIAR button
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
            updateHudStatus("Verificando ✓ verde...")
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        var targetPair: Pair<AccessibilityNodeInfo, Rect>? = null
                        var targetKey = ""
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
                                    if (!has100 && !hasGreenCheck) {
                                        targetPair = Pair(btn, btnRect)
                                        targetKey = getCardKey(btnRect)
                                        break
                                    }
                                }
                                bmp.recycle()
                            }
                        } catch (e: Exception) {
                            updateHudStatus("Erro verde: ${e.message?.take(25)}")
                        } finally {
                            isBusy = false
                        }

                        if (targetPair == null) {
                            // All visible cards already have green check -> scroll down to check more
                            if (consecutiveScrolls < 2 && runAllMode) {
                                consecutiveScrolls++
                                updateHudStatus("Todos verdes aqui → Rolando...")
                                lastActionTime = System.currentTimeMillis()
                                scrollDownList()
                            } else {
                                stopBot("Todos os testes aprovados! ✅")
                            }
                            return
                        }

                        consecutiveScrolls = 0

                        // If we switched to a new card (because the previous one got the green check!)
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
                        updateHudStatus("Abrindo teste (Rodada ${optionLetter(currentTrialOption)})...")
                        lastActionTime = System.currentTimeMillis()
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
            // Fallback for Android < 11 (only 100% check)
            val fallback = avaliarButtons.firstOrNull { (_, btnRect) ->
                percentNodes.none { pRect ->
                    pRect.top < btnRect.top && (btnRect.top - pRect.top) < dp(240)
                }
            }
            if (fallback == null) {
                stopBot("Todos os testes em 100%! ✅")
                return
            }
            updateHudStatus("Abrindo teste (Rodada ${optionLetter(currentTrialOption)})...")
            lastActionTime = System.currentTimeMillis()
            tapCoordinates(fallback.second.centerX().toFloat(), fallback.second.centerY().toFloat())
        }
    }

    /**
     * Detects the green circular checkmark icon (✓) on the right side of a training card,
     * located above the card's AVALIAR button.
     */
    private fun hasGreenCheckInCard(bmp: Bitmap, avaliarRect: Rect): Boolean {
        val left = (bmp.width * 0.68f).toInt().coerceIn(0, bmp.width - 1)
        val right = (bmp.width * 0.96f).toInt().coerceIn(left + 1, bmp.width)
        val top = max(0, avaliarRect.top - dp(190))
        val bottom = max(top + 1, avaliarRect.top - dp(12)).coerceAtMost(bmp.height)

        var greenPixels = 0
        // Step by 2px for speed
        var y = top
        while (y < bottom) {
            var x = left
            while (x < right) {
                val p = bmp.getPixel(x, y)
                val r = Color.red(p)
                val g = Color.green(p)
                val b = Color.blue(p)
                // Vivid green circle (e.g. #7CB342 / #8BC34A / #4CAF50)
                if (g > 110 && (g - r) > 25 && (g - b) > 35) {
                    greenPixels++
                    if (greenPixels >= 25) return true
                }
                x += 2
            }
            y += 2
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
        val stroke = GestureDescription.StrokeDescription(path, 0L, 350L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    // ==================== SCREEN 2: QUESTÃO X ====================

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

        // If we already tapped the option for this question, tap CONTINUAR/FINALIZAR
        if (lastAnsweredQuestion == qIndex) {
            updateHudStatus("Q$qNum/$qTotal → Avançando...")
            lastActionTime = System.currentTimeMillis()
            tapNode(actionBtn)
            return
        }

        // Find the option rows between the question statement and the action button
        val actionRect = nodeRect(actionBtn)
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
        updateHudStatus("Q$qNum/$qTotal: marcando ${optionLetter(safeOptionIdx)} ($sourceLabel)")

        lastAnsweredQuestion = qIndex
        lastActionTime = System.currentTimeMillis()
        tapCoordinates(chosenRect.centerX().toFloat(), chosenRect.centerY().toFloat())
    }

    private fun extractOptionRects(
        allNodes: List<AccessibilityNodeInfo>,
        minY: Int,
        maxY: Int
    ): List<Rect> {
        // Strategy 1: Native checkable nodes (RadioButton)
        val checkables = allNodes.filter { node ->
            val r = nodeRect(node)
            node.isCheckable && r.width() > 0 && r.height() > 0 && r.top >= minY && r.bottom <= maxY
        }.map { nodeRect(it) }.sortedBy { it.top }

        if (checkables.size in 2..6) {
            return deduplicateRows(checkables)
        }

        // Strategy 2: Text nodes inside the option area (works on Flutter / RN / Ionic / custom views)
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

        val scoreText = scoreNode?.text?.toString()?.trim() ?: ""
        val match = Regex("^(\\d+)\\s*/\\s*(\\d+)$").find(scoreText)
        val acertos = match?.groupValues?.get(1)?.toInt() ?: -1
        val total = match?.groupValues?.get(2)?.toInt() ?: totalQuestions

        if (total > 0) {
            totalQuestions = total
        }

        val screenKey = "$acertos/$total-round-$currentTrialOption"
        if (lastResultProcessedKey == screenKey) {
            lastActionTime = System.currentTimeMillis()
            tapNode(finalizarBtn)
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
            lastActionTime = System.currentTimeMillis()
            tapNode(finalizarBtn)

            if (runAllMode) {
                updateHudStatus("100% ($acertos/$total)! Próximo...")
                handler.postDelayed({
                    resetQuizMemory()
                    activeCardKey = ""
                }, 900L)
            } else {
                stopBot("Concluído $acertos/$total! ✅")
            }
            return
        }

        // Case B: 0 correct -> advance to next option directly
        if (acertos == 0) {
            lastResultProcessedKey = screenKey
            advanceToNextOption()
            updateHudStatus("0/$total → Testando ${optionLetter(currentTrialOption)}")
            lastActionTime = System.currentTimeMillis()
            tapNode(finalizarBtn)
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
            updateHudStatus("Analisando ✓ e X ($acertos/$total)...")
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

                                // Top `acertos` icons are guaranteed to be the ✓ (correct) ones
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
                            lastActionTime = System.currentTimeMillis()
                            tapNode(finalizarBtn)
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

    /**
     * Distinguishes the circular checkmark icon (✓ inside circle) from the X icon
     * located immediately to the left of each "QUESTÃO i" label.
     */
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
        if (r.width() > 0 && r.height() > 0) {
            tapCoordinates(r.centerX().toFloat(), r.centerY().toFloat())
        } else {
            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
    }

    private fun tapCoordinates(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 65L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}

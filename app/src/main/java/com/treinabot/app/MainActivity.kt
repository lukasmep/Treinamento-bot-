package com.treinabot.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatusOverlay: TextView
    private lateinit var tvStatusAccess: TextView
    private lateinit var tvLicenseStatus: TextView
    private lateinit var etLicenseKey: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#09090B"))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(36), dp(20), dp(28))
        }

        val title = TextView(this).apply {
            text = "100Treinamento"
            textSize = 26f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#FAFAFA"))
            setPadding(0, 0, 0, dp(18))
        }

        // ==================== LICENSE CARD ====================
        val licenseCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#141417"))
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), Color.parseColor("#27272A"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(16)
            }
        }

        val licenseTitle = TextView(this).apply {
            text = "Chave de Acesso"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#E4E4E7"))
        }

        tvLicenseStatus = TextView(this).apply {
            text = "Verificando licença..."
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#A1A1AA"))
            setPadding(0, dp(4), 0, dp(12))
        }

        etLicenseKey = EditText(this).apply {
            hint = "Digite sua chave (Ex: TREINA-2026-VIP1)"
            setText(LicenseManager.getSavedKey(this@MainActivity))
            setTextColor(Color.parseColor("#FAFAFA"))
            setHintTextColor(Color.parseColor("#71717A"))
            textSize = 14f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#09090B"))
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), Color.parseColor("#3F3F46"))
            }
        }

        val btnActivate = makeButton(
            label = "Ativar / Validar Chave",
            bgHex = "#E4E4E7",
            textHex = "#09090B",
            strokeHex = "#E4E4E7",
            bold = true
        ) {
            val key = etLicenseKey.text.toString()
            tvLicenseStatus.text = "Validando no servidor..."
            tvLicenseStatus.setTextColor(Color.parseColor("#D4D4D8"))
            LicenseManager.validateLicenseAsync(this, key) { result ->
                runOnUiThread {
                    tvLicenseStatus.text = result.message
                    tvLicenseStatus.setTextColor(
                        Color.parseColor(if (result.valid) "#4ADE80" else "#F87171")
                    )
                }
            }
        }

        val btnRenew = makeButton(
            label = "Assinar / Renovar (Pix - ${LicenseManager.PIX_VALUE})",
            bgHex = "#27272A",
            textHex = "#FAFAFA",
            strokeHex = "#52525B",
            bold = true
        ) {
            showPixDialog()
        }

        licenseCard.addView(licenseTitle)
        licenseCard.addView(tvLicenseStatus)
        licenseCard.addView(etLicenseKey)
        licenseCard.addView(btnActivate)
        licenseCard.addView(btnRenew)

        // ==================== PERMISSIONS CARD ====================
        val permCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(16))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#141417"))
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), Color.parseColor("#27272A"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(14)
            }
        }

        val permTitle = TextView(this).apply {
            text = "Permissões"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#E4E4E7"))
            setPadding(0, 0, 0, dp(6))
        }

        tvStatusOverlay = makeStatusView("Sobreposição (HUD): verificando...")
        tvStatusAccess = makeStatusView("Acessibilidade: verificando...")

        val btnOverlay = makeButton(
            label = "1. Ativar Sobreposição (HUD)",
            bgHex = "#27272A",
            textHex = "#F4F4F5",
            strokeHex = "#3F3F46"
        ) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }

        val btnAccess = makeButton(
            label = "2. Ativar Acessibilidade (100Treinamento)",
            bgHex = "#27272A",
            textHex = "#F4F4F5",
            strokeHex = "#3F3F46"
        ) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        val btnAppInfo = makeButton(
            label = "Info do App (Config. Restritas)",
            bgHex = "#18181B",
            textHex = "#D4D4D8",
            strokeHex = "#27272A"
        ) {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        }

        permCard.addView(permTitle)
        permCard.addView(tvStatusOverlay)
        permCard.addView(tvStatusAccess)
        permCard.addView(btnOverlay)
        permCard.addView(btnAccess)
        permCard.addView(btnAppInfo)

        // ==================== TUTORIAL CARD ====================
        val tutorialCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(16), dp(14), dp(16), dp(16))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#141417"))
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), Color.parseColor("#3F3F46"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10)
            }
        }

        val tutorialTitle = TextView(this).apply {
            text = "Passo a Passo para Ativar"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#FAFAFA"))
            setPadding(0, 0, 0, dp(8))
        }

        val tutorialSteps = TextView(this).apply {
            text = buildString {
                appendLine("1. Ative sua Chave:")
                appendLine("Toque em 'Assinar / Renovar (Pix)' para copiar a chave Pix e enviar o comprovante no WhatsApp. Ao receber sua chave, cole no campo acima e toque em 'Ativar / Validar Chave'.")
                appendLine()
                appendLine("2. Ative a Sobreposição (HUD):")
                appendLine("Toque em '1. Ativar Sobreposição (HUD)', encontre 100Treinamento na lista e ative.")
                appendLine()
                appendLine("3. Libere Configurações Restritas (Android 13+):")
                appendLine("Se o celular bloquear a Acessibilidade, toque em 'Info do App (Config. Restritas)' → toque nos 3 pontinhos (⋮) no topo direito (ou role até o final) → toque em 'Permitir configurações restritas'.")
                appendLine()
                appendLine("4. Ative a Acessibilidade:")
                appendLine("Toque em '2. Ativar Acessibilidade (100Treinamento)' → vá em 'Apps instalados' (ou 'Serviços transferidos') → escolha 100Treinamento e ative. O painel flutuante aparecerá na tela.")
                appendLine()
                appendLine("5. Como usar:")
                appendLine("• Abra a tela de Treinamentos Pendentes.")
                appendLine("• (Opcional) Digite sua senha no campo 'Senha (assinar)' do HUD e toque em OK para assinar automaticamente.")
                appendLine("• Escolha a velocidade (Normal ou Turbo) e ajuste o tamanho com A- / A+.")
                appendLine("• Se fechar o HUD no ✕, basta abrir o app 100Treinamento novamente que ele reaparece sozinho.")
                append("• Toque em ▶ Iniciar e aguarde a conclusão!")
            }
            textSize = 13f
            setTextColor(Color.parseColor("#D4D4D8"))
            setLineSpacing(dp(2).toFloat(), 1.15f)
        }

        tutorialCard.addView(tutorialTitle)
        tutorialCard.addView(tutorialSteps)

        var btnTutorialRef: Button? = null
        val btnTutorial = makeButton(
            label = "Tutorial: Como Ativar o Bot ▼",
            bgHex = "#141417",
            textHex = "#E4E4E7",
            strokeHex = "#3F3F46"
        ) {
            val isOpen = tutorialCard.visibility == View.VISIBLE
            tutorialCard.visibility = if (isOpen) View.GONE else View.VISIBLE
            btnTutorialRef?.text = if (isOpen) {
                "Tutorial: Como Ativar o Bot ▼"
            } else {
                "Ocultar Tutorial ▲"
            }
        }
        btnTutorialRef = btnTutorial

        val btnSupport = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(14), 0, dp(14), 0)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#141417"))
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), Color.parseColor("#3F3F46"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(46)
            ).apply {
                topMargin = dp(10)
            }
            setOnClickListener {
                openWhatsAppUrl(LicenseManager.SUPPORT_URL)
            }
        }

        val ivWhatsApp = ImageView(this).apply {
            setImageResource(R.drawable.ic_whatsapp)
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply {
                rightMargin = dp(8)
            }
        }

        val tvSupport = TextView(this).apply {
            text = "Suporte no WhatsApp"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#E4E4E7"))
        }

        btnSupport.addView(ivWhatsApp)
        btnSupport.addView(tvSupport)

        root.addView(title)
        root.addView(licenseCard)
        root.addView(permCard)
        root.addView(btnTutorial)
        root.addView(tutorialCard)
        root.addView(btnSupport)

        scroll.addView(root)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        updateStatuses()

        // Automatically reopen HUD if user closed it via X and permissions are active
        if (Settings.canDrawOverlays(this) && isAccessibilityEnabled()) {
            TreinaAccessibilityService.showHudIfConnected()
        }

        val savedKey = LicenseManager.getSavedKey(this)
        if (savedKey.isNotEmpty()) {
            LicenseManager.validateLicenseAsync(this, savedKey) { result ->
                runOnUiThread {
                    tvLicenseStatus.text = result.message
                    tvLicenseStatus.setTextColor(
                        Color.parseColor(if (result.valid) "#4ADE80" else "#F87171")
                    )
                }
            }
        } else {
            tvLicenseStatus.text = "Nenhuma chave ativada"
            tvLicenseStatus.setTextColor(Color.parseColor("#A1A1AA"))
        }
    }

    private fun updateStatuses() {
        val overlayOk = Settings.canDrawOverlays(this)
        tvStatusOverlay.text = if (overlayOk) {
            "● Sobreposição (HUD): ATIVADA"
        } else {
            "○ Sobreposição (HUD): DESATIVADA"
        }
        tvStatusOverlay.setTextColor(
            Color.parseColor(if (overlayOk) "#E4E4E7" else "#71717A")
        )

        val accessOk = isAccessibilityEnabled()
        tvStatusAccess.text = if (accessOk) {
            "● Acessibilidade: ATIVADA"
        } else {
            "○ Acessibilidade: DESATIVADA"
        }
        tvStatusAccess.setTextColor(
            Color.parseColor(if (accessOk) "#E4E4E7" else "#71717A")
        )
    }

    private fun isAccessibilityEnabled(): Boolean {
        val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val enabled = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        return enabled.any { it.resolveInfo.serviceInfo.packageName == packageName }
    }

    private fun makeStatusView(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(3), 0, dp(3))
        }
    }

    private fun makeButton(
        label: String,
        bgHex: String,
        textHex: String,
        strokeHex: String,
        bold: Boolean = false,
        onClick: () -> Unit
    ): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 14f
            if (bold) setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(textHex))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), Color.parseColor(strokeHex))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(46)
            ).apply {
                topMargin = dp(10)
            }
            gravity = Gravity.CENTER
            setOnClickListener { onClick() }
        }
    }

    private fun showPixDialog() {
        val message = buildString {
            appendLine("Valor da assinatura: ${LicenseManager.PIX_VALUE}")
            appendLine()
            appendLine("Chave Pix (Celular):")
            appendLine(LicenseManager.PIX_KEY_DISPLAY)
            appendLine()
            appendLine("1. Toque em 'Copiar Chave Pix' e pague pelo app do seu banco.")
            append("2. Depois toque em 'Enviar Comprovante' no WhatsApp para receber sua chave de acesso.")
        }

        AlertDialog.Builder(this)
            .setTitle("Pagamento via Pix")
            .setMessage(message)
            .setPositiveButton("Copiar Chave Pix") { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(
                    android.content.ClipData.newPlainText("Chave Pix", LicenseManager.PIX_KEY)
                )
                android.widget.Toast.makeText(
                    this,
                    "Chave Pix ${LicenseManager.PIX_KEY} copiada! Cole no app do seu banco.",
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
            .setNeutralButton("Enviar Comprovante") { _, _ ->
                openWhatsAppReceipt()
            }
            .setNegativeButton("Fechar", null)
            .show()
    }

    private fun openWhatsAppReceipt() {
        openWhatsAppUrl(LicenseManager.RENEW_URL)
    }

    private fun openWhatsAppUrl(rawUrl: String) {
        val url = rawUrl.trim()
        val uri = Uri.parse(url)
        try {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (_: Exception) {
            try {
                val chromeIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                    setPackage("com.android.chrome")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(chromeIntent)
            } catch (_: Exception) {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(
                    android.content.ClipData.newPlainText("WhatsApp", LicenseManager.PIX_KEY)
                )
                android.widget.Toast.makeText(
                    this,
                    "WhatsApp copiado: ${LicenseManager.PIX_KEY_DISPLAY}",
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}

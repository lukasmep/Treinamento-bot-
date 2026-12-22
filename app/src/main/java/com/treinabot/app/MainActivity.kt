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
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatusOverlay: TextView
    private lateinit var tvStatusAccess: TextView
    private lateinit var tvLicenseStatus: TextView
    private lateinit var etLicenseKey: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0F172A"))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(36), dp(20), dp(24))
        }

        val title = TextView(this).apply {
            text = "TreinaBot ⚡"
            textSize = 28f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }

        val subtitle = TextView(this).apply {
            text = "Automação de treinamentos por eliminação (A → B → C → D) com salvamento automático de gabarito."
            textSize = 14f
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, dp(6), 0, dp(16))
        }

        // ==================== LICENSE CARD ====================
        val licenseCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(16))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E293B"))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.parseColor("#38BDF8"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(16)
            }
        }

        val licenseTitle = TextView(this).apply {
            text = "Assinatura / Chave de Acesso"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#38BDF8"))
        }

        tvLicenseStatus = TextView(this).apply {
            text = "Verificando licença..."
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#FBBF24"))
            setPadding(0, dp(4), 0, dp(10))
        }

        etLicenseKey = EditText(this).apply {
            hint = "Ex: TREINA-2026-ABCD"
            setText(LicenseManager.getSavedKey(this@MainActivity))
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#64748B"))
            textSize = 14f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0F172A"))
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), Color.parseColor("#475569"))
            }
        }

        val btnActivate = makeButton("Ativar / Validar Chave", "#0284C7") {
            val key = etLicenseKey.text.toString()
            tvLicenseStatus.text = "Validando no servidor..."
            tvLicenseStatus.setTextColor(Color.parseColor("#FBBF24"))
            LicenseManager.validateLicenseAsync(this, key) { result ->
                runOnUiThread {
                    tvLicenseStatus.text = result.message
                    tvLicenseStatus.setTextColor(
                        Color.parseColor(if (result.valid) "#4ADE80" else "#F87171")
                    )
                }
            }
        }

        val btnRenew = makeButton("Assinar / Renovar (Pix)", "#7C3AED") {
            val rawUrl = LicenseManager.RENEW_URL.trim()
            val url = Regex("https?://\\S+").find(rawUrl)?.value ?: rawUrl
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
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("Pix", url))
                    android.widget.Toast.makeText(
                        this,
                        "Link copiado! Cole no navegador.",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        licenseCard.addView(licenseTitle)
        licenseCard.addView(tvLicenseStatus)
        licenseCard.addView(etLicenseKey)
        licenseCard.addView(btnActivate)
        licenseCard.addView(btnRenew)

        // ==================== PERMISSIONS ====================
        tvStatusOverlay = makeStatusView("Permissão de Sobreposição (HUD): verificando...")
        tvStatusAccess = makeStatusView("Serviço de Acessibilidade: verificando...")

        val btnOverlay = makeButton("1. Ativar Sobreposição (HUD Flutuante)", "#1D4ED8") {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }

        val btnAccess = makeButton("2. Ativar Acessibilidade (TreinaBot)", "#047857") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        val btnAppInfo = makeButton("Abrir Info do App (Config. Restritas)", "#334155") {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        }

        // ==================== TUTORIAL CARD ====================
        val tutorialCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(16), dp(14), dp(16), dp(16))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E293B"))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.parseColor("#14B8A6"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10)
                bottomMargin = dp(8)
            }
        }

        val tutorialTitle = TextView(this).apply {
            text = "📖 Passo a Passo para Ativar o Bot"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#2DD4BF"))
            setPadding(0, 0, 0, dp(8))
        }

        val tutorialSteps = TextView(this).apply {
            text = buildString {
                appendLine("1️⃣ Ative sua Chave:")
                appendLine("Toque em 'Assinar / Renovar (Pix)' para adquirir sua assinatura. Depois de receber sua chave, cole no campo acima e toque em 'Ativar / Validar Chave'.")
                appendLine()
                appendLine("2️⃣ Ative a Sobreposição (HUD):")
                appendLine("Toque em '1. Ativar Sobreposição (HUD Flutuante)', encontre o TreinaBot na lista e ative a chave.")
                appendLine()
                appendLine("3️⃣ Libere Configurações Restritas (Android 13+):")
                appendLine("Se o celular bloquear a Acessibilidade, toque em 'Abrir Info do App (Config. Restritas)' → toque nos 3 pontinhos (⋮) no topo direito (ou role até o final) → toque em 'Permitir configurações restritas'.")
                appendLine()
                appendLine("4️⃣ Ative a Acessibilidade:")
                appendLine("Toque em '2. Ativar Acessibilidade (TreinaBot)' → vá em 'Apps instalados' (ou 'Serviços transferidos') → escolha TreinaBot e ative. O painel flutuante (HUD) vai aparecer na tela!")
                appendLine()
                appendLine("5️⃣ Como usar nos Treinamentos:")
                appendLine("• Abra a tela de Treinamentos Pendentes.")
                appendLine("• (Opcional) Digite sua senha no campo 'Senha (assinar)' do HUD e toque em OK para assinar automaticamente.")
                appendLine("• Escolha a velocidade (Normal ou Turbo ⚡) e ajuste o tamanho do HUD com A- / A+.")
                append("• Toque em ▶ Iniciar e deixe o bot responder e conferir tudo!")
            }
            textSize = 13f
            setTextColor(Color.parseColor("#E2E8F0"))
            setLineSpacing(dp(2).toFloat(), 1.15f)
        }

        tutorialCard.addView(tutorialTitle)
        tutorialCard.addView(tutorialSteps)

        var btnTutorialRef: Button? = null
        val btnTutorial = makeButton("📖 Tutorial: Como Ativar o Bot ▼", "#0F766E") {
            val isOpen = tutorialCard.visibility == View.VISIBLE
            tutorialCard.visibility = if (isOpen) View.GONE else View.VISIBLE
            btnTutorialRef?.text = if (isOpen) {
                "📖 Tutorial: Como Ativar o Bot ▼"
            } else {
                "📖 Ocultar Tutorial ▲"
            }
        }
        btnTutorialRef = btnTutorial

        root.addView(title)
        root.addView(subtitle)
        root.addView(licenseCard)
        root.addView(tvStatusOverlay)
        root.addView(tvStatusAccess)
        root.addView(btnOverlay)
        root.addView(btnAccess)
        root.addView(btnAppInfo)
        root.addView(btnTutorial)
        root.addView(tutorialCard)

        scroll.addView(root)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        updateStatuses()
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
            tvLicenseStatus.text = "❌ Nenhuma chave ativada"
            tvLicenseStatus.setTextColor(Color.parseColor("#F87171"))
        }
    }

    private fun updateStatuses() {
        val overlayOk = Settings.canDrawOverlays(this)
        tvStatusOverlay.text = if (overlayOk) {
            "✅ Sobreposição (HUD): ATIVADA"
        } else {
            "❌ Sobreposição (HUD): DESATIVADA"
        }
        tvStatusOverlay.setTextColor(
            Color.parseColor(if (overlayOk) "#4ADE80" else "#F87171")
        )

        val accessOk = isAccessibilityEnabled()
        tvStatusAccess.text = if (accessOk) {
            "✅ Acessibilidade: ATIVADA (HUD ativo)"
        } else {
            "❌ Acessibilidade: DESATIVADA"
        }
        tvStatusAccess.setTextColor(
            Color.parseColor(if (accessOk) "#4ADE80" else "#F87171")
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
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(4))
        }
    }

    private fun makeButton(label: String, colorHex: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 14f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor(colorHex))
                cornerRadius = dp(10).toFloat()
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

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}

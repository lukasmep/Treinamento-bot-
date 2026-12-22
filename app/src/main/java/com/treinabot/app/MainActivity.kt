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
import android.view.Gravity
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatusOverlay: TextView
    private lateinit var tvStatusAccess: TextView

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
            text = "TreinaBot"
            textSize = 28f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }

        val subtitle = TextView(this).apply {
            text = "Automação de treinamentos por eliminação (A → B → C → D) com salvamento automático de gabarito."
            textSize = 14f
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, dp(6), 0, dp(20))
        }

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

        val guideCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E293B"))
                cornerRadius = dp(12).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(20)
            }
        }

        val guideTitle = TextView(this).apply {
            text = "Como usar"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#38BDF8"))
            setPadding(0, 0, 0, dp(8))
        }

        val guideBody = TextView(this).apply {
            text = """
                1. Ative a Sobreposição e o Serviço de Acessibilidade acima.
                   (No Xiaomi/Poco: se a Acessibilidade estiver bloqueada, toque em 'Abrir Info do App' → 3 pontinhos no topo → Permitir configurações restritas.)
                2. O painel flutuante do TreinaBot vai aparecer na tela.
                3. Abra o app da empresa na tela de TREINAMENTOS PENDENTES (ou já dentro da Questão 1).
                4. Escolha o modo:
                   • 1 Teste: fecha o treinamento atual em 100% e pausa.
                   • Todos: fecha um e já clica em AVALIAR no próximo pendente.
                5. Toque em ▶ Iniciar e deixe o bot trabalhar.
            """.trimIndent()
            textSize = 13f
            setLineSpacing(dp(4).toFloat(), 1f)
            setTextColor(Color.parseColor("#E2E8F0"))
        }

        guideCard.addView(guideTitle)
        guideCard.addView(guideBody)

        root.addView(title)
        root.addView(subtitle)
        root.addView(tvStatusOverlay)
        root.addView(tvStatusAccess)
        root.addView(btnOverlay)
        root.addView(btnAccess)
        root.addView(btnAppInfo)
        root.addView(guideCard)

        scroll.addView(root)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        updateStatuses()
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
                dp(48)
            ).apply {
                topMargin = dp(12)
            }
            gravity = Gravity.CENTER
            setOnClickListener { onClick() }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}

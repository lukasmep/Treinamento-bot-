package com.treinabot.app

import android.content.Context
import android.provider.Settings
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object LicenseManager {

    // =========================================================================
    // CONFIGURAÇÃO: Cole aqui a URL do seu Firebase Realtime Database (sem barra no final)
    // Exemplo: "https://treinabot-licencas-default-rtdb.firebaseio.com"
    // =========================================================================
    private const val FIREBASE_DB_URL = "https://treinabot-licencas-default-rtdb.firebaseio.com"

    // Link de renovação (WhatsApp, Kiwify, Mercado Pago, etc.)
    const val PIX_KEY = "19989626108"
    const val PIX_KEY_DISPLAY = "(19) 98962-6108"
    const val PIX_VALUE = "R$ 2,00"
    const val RENEW_URL = "https://wa.me/5519989626108?text=Ol%C3%A1!%20Fiz%20o%20Pix%20de%20R%24%202%2C00%20do%20100Treinamento.%20Segue%20o%20comprovante%20para%20liberar%20minha%20chave!"
    const val SUPPORT_URL = "https://wa.me/5519989626108?text=Ol%C3%A1!%20Preciso%20de%20suporte%20no%20100Treinamento."

    private const val PREFS_NAME = "treinabot_license_prefs"
    private const val KEY_LICENSE = "license_key"
    private const val KEY_EXPIRES = "license_expires"
    private const val KEY_VALID = "license_valid"

    data class LicenseResult(
        val valid: Boolean,
        val message: String,
        val expiresAt: String = ""
    )

    fun getSavedKey(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_LICENSE, "") ?: ""
    }

    fun getSavedExpires(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_EXPIRES, "") ?: ""
    }

    fun isCachedValid(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_VALID, false)
    }

    fun getDeviceId(context: Context): String {
        return Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            ?: "unknown-device"
    }

    private fun saveState(context: Context, key: String, valid: Boolean, expiresAt: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_LICENSE, key)
            .putBoolean(KEY_VALID, valid)
            .putString(KEY_EXPIRES, expiresAt)
            .apply()
    }

    /**
     * Valida a chave de licença no Firebase Realtime Database (em thread separada).
     * Estrutura esperada no Firebase em /licenses/<CHAVE>:
     * {
     *   "active": true,
     *   "expiresAt": "2027-01-22",
     *   "deviceId": ""
     * }
     */
    fun validateLicenseAsync(
        context: Context,
        rawKey: String,
        callback: (LicenseResult) -> Unit
    ) {
        val key = rawKey.trim().uppercase(Locale.ROOT).replace(Regex("[^A-Z0-9_-]"), "")
        if (key.isEmpty()) {
            saveState(context, "", false, "")
            callback(LicenseResult(false, "Digite sua chave de licença."))
            return
        }

        if (FIREBASE_DB_URL.contains("SEU-PROJETO")) {
            // Modo de aviso caso ainda não tenha colado a URL do Firebase
            saveState(context, key, false, "")
            callback(LicenseResult(false, "Configure a URL do Firebase no LicenseManager.kt"))
            return
        }

        Thread {
            val result = validateSync(context, key)
            callback(result)
        }.start()
    }

    private fun validateSync(context: Context, key: String): LicenseResult {
        return try {
            val endpoint = "$FIREBASE_DB_URL/licenses/$key.json"
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
            }

            val code = conn.responseCode
            if (code != 200) {
                conn.disconnect()
                return LicenseResult(false, "Erro ao conectar ao servidor ($code).")
            }

            // Usa a data do servidor HTTP para impedir fraude alterando o relógio do celular
            val serverDateMillis = conn.date.takeIf { it > 0L } ?: System.currentTimeMillis()
            val body = conn.inputStream.bufferedReader().use { it.readText() }.trim()
            conn.disconnect()

            if (body == "null" || body.isEmpty()) {
                saveState(context, key, false, "")
                return LicenseResult(false, "Chave inválida ou não encontrada.")
            }

            val json = JSONObject(body)
            val active = json.optBoolean("active", false)
            val expiresAt = json.optString("expiresAt", "").trim()
            val boundDeviceId = json.optString("deviceId", "").trim()

            if (!active) {
                saveState(context, key, false, expiresAt)
                return LicenseResult(false, "Licença suspensa ou inativa.")
            }

            if (expiresAt.isEmpty() || isExpired(expiresAt, serverDateMillis)) {
                saveState(context, key, false, expiresAt)
                return LicenseResult(false, "Assinatura vencida ($expiresAt).", expiresAt)
            }

            val myDeviceId = getDeviceId(context)
            if (boundDeviceId.isEmpty()) {
                // Primeiro uso: vincula a chave a este aparelho no Firebase
                bindDeviceToFirebase(key, myDeviceId)
            } else if (boundDeviceId != myDeviceId) {
                saveState(context, key, false, expiresAt)
                return LicenseResult(false, "Chave já vinculada a outro aparelho.")
            }

            saveState(context, key, true, expiresAt)
            LicenseResult(true, "Assinatura ativa até $expiresAt ✅", expiresAt)
        } catch (e: Exception) {
            LicenseResult(false, "Sem internet ou erro de rede: ${e.message?.take(30)}")
        }
    }

    private fun bindDeviceToFirebase(key: String, deviceId: String) {
        try {
            val endpoint = "$FIREBASE_DB_URL/licenses/$key.json"
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "PATCH"
                connectTimeout = 6000
                readTimeout = 6000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            val payload = JSONObject().put("deviceId", deviceId).toString()
            OutputStreamWriter(conn.outputStream).use { it.write(payload) }
            conn.responseCode
            conn.disconnect()
        } catch (_: Exception) {
        }
    }

    private fun isExpired(expiresAt: String, serverNowMillis: Long): Boolean {
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("America/Sao_Paulo")
            }
            val expDate = sdf.parse(expiresAt) ?: return true
            // Válido até o final do dia de vencimento (23:59:59)
            val expEndOfDay = expDate.time + (24L * 60L * 60L * 1000L) - 1000L
            serverNowMillis > expEndOfDay
        } catch (_: Exception) {
            true
        }
    }
}

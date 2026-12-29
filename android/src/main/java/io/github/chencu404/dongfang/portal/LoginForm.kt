package io.github.chencu404.dongfang.portal

import io.github.chencu404.dongfang.model.Problem
import io.github.chencu404.dongfang.model.reject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.FormBody
import org.jsoup.nodes.Document
import java.math.BigInteger
import java.nio.CharBuffer
import java.security.KeyFactory
import java.security.PublicKey
import java.security.spec.RSAPublicKeySpec
import java.util.Base64
import javax.crypto.Cipher

internal class LoginForm private constructor(
    private val token: String,
    private val language: String,
    private val device: String?,
    private val passwordFields: Int,
    val captcha: Boolean
) {
    fun body(id: String, password: CharArray, code: String, key: PublicKey): FormBody {
        if (captcha && code.isBlank()) reject(Problem.CAPTCHA)
        val encrypted = encrypt(password, key)
        val form = FormBody.Builder().add("csrftoken", token).add("language", language)
        if (device != null) form.add("ydType", device)
        form.add("yhm", id)
        // The school's form contains a hidden and a visible input with the same name.
        repeat(passwordFields) { form.add("mm", encrypted) }
        if (captcha) form.add("yzm", code.trim())
        return form.build()
    }

    companion object {
        fun from(page: Document, forceCaptcha: Boolean = false): LoginForm {
            fun value(id: String) = page.getElementById(id)?.attr("value")?.trim()
            if (value("userPolicyOn") == "1" || value("dxsyrz") == "1" ||
                value("mmsrddcshkzfs") == "1" || !value("authJwglxtLoginURL").isNullOrBlank()) {
                reject(Problem.SECOND_FACTOR)
            }
            val form = page.selectFirst("form:has(input[name=yhm]):has(input[name=mm])")
                ?: reject(Problem.AUTH_FORMAT)
            if (!form.attr("method").equals("post", true) ||
                form.attr("action").substringBefore('?') !in setOf("/jwglxt/xtgl/login_slogin.html", "login_slogin.html") ||
                value("mmsfjm") != "1") reject(Problem.AUTH_FORMAT)
            val token = form.selectFirst("input[name=csrftoken]")?.attr("value")
                ?.takeIf { it.isNotBlank() && it.length < 4096 } ?: reject(Problem.AUTH_FORMAT)
            val count = form.select("input[name=mm]").size
            if (count !in 1..2) reject(Problem.AUTH_FORMAT)
            val challenge = form.selectFirst("input[name=yzm]")
            val container = page.getElementById("yzmDiv") ?: challenge
            val hidden = container?.attr("style")?.replace(" ", "")?.contains("display:none") == true ||
                container?.hasAttr("hidden") == true || container?.hasClass("hide") == true
            if (forceCaptcha && challenge == null) reject(Problem.SECOND_FACTOR)
            return LoginForm(
                token, form.selectFirst("input[name=language]")?.attr("value") ?: "zh_CN",
                form.selectFirst("input[name=ydType]")?.attr("value"), count,
                forceCaptcha || (challenge != null && !hidden)
            )
        }

        fun publicKey(raw: String): PublicKey {
            try {
                val key = Json.parseToJsonElement(raw) as JsonObject
                fun part(name: String): BigInteger {
                    val base64 = key.field(name) ?: reject(Problem.AUTH_FORMAT)
                    require(base64.length <= 2048)
                    return BigInteger(1, Base64.getDecoder().decode(base64))
                }
                val spec = RSAPublicKeySpec(part("modulus"), part("exponent"))
                return KeyFactory.getInstance("RSA").generatePublic(spec)
            } catch (_: Exception) {
                reject(Problem.AUTH_FORMAT)
            }
        }

        // Match the school's published form using the system provider, always inside verified HTTPS.
        private fun encrypt(chars: CharArray, key: PublicKey): String {
            val buffer = Charsets.UTF_8.encode(CharBuffer.wrap(chars))
            val bytes = ByteArray(buffer.remaining())
            buffer.get(bytes)
            if (buffer.hasArray()) buffer.array().fill(0)
            try {
                val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
                cipher.init(Cipher.ENCRYPT_MODE, key)
                return Base64.getEncoder().encodeToString(cipher.doFinal(bytes))
            } catch (_: Exception) {
                reject(Problem.AUTH_FORMAT)
            } finally {
                bytes.fill(0)
            }
        }
    }
}

package expo.modules.contractnotifications

import android.content.Context
import android.content.pm.ApplicationInfo
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Independent background credentials: encrypted with Android Keystore, never in WorkManager input. */
object PaymentBackgroundSession {
  private const val KEY = "contract-payment-background-v1"
  private val cleanup = Executors.newSingleThreadExecutor()
  private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "payment-background.enc"))
  private fun key(): SecretKey {
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    (store.getKey(KEY, null) as? SecretKey)?.let { return it }
    return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
      init(KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
    }.generateKey()
  }
  @Synchronized fun read(context: Context): JSONObject? {
    val storage = file(context)
    if (!storage.baseFile.exists()) return null
    val bytes = storage.readFully()
    require(bytes.size > 28)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
    return JSONObject(String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8))
  }
  @Synchronized private fun write(context: Context, session: JSONObject) {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, key())
    val bytes = cipher.iv + cipher.doFinal(session.toString().toByteArray(Charsets.UTF_8))
    val storage = file(context)
    val out = storage.startWrite()
    try { out.write(bytes); storage.finishWrite(out) }
    catch (failure: Exception) { storage.failWrite(out); throw failure }
  }
  fun install(context: Context, owner: String, apiUrl: String, tokens: JSONObject) {
    val uri = URI(apiUrl)
    val debug = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    require(uri.host != null && uri.userInfo == null && (uri.scheme == "https" || (debug && uri.scheme == "http")))
    require(owner.startsWith("$apiUrl|") && tokens.getString("accessToken").isNotBlank() && tokens.getString("refreshToken").isNotBlank())
    val accepted = PaymentCaptureStore.forOwner(context, owner) {
      if (!PaymentCaptureStore.state(context).optBoolean("enabled")) false else {
        clear(context)
        write(context, JSONObject().put("owner", owner).put("apiUrl", apiUrl.trimEnd('/'))
          .put("generation", UUID.randomUUID().toString()).put("accessToken", tokens.getString("accessToken"))
          .put("refreshToken", tokens.getString("refreshToken")))
        true
      }
    }
    if (!accepted) revoke(context, apiUrl, tokens.getString("refreshToken"))
  }
  @Synchronized fun replace(context: Context, generation: String, tokens: JSONObject): Boolean {
    val saved = read(context) ?: return false
    if (saved.getString("generation") != generation) return false
    saved.put("accessToken", tokens.getString("accessToken")).put("refreshToken", tokens.getString("refreshToken"))
    write(context, saved)
    return true
  }
  @Synchronized fun clear(context: Context) {
    val saved = try { read(context) } catch (_: Exception) { null }
    file(context).delete()
    if (saved != null) revoke(context, saved.getString("apiUrl"), saved.getString("refreshToken"))
  }
  fun revoke(context: Context, apiUrl: String, refreshToken: String) {
    cleanup.execute {
      try { PaymentBackgroundHttp.send(apiUrl, "/auth/logout", null, JSONObject().put("refreshToken", refreshToken)) }
      catch (_: Exception) { /* Match normal logout: credentials are removed locally even when offline. */ }
    }
  }
}

class PaymentHttpException(val status: Int) : Exception(
  if (status == 401 || status == 403) "백그라운드 로그인이 만료됐어요. 앱을 열어 다시 연결해 주세요."
  else "결제 전송에 실패했어요 ($status).")

object PaymentBackgroundHttp {
  fun send(apiUrl: String, path: String, token: String?, body: JSONObject? = null): JSONObject {
    val connection = URI(apiUrl.trimEnd('/') + path).toURL().openConnection() as HttpURLConnection
    try {
      connection.connectTimeout = 15000
      connection.readTimeout = 20000
      connection.instanceFollowRedirects = false
      connection.setRequestProperty("Accept", "application/json")
      if (token != null) connection.setRequestProperty("Authorization", "Bearer $token")
      if (body != null) {
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
      }
      val status = connection.responseCode
      if (status !in 200..299) throw PaymentHttpException(status)
      val text = connection.inputStream.bufferedReader().use { it.readText() }
      return if (text.isBlank()) JSONObject() else JSONObject(text)
    } finally { connection.disconnect() }
  }
}

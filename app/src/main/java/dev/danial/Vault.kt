package dev.danial

import android.content.Context
import android.security.keystore.*
import android.util.Base64
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec
import java.security.KeyStore
import java.net.URL
import org.json.*
import androidx.compose.runtime.*
import androidx.compose.material3.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation

class Vault(ctx:Context) {
    private val settings=ctx.getSharedPreferences("endpoint",0)
    val base get()=settings.getString("base","https://api.openai.com/v1")!!
    val model get()=settings.getString("model","")!!
    private fun key():SecretKey {
        val store=KeyStore.getInstance("AndroidKeyStore").apply {load(null)}
        return store.getKey("chat",null) as? SecretKey ?: KeyGenerator.getInstance("AES","AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("chat",KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun save(endpoint:String,model:String,secret:String) {
        val url=URL(endpoint)
        require(url.protocol=="https" && url.host.isNotBlank() && url.userInfo==null && url.query==null && url.ref==null)
        require(secret.isNotBlank() && model.isNotBlank())
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key())
        cipher.updateAAD(endpoint.toByteArray())
        val data=cipher.iv+cipher.doFinal(secret.toByteArray())
        settings.edit().putString("base",endpoint).putString("model",model)
            .putString("data",Base64.encodeToString(data,Base64.NO_WRAP)).apply()
    }
    fun clear() {settings.edit().clear().apply()}
    fun chat(messages:JSONArray):JSONObject {
        val endpoint=base
        val data=Base64.decode(settings.getString("data",null) ?: error("Configure API"),Base64.NO_WRAP)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,data,0,12))
        cipher.updateAAD(endpoint.toByteArray())
        val token=String(cipher.doFinal(data,12,data.size-12),Charsets.UTF_8)
        val body=JSONObject().put("model",model).put("messages",messages)
        val options=JSONObject().put("body",body).put("headers",JSONObject().put("Authorization","Bearer $token"))
        return try {
            val response=request(JSONArray().put("post").put(endpoint.trimEnd('/')+"/chat/completions").put(options))
            response.put("body",response.getString("body").replace(token,"[hidden]"))
        } catch (_:Exception) {error("Chat request failed")}
    }
}

@Composable fun ApiSettings(fa:Boolean) {
    val context=LocalContext.current
    val vault=remember {Vault(context)}
    var url by remember {mutableStateOf(vault.base)}
    var model by remember {mutableStateOf(vault.model)}
    var key by remember {mutableStateOf("")}
    var message by remember {mutableStateOf("")}
    OutlinedTextField(url,{url=it},label={Text("Base URL")},singleLine=true)
    OutlinedTextField(model,{model=it},label={Text("Model")},singleLine=true)
    OutlinedTextField(key,{key=it},label={Text("API key")},singleLine=true,visualTransformation=PasswordVisualTransformation())
    Strip {
        Button({message=runCatching {vault.save(url,model,key);key="";if(fa)"ذخیره شد" else "Saved"}
            .getOrElse {if(fa)"خطا در ذخیره" else "Save failed"}}) {Text(if(fa)"ذخیره" else "Save")}
        TextButton({vault.clear();key="";model="";url=vault.base;message=""}) {Text(if(fa)"حذف کلید" else "Clear key")}
    }
    Text(message)
}

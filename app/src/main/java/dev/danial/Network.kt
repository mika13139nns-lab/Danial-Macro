package dev.danial

import org.json.*
import java.net.URL
import javax.net.ssl.HttpsURLConnection

fun request(a: JSONArray): JSONObject {
    val url = URL(a.getString(1))
    require(url.protocol=="https" && url.userInfo==null)
    return exchange(a,url.openConnection() as HttpsURLConnection)
}

internal fun exchange(a:JSONArray,c:java.net.HttpURLConnection): JSONObject {
    try {
        val options = a.getJSONObject(2)
        c.requestMethod = a.getString(0).uppercase().also { require(it in listOf("POST","PUT","GET","DELETE")) }
        c.instanceFollowRedirects = false
        c.connectTimeout = options.optInt("timeout",15000).coerceIn(100,60000)
        c.readTimeout = c.connectTimeout
        c.setRequestProperty("Content-Type","application/json")
        options.optJSONObject("headers")?.let { h -> h.keys().forEach { c.setRequestProperty(it,h.getString(it)) } }
        if (options.has("body")) {
            require(c.requestMethod!="GET")
            c.doOutput = true
            c.outputStream.use { it.write(options.get("body").toString().toByteArray()) }
        }
        val status = c.responseCode
        val stream = if (status>=400) c.errorStream else c.inputStream
        val body = stream?.bufferedReader()?.use { reader ->
            val buf = CharArray(4096)
            buildString {
                while (true) {
                    val n = reader.read(buf)
                    if (n<0) break
                    require(length+n<=2000000)
                    append(buf,0,n)
                }
            }
        }
        return JSONObject().put("status",status).put("body",body.orEmpty())
    } finally { c.disconnect() }
}

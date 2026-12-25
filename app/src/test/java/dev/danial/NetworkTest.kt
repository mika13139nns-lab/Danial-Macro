package dev.danial

import okhttp3.mockwebserver.*
import java.net.*
import org.json.*
import org.junit.Assert.*
import org.junit.Test

class NetworkTest {
    @Test fun rejectCleartext() {
        assertThrows(IllegalArgumentException::class.java) {
            request(JSONArray().put("get").put("http://localhost").put(JSONObject()))
        }
    }

    @Test fun localTransport() {
        val server=MockWebServer()
        server.start()
        try {
            val url=server.url("/echo").toUrl()
            for(method in listOf("GET","POST","PUT","DELETE")) {
                val opts=JSONObject().put("headers",JSONObject().put("X-Test","ok"))
                val body=if(method=="GET") "" else """{"n":1}"""
                if(body.isNotEmpty()) opts.put("body",JSONObject(body))
                server.enqueue(MockResponse().setBody("ok"))
                val result=exchange(JSONArray().put(method).put(url.toString()).put(opts),
                    url.openConnection(Proxy.NO_PROXY) as HttpURLConnection)
                assertEquals(200,result.getInt("status"))
                assertEquals("ok",result.getString("body"))
                val received=server.takeRequest()
                assertEquals(method,received.method)
                assertEquals("ok",received.getHeader("X-Test"))
                assertEquals(body,received.body.readUtf8())
            }
        } finally { server.shutdown() }
    }
}

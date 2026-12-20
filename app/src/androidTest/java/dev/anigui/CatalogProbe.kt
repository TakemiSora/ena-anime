package dev.anigui

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Explicit live probe. No browser headers, credentials, or page scripts. */
class CatalogProbe : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        if (arguments?.getString("live") == "true") start()
        else finish(Activity.RESULT_CANCELED, Bundle())
    }

    override fun onStart() {
        val result = Bundle()
        val connection = URL("https://miruro.cx/search?q=Frieren")
            .openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 10000
            connection.readTimeout = 15000
            connection.useCaches = false
            val status = connection.responseCode
            result.putInt("http", status)
            val stream = if (status >= 400) connection.errorStream else connection.inputStream
            val page = stream?.bufferedReader()?.use { reader ->
                val buffer = CharArray(4 * 1024 * 1024)
                var used = 0
                while (used < buffer.size) {
                    val count = reader.read(buffer, used, buffer.size - used)
                    if (count < 0) break
                    used += count
                }
                String(buffer, 0, used)
            }.orEmpty()
            val title = Regex("(?i)<title[^>]*>([^<]{1,160})</title>").find(page)
            result.putString("title", title?.groupValues?.get(1)?.trim())
            result.putBoolean("blockedMessage", "Sorry, you have been blocked" in page)
            result.putInt("charsRead", page.length)
            val items = page.substringAfterLast("items:[", "").substringBefore("],entityItems:", "")
            val records = items.split("},{id:").count {
                "external_ids:{" in it && "title:{" in it && "format:" in it
            }
            result.putInt("records", records)
            result.putBoolean("catalogMarker", records > 0)
        } catch (failure: IOException) {
            result.putString("transportError", failure.javaClass.simpleName)
        } finally {
            connection.disconnect()
        }
        finish(if (result.getInt("http") == 200 && result.getBoolean("catalogMarker"))
            Activity.RESULT_OK else Activity.RESULT_CANCELED, result)
    }
}

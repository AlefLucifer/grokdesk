package tech.malibu.assistant

import org.json.JSONObject
import java.util.Locale

/** Malibu media endpoints: image generation + async video jobs (OpenAI-shaped). */
object Media {

    data class MediaModel(
        val id: String,
        val sizes: List<String>,
        val qualities: List<String>,
        val seconds: List<String>,
        val maxImages: Int
    )

    /** GET /v1/models filtered by modality ("image" / "video"). */
    fun models(baseUrl: String, key: String, modality: String): List<MediaModel> {
        val r = Web.get("$baseUrl/models", key)
        if (r.code !in 200..299) throw ApiException(r.code, Api.humanError(r.code, r.text()))
        val o = JSONObject(r.text())
        val data = o.optJSONArray("data") ?: return emptyList()
        val out = mutableListOf<MediaModel>()
        for (i in 0 until data.length()) {
            val m = data.optJSONObject(i) ?: continue
            val mod = m.optString("modality")
            if (mod.isNotEmpty() && mod != modality) continue
            if (mod.isEmpty() && !m.has("capabilities")) continue
            val caps = m.optJSONObject("capabilities")
            val id = m.optString("id")
            if (id.isEmpty()) continue
            val sizes = jsonStrList(caps?.optJSONArray("sizes"))
            val quals = jsonStrList(caps?.optJSONArray("qualities"))
            val secs = jsonStrList(caps?.optJSONArray("seconds"))
            val maxImg = caps?.optInt("max_images", 1) ?: 1
            if (mod == modality || (modality == "image" && sizes.isNotEmpty()) ||
                (modality == "video" && secs.isNotEmpty())
            ) {
                out.add(MediaModel(id, sizes, quals, secs, maxImg.coerceAtMost(16)))
            }
        }
        return out
    }

    private fun jsonStrList(arr: org.json.JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) out.add(arr.optString(i))
        return out
    }

    /** POST /v1/images/generations → decoded PNG/JPEG bytes. */
    fun generateImage(
        baseUrl: String,
        key: String,
        model: String,
        prompt: String,
        n: Int,
        size: String,
        quality: String?
    ): List<ByteArray> {
        val body = JSONObject()
        body.put("model", model)
        body.put("prompt", prompt.take(4000))
        body.put("n", n.coerceIn(1, 16))
        body.put("size", size)
        body.put("response_format", "b64_json")
        if (!quality.isNullOrEmpty()) body.put("quality", quality)
        val r = Web.postJson("$baseUrl/images/generations", key, body.toString())
        if (r.code !in 200..299) throw ApiException(r.code, Api.humanError(r.code, r.text()))
        val o = JSONObject(r.text())
        val data = o.optJSONArray("data") ?: throw ApiException(500, "پاسخ تصویر نامعتبر بود")
        val out = mutableListOf<ByteArray>()
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val b64 = item.optString("b64_json")
            if (b64.isNotEmpty()) out.add(android.util.Base64.decode(b64, android.util.Base64.DEFAULT))
        }
        if (out.isEmpty()) throw ApiException(500, "تصویری در پاسخ نبود")
        return out
    }

    // ---------------- video jobs ----------------

    fun createVideo(baseUrl: String, key: String, model: String, prompt: String, size: String, seconds: String): JSONObject {
        val body = JSONObject()
        body.put("model", model)
        body.put("prompt", prompt)
        if (size.isNotEmpty()) body.put("size", size)
        if (seconds.isNotEmpty()) body.put("seconds", seconds)
        val r = Web.postJson("$baseUrl/videos", key, body.toString())
        if (r.code !in 200..299) throw ApiException(r.code, Api.humanError(r.code, r.text()))
        return JSONObject(r.text())
    }

    fun videoStatus(baseUrl: String, key: String, id: String): JSONObject {
        val r = Web.get("$baseUrl/videos/$id", key)
        if (r.code !in 200..299) throw ApiException(r.code, Api.humanError(r.code, r.text()))
        return JSONObject(r.text())
    }

    fun videoContent(baseUrl: String, key: String, id: String): ByteArray {
        val r = Web.request("GET", "$baseUrl/videos/$id/content", key, readTimeout = 300_000)
        if (r.code !in 200..299) throw ApiException(r.code, Api.humanError(r.code, r.text()))
        return r.body
    }

    fun videoList(baseUrl: String, key: String, limit: Int = 10): JSONObject {
        val r = Web.get("$baseUrl/videos?limit=$limit", key)
        if (r.code !in 200..299) throw ApiException(r.code, Api.humanError(r.code, r.text()))
        return JSONObject(r.text())
    }

    fun fmtErr(e: Exception): String = when (e) {
        is ApiException -> e.message ?: Api.humanError(e.code, "")
        else -> Api.netError(e)
    }

    fun guessImageModel(): String = "gpt-image-1"
    fun guessVideoModel(): String = "sora-2"

    fun defaultSize(modality: String): String =
        if (modality == "video") "1280x720" else "1024x1024"

    fun localeHint(): String = Locale.getDefault().toString()
}

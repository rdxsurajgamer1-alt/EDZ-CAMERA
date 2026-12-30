package com.rdx.camerapro.processing

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

object GeminiImageEditor {

    fun buildPrompt(blurPercent: Int): String {
        val p = blurPercent.coerceIn(0, 100)
        val strength = when {
            p <= 25 -> "subtle"
            p <= 55 -> "natural"
            p <= 75 -> "strong"
            else -> "heavy"
        }
        return "Remove all pimples and acne, smooth the facial skin, denoise the photo, " +
            "and apply a $strength $p% background blur to this photo while keeping the person " +
            "in sharp focus, without changing identity, clothing, or pose."
    }

    fun editPhoto(
        source: Bitmap,
        blurPercent: Int,
        apiKey: String,
        model: String = "gemini-nano-banana-2.1"
    ): Result<Bitmap> {
        return try {
            val scaled = downscaleIfNeeded(source, 1280)
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 88, baos)
            if (scaled != source) scaled.recycle()
            val base64Img = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)

            val prompt = buildPrompt(blurPercent)
            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/" +
                "$model:generateContent?key=$apiKey"

            val payload = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().apply {
                    put("parts", JSONArray()
                        .put(JSONObject().put("text", prompt))
                        .put(JSONObject().put("inline_data", JSONObject().apply {
                            put("mime_type", "image/jpeg")
                            put("data", base64Img)
                        }))
                    )
                }))
                put("generationConfig", JSONObject().apply {
                    put("responseModalities", JSONArray().put("IMAGE").put("TEXT"))
                })
            }

            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 25000
                readTimeout = 60000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }

            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
            conn.disconnect()

            if (code !in 200..299) {
                val msg = try {
                    JSONObject(body).optJSONObject("error")?.optString("message") ?: "HTTP $code"
                } catch (_: Exception) {
                    "HTTP $code"
                }
                return Result.failure(Exception(msg))
            }

            val json = JSONObject(body)
            val candidates = json.optJSONArray("candidates")
                ?: return Result.failure(Exception("No image returned by Gemini"))
            val parts = candidates.getJSONObject(0)
                .optJSONObject("content")
                ?.optJSONArray("parts")
                ?: return Result.failure(Exception("Empty Gemini response"))

            for (i in 0 until parts.length()) {
                val part = parts.getJSONObject(i)
                val inline = part.optJSONObject("inlineData") ?: part.optJSONObject("inline_data")
                val data = inline?.optString("data")
                if (!data.isNullOrEmpty()) {
                    val bytes = Base64.decode(data, Base64.DEFAULT)
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    if (bmp != null) return Result.success(bmp)
                }
            }
            Result.failure(Exception("Gemini returned text only (no edited image)"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun downscaleIfNeeded(src: Bitmap, maxSide: Int): Bitmap {
        val m = maxOf(src.width, src.height)
        if (m <= maxSide) return src
        val ratio = maxSide.toFloat() / m.toFloat()
        val w = (src.width * ratio).toInt().coerceAtLeast(1)
        val h = (src.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }
}

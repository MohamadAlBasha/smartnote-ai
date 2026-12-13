package com.smartnote.app.data

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.gson.Gson
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

class ApiError(message: String) : Exception(message)

object ApiClient {
    private var builtFor: String? = null
    private var api: SmartNoteApi? = null

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            // OCR, summaries and quizzes call an AI model and can take a while
            .readTimeout(180, TimeUnit.SECONDS)
            .writeTimeout(180, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val token = Session.token.value
                val request = if (token != null) {
                    chain.request().newBuilder().header("Authorization", "Bearer $token").build()
                } else chain.request()
                chain.proceed(request)
            }
            .build()
    }

    /** Rebuilt automatically when the server address changes. */
    fun api(): SmartNoteApi {
        val url = Session.serverUrl
        val current = api
        if (current != null && builtFor == url) return current
        val created = Retrofit.Builder()
            .baseUrl("$url/")
            .client(http)
            .addConverterFactory(GsonConverterFactory.create(Gson()))
            .build()
            .create(SmartNoteApi::class.java)
        api = created
        builtFor = url
        return created
    }
}

/**
 * Runs an API call and turns failures into readable messages.
 * A 401 on a signed-in session signs the student out.
 */
suspend fun <T> apiCall(block: suspend SmartNoteApi.() -> T): Result<T> = try {
    Result.success(ApiClient.api().block())
} catch (e: CancellationException) {
    throw e
} catch (e: HttpException) {
    val body = try { e.response()?.errorBody()?.string() } catch (ignored: Exception) { null }
    val message = try {
        body?.let { JsonParser.parseString(it).asJsonObject.get("error")?.asString }
    } catch (ignored: Exception) { null }
    if (e.code() == 401 && Session.token.value != null) Session.signOut()
    Result.failure(ApiError(message ?: "The server returned an error (${e.code()})."))
} catch (e: IOException) {
    Result.failure(ApiError("Can't reach the server at ${Session.serverUrl}. Check that the backend is running."))
} catch (e: Exception) {
    Result.failure(ApiError(e.message ?: "Something went wrong."))
}

const val DOCX_MIME = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

/** Stored page URLs end in their file type; only real images can be shown as pictures. */
fun isImageUrl(url: String): Boolean =
    Regex("\\.(jpe?g|png|webp|heic|heif)$", RegexOption.IGNORE_CASE).containsMatchIn(url)

fun fileLabel(url: String): String = when {
    url.endsWith(".pdf", ignoreCase = true) -> "PDF"
    url.endsWith(".docx", ignoreCase = true) -> "Word"
    else -> "File"
}

fun String.toTextBody(): RequestBody = toRequestBody("text/plain".toMediaType())

/** Reads a photo/PDF picked on the phone into an upload part. Large photos are scaled down. */
suspend fun uriToPart(resolver: ContentResolver, uri: Uri, field: String, index: Int): MultipartBody.Part =
    withContext(Dispatchers.IO) {
        val mime = resolver.getType(uri) ?: "image/jpeg"
        var bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw ApiError("Couldn't open one of the pages. Try adding it again.")
        var type = mime
        if (mime.startsWith("image/") && bytes.size > 10 * 1024 * 1024) {
            bytes = downscale(bytes)
            type = "image/jpeg"
        }
        val ext = when {
            type == "application/pdf" -> "pdf"
            type == DOCX_MIME -> "docx"
            type == "image/png" -> "png"
            type == "image/webp" -> "webp"
            type.contains("heic") || type.contains("heif") -> "heic"
            else -> "jpg"
        }
        MultipartBody.Part.createFormData(field, "page_${index + 1}.$ext", bytes.toRequestBody(type.toMediaTypeOrNull()))
    }

private fun downscale(bytes: ByteArray, maxSide: Int = 2400): ByteArray {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        ?: return bytes
    val out = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
    bitmap.recycle()
    return out.toByteArray()
}

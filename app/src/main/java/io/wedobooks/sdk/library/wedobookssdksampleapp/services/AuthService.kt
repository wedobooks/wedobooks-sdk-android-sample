package io.wedobooks.sdk.library.wedobookssdksampleapp.services

import android.util.Log
import io.wedobooks.sdk.WeDoBooksSdk
import io.wedobooks.sdk.library.wedobookssdksampleapp.Constants
import io.wedobooks.sdk.library.wedobookssdksampleapp.utils.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

private const val TAG = "AuthService"
class AuthService private constructor() {

    companion object {
        val instance = AuthService()
    }
    private val client = OkHttpClient()
    private val _currentUser = MutableStateFlow(WeDoBooksSdk.userOperations.currentUserId)
    val currentUser = _currentUser.asStateFlow()

    suspend fun getToken(uid: String): String? {
        return withContext(Dispatchers.IO) {
            val jsonBody = JSONObject().put(
                "uid", uid
            )
            val mediaType = "application/json".toMediaType()
            val body = jsonBody.toString().toRequestBody(mediaType)

            val request = Request.Builder()
                .url(Constants.CUSTOM_TOKEN_URL)
                .post(body)
                .addHeader("Content-Length", "${body.contentLength()}")
                .addHeader("Connection", "close")
                .build()
            client.newCall(request).await().use { response ->
                val text = response.body?.string().orEmpty()
                Log.d(TAG, "token response ${response.code}: $text")
                // An unknown uid is answered with plain text, not JSON.
                runCatching { JSONObject(text).getString("token") }.getOrNull()
            }
        }
    }

    suspend fun tokenLogin(token: String): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            val result = WeDoBooksSdk.userOperations.signInWithToken(token)
            result.onSuccess { isSignedIn ->
                _currentUser.value = if (isSignedIn) {
                    WeDoBooksSdk.userOperations.currentUserId
                } else {
                    null
                }
            }
            result
        }
    }

    fun logout() {
        WeDoBooksSdk.userOperations.signOut()
        _currentUser.value = null
    }
}

package io.wedobooks.sdk.library.wedobookssdksampleapp.viewmodels

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import io.wedobooks.sdk.library.wedobookssdksampleapp.environment.AppEnvironment
import io.wedobooks.sdk.library.wedobookssdksampleapp.services.AuthService
import io.wedobooks.sdk.library.wedobookssdksampleapp.storage.SampleStores
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.map
import java.io.IOException

private const val TAG = "LoginViewModel"

class LoginViewModel : ViewModel() {

    private val authService = AuthService.instance
    private val envId get() = AppEnvironment.current.id

    val isLoggedIn = authService.currentUser.map { it != null }
    val isLoading = mutableStateOf(false)
    var errorMessage by mutableStateOf<String?>(null)
        private set

    /** UIDs that have signed in successfully in this environment, newest first. */
    var rememberedUids by mutableStateOf(SampleStores.userIds.all(envId))
        private set

    val mostRecentUid: String? get() = rememberedUids.firstOrNull()

    /**
     * Signs in as [uid], remembering it only if the sign-in succeeds.
     *
     * @return true when signed in.
     */
    suspend fun login(uid: String): Boolean {
        val trimmed = uid.trim()
        if (trimmed.isEmpty()) return false

        isLoading.value = true
        errorMessage = null
        return try {
            val token = authService.getToken(trimmed)
            if (token == null) {
                errorMessage = "Could not sign in. Check the user ID."
                false
            } else {
                val result = authService.tokenLogin(token)
                val signedIn = result.getOrDefault(false)
                if (signedIn) {
                    SampleStores.userIds.remember(envId, trimmed)
                    rememberedUids = SampleStores.userIds.all(envId)
                } else {
                    errorMessage = "Sign-in failed" +
                        result.exceptionOrNull()?.message?.let { ": $it" }.orEmpty()
                }
                signedIn
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.d(TAG, "login failed", e)
            errorMessage = "Could not reach the server. Check your connection."
            false
        } catch (e: Exception) {
            Log.d(TAG, "login failed", e)
            errorMessage = "Sign-in failed: ${e.message ?: e.javaClass.simpleName}"
            false
        } finally {
            isLoading.value = false
        }
    }

    fun clearError() {
        errorMessage = null
    }

    fun forgetUid(uid: String) {
        SampleStores.userIds.forget(envId, uid)
        rememberedUids = SampleStores.userIds.all(envId)
    }
}

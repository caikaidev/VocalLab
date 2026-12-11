package im.kaiye.vocalab.core

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import im.kaiye.vocalab.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val TAG = "Auth"

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()
    scope.launch {
        try {
            val activityContext = context.findActivity() ?: context
            val cred = credentialManager.getCredential(activityContext, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(token, null)
                ).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onAuthError("Google 登录配置缺失：未找到 default_web_client_id")
        return
    }
    val activity = context.findActivity()
    if (activity == null) {
        onAuthError("无法获取当前 Activity 上下文，请重试。")
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()
    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(token, null)
                ).await()
                onAuthSuccess()
            } else {
                onAuthError("收到未知类型的登录凭证")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: Exception) {
            Log.e(TAG, "Google Sign-In failed", e)
            onAuthError(e.localizedMessage ?: "Google 登录失败，请重试")
        }
    }
}

fun signInAnonymouslyForDirectKey(
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope
) {
    scope.launch {
        try {
            if (Firebase.auth.currentUser == null) {
                Firebase.auth.signInAnonymously().await()
            }
            onAuthSuccess()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Anonymous Sign-In failed", e)
            val detail = e.localizedMessage?.takeIf { it.isNotBlank() }
            onAuthError(
                if (detail != null) {
                    "匿名登录失败：$detail"
                } else {
                    "匿名登录失败，请检查网络连接后重试"
                }
            )
        }
    }
}

fun signOutUser(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(TAG, "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}

/**
 * A different signed-in uid (or signing out) means the user-scoped ViewModel must be rebuilt;
 * the same uid (initial callback, token refresh, account linking) keeps it.
 */
fun shouldClearSessionViewModels(previousUid: String?, nextUid: String?): Boolean =
    previousUid != null && previousUid != nextUid

/**
 * Upgrades the current anonymous account (Key / relay sign-in) to a Google account with
 * `linkWithCredential`, keeping the same uid so every cloud record stays reachable.
 */
fun linkAnonymousAccountWithGoogle(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onLinked: () -> Unit,
    onError: (String) -> Unit,
    onCancelled: () -> Unit = {}
) {
    val user = Firebase.auth.currentUser
    if (user == null) {
        onError("当前未登录，无法绑定 Google 账号。")
        return
    }
    if (!user.isAnonymous) {
        onLinked()
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onError("Google 登录配置缺失：未找到 default_web_client_id，暂时无法绑定。")
        return
    }
    val activity = context.findActivity()
    if (activity == null) {
        onError("无法获取当前 Activity 上下文，请重试。")
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()
    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                user.linkWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onLinked()
            } else {
                onError("收到未知类型的登录凭证，绑定未完成。")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google account linking cancelled: ${e.message}", e)
            onCancelled()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Linking anonymous account with Google failed", e)
            onError(
                accountLinkErrorMessage(
                    errorCode = (e as? FirebaseAuthException)?.errorCode,
                    isNetworkError = e is FirebaseNetworkException,
                    isNoCredential = e is NoCredentialException,
                    detail = e.localizedMessage
                )
            )
        }
    }
}

/** Readable Chinese message for a failed anonymous → Google account link. */
fun accountLinkErrorMessage(
    errorCode: String?,
    isNetworkError: Boolean,
    isNoCredential: Boolean,
    detail: String?
): String = when {
    isNetworkError -> "网络不通，绑定未完成。请检查网络后重试，当前账号的数据不受影响。"
    isNoCredential -> "本机没有可用的 Google 账号，请先在系统设置中添加 Google 账号后重试。"
    errorCode == "ERROR_CREDENTIAL_ALREADY_IN_USE" ||
        errorCode == "ERROR_EMAIL_ALREADY_IN_USE" ||
        errorCode == "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL" ->
        "该 Google 账号已关联另一个 VocaLab 账号，无法与当前匿名账号合并。请换一个 Google 账号绑定；当前账号的数据不受影响。"
    errorCode == "ERROR_PROVIDER_ALREADY_LINKED" -> "当前账号已绑定过 Google 账号，无需重复绑定。"
    errorCode == "ERROR_INVALID_CREDENTIAL" -> "Google 凭证无效或已过期，请重试。"
    errorCode == "ERROR_REQUIRES_RECENT_LOGIN" || errorCode == "ERROR_USER_TOKEN_EXPIRED" ->
        "登录状态已过期，请稍后重试绑定。"
    else -> detail?.trim()?.takeIf { it.isNotEmpty() }?.let { "绑定 Google 账号失败：$it" }
        ?: "绑定 Google 账号失败，请稍后重试。"
}

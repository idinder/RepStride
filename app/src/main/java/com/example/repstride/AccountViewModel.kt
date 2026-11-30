package com.example.repstride

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException

/** Authentication only. Never reads, changes or uploads workout data. */
class AccountViewModel : ViewModel() {
    data class UiState(val busy: Boolean = false, val message: String = "")
    private val mutableState = MutableLiveData(UiState())
    val state: LiveData<UiState> = mutableState
    val auth: FirebaseAuth? = try { FirebaseAuth.getInstance() } catch (_: IllegalStateException) { null }

    private fun begin(): FirebaseAuth? {
        if (mutableState.value?.busy == true) return null
        val service = auth
        if (service == null) {
            mutableState.value = UiState(message = "Firebase is not configured. You can still use local mode.")
            return null
        }
        mutableState.value = UiState(busy = true)
        return service
    }

    private fun failure(error: Exception?, fallback: String): String = when (error) {
        is FirebaseNetworkException -> "No connection. Check your internet and try again."
        is FirebaseTooManyRequestsException -> "Too many attempts. Try again later."
        is FirebaseAuthWeakPasswordException -> "Choose a stronger password that meets the account password policy."
        else -> fallback
    }

    fun authenticate(email: String, password: String, register: Boolean) {
        val service = begin() ?: return
        val task = if (register) service.createUserWithEmailAndPassword(email, password)
                   else service.signInWithEmailAndPassword(email, password)
        task.addOnCompleteListener { result ->
            mutableState.value = if (result.isSuccessful) UiState(message = if (register) "Account created." else "Signed in.")
                else UiState(message = failure(result.exception, if (register) "Could not create account. Check your details or try signing in." else "Could not sign in. Check your email and password."))
        }
    }

    fun resetPassword(email: String) {
        val service = begin() ?: return
        val confirmation = "If an account exists for this email, check your inbox and spam folder for reset instructions."
        service.sendPasswordResetEmail(email).addOnCompleteListener { result ->
            mutableState.value = if (result.isSuccessful || result.exception is FirebaseAuthInvalidUserException) UiState(message = confirmation)
                else UiState(message = failure(result.exception, "Could not request a reset. Check your connection and try again."))
        }
    }

    fun signOut() {
        if (mutableState.value?.busy == true) return
        auth?.signOut()
        mutableState.value = UiState(message = "Signed out. Device-local workout history has not changed.")
    }

    fun clearMessage() {
        if (mutableState.value?.busy != true) mutableState.value = UiState()
    }
}

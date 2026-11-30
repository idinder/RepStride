package com.example.repstride

import com.google.firebase.auth.FirebaseAuth

object ActiveProfile {
    fun auth(): FirebaseAuth? = try { FirebaseAuth.getInstance() } catch (_: IllegalStateException) { null }
    fun key(): String = auth()?.currentUser?.uid?.let { "uid:$it" } ?: LocalActivityRepository.GUEST
    fun label(key: String): String = if (key == LocalActivityRepository.GUEST) "Guest (local)" else "Signed-in account (local)"
    fun requireCurrent(expected: String) { check(key() == expected) { "Active profile changed. Reopen this screen." } }
}

package com.ben.amori.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class UserViewModel(application: Application) : AndroidViewModel(application) {

    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()
    private val prefs = application.getSharedPreferences("user_prefs", Context.MODE_PRIVATE)


    var username: String? = null
        private set

    var isLoaded: Boolean = false
        private set

    /**
     * Load the current user's username from PUBLIC subcollection
     */
    fun loadUsername(onResult: (String) -> Unit) {
        val cachedUsername = prefs.getString("username", null)
        if (cachedUsername != null) {
            username = cachedUsername
            isLoaded = true
            onResult(cachedUsername)
            return
        }

        val user = auth.currentUser ?: return
        viewModelScope.launch {
            try {
                val snapshot = db.collection("users")
                    .document(user.uid)
                    .collection("public")
                    .document("profile")
                    .get()
                    .await()
                username = snapshot.getString("username") ?: "No Username"
                isLoaded = true
                cacheUsername(username!!)
                onResult(username!!)
            } catch (e: Exception) {
                username = "No Username"
                onResult(username!!)
            }
        }
    }

    /**
     * Update the username in PUBLIC subcollection
     */
    fun updateUsername(newUsername: String, onResult: (Boolean, String?) -> Unit) {
        val user = auth.currentUser ?: return onResult(false, "User not logged in")
        viewModelScope.launch {
            try {
                db.collection("users")
                    .document(user.uid)
                    .collection("public")
                    .document("profile")
                    .update("username", newUsername)
                    .await()

                username = newUsername
                cacheUsername(newUsername)
                onResult(true, null)
            } catch (e: Exception) {
                onResult(false, e.message)
            }
        }
    }

    /**
     * Read another user's PUBLIC username
     */
    fun getOtherUserUsername(otherUserId: String, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                val snapshot = db.collection("users")
                    .document(otherUserId)
                    .collection("public")
                    .document("profile")
                    .get()
                    .await()
                val otherUsername = snapshot.getString("username")
                onResult(otherUsername)
            } catch (e: Exception) {
                onResult(null)
            }
        }
    }

    /**
     * Cache username locally in SharedPreferences
     */
    private fun cacheUsername(value: String) {
        prefs.edit().putString("username", value).apply()
    }

    /**
     * Clear local cache
     */
    fun clearCache() {
        prefs.edit().remove("username").apply()
        username = null
        isLoaded = false
    }

}

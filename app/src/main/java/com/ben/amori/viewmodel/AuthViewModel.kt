package com.ben.amori.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ben.amori.billing.BillingManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class AuthViewModel(application: Application) : AndroidViewModel(application) {

    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()

    companion object {
        var currentFCMToken: String? = null
    }

    fun checkUsernameAvailability(
        username: String,
        callback: (Boolean, String?) -> Unit
    ) {
        val usernameToCheck = username.lowercase().trim()

        Log.d("AuthViewModel", "Checking username availability for: $usernameToCheck")

        if (usernameToCheck.length < 3) {
            callback(false, "Username must be at least 3 characters long")
            return
        }

        if (usernameToCheck.length > 20) {
            callback(false, "Username must be 20 characters or less")
            return
        }

        if (!usernameToCheck.matches(Regex("^[a-zA-Z0-9_]+$"))) {
            callback(false, "Username can only contain letters, numbers, and underscores")
            return
        }

        // Check for reserved usernames
        val reservedUsernames = setOf("admin", "root", "system", "user", "api", "app", "test")
        if (reservedUsernames.contains(usernameToCheck)) {
            callback(false, "This username is reserved")
            return
        }

        db.collection("usernames")
            .document(usernameToCheck)
            .get()
            .addOnSuccessListener { document ->
                val exists = document.exists()
                Log.d("AuthViewModel", "Username $usernameToCheck exists: $exists")
                if (exists) {
                    callback(false, "Username is already taken")
                } else {
                    callback(true, null)
                }
            }
            .addOnFailureListener { e ->
                Log.e("AuthViewModel", "Error checking username availability: ${e.message}", e)
                callback(false, "Error checking username availability. Please try again.")
            }
    }

    private fun reserveUsernameWithTransaction(
        username: String,
        userId: String,
        callback: (Boolean, String?) -> Unit
    ) {
        val usernameToReserve = username.lowercase().trim()
        val usernameDocRef = db.collection("usernames").document(usernameToReserve)

        Log.d("AuthViewModel", "Using transaction to reserve username: $usernameToReserve")

        db.runTransaction { transaction ->
            val snapshot = transaction.get(usernameDocRef)

            if (snapshot.exists()) {
                throw Exception("Username is already taken")
            }

            val usernameData = hashMapOf(
                "userId" to userId,
                "originalUsername" to username.trim(),
                "createdAt" to FieldValue.serverTimestamp()
            )

            transaction.set(usernameDocRef, usernameData)
            null
        }.addOnSuccessListener {
            Log.d("AuthViewModel", "Transaction successful - username reserved: $usernameToReserve")
            callback(true, null)
        }.addOnFailureListener { e ->
            Log.e("AuthViewModel", "Transaction failed: ${e.message}", e)
            callback(false, e.message ?: "Failed to reserve username")
        }
    }

    fun registerUser(
        username: String,
        email: String,
        password: String,
        callback: (Boolean, String?) -> Unit
    ) {
        val trimmedUsername = username.trim()
        val trimmedEmail = email.trim().lowercase()

        Log.d(
            "AuthViewModel",
            "Starting registration for username: $trimmedUsername, email: $trimmedEmail"
        )

        // Validate inputs
        if (trimmedUsername.isEmpty() || trimmedEmail.isEmpty() || password.isEmpty()) {
            callback(false, "All fields are required")
            return
        }

        if (password.length < 6) {
            callback(false, "Password must be at least 6 characters long")
            return
        }

        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(trimmedEmail).matches()) {
            callback(false, "Please enter a valid email address")
            return
        }

        checkUsernameAvailability(trimmedUsername) { isAvailable, error ->
            if (!isAvailable) {
                Log.d("AuthViewModel", "Username not available: $error")
                callback(false, error)
                return@checkUsernameAvailability
            }

            Log.d("AuthViewModel", "Username available, creating auth account")
            auth.createUserWithEmailAndPassword(trimmedEmail, password)
                .addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        val userId = auth.currentUser?.uid
                        Log.d("AuthViewModel", "Auth account created successfully, userId: $userId")

                        if (userId != null) {
                            // Use transaction-based reservation for better reliability
                            reserveUsernameWithTransaction(
                                trimmedUsername,
                                userId
                            ) { reserved, reserveError ->
                                if (!reserved) {
                                    Log.e(
                                        "AuthViewModel",
                                        "Username reservation failed: $reserveError"
                                    )
                                    cleanupFailedRegistration(userId, trimmedUsername)
                                    callback(false, reserveError ?: "Failed to reserve username")
                                    return@reserveUsernameWithTransaction
                                }

                                Log.d("AuthViewModel", "Username reserved, creating user profile")
                                createUserProfile(userId, trimmedUsername, trimmedEmail, callback)
                            }
                        } else {
                            Log.e("AuthViewModel", "UserId is null after successful auth creation")
                            callback(false, "Registration failed. Please try again.")
                        }
                    } else {
                        Log.e(
                            "AuthViewModel",
                            "Auth creation failed: ${task.exception?.message}",
                            task.exception
                        )
                        val errorMessage = when (task.exception) {
                            is FirebaseAuthWeakPasswordException -> "Password is too weak"
                            is FirebaseAuthInvalidCredentialsException -> "Invalid email format"
                            is FirebaseAuthUserCollisionException -> "An account with this email already exists"
                            else -> "Registration failed: ${task.exception?.message}"
                        }
                        callback(false, errorMessage)
                    }
                }
        }
    }

    private fun createUserProfile(
        userId: String,
        username: String,
        email: String,
        callback: (Boolean, String?) -> Unit
    ) {
        val userData = hashMapOf(
            "username" to username,
            "email" to email,
            "createdAt" to FieldValue.serverTimestamp()
        )

        db.collection("users").document(userId)
            .collection("public").document("profile")
            .set(userData)
            .addOnSuccessListener {
                Log.d("AuthViewModel", "Public profile created successfully")
                createPrivateUserData(userId, email, username, callback)
            }
            .addOnFailureListener { e ->
                Log.e("AuthViewModel", "Error creating user profile: ${e.message}", e)
                cleanupFailedRegistration(userId, username)
                callback(false, "Registration failed. Please try again.")
            }
    }

    private fun createPrivateUserData(
        userId: String,
        email: String,
        username: String,
        callback: (Boolean, String?) -> Unit
    ) {
        val privateData = hashMapOf(
            "email" to email,
            "createdAt" to FieldValue.serverTimestamp(),
            "fcmTokens" to emptyList<String>() // Initialize FCM tokens array
        )

        db.collection("users").document(userId)
            .collection("private").document("info")
            .set(privateData)
            .addOnSuccessListener {
                Log.d("AuthViewModel", "Private data created successfully")
                // Upload FCM token after successful registration
                uploadFCMToken()
                callback(true, "Registration successful")
            }
            .addOnFailureListener { e ->
                Log.e("AuthViewModel", "Error creating private data: ${e.message}", e)
                cleanupFailedRegistration(userId, username)
                callback(false, "Registration failed. Please try again.")
            }
    }

    private fun cleanupFailedRegistration(userId: String, username: String) {
        Log.d(
            "AuthViewModel",
            "Cleaning up failed registration for user: $userId, username: $username"
        )

        viewModelScope.launch {
            try {
                // Remove reserved username
                db.collection("usernames")
                    .document(username.lowercase().trim())
                    .delete()
                    .await()
                Log.d("AuthViewModel", "Username reservation cleaned up successfully")

                // Delete user documents
                try {
                    db.collection("users").document(userId)
                        .collection("public").document("profile")
                        .delete().await()
                } catch (e: Exception) {
                    Log.w(
                        "AuthViewModel",
                        "Failed to delete public profile during cleanup: ${e.message}"
                    )
                }

                try {
                    db.collection("users").document(userId)
                        .collection("private").document("info")
                        .delete().await()
                } catch (e: Exception) {
                    Log.w(
                        "AuthViewModel",
                        "Failed to delete private info during cleanup: ${e.message}"
                    )
                }

            } catch (e: Exception) {
                Log.e("AuthViewModel", "Failed to cleanup username reservation: ${e.message}")
            }

            // Delete auth user
            try {
                auth.currentUser?.delete()?.await()
                Log.d("AuthViewModel", "Auth account deleted successfully during cleanup")
            } catch (e: Exception) {
                Log.e("AuthViewModel", "Failed to delete auth account during cleanup: ${e.message}")
            }
        }
    }

    fun loginUser(email: String, password: String, onResult: (Boolean, String?) -> Unit) {
        if (email.trim().isEmpty() || password.isEmpty()) {
            onResult(false, "Email and password are required")
            return
        }

        val trimmedEmail = email.trim().lowercase()

        viewModelScope.launch {
            try {
                val result = auth.signInWithEmailAndPassword(trimmedEmail, password).await()
                val user = result.user
                if (user != null) {
                    Log.d("AuthViewModel", "Login successful for user: ${user.uid}")

                    // Upload FCM token
                    uploadFCMToken()

                    // Check and update subscription status after successful login
                    checkSubscriptionStatus(user.uid)

                    onResult(true, null)
                } else {
                    onResult(false, "Login failed.")
                }
            } catch (e: Exception) {
                Log.e("AuthViewModel", "Login error: ${e.message}", e)
                val errorMessage = when (e) {
                    is FirebaseAuthInvalidCredentialsException -> "Invalid email or password"
                    else -> e.message ?: "Login failed"
                }
                onResult(false, errorMessage)
            }
        }
    }

    /**
     * Check the user's subscription status and update local state
     * This should be called on every login to ensure subscription status is current
     */
    private fun checkSubscriptionStatus(userId: String) {
        Log.d("AuthViewModel", "Checking subscription status for user: $userId")

        db.collection("user_subscriptions")
            .document(userId)
            .get()
            .addOnSuccessListener { document ->
                if (document.exists()) {
                    val isActive = document.getBoolean("isActive") ?: false
                    val subscriptionId = document.getString("subscriptionId")
                    val expiryTime = document.getLong("expiryTime")
                    val productType = document.getString("productType")

                    Log.d("AuthViewModel", "User subscription status - Active: $isActive, ID: $subscriptionId, ProductType: $productType")

                    // Check if subscription has expired for time-based subscriptions
                    if (isActive && expiryTime != null && expiryTime < System.currentTimeMillis()) {
                        Log.d("AuthViewModel", "Subscription has expired, marking as inactive")
                        markSubscriptionAsExpired(userId)
                    } else if (isActive) {
                        Log.d("AuthViewModel", "User has active subscription")
                        // Notify BillingManager about the active subscription
                        try {
                            BillingManager.getInstance(getApplication<Application>().applicationContext)
                                .checkBackendSubscriptionStatus()
                        } catch (e: Exception) {
                            Log.e("AuthViewModel", "Error updating billing manager subscription status: ${e.message}")
                        }
                    }
                } else {
                    Log.d("AuthViewModel", "No subscription document found for user")
                    // User has no subscription
                }
            }
            .addOnFailureListener { exception ->
                Log.e("AuthViewModel", "Failed to check subscription status", exception)
            }
    }

    /**
     * Mark a subscription as expired in Firestore
     */
    private fun markSubscriptionAsExpired(userId: String) {
        Log.d("AuthViewModel", "Marking subscription as expired for user: $userId")

        val updateMap = mapOf(
            "isActive" to false,
            "expiredAt" to FieldValue.serverTimestamp(),
            "lastUpdated" to FieldValue.serverTimestamp()
        )

        db.collection("user_subscriptions")
            .document(userId)
            .update(updateMap)
            .addOnSuccessListener {
                Log.d("AuthViewModel", "Successfully marked subscription as expired")
                // Notify BillingManager about the subscription change
                try {
                    BillingManager.getInstance(getApplication<Application>().applicationContext)
                        .checkBackendSubscriptionStatus()
                } catch (e: Exception) {
                    Log.e("AuthViewModel", "Error updating billing manager after expiration: ${e.message}")
                }
            }
            .addOnFailureListener { e ->
                Log.e("AuthViewModel", "Failed to mark subscription as expired: ${e.message}")
            }
    }

    fun uploadFCMToken() {
        val user = auth.currentUser
        if (user == null) {
            Log.w("AuthViewModel", "Cannot upload FCM token - user not logged in")
            return
        }

        val uid = user.uid
        Log.d("AuthViewModel", "Uploading FCM token for user: $uid")

        FirebaseMessaging.getInstance().token
            .addOnSuccessListener { token ->
                if (token.isNullOrEmpty()) {
                    Log.w("AuthViewModel", "FCM token is empty")
                    return@addOnSuccessListener
                }

                currentFCMToken = token
                Log.d("AuthViewModel", "FCM token retrieved: ${token.take(10)}...")

                db.collection("users").document(uid)
                    .collection("private")
                    .document("info")
                    .update("fcmTokens", FieldValue.arrayUnion(token))
                    .addOnSuccessListener {
                        Log.d("AuthViewModel", "FCM token uploaded successfully")
                    }
                    .addOnFailureListener { e ->
                        Log.e("AuthViewModel", "Failed to upload FCM token: ${e.message}")
                        // Try to create the document if it doesn't exist
                        val data = hashMapOf(
                            "fcmTokens" to listOf(token),
                            "email" to (user.email ?: ""),
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                        db.collection("users").document(uid)
                            .collection("private")
                            .document("info")
                            .set(data, com.google.firebase.firestore.SetOptions.merge())
                            .addOnSuccessListener {
                                Log.d("AuthViewModel", "FCM token uploaded with document creation")
                            }
                            .addOnFailureListener { createError ->
                                Log.e(
                                    "AuthViewModel",
                                    "Failed to create document with FCM token: ${createError.message}"
                                )
                            }
                    }
            }
            .addOnFailureListener { e ->
                Log.e("AuthViewModel", "Failed to retrieve FCM token: ${e.message}")
            }
    }

    fun removeCurrentFCMToken() {
        val user = auth.currentUser
        if (user == null) {
            Log.w("AuthViewModel", "Cannot remove FCM token - user not logged in")
            return
        }

        val uid = user.uid
        val token = currentFCMToken

        if (token.isNullOrEmpty()) {
            Log.w("AuthViewModel", "No FCM token to remove")
            return
        }

        db.collection("users").document(uid)
            .collection("private")
            .document("info")
            .update("fcmTokens", FieldValue.arrayRemove(token))
            .addOnSuccessListener {
                currentFCMToken = null
                Log.d("AuthViewModel", "FCM token removed successfully")
            }
            .addOnFailureListener { e ->
                Log.e("AuthViewModel", "Failed to remove FCM token: ${e.message}")
            }
    }

    fun sendPasswordReset(email: String, onResult: (Boolean, String?) -> Unit) {
        if (email.trim().isEmpty()) {
            onResult(false, "Email is required")
            return
        }

        val trimmedEmail = email.trim().lowercase()

        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(trimmedEmail).matches()) {
            onResult(false, "Please enter a valid email address")
            return
        }

        viewModelScope.launch {
            try {
                auth.sendPasswordResetEmail(trimmedEmail).await()
                Log.d("AuthViewModel", "Password reset email sent to: $trimmedEmail")
                onResult(true, "Password reset email sent")
            } catch (e: Exception) {
                Log.e("AuthViewModel", "Failed to send password reset email: ${e.message}", e)
                val errorMessage = when (e) {
                    is FirebaseAuthInvalidCredentialsException -> "Invalid email address"
                    else -> "Failed to send password reset email: ${e.message}"
                }
                onResult(false, errorMessage)
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            try {
                // Remove FCM token before signing out
                removeCurrentFCMToken()

                // Sign out from Firebase
                auth.signOut()
                Log.d("AuthViewModel", "User signed out successfully")
            } catch (e: Exception) {
                Log.e("AuthViewModel", "Error during sign out: ${e.message}")
            }
        }
    }

    fun getCurrentUser() = auth.currentUser

    fun isUserLoggedIn() = auth.currentUser != null
}
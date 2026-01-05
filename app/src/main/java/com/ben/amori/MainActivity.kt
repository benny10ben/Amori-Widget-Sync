package com.ben.amori

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.ben.amori.navigation.AppNavHost
import com.ben.amori.ui.theme.AmoriTheme
import com.ben.amori.widgets.WidgetConfigActivity
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.ben.amori.billing.BillingManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Suppress("DEPRECATION")
class MainActivity : ComponentActivity() {

    private lateinit var billingManager: BillingManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Initialize Firebase first
        try {
            if (FirebaseApp.getApps(this).isEmpty()) {
                FirebaseApp.initializeApp(this)
            }

            // Configure Firestore with safer settings
            FirebaseFirestore.getInstance().apply {
                firestoreSettings = FirebaseFirestoreSettings.Builder()
                    .setPersistenceEnabled(true)
                    .setCacheSizeBytes(FirebaseFirestoreSettings.CACHE_SIZE_UNLIMITED)
                    .build()
            }

            Log.d(TAG, "Firebase initialized successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize Firebase", e)
        }

        // Handle widget configuration intents BEFORE billing initialization
        if (intent?.action == "android.appwidget.action.APPWIDGET_CONFIGURE") {
            val appWidgetId = intent.getIntExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID
            )
            if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                val configIntent = Intent(this, WidgetConfigActivity::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    action = "android.appwidget.action.APPWIDGET_CONFIGURE"
                }
                try {
                    startActivity(configIntent)
                    finish()
                    return
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to start widget config", e)
                    finish()
                    return
                }
            }
        }

        // Initialize BillingManager safely
        initializeBillingManager()

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT

        setContent {
            AmoriTheme {
                AppNavHost()
            }
        }
    }

    private fun initializeBillingManager() {
        try {
            billingManager = BillingManager.getInstance(this)
            Log.d(TAG, "BillingManager initialized")

            // Use lifecycleScope to safely handle startup billing operations
            lifecycleScope.launch {
                try {
                    // Wait a bit for Firebase to fully initialize
                    delay(1000)

                    // Check if user is logged in before checking purchases
                    val currentUser = FirebaseAuth.getInstance().currentUser
                    if (currentUser != null) {
                        Log.d(TAG, "User is logged in, checking purchases...")

                        // Give billing client time to connect
                        delay(2000)

                        // Check purchases only if billing client is ready
                        if (billingManager.isReady()) {
                            billingManager.checkPurchasesOnStartup()
                        } else {
                            Log.d(TAG, "Billing client not ready, will check purchases when connected")
                        }
                    } else {
                        Log.d(TAG, "User not logged in, skipping purchase check")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error in billing startup operations", e)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize BillingManager", e)
        }
    }

    override fun onResume() {
        super.onResume()

        // Safely refresh billing status when activity resumes
        if (::billingManager.isInitialized) {
            lifecycleScope.launch {
                try {
                    delay(500) // Small delay to ensure everything is ready
                    billingManager.forceRefreshSubscriptionStatus()
                } catch (e: Exception) {
                    Log.e(TAG, "Error refreshing subscription status", e)
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            if (::billingManager.isInitialized) {
                billingManager.disconnect()
                Log.d(TAG, "BillingManager disconnected")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error disconnecting BillingManager", e)
        }
    }

    companion object {
        private const val TAG = "MainActivity"
    }
}
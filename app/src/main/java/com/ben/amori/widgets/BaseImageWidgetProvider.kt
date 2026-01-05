package com.ben.amori.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Log
import android.widget.RemoteViews
import com.ben.amori.R
import com.ben.amori.util.CryptoHelper
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.graphics.BitmapFactory
import android.view.View
import com.google.firebase.storage.FirebaseStorage
import java.io.File
import kotlinx.coroutines.tasks.await

abstract class BaseImageWidgetProvider : AppWidgetProvider() {
    abstract val layoutId: Int
    abstract val actionUpdateImage: String
    abstract val actionChangeImage: String

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (widgetId in ids) updateAppWidget(context, manager, widgetId)
    }

    // Modified updateAppWidget function in BaseImageWidgetProvider.kt
    // Modified updateAppWidget function in BaseImageWidgetProvider.kt - Complete click intent setup
    fun updateAppWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
        val prefs = context.getSharedPreferences("widget_prefs", Context.MODE_PRIVATE)
        val groupId = prefs.getString("group_id_$widgetId", null)
        val views = RemoteViews(context.packageName, layoutId)

        // Handle offline case or missing groupId
        if (groupId.isNullOrEmpty() || !isNetworkAvailable(context)) {
            val cachedImagePath = prefs.getString("cached_image_path_$widgetId", null)
            val cachedImageMessage = prefs.getString("image_message_$widgetId", "")

            // Show/hide overlay based on text
            if (cachedImageMessage.isNullOrBlank()) {
                views.setViewVisibility(R.id.textOverlay, View.GONE)
            } else {
                views.setViewVisibility(R.id.textOverlay, View.VISIBLE)
                views.setTextViewText(R.id.widgetImageMessage, cachedImageMessage)
            }

            if (!cachedImagePath.isNullOrEmpty()) {
                CoroutineScope(Dispatchers.Main).launch {
                    try {
                        val bitmap = withContext(Dispatchers.IO) {
                            val file = File(cachedImagePath)
                            if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
                        }
                        if (bitmap != null) {
                            views.setImageViewBitmap(R.id.widgetImageView, bitmap)
                        } else {
                            views.setImageViewResource(R.id.widgetImageView, R.drawable.bg)
                        }
                    } catch (e: Exception) {
                        Log.e("BaseImageWidgetProvider", "Failed to load cached image", e)
                        views.setImageViewResource(R.id.widgetImageView, R.drawable.bg)
                    } finally {
                        setupClickIntents(context, views, widgetId)
                        manager.updateAppWidget(widgetId, views)
                    }
                }
            } else {
                views.setImageViewResource(R.id.widgetImageView, R.drawable.bg)
                setupClickIntents(context, views, widgetId)
                manager.updateAppWidget(widgetId, views)
            }
            return
        }

        // Fetch data from Firestore
        val firestore = FirebaseFirestore.getInstance()
        firestore.collection("groups").document(groupId).get()
            .addOnSuccessListener { doc ->
                val imageUrl = doc.getString("widgetImageUrl")
                val encImageMessage = doc.getString("widgetImageMessage") ?: ""
                val groupKey = doc.getString("groupKey")

                // Decrypt the message
                val imageMessage = if (!groupKey.isNullOrEmpty() && encImageMessage.isNotEmpty()) {
                    try {
                        CryptoHelper.decrypt(encImageMessage, groupKey)
                    } catch (e: Exception) {
                        Log.e("BaseImageWidgetProvider", "Failed to decrypt message", e)
                        ""
                    }
                } else {
                    ""
                }

                // Cache decrypted message
                prefs.edit().putString("image_message_$widgetId", imageMessage).apply()

                // Show/hide overlay based on text
                if (imageMessage.isBlank()) {
                    views.setViewVisibility(R.id.textOverlay, View.GONE)
                } else {
                    views.setViewVisibility(R.id.textOverlay, View.VISIBLE)
                    views.setTextViewText(R.id.widgetImageMessage, imageMessage)
                }

                if (!imageUrl.isNullOrEmpty() && !groupKey.isNullOrEmpty()) {
                    CoroutineScope(Dispatchers.Main).launch {
                        try {
                            val bitmap = withContext(Dispatchers.IO) {
                                val encryptedBytes = downloadEncryptedImage(imageUrl)
                                if (encryptedBytes != null) {
                                    val decryptedBytes = CryptoHelper.decryptBytes(encryptedBytes, groupKey)

                                    val cacheDir = File(context.cacheDir, "encrypted_images")
                                    if (!cacheDir.exists()) cacheDir.mkdirs()

                                    val cachedFile = File(cacheDir, "widget_image_$widgetId.jpg")
                                    cachedFile.writeBytes(decryptedBytes)

                                    prefs.edit()
                                        .putString("cached_image_path_$widgetId", cachedFile.absolutePath)
                                        .apply()

                                    BitmapFactory.decodeByteArray(decryptedBytes, 0, decryptedBytes.size)
                                } else null
                            }

                            if (bitmap != null) {
                                views.setImageViewBitmap(R.id.widgetImageView, bitmap)
                            } else {
                                views.setImageViewResource(R.id.widgetImageView, R.drawable.bg)
                            }
                        } catch (e: Exception) {
                            Log.e("BaseImageWidgetProvider", "Failed to decrypt and load image", e)
                            views.setImageViewResource(R.id.widgetImageView, R.drawable.bg)
                        } finally {
                            setupClickIntents(context, views, widgetId, imageUrl, imageMessage)
                            manager.updateAppWidget(widgetId, views)
                        }
                    }
                } else {
                    views.setImageViewResource(R.id.widgetImageView, R.drawable.bg)
                    setupClickIntents(context, views, widgetId, imageUrl, imageMessage)
                    manager.updateAppWidget(widgetId, views)
                }
            }
            .addOnFailureListener { e ->
                Log.e("BaseImageWidgetProvider", "Firestore fetch failed", e)
                views.setImageViewResource(R.id.widgetImageView, R.drawable.bg)
                views.setViewVisibility(R.id.textOverlay, View.GONE) // hide overlay on error
                setupClickIntents(context, views, widgetId)
                manager.updateAppWidget(widgetId, views)
            }
    }


    // New helper function to set up click intents
    private fun setupClickIntents(
        context: Context,
        views: RemoteViews,
        widgetId: Int,
        imageUrl: String? = null,
        imageMessage: String? = null
    ) {
        // Click on change image button (+ icon)
        val changeIntent = Intent(context, javaClass).apply {
            action = actionChangeImage
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            data = Uri.parse("widget://change_image/$widgetId?ts=${System.currentTimeMillis()}")
        }
        val changePending = PendingIntent.getBroadcast(
            context,
            widgetId,
            changeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.btnChangeImage, changePending)

        // Click on message text → open dialog with cached data
        val viewIntent = Intent(context, WidgetConfigActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra("VIEW_WIDGET_TEXT", true)
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            putExtra("image_url", imageUrl ?: "")
            putExtra("image_message", imageMessage ?: "")
        }
        val viewPending = PendingIntent.getActivity(
            context,
            widgetId xor "view".hashCode(),
            viewIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widgetImageMessage, viewPending)
    }

    // Make sure your onReceive method handles the change image action correctly
    override fun onReceive(context: Context?, intent: Intent?) {
        super.onReceive(context, intent)
        if (context == null || intent == null) return

        Log.d("BaseImageWidgetProvider", "Received intent: ${intent.action}")

        when (intent.action) {
            actionChangeImage -> {
                val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                Log.d("BaseImageWidgetProvider", "Change image clicked for widgetId: $widgetId")

                if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    val configIntent = Intent(context, WidgetConfigActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                        putExtra("CHANGE_IMAGE", true)
                    }

                    try {
                        context.startActivity(configIntent)
                        Log.d("BaseImageWidgetProvider", "Started WidgetConfigActivity for image change")
                    } catch (e: Exception) {
                        Log.e("BaseImageWidgetProvider", "Failed to start WidgetConfigActivity", e)
                    }
                } else {
                    Log.e("BaseImageWidgetProvider", "Invalid widget ID received")
                }
            }
            actionUpdateImage -> {
                val groupId = intent.getStringExtra("groupId") ?: return
                val encUrl = intent.getStringExtra("widgetImageUrl") ?: ""
                val encMessage = intent.getStringExtra("widgetImageMessage") ?: ""

                Log.d("BaseImageWidgetProvider", "Update image for groupId: $groupId")

                val prefs = context.getSharedPreferences("widget_prefs", Context.MODE_PRIVATE)
                val manager = AppWidgetManager.getInstance(context)
                val widgetIds = manager.getAppWidgetIds(ComponentName(context, javaClass))

                for (widgetId in widgetIds) {
                    if (prefs.getString("group_id_$widgetId", null) == groupId) {
                        Log.d("BaseImageWidgetProvider", "Updating widget: $widgetId")

                        // 🔹 Save latest values from FCM
                        prefs.edit()
                            .putString("widget_image_url_$widgetId", encUrl)
                            .putString("widget_image_message_$widgetId", encMessage)
                            .apply()

                        // 🔹 Now update with fresh data
                        updateAppWidget(context, manager, widgetId)
                    }
                }
            }
        }
    }
    private suspend fun downloadEncryptedImage(imageUrl: String): ByteArray? {
        return try {
            val storageRef = FirebaseStorage.getInstance().getReferenceFromUrl(imageUrl)
            val maxDownloadSize = 10L * 1024 * 1024 // 10MB limit

            withContext(Dispatchers.IO) {
                val task = storageRef.getBytes(maxDownloadSize)
                task.await()
            }
        } catch (e: Exception) {
            Log.e("downloadEncryptedImage", "Failed to download encrypted image", e)
            null
        }
    }

    private fun isNetworkAvailable(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
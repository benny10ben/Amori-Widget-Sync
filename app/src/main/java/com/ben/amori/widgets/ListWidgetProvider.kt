package com.ben.amori.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.RemoteViews
import com.ben.amori.R
import com.ben.amori.util.CryptoHelper
import com.google.firebase.firestore.FirebaseFirestore

@Suppress("DEPRECATION")
class ListWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_CHANGE_LIST = "com.ben.amori.ACTION_CHANGE_LIST"
        const val ACTION_UPDATE_LIST = "com.ben.amori.ACTION_UPDATE_LIST"
        const val ACTION_REFRESH_WIDGET = "com.ben.amori.ACTION_REFRESH_WIDGET"
        const val PREFS_NAME = "widget_prefs"
        private const val TAG = "ListWidgetProvider"
        private const val CACHE_EXPIRY_MS = 30000L // 30 seconds

        fun updateAppWidget(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
            Log.d(TAG, "Updating widgetId=$appWidgetId")
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val groupId = prefs.getString("group_id_$appWidgetId", null)
            val views = RemoteViews(context.packageName, R.layout.list_widget_layout)

            if (groupId != null) {
                // Set up the service intent for the ListView
                val intent = Intent(context, ListWidgetService::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    putExtra("groupId", groupId)
                    // Add timestamp to ensure unique data URIs
                    data = android.net.Uri.parse("widget://$appWidgetId/${System.currentTimeMillis()}")
                }
                views.setRemoteAdapter(R.id.listWidgetListView, intent)

                // Set empty view for when list is empty
                views.setEmptyView(R.id.listWidgetListView, R.id.emptyView)

                // Fetch title and cache it
                fetchAndSetTitle(context, views, appWidgetManager, appWidgetId, groupId)

                // Set click intent for + icon
                val addIntent = Intent(context, WidgetConfigActivity::class.java).apply {
                    action = ACTION_CHANGE_LIST
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    putExtra("CHANGE_LIST", true)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val addPendingIntent = PendingIntent.getActivity(
                    context, appWidgetId, addIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.listWidgetAdd, addPendingIntent)

                // Set refresh intent for title click
                val refreshIntent = Intent(context, ListWidgetProvider::class.java).apply {
                    action = ACTION_REFRESH_WIDGET
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    putExtra("groupId", groupId)
                }
                val refreshPendingIntent = PendingIntent.getBroadcast(
                    context, appWidgetId, refreshIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.listWidgetTitle, refreshPendingIntent)

            } else {
                Log.w(TAG, "No groupId for widgetId=$appWidgetId")
                views.setTextViewText(R.id.listWidgetTitle, "Tap to configure")

                // Set reconfigure intent
                val reconfigureIntent = Intent(context, WidgetConfigActivity::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val reconfigurePendingIntent = PendingIntent.getActivity(
                    context, appWidgetId, reconfigureIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.listWidgetRoot, reconfigurePendingIntent)
                appWidgetManager.updateAppWidget(appWidgetId, views)
            }
        }

        private fun fetchAndSetTitle(
            context: Context,
            views: RemoteViews,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            groupId: String
        ) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val cachedTitle = prefs.getString("title_$appWidgetId", null)
            val cacheTime = prefs.getLong("title_time_$appWidgetId", 0)
            val currentTime = System.currentTimeMillis()

            // Use cached title if it's recent
            if (cachedTitle != null && (currentTime - cacheTime) < CACHE_EXPIRY_MS) {
                views.setTextViewText(R.id.listWidgetTitle, cachedTitle)
                appWidgetManager.updateAppWidget(appWidgetId, views)
                appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetId, R.id.listWidgetListView)
                return
            }

            // Set loading state
            views.setTextViewText(R.id.listWidgetTitle, cachedTitle ?: "Loading...")
            appWidgetManager.updateAppWidget(appWidgetId, views)

            // Fetch from Firestore
            FirebaseFirestore.getInstance().collection("groups").document(groupId)
                .get()
                .addOnSuccessListener { doc ->
                    val groupKey = doc.getString("groupKey")
                    val encryptedTitle = doc.getString("widgetListTitle")

                    val title = if (!groupKey.isNullOrEmpty() && !encryptedTitle.isNullOrEmpty()) {
                        try {
                            CryptoHelper.decrypt(encryptedTitle, groupKey)
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to decrypt title for widgetId=$appWidgetId", e)
                            "My List"
                        }
                    } else {
                        "My List"
                    }

                    Log.d(TAG, "Fetched and decrypted title='$title' for widgetId=$appWidgetId")

                    // Cache the decrypted title
                    prefs.edit()
                        .putString("title_$appWidgetId", title)
                        .putLong("title_time_$appWidgetId", currentTime)
                        .apply()

                    views.setTextViewText(R.id.listWidgetTitle, title)
                    appWidgetManager.updateAppWidget(appWidgetId, views)
                    appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetId, R.id.listWidgetListView)
                }
                .addOnFailureListener { e ->
                    Log.e(TAG, "Error fetching title for widgetId=$appWidgetId", e)
                    val fallbackTitle = cachedTitle ?: "Error loading"
                    views.setTextViewText(R.id.listWidgetTitle, fallbackTitle)
                    appWidgetManager.updateAppWidget(appWidgetId, views)
                    appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetId, R.id.listWidgetListView)
                }
        }

        fun forceRefreshWidget(context: Context, appWidgetId: Int, groupId: String) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            // Clear cache to force refresh
            prefs.edit()
                .remove("items_$groupId")
                .remove("items_time_$groupId")
                .remove("title_$appWidgetId")
                .remove("title_time_$appWidgetId")
                .apply()

            val appWidgetManager = AppWidgetManager.getInstance(context)
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        Log.d(TAG, "onUpdate: widgetIds=${appWidgetIds.joinToString()}")
        for (widgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, widgetId)
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        Log.d(TAG, "onDeleted: widgetIds=${appWidgetIds.joinToString()}")
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        for (id in appWidgetIds) {
            // Clear all cached data for this widget
            prefs.remove("group_id_$id")
            prefs.remove("title_$id")
            prefs.remove("title_time_$id")

            // Also clear group cache if no other widgets use it
            val groupId = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString("group_id_$id", null)
            if (groupId != null) {
                val allPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).all
                val otherWidgetsUsingGroup = allPrefs.keys.any { key ->
                    key.startsWith("group_id_") &&
                            key != "group_id_$id" &&
                            allPrefs[key] == groupId
                }
                if (!otherWidgetsUsingGroup) {
                    prefs.remove("items_$groupId")
                    prefs.remove("items_time_$groupId")
                }
            }
        }
        prefs.apply()
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        Log.d(TAG, "onReceive: action=${intent.action}")

        when (intent.action) {
            ACTION_CHANGE_LIST -> {
                val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                Log.d(TAG, "ACTION_CHANGE_LIST for widgetId=$widgetId")
                if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    val configIntent = Intent(context, WidgetConfigActivity::class.java).apply {
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                        putExtra("CHANGE_LIST", true)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                    context.startActivity(configIntent)
                }
            }

            ACTION_REFRESH_WIDGET -> {
                val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                val groupId = intent.getStringExtra("groupId")
                Log.d(TAG, "ACTION_REFRESH_WIDGET for widgetId=$widgetId, groupId=$groupId")

                if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID && groupId != null) {
                    forceRefreshWidget(context, widgetId, groupId)
                }
            }

            ACTION_UPDATE_LIST -> {
                val groupId = intent.getStringExtra("groupId")
                Log.d(TAG, "ACTION_UPDATE_LIST for groupId=$groupId")

                if (groupId != null) {
                    val manager = AppWidgetManager.getInstance(context)
                    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    val widgetIds = manager.getAppWidgetIds(ComponentName(context, ListWidgetProvider::class.java))

                    // Clear cache for this group to ensure fresh data
                    prefs.edit()
                        .remove("items_$groupId")
                        .remove("items_time_$groupId")
                        .apply()

                    Log.d(TAG, "Found ${widgetIds.size} list widgets: ${widgetIds.joinToString()}")
                    for (widgetId in widgetIds) {
                        val storedGroupId = prefs.getString("group_id_$widgetId", null)
                        if (storedGroupId == groupId) {
                            Log.d(TAG, "Updating widgetId=$widgetId for groupId=$groupId")
                            updateAppWidget(context, manager, widgetId)
                        }
                    }
                }
            }
        }
    }
}
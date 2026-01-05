package com.ben.amori.widgets

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore

class WidgetBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            Log.d(TAG, "Device rebooted, restoring widgets")
            try {
                val appWidgetManager = AppWidgetManager.getInstance(context)
                val providers = arrayOf(
                    ComponentName(context, ImageWidgetProvider::class.java),
                    ComponentName(context, ImageWidgetProvider4x2::class.java),
                    ComponentName(context, ImageWidgetProvider2x4::class.java)
                )
                val prefs = context.getSharedPreferences("widget_prefs", Context.MODE_PRIVATE)
                val firestore = FirebaseFirestore.getInstance()

                if (!isNetworkAvailable(context)) {
                    Log.w(TAG, "No network available, skipping widget sync")
                    return
                }

                for (provider in providers) {
                    val appWidgetIds = appWidgetManager.getAppWidgetIds(provider)
                    Log.d(TAG, "Found ${appWidgetIds.size} widgets for provider ${provider.className}")
                    for (widgetId in appWidgetIds) {
                        val groupId = prefs.getString("group_id_$widgetId", null)
                        if (groupId != null) {
                            Log.d(TAG, "Syncing widget $widgetId for groupId: $groupId")
                            firestore.collection("groups")
                                .document(groupId)
                                .get()
                                .addOnSuccessListener { doc ->
                                    if (doc.exists()) {
                                        val widgetImageUrl = doc.getString("widgetImageUrl")
                                        val lastUpdated = doc.getTimestamp("lastUpdated")?.toDate()?.time ?: 0L
                                        val storedUrl = prefs.getString("image_uri_$widgetId", null)
                                        val storedLastUpdated = prefs.getLong("last_updated_$widgetId", 0L)

                                        if (widgetImageUrl != storedUrl || lastUpdated > storedLastUpdated) {
                                            Log.d(TAG, "Updating widget $widgetId: newUrl=$widgetImageUrl, lastUpdated=$lastUpdated")
                                            prefs.edit().apply {
                                                putString("image_uri_$widgetId", widgetImageUrl)
                                                putLong("last_updated_$widgetId", lastUpdated)
                                                apply()
                                            }
                                            when (provider) {
                                                ComponentName(context, ImageWidgetProvider::class.java) ->
                                                    ImageWidgetProvider().updateAppWidget(context, appWidgetManager, widgetId)
                                                ComponentName(context, ImageWidgetProvider4x2::class.java) ->
                                                    ImageWidgetProvider4x2().updateAppWidget(context, appWidgetManager, widgetId)
                                                ComponentName(context, ImageWidgetProvider2x4::class.java) ->
                                                    ImageWidgetProvider2x4().updateAppWidget(context, appWidgetManager, widgetId)
                                            }
                                        } else {
                                            Log.d(TAG, "No update needed for widget $widgetId")
                                        }
                                    } else {
                                        Log.w(TAG, "Group document not found for groupId: $groupId")
                                        prefs.edit().apply {
                                            remove("image_uri_$widgetId")
                                            remove("last_updated_$widgetId")
                                            apply()
                                        }
                                        when (provider) {
                                            ComponentName(context, ImageWidgetProvider::class.java) ->
                                                ImageWidgetProvider().updateAppWidget(context, appWidgetManager, widgetId)
                                            ComponentName(context, ImageWidgetProvider4x2::class.java) ->
                                                ImageWidgetProvider4x2().updateAppWidget(context, appWidgetManager, widgetId)
                                            ComponentName(context, ImageWidgetProvider2x4::class.java) ->
                                                ImageWidgetProvider2x4().updateAppWidget(context, appWidgetManager, widgetId)
                                        }
                                    }
                                }
                                .addOnFailureListener { e ->
                                    Log.e(TAG, "Failed to fetch group $groupId for widget $widgetId", e)
                                }
                        } else {
                            Log.w(TAG, "No groupId for widget $widgetId")
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to restore widgets after reboot", e)
            }
        }
    }

    private fun isNetworkAvailable(context: Context): Boolean {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    companion object {
        private const val TAG = "WidgetBootReceiver"
    }
}
package com.ben.amori.mood

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import com.ben.amori.R
import com.ben.amori.widgets.mood.MoodEditorActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlin.collections.emptyMap

class MoodWidgetProvider : AppWidgetProvider() {

    companion object {
        private const val TAG = "MoodWidgetProvider"
        private const val PREFS_NAME = "widget_prefs"
        const val ACTION_UPDATE_MOOD = "com.ben.amori.ACTION_UPDATE_MOOD"

        fun updateAppWidget(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val groupId = prefs.getString("group_id_$appWidgetId", null)
            val views = RemoteViews(context.packageName, R.layout.widget_mood_layout)
            val currentUserId = FirebaseAuth.getInstance().currentUser?.uid

            Log.d(TAG, "Updating widget $appWidgetId with groupId: $groupId")
            if (groupId.isNullOrBlank() || currentUserId.isNullOrBlank()) {
                Log.w(TAG, "No group ID or user ID for widget $appWidgetId")
                views.setTextViewText(R.id.widget_message, "No group selected")
                views.setViewVisibility(R.id.widget_message, View.VISIBLE)
                views.setViewVisibility(R.id.mood_grid, View.GONE)
                appWidgetManager.updateAppWidget(appWidgetId, views)
                return
            }

            val firestore = FirebaseFirestore.getInstance()
            firestore.collection("groups").document(groupId)
                .get()
                .addOnSuccessListener { doc ->
                    Log.d(TAG, "Firestore document for $groupId: ${doc.data}")
                    if (!doc.exists()) {
                        Log.w(TAG, "Group $groupId does not exist")
                        views.setTextViewText(R.id.widget_message, "Group not found")
                        views.setViewVisibility(R.id.widget_message, View.VISIBLE)
                        views.setViewVisibility(R.id.mood_grid, View.GONE)
                        appWidgetManager.updateAppWidget(appWidgetId, views)
                        return@addOnSuccessListener
                    }

                    val moodsMap = doc.get("moods") as? Map<*, *> ?: emptyMap<Any?, Any?>()
                    Log.d(TAG, "Moods map: $moodsMap")

                    // Get current user's mood (emoji + text)
                    var currentUserEmoji: String? = null
                    var currentUserText: String? = null
                    val moodDataCurrent = moodsMap[currentUserId] as? Map<*, *>
                    if (moodDataCurrent != null) {
                        val emoji = moodDataCurrent["emoji"] as? String ?: ""
                        val name = moodDataCurrent["customName"] as? String ?: "Unknown"
                        if (emoji.isNotEmpty()) {
                            currentUserEmoji = emoji
                            currentUserText = name
                        }
                    }

                    // Get other user's mood (text + emoji)
                    var otherUserText: String? = null
                    var otherUserEmoji: String? = null
                    val otherMoodEntry = moodsMap.entries.firstOrNull { it.key != currentUserId }
                    if (otherMoodEntry != null) {
                        val moodDataOther = otherMoodEntry.value as? Map<*, *>
                        if (moodDataOther != null) {
                            val emoji = moodDataOther["emoji"] as? String ?: ""
                            val name = moodDataOther["customName"] as? String ?: "Unknown"
                            if (emoji.isNotEmpty()) {
                                otherUserText = name
                                otherUserEmoji = emoji
                            }
                        }
                    }

                    if (currentUserEmoji == null && otherUserEmoji == null) {
                        Log.d(TAG, "No moods available for display")
                        views.setTextViewText(R.id.widget_message, "No moods available")
                        views.setViewVisibility(R.id.widget_message, View.VISIBLE)
                        views.setViewVisibility(R.id.mood_grid, View.GONE)
                    } else {
                        Log.d(TAG, "Displaying moods - Current: $currentUserEmoji $currentUserText, Other: $otherUserText $otherUserEmoji")
                        views.setViewVisibility(R.id.widget_message, View.GONE)
                        views.setViewVisibility(R.id.mood_grid, View.VISIBLE)

                        // Set current user's mood (emoji + text, left)
                        views.setTextViewText(R.id.mood_current_user_emoji, currentUserEmoji ?: "")
                        views.setViewVisibility(R.id.mood_current_user_emoji, if (currentUserEmoji != null) View.VISIBLE else View.GONE)
                        views.setTextViewText(R.id.mood_current_user_text, currentUserText ?: "")
                        views.setViewVisibility(R.id.mood_current_user_text, if (currentUserText != null) View.VISIBLE else View.GONE)

                        // Set other user's mood (text + emoji, right)
                        views.setTextViewText(R.id.mood_other_user_text, otherUserText ?: "")
                        views.setViewVisibility(R.id.mood_other_user_text, if (otherUserText != null) View.VISIBLE else View.GONE)
                        views.setTextViewText(R.id.mood_other_user_emoji, otherUserEmoji ?: "")
                        views.setViewVisibility(R.id.mood_other_user_emoji, if (otherUserEmoji != null) View.VISIBLE else View.GONE)
                    }

                    setupClickIntent(context, views, appWidgetId, groupId)
                    appWidgetManager.updateAppWidget(appWidgetId, views)
                }
                .addOnFailureListener { e ->
                    Log.e(TAG, "Failed to fetch mood for widget $appWidgetId", e)
                    views.setTextViewText(R.id.widget_message, "Error loading moods")
                    views.setViewVisibility(R.id.widget_message, View.VISIBLE)
                    views.setViewVisibility(R.id.mood_grid, View.GONE)
                    setupClickIntent(context, views, appWidgetId, groupId)
                    appWidgetManager.updateAppWidget(appWidgetId, views)
                }
        }

        private fun setupClickIntent(context: Context, views: RemoteViews, appWidgetId: Int, groupId: String) {
            val intent = Intent(context, MoodEditorActivity::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                putExtra("groupId", groupId)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                appWidgetId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_mood_root, pendingIntent)
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        for (appWidgetId in appWidgetIds) {
            prefs.remove("group_id_$appWidgetId")
        }
        prefs.apply()
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        Log.d(TAG, "Received intent: ${intent.action}")
        if (intent.action == ACTION_UPDATE_MOOD) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val appWidgetIds = appWidgetManager.getAppWidgetIds(
                ComponentName(context, MoodWidgetProvider::class.java)
            )
            for (appWidgetId in appWidgetIds) {
                updateAppWidget(context, appWidgetManager, appWidgetId)
            }
        }
    }


}


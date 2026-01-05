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

class MoodWidgetProvider4x2 : AppWidgetProvider() {

    companion object {
        private const val TAG = "MoodWidgetProvider4x2"
        private const val PREFS_NAME = "widget_prefs"
        const val ACTION_UPDATE_MOOD_4X2 = "com.ben.amori.ACTION_UPDATE_MOOD_4X2"

        fun updateAppWidget(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val groupId = prefs.getString("group_id_$appWidgetId", null)
            val views = RemoteViews(context.packageName, R.layout.widget_mood_4x2_layout)
            val currentUserId = FirebaseAuth.getInstance().currentUser?.uid

            Log.d(TAG, "Updating 4x2 widget $appWidgetId with groupId: $groupId")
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
                    var currentUserMood: Pair<String?, String?>? = null
                    val moodDataCurrent = moodsMap[currentUserId] as? Map<*, *>
                    if (moodDataCurrent != null) {
                        val emoji = moodDataCurrent["emoji"] as? String
                        val name = moodDataCurrent["customName"] as? String ?: "Unknown"
                        if (emoji != null && emoji.isNotEmpty()) {
                            currentUserMood = emoji to name
                        }
                    }

                    // Get up to three other users' moods, sorted by updatedAt (most recent first)
                    val otherMoods = moodsMap.entries
                        .filter { it.key != currentUserId }
                        .mapNotNull { entry ->
                            val moodData = entry.value as? Map<*, *>
                            val emoji = moodData?.get("emoji") as? String
                            val name = moodData?.get("customName") as? String ?: "Unknown"
                            val updatedAt = moodData?.get("updatedAt") as? com.google.firebase.Timestamp
                            if (emoji != null && emoji.isNotEmpty()) {
                                Triple(emoji, name, updatedAt ?: com.google.firebase.Timestamp(0, 0))
                            } else {
                                null
                            }
                        }
                        .sortedByDescending { it.third } // Sort by most recent
                        .take(3) // Limit to three other users

                    if (currentUserMood == null && otherMoods.isEmpty()) {
                        Log.d(TAG, "No moods available for display")
                        views.setTextViewText(R.id.widget_message, "No moods available")
                        views.setViewVisibility(R.id.widget_message, View.VISIBLE)
                        views.setViewVisibility(R.id.mood_grid, View.GONE)
                    } else {
                        Log.d(TAG, "Displaying moods - Current: $currentUserMood, Others: $otherMoods")
                        views.setViewVisibility(R.id.widget_message, View.GONE)
                        views.setViewVisibility(R.id.mood_grid, View.VISIBLE)

                        // Set current user's mood (top-left, emoji + text)
                        views.setTextViewText(R.id.mood_1_emoji, currentUserMood?.first ?: "")
                        views.setViewVisibility(R.id.mood_1_emoji, if (currentUserMood != null) View.VISIBLE else View.GONE)
                        views.setTextViewText(R.id.mood_1_text, currentUserMood?.second ?: "")
                        views.setViewVisibility(R.id.mood_1_text, if (currentUserMood != null) View.VISIBLE else View.GONE)

                        // Set other users' moods (remaining slots)
                        val moodSlots = listOf(
                            R.id.mood_2_emoji to R.id.mood_2_text,
                            R.id.mood_3_emoji to R.id.mood_3_text,
                            R.id.mood_4_emoji to R.id.mood_4_text
                        )
                        moodSlots.forEachIndexed { index, (emojiId, textId) ->
                            if (index < otherMoods.size) {
                                val (emoji, name, _) = otherMoods[index]
                                views.setTextViewText(emojiId, emoji)
                                views.setViewVisibility(emojiId, View.VISIBLE)
                                views.setTextViewText(textId, name)
                                views.setViewVisibility(textId, View.VISIBLE)
                            } else {
                                views.setTextViewText(emojiId, "")
                                views.setViewVisibility(emojiId, View.GONE)
                                views.setTextViewText(textId, "")
                                views.setViewVisibility(textId, View.GONE)
                            }
                        }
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
        if (intent.action == ACTION_UPDATE_MOOD_4X2) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val appWidgetIds = appWidgetManager.getAppWidgetIds(
                ComponentName(context, MoodWidgetProvider4x2::class.java)
            )
            for (appWidgetId in appWidgetIds) {
                updateAppWidget(context, appWidgetManager, appWidgetId)
            }
        }
    }
}
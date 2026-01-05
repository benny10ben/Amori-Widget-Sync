package com.ben.amori.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.widget.RemoteViews
import com.ben.amori.R
import com.ben.amori.util.CryptoHelper
import com.google.firebase.firestore.FirebaseFirestore

class NoteWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_CHANGE_NOTE = "com.ben.amori.CHANGE_NOTE"
        const val ACTION_UPDATE_NOTE = "com.ben.amori.UPDATE_NOTE"
        private const val PREFS_NAME = "widget_prefs"
        private const val TAG = "NoteWidgetProvider"
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) {
            updateAppWidget(context, manager, id)
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        for (id in appWidgetIds) {
            prefs.remove("group_id_$id")
        }
        prefs.apply()
    }

    fun updateAppWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val groupId = prefs.getString("group_id_$widgetId", null)
        val views = RemoteViews(context.packageName, R.layout.note_widget_layout)

        if (groupId.isNullOrEmpty()) {
            views.setTextViewText(R.id.widgetNoteText, context.getString(R.string.widget_note_placeholder))
            views.setTextViewText(R.id.widgetNoteNameText, "")
            setupClickIntent(context, views, widgetId)
            manager.updateAppWidget(widgetId, views)
            return
        }

        FirebaseFirestore.getInstance().collection("groups").document(groupId).get()
            .addOnSuccessListener { doc ->
                val groupKey = doc.getString("groupKey")
                val encNote = doc.getString("widgetNote")
                val encName = doc.getString("widgetNoteName")

                val note = if (!groupKey.isNullOrEmpty() && !encNote.isNullOrEmpty()) {
                    CryptoHelper.decrypt(encNote, groupKey)
                } else {
                    ""
                }

                val name = if (!groupKey.isNullOrEmpty() && !encName.isNullOrEmpty()) {
                    CryptoHelper.decrypt(encName, groupKey)
                } else {
                    ""
                }

                views.setTextViewText(
                    R.id.widgetNoteText,
                    if (note.isBlank()) context.getString(R.string.widget_note_placeholder) else note
                )
                views.setTextViewText(
                    R.id.widgetNoteNameText,
                    if (name.isBlank()) "" else name
                )
                setupClickIntent(context, views, widgetId)
                manager.updateAppWidget(widgetId, views)
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "Error loading note and name", e)
                views.setTextViewText(R.id.widgetNoteText, context.getString(R.string.widget_note_placeholder))
                views.setTextViewText(R.id.widgetNoteNameText, "")
                setupClickIntent(context, views, widgetId)
                manager.updateAppWidget(widgetId, views)
            }
    }

    private fun setupClickIntent(context: Context, views: RemoteViews, widgetId: Int) {
        val intent = Intent(context, WidgetConfigActivity::class.java).apply {
            action = ACTION_CHANGE_NOTE
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            putExtra("CHANGE_NOTE", true)
            data = Uri.parse("note://$widgetId")
        }

        val pendingIntent = PendingIntent.getActivity(
            context, widgetId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.btnChangeNote, pendingIntent)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)

        when (intent.action) {
            ACTION_CHANGE_NOTE -> {
                val widgetId = intent.getIntExtra(
                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID
                )
                if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    val configIntent = Intent(context, WidgetConfigActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                        putExtra("CHANGE_NOTE", true)
                    }
                    context.startActivity(configIntent)
                }
            }
            ACTION_UPDATE_NOTE -> {
                val groupId = intent.getStringExtra("groupId")
                if (groupId != null) {
                    val manager = AppWidgetManager.getInstance(context)
                    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    val widgetIds = manager.getAppWidgetIds(ComponentName(context, NoteWidgetProvider::class.java))
                    for (widgetId in widgetIds) {
                        val storedGroupId = prefs.getString("group_id_$widgetId", null)
                        if (storedGroupId == groupId) {
                            updateAppWidget(context, manager, widgetId)
                        }
                    }
                }
            }
        }
    }
}

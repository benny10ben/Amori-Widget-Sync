package com.ben.amori.uiux.components

import android.R.attr.data
import android.content.Intent
import android.util.Log
import com.ben.amori.mood.MoodWidgetProvider
import com.ben.amori.mood.MoodWidgetProvider4x2
import com.ben.amori.widgets.ImageWidgetProvider
import com.ben.amori.widgets.ImageWidgetProvider2x4
import com.ben.amori.widgets.ImageWidgetProvider4x2
import com.ben.amori.widgets.ListWidgetProvider
import com.ben.amori.widgets.NoteWidgetProvider
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class MyFCMService : FirebaseMessagingService() {

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        val groupId = remoteMessage.data["groupId"] ?: return
        val updateType = remoteMessage.data["updateType"] ?: return

        Log.d("MyFCMService", "Received FCM message: groupId=$groupId, updateType=$updateType")

        when (updateType) {
            "image" -> {
                // Update all image widget variants
                val intent1x1 = Intent(applicationContext, ImageWidgetProvider::class.java).apply {
                    action = ImageWidgetProvider.ACTION_UPDATE_IMAGE
                    putExtra("groupId", groupId)
                }
                applicationContext.sendBroadcast(intent1x1)

                val intent4x2 = Intent(applicationContext, ImageWidgetProvider4x2::class.java).apply {
                    action = ImageWidgetProvider4x2.ACTION_UPDATE_IMAGE
                    putExtra("groupId", groupId)
                }
                applicationContext.sendBroadcast(intent4x2)

                val intent2x4 = Intent(applicationContext, ImageWidgetProvider2x4::class.java).apply {
                    action = ImageWidgetProvider2x4.ACTION_UPDATE_IMAGE
                    putExtra("groupId", groupId)
                }
                applicationContext.sendBroadcast(intent2x4)
            }

            "note" -> {
                val intent = Intent(applicationContext, NoteWidgetProvider::class.java).apply {
                    action = NoteWidgetProvider.ACTION_UPDATE_NOTE
                    putExtra("groupId", groupId)
                }
                applicationContext.sendBroadcast(intent)
            }

            "list" -> {
                val intent = Intent(applicationContext, ListWidgetProvider::class.java).apply {
                    action = ListWidgetProvider.ACTION_UPDATE_LIST
                    putExtra("groupId", groupId)
                }
                applicationContext.sendBroadcast(intent)
            }

            "mood" -> {
                val intent2x1 = Intent(applicationContext, MoodWidgetProvider::class.java).apply {
                    action = MoodWidgetProvider.ACTION_UPDATE_MOOD
                    putExtra("groupId", groupId)
                }
                applicationContext.sendBroadcast(intent2x1)

                val intent4x2 = Intent(applicationContext, MoodWidgetProvider4x2::class.java).apply {
                    action = MoodWidgetProvider4x2.ACTION_UPDATE_MOOD_4X2
                    putExtra("groupId", groupId)
                }
                applicationContext.sendBroadcast(intent4x2)
            }
        }
    }

    override fun onNewToken(token: String) {
        // Token handling is already managed in AuthViewModel
    }
}
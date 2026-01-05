package com.ben.amori.widgets

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.ben.amori.R
import com.ben.amori.util.CryptoHelper
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ListWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        return ListRemoteViewsFactory(applicationContext, intent)
    }
}

class ListRemoteViewsFactory(
    private val context: Context,
    intent: Intent
) : RemoteViewsService.RemoteViewsFactory {

    private var items = listOf<String>()
    private val prefs = context.getSharedPreferences(ListWidgetProvider.PREFS_NAME, Context.MODE_PRIVATE)
    private val groupId = intent.getStringExtra("groupId") ?: ""
    private val appWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)

    companion object {
        private const val TAG = "ListRemoteViewsFactory"
        private const val CACHE_EXPIRY_MS = 30000L // 30 seconds
        private const val FETCH_TIMEOUT_MS = 5000L // 5 seconds timeout for Firestore
    }

    override fun onCreate() {
        Log.d(TAG, "onCreate: appWidgetId=$appWidgetId, groupId=$groupId")
        loadItemsFromCache()
    }

    override fun onDataSetChanged() {
        Log.d(TAG, "onDataSetChanged: appWidgetId=$appWidgetId, groupId=$groupId")

        if (groupId.isEmpty()) {
            items = emptyList()
            return
        }

        // Check cache first
        val currentTime = System.currentTimeMillis()
        val cachedItems = prefs.getString("items_$groupId", null)
        val cacheTime = prefs.getLong("items_time_$groupId", 0)

        // Use cached data if it's recent
        if (cachedItems != null && (currentTime - cacheTime) < CACHE_EXPIRY_MS) {
            items = if (cachedItems.isEmpty()) {
                emptyList()
            } else {
                cachedItems.split("|").filter { it.isNotBlank() }
            }
            Log.d(TAG, "Using cached items: ${items.size} items")
            return
        }

        // Fetch from Firestore with timeout
        fetchItemsFromFirestore()
    }

    private fun loadItemsFromCache() {
        if (groupId.isEmpty()) {
            items = emptyList()
            return
        }

        val cachedItems = prefs.getString("items_$groupId", null)
        items = if (cachedItems.isNullOrEmpty()) {
            emptyList()
        } else {
            cachedItems.split("|").filter { it.isNotBlank() }
        }
        Log.d(TAG, "Loaded from cache: ${items.size} items")
    }

    private fun fetchItemsFromFirestore() {
        val latch = CountDownLatch(1)
        var fetchedItems = listOf<String>()

        try {
            FirebaseFirestore.getInstance().collection("groups").document(groupId)
                .get()
                .addOnCompleteListener { task ->
                    try {
                        if (task.isSuccessful) {
                            val doc = task.result
                            if (doc != null && doc.exists()) {
                                val groupKey = doc.getString("groupKey")
                                val encryptedItems = doc.get("widgetListItems") as? List<String>

                                fetchedItems = if (!groupKey.isNullOrEmpty() && !encryptedItems.isNullOrEmpty()) {
                                    // Decrypt each item
                                    encryptedItems.mapNotNull { encryptedItem ->
                                        if (encryptedItem.isNotBlank()) {
                                            try {
                                                CryptoHelper.decrypt(encryptedItem, groupKey)
                                            } catch (e: Exception) {
                                                Log.e(TAG, "Failed to decrypt item", e)
                                                null
                                            }
                                        } else null
                                    }.filter { it.isNotBlank() }
                                } else {
                                    emptyList()
                                }

                                Log.d(TAG, "Fetched and decrypted from Firestore: ${fetchedItems.size} items")

                                // Cache the decrypted results
                                val cacheValue = if (fetchedItems.isEmpty()) "" else fetchedItems.joinToString("|")
                                prefs.edit()
                                    .putString("items_$groupId", cacheValue)
                                    .putLong("items_time_$groupId", System.currentTimeMillis())
                                    .apply()
                            } else {
                                Log.w(TAG, "Document does not exist for groupId: $groupId")
                                fetchedItems = emptyList()
                            }
                        } else {
                            Log.e(TAG, "Error fetching from Firestore", task.exception)
                            // Fallback to cache
                            loadItemsFromCache()
                            fetchedItems = items
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Exception processing Firestore result", e)
                        loadItemsFromCache()
                        fetchedItems = items
                    } finally {
                        latch.countDown()
                    }
                }

            // Wait for the result with timeout
            val completed = latch.await(FETCH_TIMEOUT_MS, TimeUnit.MILLISECONDS)

            if (completed) {
                items = fetchedItems
            } else {
                Log.w(TAG, "Firestore fetch timed out, using cached data")
                loadItemsFromCache()
            }

        } catch (e: Exception) {
            Log.e(TAG, "Exception during Firestore fetch", e)
            loadItemsFromCache()
        }
    }

    override fun onDestroy() {
        Log.d(TAG, "onDestroy: appWidgetId=$appWidgetId")
        // Don't clear items here as it might be called during updates
    }

    override fun getCount(): Int {
        val count = items.size
        Log.d(TAG, "getCount: $count items for appWidgetId=$appWidgetId")
        return count
    }

    override fun getViewAt(position: Int): RemoteViews {
        Log.d(TAG, "getViewAt: position=$position, appWidgetId=$appWidgetId")

        val rv = RemoteViews(context.packageName, R.layout.list_widget_item)

        if (position >= 0 && position < items.size) {
            val item = items[position]
            rv.setTextViewText(R.id.itemTextView, "• $item")

            // Set fill-in intent for item clicks (for future checkbox support)
            val fillInIntent = Intent().apply {
                putExtra("item_position", position)
                putExtra("item_text", item)
                putExtra("groupId", groupId)
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            }
            rv.setOnClickFillInIntent(R.id.itemTextView, fillInIntent)
        } else {
            // Fallback for invalid positions
            Log.w(TAG, "Invalid position $position for ${items.size} items")
            rv.setTextViewText(R.id.itemTextView, "• Loading...")
        }

        return rv
    }

    override fun getLoadingView(): RemoteViews {
        Log.d(TAG, "getLoadingView: appWidgetId=$appWidgetId")
        val rv = RemoteViews(context.packageName, R.layout.list_widget_item)
        rv.setTextViewText(R.id.itemTextView, "Loading...")
        return rv
    }

    override fun getViewTypeCount(): Int = 1

    override fun getItemId(position: Int): Long = position.toLong()

    override fun hasStableIds(): Boolean = true
}
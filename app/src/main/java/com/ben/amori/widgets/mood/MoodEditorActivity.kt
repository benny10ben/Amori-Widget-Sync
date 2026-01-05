package com.ben.amori.widgets.mood

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ben.amori.billing.BillingManager
import com.ben.amori.mood.MoodWidgetProvider
import com.ben.amori.mood.MoodWidgetProvider4x2
import com.ben.amori.subscription.SubscriptionDialog
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

class MoodEditorActivity : ComponentActivity() {

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var groupId: String? = null
    private val firestore = FirebaseFirestore.getInstance()
    private val currentUser = FirebaseAuth.getInstance().currentUser
    private lateinit var billingManager: BillingManager

    private val moods = listOf(
        "\uD83D\uDE04" to "Happy",
        "\uD83D\uDE42" to "Neutral",
        "\uD83D\uDE14" to "Sad",
        "\uD83D\uDE21" to "Angry",
        "\uD83E\uDD71" to "Tired",
        "\uD83D\uDE34" to "Sleeping",
        "\uD83D\uDE2D" to "Crying",
        "\uD83E\uDD12" to "Sick",
        "\uD83D\uDC83" to "Dance",
        "\uD83D\uDE0D" to "Romantic",
        "\uD83D\uDE0F" to "Horny",
        "⛹\uFE0F" to "Sports",
        "\uD83E\uDDD1\u200D\uD83D\uDCBC" to "Work"
    )

    companion object {
        private const val PREFS_NAME = "MoodWidgetPrefs"
        private const val KEY_CUSTOM_NAME = "custom_name"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Initialize billing manager
        billingManager = BillingManager.getInstance(this)

        appWidgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        groupId = intent?.getStringExtra("groupId")

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID || groupId.isNullOrBlank() || currentUser == null) {
            Toast.makeText(this, "Invalid widget or group configuration", Toast.LENGTH_SHORT).show()
            setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
            finish()
            return
        }

        // Retrieve the cached customName from SharedPreferences
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedCustomName = prefs.getString(KEY_CUSTOM_NAME, "") ?: ""

        setContent {
            var showSubscriptionDialog by remember { mutableStateOf(false) }
            var showMoodEditor by remember { mutableStateOf(false) }
            var isCheckingSubscription by remember { mutableStateOf(true) }

            val isSubscribed by billingManager.isSubscribed.observeAsState()

            // Check subscription status when activity starts
            LaunchedEffect(Unit) {
                billingManager.checkBackendSubscriptionStatus()
            }

            // Handle subscription status changes
            LaunchedEffect(isSubscribed) {
                when (isSubscribed) {
                    true -> {
                        // User is subscribed, show mood editor directly
                        isCheckingSubscription = false
                        showMoodEditor = true
                    }
                    false -> {
                        // User is not subscribed, show subscription dialog
                        isCheckingSubscription = false
                        showSubscriptionDialog = true
                    }
                    null -> {
                        // Still checking subscription status - keep loading
                    }
                }
            }

            // Loading UI while checking subscription
            if (isCheckingSubscription) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        CircularProgressIndicator(color = Color(0xFF6C5CE7))
                        Text("Checking subscription...", color = Color.Gray)
                    }
                }
            }

            // Subscription dialog
            if (showSubscriptionDialog) {
                SubscriptionDialog(
                    onDismiss = {
                        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
                        finish()
                    },
                    onSubscriptionComplete = {
                        // Clear any previous purchase results
                        billingManager.clearPurchaseResult()
                        // Refresh subscription status from backend
                        refreshSubscriptionStatus()
                        // After successful subscription, show mood editor
                        showSubscriptionDialog = false
                        showMoodEditor = true
                    }
                )
            }

            // Mood editor
            if (showMoodEditor) {
                MoodEditorDialog(
                    moods = moods,
                    savedCustomName = savedCustomName,
                    onSave = { emoji, name ->
                        saveMood(emoji, name)
                    },
                    onCancel = {
                        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
                        finish()
                    }
                )
            }
        }
    }

    private fun refreshSubscriptionStatus() {
        billingManager.checkBackendSubscriptionStatus()
    }

    private fun saveMood(emoji: String, name: String) {
        val groupDoc = firestore.collection("groups").document(groupId!!)
        val userId = currentUser!!.uid

        val moodData = mapOf(
            "emoji" to emoji,
            "customName" to name.ifBlank { "Unknown" },
            "updatedAt" to FieldValue.serverTimestamp()
        )

        val updateMap = mapOf("moods.$userId" to moodData)

        groupDoc.update(updateMap)
            .addOnSuccessListener {
                // Cache the customName in SharedPreferences
                val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                prefs.edit().putString(KEY_CUSTOM_NAME, name.ifBlank { "Unknown" }).apply()

                // Update all widget instances
                updateAllWidgets()

                setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
                finish()
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "Failed to save mood: ${e.message}", Toast.LENGTH_SHORT).show()
                setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
                finish()
            }
    }

    private fun updateAllWidgets() {
        val appWidgetManager = AppWidgetManager.getInstance(this)

        // Update regular mood widgets
        val regularWidgetIds = appWidgetManager.getAppWidgetIds(
            ComponentName(this, MoodWidgetProvider::class.java)
        )
        for (widgetId in regularWidgetIds) {
            MoodWidgetProvider.updateAppWidget(this, appWidgetManager, widgetId)
        }

        // Update 4x2 mood widgets
        val widget4x2Ids = appWidgetManager.getAppWidgetIds(
            ComponentName(this, MoodWidgetProvider4x2::class.java)
        )
        for (widgetId in widget4x2Ids) {
            MoodWidgetProvider4x2.updateAppWidget(this, appWidgetManager, widgetId)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        // Don't disconnect billing client here as it might be used by other components
    }
}

@Composable
fun MoodEditorDialog(
    moods: List<Pair<String, String>>,
    savedCustomName: String,
    onSave: (String, String) -> Unit,
    onCancel: () -> Unit
) {
    var selectedMood by remember { mutableStateOf<Pair<String, String>?>(null) }
    var customName by remember { mutableStateOf(savedCustomName) }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "How are you feeling?",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )

                    IconButton(onClick = onCancel) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Mood Grid
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(moods.size) { index ->
                        val mood = moods[index]
                        val isSelected = selectedMood == mood

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .clickable { selectedMood = mood }
                                .padding(12.dp)
                        ) {
                            Text(
                                text = mood.first,
                                fontSize = 24.sp
                            )
                            Text(
                                text = mood.second,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                // Custom Name Input
                OutlinedTextField(
                    value = customName,
                    onValueChange = { customName = it },
                    label = { Text("Your name (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline
                    )
                )

                // Action buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onCancel,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Cancel")
                    }

                    Button(
                        onClick = {
                            selectedMood?.let { mood ->
                                onSave(mood.first, customName)
                            }
                        },
                        enabled = selectedMood != null,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Save")
                    }
                }
            }
        }
    }
}

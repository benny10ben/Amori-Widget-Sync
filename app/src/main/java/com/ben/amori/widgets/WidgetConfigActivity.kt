package com.ben.amori.widgets

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ben.amori.model.Group
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageException
import java.io.IOException
import android.Manifest
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import coil.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.ui.graphics.painter.ColorPainter
import com.ben.amori.mood.MoodWidgetProvider
import com.ben.amori.mood.MoodWidgetProvider4x2
import com.ben.amori.util.CryptoHelper
import com.ben.amori.widgets.mood.MoodEditorActivity
import com.google.firebase.storage.StorageMetadata
import com.google.gson.Gson
import java.io.InputStream
import com.ben.amori.billing.BillingManager
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ben.amori.subscription.SubscriptionDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.appwidget.AppWidgetProviderInfo
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.isActive

class WidgetConfigActivity : AppCompatActivity(), GroupSelectionDialogFragment.OnGroupSelectedListener {

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var selectedGroup: Group? = null
    private var isListWidget = false
    private var pickedImageUri: Uri? = null
    private val REQUEST_MOOD_CONFIG = 1003
    private val firestore = FirebaseFirestore.getInstance()
    private lateinit var billingManager: BillingManager


    // Fixed onCreate method
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Set default result to CANCELED first
        setResult(RESULT_CANCELED)

        try {
            // Safe BillingManager initialization
            billingManager = BillingManager.getInstance(this)
            Log.d(TAG, "BillingManager initialized successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize BillingManager", e)
            Toast.makeText(this, "Billing service unavailable", Toast.LENGTH_SHORT).show()
            cancelAndFinish()
            return
        }

        appWidgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            Log.e(TAG, "Invalid widget ID received")
            cancelAndFinish()
            return
        }

        Log.d(TAG, "WidgetConfigActivity started for widgetId: $appWidgetId")

        // Check if user is authenticated before proceeding
        try {
            val currentUser = FirebaseAuth.getInstance().currentUser
            if (currentUser == null) {
                Log.e(TAG, "User not authenticated")
                Toast.makeText(this, "Please log in to configure widgets", Toast.LENGTH_SHORT).show()
                cancelAndFinish()
                return
            }

            Log.d(TAG, "User authenticated: ${currentUser.uid}")
        } catch (e: Exception) {
            Log.e(TAG, "Error checking authentication", e)
            Toast.makeText(this, "Authentication error", Toast.LENGTH_SHORT).show()
            cancelAndFinish()
            return
        }

        // Handle intent extras safely
        try {
            val isChangeImage = intent.getBooleanExtra("CHANGE_IMAGE", false)
            val isChangeList = intent.getBooleanExtra("CHANGE_LIST", false)
            val isChangeNote = intent.getBooleanExtra("CHANGE_NOTE", false)

            when {
                isChangeImage -> handleChangeImageIntent()
                isChangeList -> handleChangeListIntent()
                isChangeNote -> handleChangeNoteIntent()
                else -> showGroupSelectionDialog()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error handling intent extras", e)
            Toast.makeText(this, "Configuration error", Toast.LENGTH_SHORT).show()
            cancelAndFinish()
        }
    }

    // New method to handle change list intent
    private fun handleChangeListIntent() {
        val groupId = getSharedPreferences("widget_prefs", MODE_PRIVATE)
            .getString("group_id_$appWidgetId", null)

        if (groupId != null) {
            selectedGroup = Group(groupId = groupId, name = "")
            checkSubscriptionAndProceed(WidgetType.LIST)
        } else {
            Log.e(TAG, "No group ID found for list change")
            cancelAndFinish()
        }
    }

    // New method to handle change note intent
    private fun handleChangeNoteIntent() {
        val groupId = getSharedPreferences("widget_prefs", MODE_PRIVATE)
            .getString("group_id_$appWidgetId", null)

        if (groupId != null) {
            selectedGroup = Group(groupId = groupId, name = "")
            // Note widget is free, no subscription check needed
            showNoteEditor(groupId, appWidgetId)
        } else {
            Log.e(TAG, "No group ID found for note change")
            cancelAndFinish()
        }
    }

    // Add safer checkSubscriptionAndProceed method
    private fun checkSubscriptionAndProceed(widgetType: WidgetType) {
        try {
            lifecycleScope.launch {
                try {
                    // Add timeout for subscription check
                    val timeoutJob = launch {
                        delay(30000) // 30 second timeout
                        if (isActive) {
                            Log.w(TAG, "Subscription check timed out")
                            runOnUiThread {
                                Toast.makeText(
                                    this@WidgetConfigActivity,
                                    "Subscription check timed out. Please try again.",
                                    Toast.LENGTH_LONG
                                ).show()
                                cancelAndFinish()
                            }
                        }
                    }

                    // Wait for billing manager to be ready
                    var attempts = 0
                    while (!billingManager.isReady() && attempts < 10) {
                        delay(1000)
                        attempts++
                    }

                    if (!billingManager.isReady()) {
                        Log.e(TAG, "Billing manager not ready after waiting")
                        runOnUiThread {
                            Toast.makeText(this@WidgetConfigActivity, "Billing service not ready", Toast.LENGTH_SHORT).show()
                            cancelAndFinish()
                        }
                        return@launch
                    }

                    if (billingManager.isSubscriptionValid()) {
                        timeoutJob.cancel()
                        runOnUiThread {
                            proceedWithWidgetConfig(selectedGroup!!, widgetType)
                        }
                    } else {
                        timeoutJob.cancel()
                        runOnUiThread {
                            showSubscriptionDialog(widgetType)
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Subscription check failed", e)
                    runOnUiThread {
                        Toast.makeText(
                            this@WidgetConfigActivity,
                            "Subscription check failed: ${e.message}",
                            Toast.LENGTH_SHORT
                        ).show()
                        showSubscriptionDialog(widgetType)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in checkSubscriptionAndProceed", e)
            Toast.makeText(this, "Configuration error: ${e.message}", Toast.LENGTH_SHORT).show()
            cancelAndFinish()
        }
    }

    // Fixed proceedWithWidgetConfig method to handle all WidgetType cases
    private fun proceedWithWidgetConfig(group: Group, widgetType: WidgetType) {
        if (!billingManager.isSubscriptionValid() && widgetType != WidgetType.NOTE) {
            Log.w(TAG, "Subscription not valid when proceeding with widget config")
            Toast.makeText(this, "Subscription not valid", Toast.LENGTH_SHORT).show()
            cancelAndFinish()
            return
        }

        val widgetInfo: AppWidgetProviderInfo? = AppWidgetManager.getInstance(this).getAppWidgetInfo(appWidgetId)
        if (widgetInfo == null) {
            Log.e(TAG, "Widget info is null for appWidgetId: $appWidgetId")
            cancelAndFinish()
            return
        }

        Log.d(TAG, "Proceeding with widget config for type: $widgetType")

        when (widgetType) {
            WidgetType.IMAGE -> {
                firestore.collection("groups").document(group.groupId).get()
                    .addOnSuccessListener { doc ->
                        val imageUrl = doc.getString("widgetImageUrl")
                        if (imageUrl.isNullOrEmpty()) {
                            showImageMessageDialog(group.groupId, appWidgetId)
                        } else {
                            updateImageWidget(widgetInfo)
                            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
                            finish()
                        }
                    }
                    .addOnFailureListener { e ->
                        Log.e(TAG, "Error fetching image for groupId=${group.groupId}", e)
                        showImageMessageDialog(group.groupId, appWidgetId)
                    }
            }
            WidgetType.LIST -> {
                firestore.collection("groups").document(group.groupId).get()
                    .addOnSuccessListener { doc ->
                        val items = doc.get("widgetListItems") as? List<*>
                        if (items.isNullOrEmpty()) {
                            showListEditor(group.groupId, appWidgetId)
                        } else {
                            AppWidgetManager.getInstance(this).let { manager ->
                                ListWidgetProvider.updateAppWidget(this, manager, appWidgetId)
                            }
                            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
                            finish()
                        }
                    }
                    .addOnFailureListener { e ->
                        Log.e(TAG, "Error fetching list for groupId=${group.groupId}", e)
                        showListEditor(group.groupId, appWidgetId)
                    }
            }
            WidgetType.MOOD -> {
                val intent = Intent(this, MoodEditorActivity::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    putExtra("groupId", group.groupId)
                }
                startActivityForResult(intent, REQUEST_MOOD_CONFIG)
            }
            WidgetType.NOTE -> {
                // Note widget handling
                firestore.collection("groups").document(group.groupId).get()
                    .addOnSuccessListener { doc ->
                        val note = doc.getString("widgetNote") ?: ""
                        if (note.isBlank()) {
                            showNoteEditor(group.groupId, appWidgetId)
                        } else {
                            AppWidgetManager.getInstance(this).let { manager ->
                                NoteWidgetProvider().updateAppWidget(this, manager, appWidgetId)
                            }
                            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
                            finish()
                        }
                    }
                    .addOnFailureListener { e ->
                        Log.e(TAG, "Error fetching note for groupId=${group.groupId}", e)
                        showNoteEditor(group.groupId, appWidgetId)
                    }
            }
        }
    }

    // Missing handleChangeImageIntent method
    private fun handleChangeImageIntent() {
        val groupId = getSharedPreferences("widget_prefs", MODE_PRIVATE)
            .getString("group_id_$appWidgetId", null)

        if (groupId != null) {
            selectedGroup = Group(groupId = groupId, name = "")
            checkSubscriptionAndProceed(WidgetType.IMAGE)
        } else {
            Log.e(TAG, "No group ID found for image change")
            cancelAndFinish()
        }
    }

    // Missing showGroupSelectionDialog method
    private fun showGroupSelectionDialog() {
        if (FirebaseAuth.getInstance().currentUser == null) {
            Toast.makeText(this, "Please log in to select a group", Toast.LENGTH_SHORT).show()
            cancelAndFinish()
            return
        }

        val dialogFragment = GroupSelectionDialogFragment()
        dialogFragment.show(supportFragmentManager, "GroupDialog")
    }

    // Fixed updateImageWidget method with correct AppWidgetProviderInfo reference
    private fun updateImageWidget(widgetInfo: AppWidgetProviderInfo) {
        val widgetProviderClassName = widgetInfo.provider.className
        AppWidgetManager.getInstance(this).let { manager ->
            when (widgetProviderClassName) {
                ImageWidgetProvider::class.java.name ->
                    ImageWidgetProvider().updateAppWidget(this, manager, appWidgetId)
                ImageWidgetProvider2x4::class.java.name ->
                    ImageWidgetProvider2x4().updateAppWidget(this, manager, appWidgetId)
                ImageWidgetProvider4x2::class.java.name ->
                    ImageWidgetProvider4x2().updateAppWidget(this, manager, appWidgetId)
                else -> {
                    Log.e(TAG, "Unknown image widget provider: $widgetProviderClassName")
                    ImageWidgetProvider().updateAppWidget(this, manager, appWidgetId)
                }
            }
        }
    }

    // Add enum for widget types with NOTE
    enum class WidgetType {
        IMAGE, LIST, MOOD, NOTE
    }

    // Fixed showSubscriptionDialog method
    private fun showSubscriptionDialog(widgetType: WidgetType) {
        setContent {
            SubscriptionDialog(
                onDismiss = { cancelAndFinish() },
                onSubscriptionComplete = {
                    Log.d(TAG, "Subscription completed, checking status and proceeding")

                    // Clear any previous purchase results
                    billingManager.clearPurchaseResult()

                    // Use coroutine scope for proper async handling
                    coroutineScope.launch {
                        try {
                            // Give billing some time to process
                            delay(2000)
                            billingManager.forceRefreshSubscriptionStatus()

                            // Wait for status to update
                            delay(3000)

                            if (selectedGroup != null && billingManager.isSubscriptionValid()) {
                                proceedWithWidgetConfig(selectedGroup!!, widgetType)
                            } else {
                                // Retry once more with longer delay
                                delay(5000)
                                billingManager.forceRefreshSubscriptionStatus()
                                delay(2000)

                                if (selectedGroup != null && billingManager.isSubscriptionValid()) {
                                    proceedWithWidgetConfig(selectedGroup!!, widgetType)
                                } else {
                                    runOnUiThread {
                                        Toast.makeText(
                                            this@WidgetConfigActivity,
                                            "Subscription verification incomplete. Please try again or restart the app.",
                                            Toast.LENGTH_LONG
                                        ).show()
                                        cancelAndFinish()
                                    }
                                }
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Error in subscription completion handling", e)
                            runOnUiThread {
                                Toast.makeText(
                                    this@WidgetConfigActivity,
                                    "Error processing subscription: ${e.message}",
                                    Toast.LENGTH_SHORT
                                ).show()
                                cancelAndFinish()
                            }
                        }
                    }
                }
            )
        }
    }

    // Add missing coroutine scope
    private val coroutineScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    // Fixed onDestroy method
    override fun onDestroy() {
        super.onDestroy()
        try {
            coroutineScope.cancel()
        } catch (e: Exception) {
            Log.e(TAG, "Error canceling coroutine scope", e)
        }
    }

    // Modified onGroupSelectedAndConfirmed function
    override fun onGroupSelectedAndConfirmed(group: Group) {
        selectedGroup = group
        val prefs = getSharedPreferences("widget_prefs", MODE_PRIVATE)
        prefs.edit().putString("group_id_$appWidgetId", group.groupId).apply()

        val widgetInfo = AppWidgetManager.getInstance(this).getAppWidgetInfo(appWidgetId)
        val widgetProviderClassName = widgetInfo?.provider?.className

        when (widgetProviderClassName) {
            NoteWidgetProvider::class.java.name -> {
                // Note widget is free - no subscription check needed
                firestore.collection("groups").document(group.groupId).get()
                    .addOnSuccessListener { doc ->
                        val note = doc.getString("widgetNote") ?: ""
                        if (note.isBlank()) {
                            showNoteEditor(group.groupId, appWidgetId)
                        } else {
                            AppWidgetManager.getInstance(this).let { manager ->
                                NoteWidgetProvider().updateAppWidget(this, manager, appWidgetId)
                            }
                            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
                            finish()
                        }
                    }
                    .addOnFailureListener { e ->
                        Log.e(TAG, "Error fetching note for groupId=${group.groupId}", e)
                        showNoteEditor(group.groupId, appWidgetId)
                    }
            }
            ListWidgetProvider::class.java.name -> {
                // List widget requires subscription
                checkSubscriptionForWidget(group, WidgetType.LIST)
            }
            ImageWidgetProvider::class.java.name,
            ImageWidgetProvider2x4::class.java.name,
            ImageWidgetProvider4x2::class.java.name -> {
                // Image widgets require subscription
                checkSubscriptionForWidget(group, WidgetType.IMAGE)
            }
            MoodWidgetProvider::class.java.name,
            MoodWidgetProvider4x2::class.java.name -> {
                // Mood widgets require subscription
                checkSubscriptionForWidget(group, WidgetType.MOOD)
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_MOOD_CONFIG && resultCode == RESULT_OK) {
            val widgetInfo = AppWidgetManager.getInstance(this).getAppWidgetInfo(appWidgetId)
            val widgetProviderClassName = widgetInfo?.provider?.className
            // Update the correct widget provider
            AppWidgetManager.getInstance(this).let { manager ->
                when (widgetProviderClassName) {
                    MoodWidgetProvider::class.java.name -> MoodWidgetProvider.updateAppWidget(this, manager, appWidgetId)
                    MoodWidgetProvider4x2::class.java.name -> MoodWidgetProvider4x2.updateAppWidget(this, manager, appWidgetId)
                }
            }
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
            finish()
        } else if (requestCode == REQUEST_MOOD_CONFIG && resultCode == RESULT_CANCELED) {
            cancelAndFinish()
        }
    }

    // --- IMAGE + MESSAGE DIALOG ---
    @Composable
    fun ImageMessageDialog(
        initialMessage: String,
        selectedImageUri: Uri?,
        onPickImage: () -> Unit,
        onSave: (String) -> Unit,
        onCancel: () -> Unit
    ) {
        var message by remember { mutableStateOf(initialMessage) }
        var messageError by remember { mutableStateOf(false) }
        var isLoading by remember { mutableStateOf(false) }

        Dialog(
            onDismissRequest = onCancel,
            properties = DialogProperties(dismissOnClickOutside = true)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.88f)
                    .clip(RoundedCornerShape(28.dp))
                    .background(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFFB0AEEB), // top light purple
                                Color(0xFFD6B4E4)  // bottom pink
                            )
                        )
                    )
                    .padding(24.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Title
                    Text(
                        text = "Image Widget",
                        style = MaterialTheme.typography.titleSmall.copy(
                            color = Color.White.copy(alpha = 0.85f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "Pick an image and add a message",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        ),
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // Preview image
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Gray.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selectedImageUri != null) {
                            AsyncImage(
                                model = selectedImageUri,
                                contentDescription = "Selected Image",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Icon(
                                Icons.Default.Image,
                                contentDescription = "No Image",
                                tint = Color.White.copy(alpha = 0.6f),
                                modifier = Modifier.size(48.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Pick image button
                    Button(
                        onClick = onPickImage,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White.copy(alpha = 0.25f),
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(16.dp),
                        elevation = ButtonDefaults.buttonElevation(0.dp)
                    ) {
                        Text("Pick Image", fontWeight = FontWeight.Medium)
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Message input
                    TextField(
                        value = message,
                        onValueChange = { message = it },
                        placeholder = {
                            Text("Enter message...", color = Color.White.copy(alpha = 0.6f))
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Gray.copy(alpha = 0.15f)),
                        colors = TextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            cursorColor = Color.White,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            errorIndicatorColor = Color.Transparent,
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            errorContainerColor = Color.Transparent
                        ),
                        maxLines = 6
                    )


                    Spacer(modifier = Modifier.height(20.dp))

                    // Action buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = onCancel,
                            colors = ButtonDefaults.textButtonColors(contentColor = Color.White.copy(alpha = 0.85f))
                        ) {
                            Text("Cancel", fontWeight = FontWeight.Medium)
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Button(
                            onClick = {
                                isLoading = true
                                onSave(message.trim()) // may be empty, that's fine
                                isLoading = false
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp),
                            enabled = !isLoading,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White.copy(alpha = 0.25f),
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(16.dp),
                            elevation = ButtonDefaults.buttonElevation(0.dp)
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                Text("Save", fontWeight = FontWeight.Medium)
                            }
                        }

                    }
                }
            }
        }
    }




    private fun showImageMessageDialog(groupId: String, widgetId: Int) {
        setContent {
            var initialMessage by remember { mutableStateOf("") }
            var show by remember { mutableStateOf(true) }
            var selectedImageUri by remember { mutableStateOf<Uri?>(null) } // 🔹 State for preview

            // Image picker launcher that updates state directly
            val pickImageLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri: Uri? ->
                if (uri != null) {
                    try {
                        contentResolver.takePersistableUriPermission(
                            uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                        selectedImageUri = uri // ✅ Directly update Compose state
                        pickedImageUri = uri   // Save for uploading later
                    } catch (e: SecurityException) {
                        Toast.makeText(
                            this,
                            "Failed to access image: ${e.message}",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }

            // Permission launcher (if Android 13+)
            val permissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { isGranted ->
                if (isGranted) pickImageLauncher.launch(arrayOf("image/*"))
                else Toast.makeText(this, "Permission denied to access images", Toast.LENGTH_SHORT).show()
            }

            // Load existing message from Firestore
            LaunchedEffect(Unit) {
                firestore.collection("groups").document(groupId).get()
                    .addOnSuccessListener { doc ->
                        initialMessage = doc.getString("widgetImageMessage") ?: ""
                    }
            }

            if (show) {
                ImageMessageDialog(
                    initialMessage = initialMessage,
                    selectedImageUri = selectedImageUri, // ✅ Always the latest picked image
                    onPickImage = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            permissionLauncher.launch(Manifest.permission.READ_MEDIA_IMAGES)
                        } else {
                            pickImageLauncher.launch(arrayOf("image/*"))
                        }
                    },
                    onSave = { msg ->
                        saveImageAndMessage(groupId, widgetId, msg)
                        show = false
                    },
                    onCancel = {
                        cancelAndFinish()
                        show = false
                    }
                )
            }
        }
    }



    private fun saveImageAndMessage(groupId: String, widgetId: Int, message: String) {
        if (pickedImageUri != null) {
            Log.d("StorageUpload", "Uploading to path: groupWidgets/$groupId")

            uploadImageToFirebase(pickedImageUri!!, widgetId, message)
        } else {
            updateMessageOnly(groupId, widgetId, message)
        }
    }

    private fun updateMessageOnly(groupId: String, widgetId: Int, message: String) {
        val firestore = FirebaseFirestore.getInstance()
        val groupRef = firestore.collection("groups").document(groupId)

        groupRef.get().addOnSuccessListener { doc ->
            val groupKey = doc.getString("groupKey")
            if (groupKey != null) {
                val encMessage = CryptoHelper.encrypt(message, groupKey)

                val updateMap = hashMapOf<String, Any>(
                    "widgetImageMessage" to encMessage,
                    "lastUpdated" to FieldValue.serverTimestamp()
                )

                groupRef.update(updateMap)
                    .addOnSuccessListener {
                        AppWidgetManager.getInstance(this).let {
                            ImageWidgetProvider().updateAppWidget(this, it, widgetId)
                        }
                        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
                        finish()
                    }
                    .addOnFailureListener {
                        Toast.makeText(this, "Failed to update message", Toast.LENGTH_SHORT).show()
                    }
            } else {
                Toast.makeText(this, "Group key not found", Toast.LENGTH_SHORT).show()
            }
        }.addOnFailureListener {
            Toast.makeText(this, "Failed to fetch group key", Toast.LENGTH_SHORT).show()
        }
    }

    // Modified uploadImageToFirebase function in WidgetConfigActivity.kt
    private fun uploadImageToFirebase(imageUri: Uri, widgetId: Int, message: String? = null) {
        val group = selectedGroup ?: run {
            cancelAndFinish()
            return
        }
        val user = FirebaseAuth.getInstance().currentUser ?: run {
            Toast.makeText(this, "Please log in", Toast.LENGTH_SHORT).show()
            cancelAndFinish()
            return
        }

        val timestamp = System.currentTimeMillis()
        val fileName = "widgetImage_$timestamp.enc"
        val groupId = group.groupId
        val storage = FirebaseStorage.getInstance("gs://amori-fd0c1.firebasestorage.app")
        val storageRef = storage.reference.child("groupWidgets/$groupId/$fileName")

        Log.d("StorageUpload", "Preparing upload for groupId=$groupId, fileName=$fileName")
        Log.d("StorageUpload", "Storage path: ${storageRef.path}")

        val groupDocRef = firestore.collection("groups").document(groupId)
        groupDocRef.get().addOnSuccessListener { doc ->
            Log.d("StorageUpload", "Group exists: ${doc.exists()}, data: ${doc.data}")
            val groupKey = doc.getString("groupKey")
            val membersUids = doc.get("membersUids") as? List<String> ?: emptyList()

            if (groupKey.isNullOrEmpty()) {
                Toast.makeText(this, "Group key not found for encryption", Toast.LENGTH_SHORT).show()
                cancelAndFinish()
                return@addOnSuccessListener
            }

            if (!membersUids.contains(user.uid)) {
                Toast.makeText(this, "You are not a member of this group", Toast.LENGTH_SHORT).show()
                cancelAndFinish()
                return@addOnSuccessListener
            }

            try {
                val inputStream = contentResolver.openInputStream(imageUri)
                val imageBytes = inputStream?.readBytes()
                inputStream?.close()

                if (imageBytes == null) {
                    Toast.makeText(this, "Failed to read image", Toast.LENGTH_SHORT).show()
                    cancelAndFinish()
                    return@addOnSuccessListener
                }

                val encryptedImageBytes = CryptoHelper.encryptBytes(imageBytes, groupKey)

                Log.d("StorageUpload", "Starting upload of ${encryptedImageBytes.size} bytes...")

                // Create metadata with membersUids as a comma-separated string
                val metadata = StorageMetadata.Builder()
                    .setCustomMetadata("membersUids", membersUids.joinToString(","))
                    .setCustomMetadata("groupId", groupId)
                    .build()

                storageRef.putBytes(encryptedImageBytes, metadata)
                    .addOnProgressListener { task ->
                        Log.d("StorageUpload", "Upload progress: ${task.bytesTransferred}/${task.totalByteCount}")
                    }
                    .continueWithTask { task ->
                        if (!task.isSuccessful) throw task.exception ?: Exception("Upload failed")
                        storageRef.downloadUrl
                    }
                    .addOnSuccessListener { downloadUrl ->
                        Log.d("StorageUpload", "Upload success! Download URL: $downloadUrl")
                        val oldImageUrl = doc.getString("widgetImageUrl")
                        val updateMap = mutableMapOf<String, Any>(
                            "widgetImageUrl" to downloadUrl.toString(),
                            "lastUpdated" to FieldValue.serverTimestamp()
                        )

                        if (message != null) {
                            try {
                                val encMessage = CryptoHelper.encrypt(message, groupKey)
                                updateMap["widgetImageMessage"] = encMessage
                            } catch (e: Exception) {
                                Log.e("uploadImageToFirebase", "Failed to encrypt message", e)
                                Toast.makeText(this, "Failed to encrypt message", Toast.LENGTH_SHORT).show()
                                cancelAndFinish()
                                return@addOnSuccessListener
                            }
                        }

                        // Delete old image with improved logic
                        if (!oldImageUrl.isNullOrEmpty() && oldImageUrl != downloadUrl.toString()) {
                            deleteOldImage(oldImageUrl, groupId)
                        }

                        groupDocRef.update(updateMap)
                            .addOnSuccessListener {
                                AppWidgetManager.getInstance(this).let {
                                    ImageWidgetProvider().updateAppWidget(this, it, widgetId)
                                }
                                Toast.makeText(this, "Encrypted image updated", Toast.LENGTH_SHORT).show()
                                setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
                                finish()
                            }
                            .addOnFailureListener { e ->
                                Log.e("uploadImageToFirebase", "Failed to update Firestore", e)
                                Toast.makeText(this, "Failed to update Firestore: ${e.message}", Toast.LENGTH_SHORT).show()
                                cancelAndFinish()
                            }
                    }
                    .addOnFailureListener { e ->
                        Log.e("StorageUpload", "Failed to upload encrypted image", e)
                        Toast.makeText(this, "Failed to upload encrypted image: ${e.message}", Toast.LENGTH_SHORT).show()
                        cancelAndFinish()
                    }

            } catch (e: Exception) {
                Log.e("uploadImageToFirebase", "Failed to encrypt image", e)
                Toast.makeText(this, "Failed to encrypt image: ${e.message}", Toast.LENGTH_SHORT).show()
                cancelAndFinish()
            }
        }.addOnFailureListener { e ->
            Log.e("uploadImageToFirebase", "Failed to fetch group document", e)
            Toast.makeText(this, "Failed to fetch group data: ${e.message}", Toast.LENGTH_SHORT).show()
            cancelAndFinish()
        }
    }

    private fun deleteOldImage(oldImageUrl: String, groupId: String) {
        try {
            Log.d("StorageUpload", "Attempting to delete old image: $oldImageUrl")

            // Method 1: Try using getReferenceFromUrl (works if URL is still valid)
            FirebaseStorage.getInstance().getReferenceFromUrl(oldImageUrl).delete()
                .addOnSuccessListener {
                    Log.d("StorageUpload", "Successfully deleted old image using URL reference")
                }
                .addOnFailureListener { e ->
                    Log.w("StorageUpload", "Failed to delete using URL reference: ${e.message}")

                    // Method 2: Try extracting filename and deleting by path
                    try {
                        // Extract filename from URL
                        val fileName = extractFileNameFromUrl(oldImageUrl)
                        if (fileName.isNotEmpty()) {
                            val oldImageRef = FirebaseStorage.getInstance()
                                .reference
                                .child("groupWidgets/$groupId/$fileName")

                            oldImageRef.delete()
                                .addOnSuccessListener {
                                    Log.d("StorageUpload", "Successfully deleted old image using path reference")
                                }
                                .addOnFailureListener { pathError ->
                                    Log.e("StorageUpload", "Failed to delete old image using path: ${pathError.message}")
                                }
                        }
                    } catch (extractError: Exception) {
                        Log.e("StorageUpload", "Failed to extract filename from URL", extractError)
                    }
                }
        } catch (e: Exception) {
            Log.e("StorageUpload", "Error in deleteOldImage", e)
        }
    }

    private fun extractFileNameFromUrl(url: String): String {
        return try {
            // Firebase Storage URLs typically have this format:
            // https://firebasestorage.googleapis.com/v0/b/{bucket}/o/{path}?{params}
            val decodedUrl = java.net.URLDecoder.decode(url, "UTF-8")

            // Extract the path part after "/o/"
            val pathStart = decodedUrl.indexOf("/o/") + 3
            val pathEnd = decodedUrl.indexOf("?", pathStart).takeIf { it != -1 } ?: decodedUrl.length
            val fullPath = decodedUrl.substring(pathStart, pathEnd)

            // Extract just the filename (last part after the last /)
            val fileName = fullPath.substringAfterLast("/")
            Log.d("StorageUpload", "Extracted filename: $fileName from URL: $url")
            fileName
        } catch (e: Exception) {
            Log.e("StorageUpload", "Failed to extract filename from URL: $url", e)
            ""
        }
    }



    private fun showFullTextDialog(imageUrl: String?, message: String) {
        setContent {
            Dialog(
                onDismissRequest = { finish() },
                properties = DialogProperties(dismissOnClickOutside = true)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .clip(RoundedCornerShape(28.dp))
                        .background(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFFB0AEEB), // top light purple
                                    Color(0xFFD6B4E4)  // bottom pink
                                )
                            )
                        )
                        .padding(24.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Title
                        Text(
                            text = "Image Message",
                            style = MaterialTheme.typography.titleSmall.copy(
                                color = Color.White.copy(alpha = 0.85f)
                            ),
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        // Image with fixed aspect ratio & placeholder
                        if (!imageUrl.isNullOrEmpty()) {
                            AsyncImage(
                                model = imageUrl,
                                contentDescription = null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 200.dp, max = 400.dp) // adjusts dynamically
                                    .clip(RoundedCornerShape(12.dp)),
                                contentScale = ContentScale.Fit,
                                placeholder = ColorPainter(Color.Gray.copy(alpha = 0.2f)),
                                error = ColorPainter(Color.Gray.copy(alpha = 0.2f))
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                        }

                        // Center-aligned message
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                color = Color.White
                            ),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(20.dp))

                        // Close button
                        Button(
                            onClick = { finish() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White.copy(alpha = 0.25f),
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(16.dp),
                            elevation = ButtonDefaults.buttonElevation(0.dp)
                        ) {
                            Text("Close", fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }


    @Composable
    fun NoteEditorDialog(
        groupId: String,
        widgetId: Int,
        initialNote: String = "",
        initialName: String = "",
        onSave: (String, String, Int) -> Unit,
        onCancel: () -> Unit
    ) {
        var noteText by remember { mutableStateOf(initialNote) }
        var nameText by remember { mutableStateOf(initialName) }
        var noteError by remember { mutableStateOf(false) }
        var isLoading by remember { mutableStateOf(false) }

        Dialog(
            onDismissRequest = onCancel,
            properties = DialogProperties(dismissOnClickOutside = true)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.88f)
                    .clip(RoundedCornerShape(28.dp))
                    .background(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFFB0AEEB), // top light purple
                                Color(0xFFD6B4E4)  // bottom pink
                            )
                        )
                    )
                    .padding(24.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Add Note",
                        style = MaterialTheme.typography.titleSmall.copy(
                            color = Color.White.copy(alpha = 0.85f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "What's your note?",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        ),
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    TextField(
                        value = noteText,
                        onValueChange = {
                            noteText = it
                            noteError = it.isBlank()
                        },
                        placeholder = { Text("Enter note...", color = Color.White.copy(alpha = 0.6f)) },
                        isError = noteError,
                        supportingText = if (noteError) {
                            { Text("Note is required", color = Color.White.copy(alpha = 0.8f)) }
                        } else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Gray.copy(alpha = 0.15f)),
                        colors = TextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            cursorColor = Color.White,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            errorIndicatorColor = Color.Transparent,
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            errorContainerColor = Color.Transparent
                        ),
                        maxLines = 6
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    TextField(
                        value = nameText,
                        onValueChange = { nameText = it },
                        placeholder = { Text("Enter name (optional)", color = Color.White.copy(alpha = 0.6f)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Gray.copy(alpha = 0.15f)),
                        colors = TextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            cursorColor = Color.White,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent
                        )
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = onCancel,
                            colors = ButtonDefaults.textButtonColors(contentColor = Color.White.copy(alpha = 0.85f))
                        ) {
                            Text("Cancel", fontWeight = FontWeight.Medium)
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Button(
                            onClick = {
                                if (noteText.isBlank()) {
                                    noteError = true
                                } else {
                                    isLoading = true
                                    onSave(noteText.trim(), nameText.trim(), widgetId)
                                    isLoading = false
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp),
                            enabled = !isLoading,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White.copy(alpha = 0.25f),
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(16.dp),
                            elevation = ButtonDefaults.buttonElevation(0.dp)
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                Text("Save", fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun ListEditorDialog(
        groupId: String,
        widgetId: Int,
        initialTitle: String = "",
        initialItems: String = "",
        onSave: (String, List<String>, Int) -> Unit,
        onCancel: () -> Unit
    ) {
        var titleText by remember { mutableStateOf(initialTitle) }
        var itemsText by remember { mutableStateOf(initialItems) }
        var titleError by remember { mutableStateOf(false) }
        var isLoading by remember { mutableStateOf(false) }

        // Update the text fields when initial values change
        LaunchedEffect(initialTitle) {
            titleText = initialTitle
        }

        LaunchedEffect(initialItems) {
            itemsText = initialItems
        }

        Dialog(
            onDismissRequest = onCancel,
            properties = DialogProperties(dismissOnClickOutside = true)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.88f)
                    .clip(RoundedCornerShape(28.dp))
                    .background(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFFB0AEEB), // top light purple
                                Color(0xFFD6B4E4)  // bottom pink
                            )
                        )
                    )
                    .padding(24.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Edit List",
                        style = MaterialTheme.typography.titleSmall.copy(
                            color = Color.White.copy(alpha = 0.85f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "Create your list",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        ),
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // Title input
                    TextField(
                        value = titleText,
                        onValueChange = {
                            titleText = it
                            titleError = it.isBlank()
                        },
                        placeholder = { Text("List Title", color = Color.White.copy(alpha = 0.6f)) },
                        isError = titleError,
                        supportingText = if (titleError) {
                            { Text("Title is required", color = Color.White.copy(alpha = 0.8f)) }
                        } else null,
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Gray.copy(alpha = 0.15f)),
                        colors = TextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            cursorColor = Color.White,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            errorIndicatorColor = Color.Transparent,
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            errorContainerColor = Color.Transparent
                        )
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // Items input
                    TextField(
                        value = itemsText,
                        onValueChange = { itemsText = it },
                        placeholder = { Text("Enter items (one per line)", color = Color.White.copy(alpha = 0.6f)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Gray.copy(alpha = 0.15f)),
                        colors = TextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            cursorColor = Color.White,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent
                        ),
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = onCancel,
                            colors = ButtonDefaults.textButtonColors(contentColor = Color.White.copy(alpha = 0.85f))
                        ) {
                            Text("Cancel", fontWeight = FontWeight.Medium)
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Button(
                            onClick = {
                                if (titleText.isBlank()) {
                                    titleError = true
                                } else {
                                    isLoading = true
                                    val items = itemsText.lines()
                                        .map { it.trim() }.filter { it.isNotEmpty() }
                                    onSave(titleText.trim(), items, widgetId)
                                    isLoading = false
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp),
                            enabled = !isLoading,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White.copy(alpha = 0.25f),
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(16.dp),
                            elevation = ButtonDefaults.buttonElevation(0.dp)
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                Text("Save", fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun showNoteEditor(groupId: String, widgetId: Int) {
        setContent {
            val firestore = FirebaseFirestore.getInstance()
            var showDialog by remember { mutableStateOf(true) }
            var initialNote by remember { mutableStateOf("") }
            var initialName by remember { mutableStateOf("") }

            LaunchedEffect(Unit) {
                firestore.collection("groups").document(groupId).get()
                    .addOnSuccessListener { doc ->
                        val groupKey = doc.getString("groupKey")
                        val encNote = doc.getString("widgetNote")
                        val encName = doc.getString("widgetNoteName")

                        if (!groupKey.isNullOrEmpty()) {
                            initialNote = if (!encNote.isNullOrEmpty()) CryptoHelper.decrypt(encNote, groupKey) else ""
                            initialName = if (!encName.isNullOrEmpty()) CryptoHelper.decrypt(encName, groupKey) else ""
                        }
                    }
            }

            if (showDialog) {
                NoteEditorDialog(
                    groupId = groupId,
                    widgetId = widgetId,
                    initialNote = initialNote,
                    initialName = initialName,
                    onSave = { note, name, id ->
                        saveNoteToGroup(groupId, note, name, id)
                        showDialog = false
                    },
                    onCancel = {
                        cancelAndFinish()
                        showDialog = false
                    }
                )
            }
        }
    }

    private fun saveNoteToGroup(groupId: String, note: String, name: String, widgetId: Int) {
        val firestore = FirebaseFirestore.getInstance()
        val groupRef = firestore.collection("groups").document(groupId)

        groupRef.get().addOnSuccessListener { doc ->
            val groupKey = doc.getString("groupKey")
            if (groupKey != null) {
                val encNote = CryptoHelper.encrypt(note, groupKey)
                val encName = CryptoHelper.encrypt(name, groupKey)

                val updateMap = hashMapOf<String, Any>(
                    "widgetNote" to encNote,
                    "widgetNoteName" to encName,
                    "noteLastUpdated" to FieldValue.serverTimestamp()
                )

                Log.d(TAG, "Saving note to groupId=$groupId: note='$note', name='$name'")
                groupRef.update(updateMap)
                    .addOnSuccessListener {
                        Log.d(TAG, "Successfully saved note for groupId=$groupId")
                        AppWidgetManager.getInstance(this).let { manager ->
                            NoteWidgetProvider().updateAppWidget(this, manager, widgetId)
                        }
                        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
                        finish()
                    }
                    .addOnFailureListener { e ->
                        Log.e(TAG, "Failed to save note and name for groupId=$groupId", e)
                        Toast.makeText(this, "Failed to save note: ${e.message}", Toast.LENGTH_SHORT).show()
                        cancelAndFinish()
                    }
            }
        }
    }


// Updated functions for WidgetConfigActivity.kt

    private fun showListEditor(groupId: String, widgetId: Int) {
        setContent {
            val firestore = FirebaseFirestore.getInstance()
            var showDialog by remember { mutableStateOf(false) }
            var initialTitle by remember { mutableStateOf("") }
            var initialItems by remember { mutableStateOf("") }
            var isLoading by remember { mutableStateOf(true) }

            LaunchedEffect(Unit) {
                firestore.collection("groups").document(groupId).get()
                    .addOnSuccessListener { doc ->
                        val groupKey = doc.getString("groupKey")

                        // Decrypt title
                        val encryptedTitle = doc.getString("widgetListTitle")
                        initialTitle = if (!groupKey.isNullOrEmpty() && !encryptedTitle.isNullOrEmpty()) {
                            try {
                                CryptoHelper.decrypt(encryptedTitle, groupKey)
                            } catch (e: Exception) {
                                Log.e(TAG, "Failed to decrypt title", e)
                                ""
                            }
                        } else {
                            ""
                        }

                        // Decrypt items
                        val encryptedItems = doc.get("widgetListItems") as? List<String>
                        initialItems = if (!groupKey.isNullOrEmpty() && !encryptedItems.isNullOrEmpty()) {
                            try {
                                encryptedItems.mapNotNull { encItem ->
                                    if (encItem.isNotBlank()) {
                                        CryptoHelper.decrypt(encItem, groupKey)
                                    } else null
                                }.joinToString("\n")
                            } catch (e: Exception) {
                                Log.e(TAG, "Failed to decrypt items", e)
                                ""
                            }
                        } else {
                            ""
                        }

                        isLoading = false
                        showDialog = true
                    }
                    .addOnFailureListener { e ->
                        Log.e(TAG, "Error fetching list for groupId=$groupId", e)
                        isLoading = false
                        showDialog = true
                    }
            }

            if (showDialog) {
                ListEditorDialog(
                    groupId = groupId,
                    widgetId = widgetId,
                    initialTitle = initialTitle,
                    initialItems = initialItems,
                    onSave = { title, items, id ->
                        saveListToGroup(groupId, title, items, id)
                        showDialog = false
                    },
                    onCancel = {
                        cancelAndFinish()
                        showDialog = false
                    }
                )
            }
        }
    }

    private fun saveListToGroup(groupId: String, title: String, items: List<String>, widgetId: Int) {
        val firestore = FirebaseFirestore.getInstance()
        val groupRef = firestore.collection("groups").document(groupId)

        // First get the group key for encryption
        groupRef.get()
            .addOnSuccessListener { doc ->
                val groupKey = doc.getString("groupKey")
                if (groupKey.isNullOrEmpty()) {
                    Log.e(TAG, "No group key found for encryption")
                    Toast.makeText(this, "Error: No encryption key found", Toast.LENGTH_SHORT).show()
                    cancelAndFinish()
                    return@addOnSuccessListener
                }

                try {
                    // Encrypt title and items
                    val encryptedTitle = if (title.isNotBlank()) {
                        CryptoHelper.encrypt(title, groupKey)
                    } else {
                        ""
                    }

                    val encryptedItems = items.filter { it.isNotBlank() }.map { item ->
                        CryptoHelper.encrypt(item, groupKey)
                    }

                    val updateMap = mapOf(
                        "widgetListTitle" to encryptedTitle,
                        "widgetListItems" to encryptedItems,
                        "listLastUpdated" to FieldValue.serverTimestamp()
                    )

                    Log.d(TAG, "Saving encrypted list to groupId=$groupId: ${items.size} items")
                    groupRef.update(updateMap)
                        .addOnSuccessListener {
                            Log.d(TAG, "Successfully saved encrypted list for groupId=$groupId")

                            // Send broadcast to update all widgets using this group
                            val updateIntent = Intent(this, ListWidgetProvider::class.java).apply {
                                action = ListWidgetProvider.ACTION_UPDATE_LIST
                                putExtra("groupId", groupId)
                            }
                            sendBroadcast(updateIntent)

                            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
                            finish()
                        }
                        .addOnFailureListener { e ->
                            Log.e(TAG, "Failed to save encrypted list for groupId=$groupId", e)
                            Toast.makeText(this, "Failed to save list: ${e.message}", Toast.LENGTH_SHORT).show()
                            cancelAndFinish()
                        }

                } catch (e: Exception) {
                    Log.e(TAG, "Failed to encrypt list data", e)
                    Toast.makeText(this, "Error encrypting data: ${e.message}", Toast.LENGTH_SHORT).show()
                    cancelAndFinish()
                }
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "Failed to get group key for encryption", e)
                Toast.makeText(this, "Failed to get encryption key: ${e.message}", Toast.LENGTH_SHORT).show()
                cancelAndFinish()
            }
    }

    // Fixed checkSubscriptionForWidget in WidgetConfigActivity

    private fun checkSubscriptionForWidget(group: Group, widgetType: WidgetType) {
        setContent {
            var isChecking by remember { mutableStateOf(true) }
            var showSubscriptionDialog by remember { mutableStateOf(false) }
            var error by remember { mutableStateOf<String?>(null) }

            LaunchedEffect(Unit) {
                try {
                    if (!billingManager.isReady()) {
                        billingManager.startConnection()
                        delay(5000) // Wait for connection
                    }
                    billingManager.queryAndAcknowledgeExistingPurchases()
                    delay(1000)
                    billingManager.forceRefreshSubscriptionStatus()
                    delay(3000)
                    if (billingManager.isSubscriptionValid()) {
                        isChecking = false
                        proceedWithWidgetConfig(group, widgetType)
                    } else {
                        isChecking = false
                        showSubscriptionDialog = true
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Subscription check failed", e)
                    error = "Failed to verify subscription: ${e.message}"
                    isChecking = false
                    showSubscriptionDialog = true
                }
            }

            if (isChecking) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        CircularProgressIndicator(color = Color(0xFF6C5CE7))
                        Text("Verifying subscription...", color = Color.Gray)
                        error?.let {
                            Text(
                                text = it,
                                color = Color.Red,
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                        Button(
                            onClick = {
                                isChecking = true
                                error = null
                                billingManager.forceRefreshSubscriptionStatus()
                            },
                            modifier = Modifier.padding(top = 8.dp)
                        ) {
                            Text("Retry")
                        }
                    }
                }
            }

            if (showSubscriptionDialog) {
                SubscriptionDialog(
                    onDismiss = { cancelAndFinish() },
                    onSubscriptionComplete = {
                        isChecking = true
                        billingManager.forceRefreshSubscriptionStatus()
                    }
                )
            }
        }
    }

    // ✅ Add companion object with logging tag
    companion object {
        private const val TAG = "WidgetConfigActivity"
    }

    // ✅ FIXED: Add onResume to refresh subscription status
    override fun onResume() {
        super.onResume()
        // Force refresh subscription status when activity resumes
        billingManager.forceRefreshSubscriptionStatus()
    }

    private fun cancelAndFinish() {
        setResult(RESULT_CANCELED)
        finish()
    }
}

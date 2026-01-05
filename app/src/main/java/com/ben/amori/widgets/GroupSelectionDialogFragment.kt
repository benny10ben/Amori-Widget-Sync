package com.ben.amori.widgets

import android.app.Dialog
import android.content.Context
import android.os.Bundle
import android.util.Log
import android.view.ViewGroup
import android.view.Window
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.fragment.app.DialogFragment
import com.ben.amori.model.Group
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class GroupSelectionDialogFragment : DialogFragment() {

    private var listener: OnGroupSelectedListener? = null

    interface OnGroupSelectedListener {
        fun onGroupSelectedAndConfirmed(group: Group)
    }

    override fun onAttach(context: Context) {
        super.onAttach(context)
        Log.d(TAG, "GroupSelectionDialogFragment onAttach")
        if (context is OnGroupSelectedListener) {
            listener = context
        } else {
            Log.e(TAG, "$context does not implement OnGroupSelectedListener")
            throw RuntimeException("$context must implement OnGroupSelectedListener")
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        Log.d(TAG, "GroupSelectionDialogFragment onCreateDialog")
        val dialog = Dialog(requireContext())
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        // Use ComposeView to host Compose UI
        dialog.setContentView(
            androidx.compose.ui.platform.ComposeView(requireContext()).apply {
                setContent {
                    // Create states for the group list and loading
                    val groupListState = remember { mutableStateListOf<Group>() }
                    var isLoading by remember { mutableStateOf(true) }

                    GroupSelectionDialog(
                        groups = groupListState,
                        isLoading = isLoading,
                        onConfirm = { selectedGroup ->
                            if (selectedGroup != null) {
                                Log.d(TAG, "Confirm clicked, selected group: ${selectedGroup.groupId}")
                                listener?.onGroupSelectedAndConfirmed(selectedGroup)
                                dismiss()
                            } else {
                                Log.w(TAG, "Confirm clicked, no group selected")
                                Toast.makeText(context, "Please select a group", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onCancel = {
                            Log.d(TAG, "Cancel clicked")
                            dismiss()
                        }
                    )

                    // Load groups when the dialog is created
                    LaunchedEffect(Unit) {
                        loadGroups(groupListState) { loading ->
                            isLoading = loading
                        }
                    }
                }
            }
        )

        dialog.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )

        return dialog
    }

    private fun loadGroups(groupList: MutableList<Group>, onLoadingStateChanged: (Boolean) -> Unit) {
        Log.d(TAG, "Loading groups")
        onLoadingStateChanged(true)

        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: run {
            Log.e(TAG, "No authenticated user")
            onLoadingStateChanged(false)
            Toast.makeText(context, "Please log in to select a group", Toast.LENGTH_SHORT).show()
            dismiss()
            return
        }

        // ✅ Simplified: Direct query using UID - no need to fetch username
        FirebaseFirestore.getInstance()
            .collection("groups")
            .whereArrayContains("membersUids", uid)
            .get()
            .addOnSuccessListener { result ->
                groupList.clear()
                groupList.addAll(result.mapNotNull { doc ->
                    val name = doc.getString("name") ?: return@mapNotNull null
                    Group(groupId = doc.id, name = name)
                })
                onLoadingStateChanged(false)
                Log.d(TAG, "Loaded ${groupList.size} groups")
                if (groupList.isNotEmpty()) {
                    Toast.makeText(context, "Loaded ${groupList.size} groups", Toast.LENGTH_SHORT).show()
                }
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "Failed to load groups", e)
                onLoadingStateChanged(false)
                Toast.makeText(context, "Failed to load groups: ${e.message}", Toast.LENGTH_SHORT).show()
                dismiss()
            }
    }

    companion object {
        private const val TAG = "GroupSelectionDialog"
    }
}

@Composable
fun GroupSelectionDialog(
    groups: List<Group>,
    isLoading: Boolean,
    onConfirm: (Group?) -> Unit,
    onCancel: () -> Unit
) {
    var selectedGroup by remember { mutableStateOf<Group?>(null) }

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
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // Title
                Text(
                    text = "Select a Group",
                    style = MaterialTheme.typography.headlineSmall.copy(
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    ),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Content based on loading state
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 100.dp, max = 300.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        isLoading -> {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(40.dp)
                            )
                        }
                        groups.isEmpty() -> {
                            Text(
                                text = "No groups available",
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    color = Color.White.copy(alpha = 0.85f)
                                ),
                                textAlign = TextAlign.Center
                            )
                        }
                        else -> {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.Gray.copy(alpha = 0.15f))
                                    .padding(8.dp)
                            ) {
                                items(groups) { group ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { selectedGroup = group }
                                            .padding(8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = group.name,
                                            style = MaterialTheme.typography.bodyLarge.copy(
                                                color = Color.White.copy(alpha = 0.85f)
                                            )
                                        )
                                        RadioButton(
                                            selected = selectedGroup?.groupId == group.groupId,
                                            onClick = { selectedGroup = group },
                                            colors = RadioButtonDefaults.colors(
                                                selectedColor = Color.White,
                                                unselectedColor = Color.White.copy(alpha = 0.6f)
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Action buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onCancel,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = Color.White.copy(alpha = 0.85f)
                        )
                    ) {
                        Text("Cancel", fontWeight = FontWeight.Medium)
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Button(
                        onClick = { onConfirm(selectedGroup) },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White.copy(alpha = 0.25f),
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(16.dp),
                        elevation = ButtonDefaults.buttonElevation(0.dp)
                    ) {
                        Text("Confirm", fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}
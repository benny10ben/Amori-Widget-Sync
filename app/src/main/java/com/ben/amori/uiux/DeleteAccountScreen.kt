package com.ben.amori.uiux

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.ben.amori.viewmodel.UserViewModel
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeleteAccountScreen(
    navController: NavController,
    userViewModel: UserViewModel = viewModel()
) {
    var isChecked by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val coroutineScope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Delete Account", color = Color.Black, fontSize = 20.sp) },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.Black)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White)
            )
        },
        containerColor = Color.White
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .padding(horizontal = 24.dp, vertical = 0.dp)
                .fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Text(
                "Delete Your Account",
                fontSize = 26.sp,
                color = Color.Black,
                style = MaterialTheme.typography.headlineSmall
            )

            Text(
                "Deleting your account will permanently erase your account and all associated data including groups, messages, and shared content. This action cannot be undone.",
                fontSize = 16.sp,
                color = Color.Black.copy(alpha = 0.8f)
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = isChecked,
                    onCheckedChange = { isChecked = it },
                    colors = CheckboxDefaults.colors(checkedColor = Color.Black)
                )
                Spacer(Modifier.width(8.dp))
                Text("I understand and want to delete my account", color = Color.Black, fontSize = 16.sp)
            }

            if (error != null) {
                Text(error!!, color = Color.Red, fontSize = 14.sp)
            }

            Button(
                onClick = {
                    coroutineScope.launch {
                        isDeleting = true
                        error = null
                        val errMsg = deleteAccountCoroutine(userViewModel, navController)
                        if (errMsg != null) error = errMsg
                        isDeleting = false
                    }
                },
                enabled = isChecked && !isDeleting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.Red,
                    contentColor = Color.White,
                    disabledContainerColor = Color.Red.copy(alpha = 0.4f),
                    disabledContentColor = Color.White
                ),
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) {
                if (isDeleting) CircularProgressIndicator(color = Color.White, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                else Text("Delete Account")
            }
        }
    }
}

// ----------------------
// Coroutine function to delete account safely
// ----------------------
suspend fun deleteAccountCoroutine(
    userViewModel: UserViewModel,
    navController: NavController
): String? {
    val user = FirebaseAuth.getInstance().currentUser ?: return "No user logged in"
    val uid = user.uid
    val db = FirebaseFirestore.getInstance()

    return try {
        val userRef = db.collection("users").document(uid)

        // 🔹 Fetch stored username from profile
        val profileSnap = userRef.collection("public").document("profile").get().await()
        val storedUsername = profileSnap.getString("username")

        // 1️⃣ Update or delete groups
        val groupsSnap = db.collection("groups")
            .whereArrayContains("membersUids", uid)
            .get()
            .await()

        val batchGroups = db.batch()
        groupsSnap.documents.forEach { doc ->
            val members = doc.get("members") as? List<*> ?: emptyList<String>()
            val groupRef = doc.reference

            if (storedUsername != null && members.size == 1 && members.contains(storedUsername)) {
                batchGroups.delete(groupRef)
            } else {
                storedUsername?.let {
                    batchGroups.update(groupRef, "members", FieldValue.arrayRemove(it))
                }
                batchGroups.update(groupRef, "membersUids", FieldValue.arrayRemove(uid))
            }
        }
        batchGroups.commit().await()

        // 2️⃣ Delete private subcollection
        val privateSnap = userRef.collection("private").get().await()
        val privateBatch = db.batch()
        privateSnap.documents.forEach { privateBatch.delete(it.reference) }
        privateBatch.commit().await()

        // 3️⃣ Delete public subcollection
        val publicSnap = userRef.collection("public").get().await()
        val publicBatch = db.batch()
        publicSnap.documents.forEach { publicBatch.delete(it.reference) }
        publicBatch.commit().await()

        // 4️⃣ Delete username document
        storedUsername?.takeIf { it.isNotBlank() }?.let { safeUsername ->
            db.collection("usernames").document(safeUsername.lowercase()).delete().await()
        }

        // 5️⃣ Delete main user document
        userRef.delete().await()

        // 6️⃣ Delete Firebase Auth user
        user.delete().await()

        // Clear local cache and navigate
        userViewModel.clearCache()
        navController.navigate("welcome") { popUpTo("main") { inclusive = true } }

        null // no error
    } catch (e: Exception) {
        e.message
    }
}



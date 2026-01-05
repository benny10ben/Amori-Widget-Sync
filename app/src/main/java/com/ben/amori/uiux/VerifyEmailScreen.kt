package com.ben.amori.uiux
//
//import androidx.compose.foundation.layout.*
//import androidx.compose.material3.*
//import androidx.compose.runtime.*
//import androidx.compose.ui.Alignment
//import androidx.compose.ui.Modifier
//import androidx.compose.ui.text.style.TextAlign
//import androidx.compose.ui.unit.dp
//import androidx.navigation.NavController
//import com.ben.amori.viewmodel.AuthViewModel
//import com.google.firebase.auth.FirebaseAuth
//import kotlinx.coroutines.delay
//
//@OptIn(ExperimentalMaterial3Api::class)
//@Composable
//fun VerifyEmailScreen(
//    navController: NavController,
//    email: String,
//    authViewModel: AuthViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
//) {
//    var message by remember { mutableStateOf("A verification email has been sent to $email. Please verify to continue.") }
//    var error by remember { mutableStateOf<String?>(null) }
//    var isChecking by remember { mutableStateOf(false) }
//
//    Scaffold(
//        containerColor = MaterialTheme.colorScheme.background
//    ) { innerPadding ->
//        Box(
//            modifier = Modifier
//                .fillMaxSize()
//                .padding(innerPadding),
//            contentAlignment = Alignment.Center
//        ) {
//            Column(
//                modifier = Modifier
//                    .fillMaxWidth()
//                    .padding(24.dp),
//                horizontalAlignment = Alignment.CenterHorizontally
//            ) {
//                Text(
//                    text = "Verify Your Email",
//                    style = MaterialTheme.typography.headlineLarge,
//                    color = MaterialTheme.colorScheme.primary,
//                    textAlign = TextAlign.Center
//                )
//
//                Spacer(Modifier.height(16.dp))
//
//                Text(
//                    text = message,
//                    style = MaterialTheme.typography.bodyLarge,
//                    textAlign = TextAlign.Center,
//                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f)
//                )
//
//                Spacer(Modifier.height(32.dp))
//
//                // Resend Email Button
//                Button(
//                    onClick = {
//                        authViewModel.resendVerificationEmail { success, msg ->
//                            if (success) {
//                                message = msg ?: "Verification email resent to $email."
//                            } else {
//                                error = msg ?: "Failed to resend email."
//                            }
//                        }
//                    },
//                    modifier = Modifier.fillMaxWidth()
//                ) {
//                    Text("Resend Verification Email")
//                }
//
//                Spacer(Modifier.height(16.dp))
//
//                // Continue Button
//                Button(
//                    onClick = {
//                        isChecking = true
//                        error = null
//                        val user = FirebaseAuth.getInstance().currentUser
//                        user?.reload()?.addOnCompleteListener {
//                            isChecking = false
//                            if (user != null && user.isEmailVerified) {
//                                authViewModel.uploadFCMToken() // ✅ ensure FCM token is saved
//                                navController.navigate("main") {
//                                    popUpTo("verifyEmail/$email") { inclusive = true }
//                                }
//                            } else {
//                                error = "Email not verified yet. Please check your inbox."
//                            }
//                        }
//                    },
//                    modifier = Modifier.fillMaxWidth(),
//                    enabled = !isChecking
//                ) {
//                    if (isChecking) {
//                        CircularProgressIndicator(
//                            color = MaterialTheme.colorScheme.onPrimary,
//                            strokeWidth = 2.dp,
//                            modifier = Modifier.size(20.dp)
//                        )
//                    } else {
//                        Text("Continue")
//                    }
//                }
//
//                error?.let {
//                    Spacer(Modifier.height(16.dp))
//                    Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
//                }
//            }
//        }
//    }
//
//    // Auto-check verification every 5 seconds
//    LaunchedEffect(Unit) {
//        while (true) {
//            delay(5000)
//            val user = FirebaseAuth.getInstance().currentUser
//            user?.reload()?.addOnSuccessListener {
//                if (user.isEmailVerified) {
//                    authViewModel.uploadFCMToken() // ✅ Add this here too
//                    navController.navigate("main") {
//                        popUpTo("verifyEmail/$email") { inclusive = true }
//                    }
//                }
//            }
//        }
//    }
//}

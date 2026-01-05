package com.ben.amori.uiux

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.ben.amori.viewmodel.AuthViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RegisterScreen(
    navController: NavController,
    authViewModel: AuthViewModel = viewModel()
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var isRegistering by remember { mutableStateOf(false) }
    var isCheckingUsername by remember { mutableStateOf(false) } // New state for username checking
    var showTermsDialog by remember { mutableStateOf(false) }
    var passwordVisible by remember { mutableStateOf(false) }
    var confirmPasswordVisible by remember { mutableStateOf(false) }

    val textFieldColors = TextFieldDefaults.colors(
        focusedTextColor = Color.Black,
        unfocusedTextColor = Color.Black,
        cursorColor = Color.Black,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
        focusedContainerColor = Color.White.copy(alpha = 0.15f),
        unfocusedContainerColor = Color.White.copy(alpha = 0.15f)
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .padding(horizontal = 24.dp)
            .imePadding()
            .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Create Account",
                style = MaterialTheme.typography.titleSmall.copy(
                    color = Color.Black.copy(alpha = 0.85f)
                ),
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Register to start your journey",
                style = MaterialTheme.typography.headlineSmall.copy(
                    color = Color.Black,
                    fontWeight = FontWeight.Bold
                ),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Username field
            TextField(
                value = username,
                onValueChange = {
                    username = it
                    // Clear error when user starts typing
                    if (error != null) error = null
                },
                placeholder = { Text("Username", color = Color.Black.copy(alpha = 0.6f)) },
                singleLine = true,
                colors = textFieldColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.05f))
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Email field
            TextField(
                value = email,
                onValueChange = {
                    email = it
                    // Clear error when user starts typing
                    if (error != null) error = null
                },
                placeholder = { Text("Email", color = Color.Black.copy(alpha = 0.6f)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                colors = textFieldColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.05f))
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Password field with visibility toggle
            TextField(
                value = password,
                onValueChange = {
                    password = it
                    // Clear error when user starts typing
                    if (error != null) error = null
                },
                placeholder = { Text("Password", color = Color.Black.copy(alpha = 0.6f)) },
                singleLine = true,
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Text(
                            text = if (passwordVisible) "Hide" else "Show",
                            color = Color.Black.copy(alpha = 0.6f),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                colors = textFieldColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.05f))
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Confirm Password field with visibility toggle
            TextField(
                value = confirmPassword,
                onValueChange = {
                    confirmPassword = it
                    // Clear error when user starts typing
                    if (error != null) error = null
                },
                placeholder = { Text("Confirm Password", color = Color.Black.copy(alpha = 0.6f)) },
                singleLine = true,
                visualTransformation = if (confirmPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { confirmPasswordVisible = !confirmPasswordVisible }) {
                        Text(
                            text = if (confirmPasswordVisible) "Hide" else "Show",
                            color = Color.Black.copy(alpha = 0.6f),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                colors = textFieldColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.05f))
            )

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = {
                    // Basic validation first
                    if (username.isBlank() || email.isBlank() || password.isBlank() || confirmPassword.isBlank()) {
                        error = "All fields are required"
                        return@Button
                    }
                    if (password != confirmPassword) {
                        error = "Passwords do not match"
                        return@Button
                    }

                    // Clear any previous errors
                    error = null
                    isCheckingUsername = true

                    // Check username availability before showing terms dialog
                    authViewModel.checkUsernameAvailability(username.trim()) { isAvailable, errorMessage ->
                        isCheckingUsername = false
                        if (isAvailable) {
                            // Username is available, show terms dialog
                            showTermsDialog = true
                        } else {
                            // Username not available, show error
                            error = errorMessage
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFABABDC),
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(16.dp),
                elevation = ButtonDefaults.buttonElevation(0.dp),
                enabled = !isRegistering && !isCheckingUsername
            ) {
                when {
                    isCheckingUsername -> {
                        CircularProgressIndicator(
                            color = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    isRegistering -> {
                        CircularProgressIndicator(
                            color = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    else -> {
                        Text("Continue", fontWeight = FontWeight.Medium)
                    }
                }
            }

            error?.let {
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = it, color = Color.Red)
            }

            Spacer(modifier = Modifier.height(16.dp))

            TextButton(onClick = { navController.navigate("login") }) {
                Text("Already have an account? Login", color = Color.Black)
            }
        }
    }

    if (showTermsDialog) {
        TermsAndConditionsDialog(
            onDismiss = {
                showTermsDialog = false
                // Reset states when dialog is dismissed
                isRegistering = false
            },
            onAccept = {
                showTermsDialog = false
                isRegistering = true

                // Username already checked, so proceed with registration
                authViewModel.registerUser(
                    username = username.trim(),
                    email = email.trim(),
                    password = password
                ) { success, message ->
                    isRegistering = false
                    if (success) {
                        // Directly navigate to MainScreen
                        navController.navigate("main") {
                            popUpTo("register") { inclusive = true }
                        }
                    } else {
                        error = message
                    }
                }
            }
        )
    }
}


@Composable
fun TermsAndConditionsDialog(
    onDismiss: () -> Unit,
    onAccept: () -> Unit
) {
    var isChecked by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Dialog(
        onDismissRequest = onDismiss,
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
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Terms and Conditions",
                        style = MaterialTheme.typography.titleSmall.copy(
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Text(
                    text = "By registering an account, you agree to the following:",
                    style = MaterialTheme.typography.bodyMedium.copy(color = Color.White)
                )

                listOf(
                    "Your data is end-to-end encrypted before reaching the cloud, ensuring maximum privacy and security.",
                    "We do not display ads, track your activity, or sell your data to third parties.",
                    "You can delete your account and all associated data at any time.",
                    "You are responsible for maintaining the confidentiality of your login credentials.",
                    "Only essential data required for app functionality is stored securely.",
                    "We comply with applicable data protection laws and regulations.",
                    "You must be at least 13 years old to use this app.",
                    "We reserve the right to update these terms, with changes communicated to you.",
                    "Your use of the app is at your own risk, and we are not liable for any damages arising from its use.",
                    "You agree not to misuse the app or attempt to access it unlawfully."
                ).forEach {
                    Text(
                        "• $it",
                        style = MaterialTheme.typography.bodyMedium.copy(color = Color.White)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = isChecked,
                        onCheckedChange = { isChecked = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = Color.Black,
                            uncheckedColor = Color.White
                        )
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "I agree to the Terms and Conditions",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = Color.White.copy(alpha = 0.15f),
                            contentColor = Color.White
                        ),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                    ) {
                        Text("Cancel")
                    }

                    Button(
                        onClick = {
                            if (isChecked) onAccept()
                        },
                        enabled = isChecked,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color(0xFFB0AEEB)
                        ),
                        shape = RoundedCornerShape(16.dp),
                        elevation = ButtonDefaults.buttonElevation(0.dp)
                    ) {
                        Text("Register")
                    }
                }
            }
        }
    }
}




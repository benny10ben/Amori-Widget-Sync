package com.ben.amori.uiux

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TermsOfServiceScreen(navController: NavController) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Terms of Service", color = Color.Black) },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.Black)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White)
            )
        },
        containerColor = Color.White
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(horizontal = 24.dp, vertical = 0.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "Using Amori",
                style = MaterialTheme.typography.headlineSmall,
                color = Color.Black
            )

            BulletPoint("You must be at least 13 years old to use this app.")
            BulletPoint("You are responsible for keeping your account and login credentials secure.")
            BulletPoint("We may send you a verification email as part of account setup and recovery.")

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                "Privacy and Data",
                style = MaterialTheme.typography.headlineSmall,
                color = Color.Black
            )

            BulletPoint("No ads, no trackers, and no selling of your data.")
            BulletPoint("All user content (messages, photos, etc.) is encrypted before reaching our servers.")
            BulletPoint("We only store minimal, essential metadata required for syncing and functionality.")
            BulletPoint("You may delete your account and all associated data at any time.")

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                "Acceptable Use",
                style = MaterialTheme.typography.headlineSmall,
                color = Color.Black
            )

            BulletPoint("Do not use Amori to harass, spam, or exploit others.")
            BulletPoint("Do not interfere with the app’s functionality or infrastructure.")
            BulletPoint("We reserve the right to suspend or terminate accounts that violate these terms.")

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                "Limitation of Liability",
                style = MaterialTheme.typography.headlineSmall,
                color = Color.Black
            )

            BulletPoint("Amori is provided 'as is' without warranties or guarantees of availability.")
            BulletPoint("We are not liable for data loss, service interruptions, or misuse of the app.")

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                "Updates and Termination",
                style = MaterialTheme.typography.headlineSmall,
                color = Color.Black
            )

            BulletPoint("We may update these terms and notify you within the app.")
            BulletPoint("By continuing to use the app, you accept any changes made to these terms.")
            BulletPoint("You may stop using the app at any time by deleting your account.")

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                "By using Amori, you agree to these terms and our commitment to your privacy.",
                color = Color.DarkGray
            )

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}


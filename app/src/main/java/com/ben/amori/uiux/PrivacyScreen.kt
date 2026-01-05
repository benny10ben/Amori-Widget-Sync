package com.ben.amori.uiux

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyScreen(navController: NavController) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "Privacy Policy",
                        color = Color.Black,
                        fontSize = 20.sp
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(
                            imageVector = Icons.Default.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.Black
                        )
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
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 0.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Text(
                text = "Your Privacy Matters",
                fontSize = 26.sp,
                color = Color.Black,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = "Amori is designed with your privacy at its core. Here's what that means for you:",
                fontSize = 18.sp,
                color = Color.Black
            )

            BulletPoint("No ads. Your experience with our app is completely ad-free, always.")
            BulletPoint("No trackers. We do not track your activity or behavior. Your data stays on your device unless you choose to share it.")
            BulletPoint("No data sales. We never sell, share, or disclose your personal information to third parties for any purpose.")
            BulletPoint("End-to-end encryption. All your data, including messages, photos, and other content, is encrypted before leaving your device, ensuring only you can access it.")
            BulletPoint("Minimal data collection. We collect only the essential data required to operate the app securely and provide its core functionality.")
            BulletPoint("Data control and transparency. You have full control over your data and can delete your account and all associated data at any time through the app settings.")
            BulletPoint("Secure storage. Any data stored is encrypted and protected using industry-standard security practices.")
            BulletPoint("No profiling. We do not create user profiles for marketing or any other purposes.")
            BulletPoint("Compliance with laws. We adhere to all applicable data protection regulations, including GDPR and CCPA, where relevant.")
            BulletPoint("Children’s privacy. We do not knowingly collect data from users under 13 years of age without verifiable parental consent.")
            BulletPoint("Updates to this policy. We may update this privacy policy as needed, and any changes will be communicated to you through the app or via email.")

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "We’re committed to building a safe space for your most personal connections — with no compromise on privacy.",
                fontSize = 16.sp,
                color = Color.DarkGray
            )

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
fun BulletPoint(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = "•",
            color = Color.Black,
            fontSize = 20.sp,
            modifier = Modifier.padding(end = 8.dp)
        )
        Text(
            text = text,
            color = Color.Black,
            fontSize = 17.sp,
            lineHeight = 22.sp
        )
    }
}

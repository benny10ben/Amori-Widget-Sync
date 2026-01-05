package com.ben.amori.uiux

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpScreen(navController: NavController) {
    val faqSections = listOf(
        "General" to listOf(
            "What is Amori?" to "Amori is a privacy-first app that provides a secure, ad-free, and tracker-free experience for communication and content sharing, with all data protected by end-to-end encryption.",
            "Is Amori really free of ads and trackers?" to "Yes, Amori has no ads or trackers. We do not monitor your activity or share your data with third parties."
        ),
        "Account and Data" to listOf(
            "How do I create an account?" to "Download Amori from your app store, sign up with an email address, and verify your account via the email we send you.",
            "Can I delete my account?" to "Yes, you can permanently delete your account and all associated data at any time through the app’s settings.",
            "What data does Amori collect?" to "We collect only minimal metadata (e.g., account details for syncing) necessary for app functionality. All user content is end-to-end encrypted."
        ),
        "Privacy and Security" to listOf(
            "How is my data protected?" to "All your data, including messages and photos, is end-to-end encrypted before leaving your device, ensuring only you and your intended recipient can access it.",
            "Do you share my data with anyone?" to "No, we never sell, share, or disclose your data to third parties for any purpose.",
            "What happens to my data if I delete my account?" to "When you delete your account, all associated data is permanently removed from our servers."
        ),
        "Troubleshooting" to listOf(
            "Why didn’t I receive my verification email?" to "Check your spam or junk folder. If you still don’t see it, contact support, and we’ll assist you with account setup or recovery.",
            "What if I forget my password?" to "Use the 'Forgot Password' option in the app to reset it via a secure email link.",
            "What should I do if the app isn’t working properly?" to "Ensure you have the latest version of Amori. If issues persist, contact our support team for assistance."
        ),
        "Contact Us" to listOf(
            "Email" to "support@amori.app",
            "Website" to "www.amori.app/support",
            "Response Time" to "We aim to respond to all inquiries within 24-48 hours.",
            "Urgent Issues" to "For urgent issues, please include 'Urgent' in your email subject line."
        )
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "Help & FAQ",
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
                .padding(horizontal = 24.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Text(
                text = "Frequently Asked Questions",
                fontSize = 26.sp,
                color = Color.Black,
                fontWeight = FontWeight.Bold
            )

            faqSections.forEach { (sectionTitle, faqList) ->
                Text(
                    text = sectionTitle,
                    fontSize = 20.sp,
                    color = Color.Black,
                    fontWeight = FontWeight.SemiBold
                )

                faqList.forEach { (question, answer) ->
                    ExpandableFaqItem(question, answer)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "We’re here to help you use Amori securely and confidently. Reach out with any questions!",
                fontSize = 16.sp,
                color = Color.DarkGray
            )
        }
    }
}

@Composable
fun ExpandableFaqItem(question: String, answer: String) {
    var expanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFF9F9F9))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }, // Make the entire row clickable
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = question,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.Black,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = Color.Black
                )
            }
            if (expanded) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = answer,
                    fontSize = 15.sp,
                    color = Color.DarkGray
                )
            }
        }
    }
}
package com.ben.amori.subscription

import androidx.activity.ComponentActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.ProductDetails
import com.ben.amori.billing.BillingManager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionDialog(
    onDismiss: () -> Unit,
    onSubscriptionComplete: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as ComponentActivity
    val billingManager = BillingManager.getInstance(context)

    val availableProducts by billingManager.availableProducts.observeAsState(emptyList())
    val purchaseResult by billingManager.purchaseResult.observeAsState()
    val isLoadingBilling by billingManager.isLoading.observeAsState(true)

    var selectedProductId by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }

    // Force reload products when dialog open
    LaunchedEffect(Unit) {
        if (!billingManager.isReady() || availableProducts.isEmpty()) {
            billingManager.retryLoadProducts()
        }
    }

    // Handle purchase result
    LaunchedEffect(purchaseResult) {
        when (purchaseResult) {
            is BillingManager.PurchaseResult.Success -> {
                isLoading = false
                onSubscriptionComplete()
                billingManager.clearPurchaseResult()
            }
            is BillingManager.PurchaseResult.Canceled -> {
                isLoading = false
                billingManager.clearPurchaseResult()
            }
            is BillingManager.PurchaseResult.Error -> {
                isLoading = false
                // You can show error message here if needed
                billingManager.clearPurchaseResult()
            }
            null -> {} // Do nothing
        }
    }

    Dialog(
        onDismissRequest = {
            if (!isLoading) onDismiss()
        },
        properties = DialogProperties(dismissOnClickOutside = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(24.dp))
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF1A1A2E),
                            Color(0xFF16213E)
                        )
                    )
                )
                .padding(24.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.Star,
                            contentDescription = null,
                            tint = Color(0xFFFFD700),
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = "Mood Widget Premium",
                            style = MaterialTheme.typography.headlineSmall.copy(
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp
                            )
                        )
                    }

                    if (!isLoading) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Close",
                                tint = Color.White.copy(alpha = 0.7f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // Features list
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Premium Features:",
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    )

                    val features = listOf(
                        "Unlimited mood widgets",
                        "Share moods with your partner",
                        "Beautiful widget themes",
                        "Advanced mood analytics",
                        "Priority customer support"
                    )

                    features.forEach { feature ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = null,
                                tint = Color(0xFF4CAF50),
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = feature,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = Color.White.copy(alpha = 0.9f)
                                )
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Subscription options section
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Choose your plan:",
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    )

                    // Subscription options with loading state
                    if (isLoadingBilling) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    modifier = Modifier.size(32.dp)
                                )
                                Text(
                                    text = "Loading subscription options...",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = Color.White.copy(alpha = 0.7f)
                                    ),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else if (availableProducts.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = "No subscription options available",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = Color.White.copy(alpha = 0.7f)
                                    ),
                                    textAlign = TextAlign.Center
                                )

                                Button(
                                    onClick = { billingManager.retryLoadProducts() },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFF6C5CE7).copy(alpha = 0.3f),
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier.height(36.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Retry", fontSize = 14.sp)
                                }
                            }
                        }
                    } else {
                        // Display available products
                        availableProducts.forEach { product ->
                            SubscriptionOptionCard(
                                product = product,
                                isSelected = selectedProductId == product.productId,
                                onClick = { selectedProductId = product.productId }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Purchase button
                Button(
                    onClick = {
                        selectedProductId?.let { productId ->
                            val product = availableProducts.find { it.productId == productId }
                            product?.let {
                                isLoading = true
                                billingManager.launchBillingFlow(activity, it)
                            }
                        }
                    },
                    enabled = selectedProductId != null && !isLoading && !isLoadingBilling && availableProducts.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF6C5CE7),
                        contentColor = Color.White,
                        disabledContainerColor = Color.Gray.copy(alpha = 0.3f)
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            color = Color.White,
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text(
                            text = when {
                                isLoadingBilling -> "Loading..."
                                selectedProductId != null -> "Subscribe Now"
                                availableProducts.isEmpty() -> "No Plans Available"
                                else -> "Select a Plan"
                            },
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Terms and privacy
                Text(
                    text = "By subscribing, you agree to our Terms of Service and Privacy Policy. Cancel anytime in Google Play Store.",
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 11.sp
                    ),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun SubscriptionOptionCard(
    product: ProductDetails,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val isOneTime = product.productId == BillingManager.ONE_TIME_PURCHASE
    val isYearly = product.productId == BillingManager.YEARLY_SUBSCRIPTION

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (isSelected)
                    Color(0xFF6C5CE7).copy(alpha = 0.2f)
                else
                    Color.White.copy(alpha = 0.05f)
            )
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected)
                    Color(0xFF6C5CE7)
                else
                    Color.White.copy(alpha = 0.2f),
                shape = RoundedCornerShape(16.dp)
            )
            .clickable { onClick() }
            .padding(16.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = when (product.productId) {
                                BillingManager.MONTHLY_SUBSCRIPTION -> "Monthly"
                                BillingManager.YEARLY_SUBSCRIPTION -> "Yearly"
                                BillingManager.ONE_TIME_PURCHASE -> "Lifetime"
                                else -> "Premium Plan"
                            },
                            style = MaterialTheme.typography.titleMedium.copy(
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold
                            )
                        )

                        if (isYearly) {
                            Text(
                                text = "SAVE 17%",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = Color(0xFF4CAF50),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp
                                ),
                                modifier = Modifier
                                    .background(
                                        Color(0xFF4CAF50).copy(alpha = 0.2f),
                                        RoundedCornerShape(4.dp)
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }

                        if (isOneTime) {
                            Text(
                                text = "LIMITED",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = Color(0xFFFF6B6B),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp
                                ),
                                modifier = Modifier
                                    .background(
                                        Color(0xFFFF6B6B).copy(alpha = 0.2f),
                                        RoundedCornerShape(4.dp)
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Text(
                        text = getProductPrice(product),
                        style = MaterialTheme.typography.headlineMedium.copy(
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    )

                    if (!isOneTime) {
                        Text(
                            text = getProductDescription(product),
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = Color.White.copy(alpha = 0.7f)
                            )
                        )
                    } else {
                        Text(
                            text = "One-time payment • First 1000 users only",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = Color.White.copy(alpha = 0.7f)
                            )
                        )
                    }
                }

                RadioButton(
                    selected = isSelected,
                    onClick = onClick,
                    colors = RadioButtonDefaults.colors(
                        selectedColor = Color(0xFF6C5CE7),
                        unselectedColor = Color.White.copy(alpha = 0.5f)
                    )
                )
            }
        }
    }
}

private fun getProductPrice(product: ProductDetails): String {
    return when (product.productType) {
        BillingClient.ProductType.SUBS -> {
            product.subscriptionOfferDetails?.firstOrNull()?.pricingPhases?.pricingPhaseList?.firstOrNull()?.formattedPrice ?: "N/A"
        }
        BillingClient.ProductType.INAPP -> {
            product.oneTimePurchaseOfferDetails?.formattedPrice ?: "N/A"
        }
        else -> "N/A"
    }
}

private fun getProductDescription(product: ProductDetails): String {
    return when (product.productId) {
        BillingManager.MONTHLY_SUBSCRIPTION -> "Billed monthly • Cancel anytime"
        BillingManager.YEARLY_SUBSCRIPTION -> "Billed yearly • Cancel anytime"
        else -> "Premium subscription • Cancel anytime"
    }
}

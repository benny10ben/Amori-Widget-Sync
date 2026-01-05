package com.ben.amori.billing

import android.app.Activity
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.android.billingclient.api.*
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.*

class BillingManager private constructor(private val context: Context) : PurchasesUpdatedListener {

    companion object {
        private const val TAG = "BillingManager"

        // Product IDs - update these with your actual Google Play Console IDs
        const val MONTHLY_SUBSCRIPTION = "mood_widget_premium_monthly"
        const val YEARLY_SUBSCRIPTION = "mood_widget_premium_yearly"
        const val ONE_TIME_PURCHASE = "mood_widget_premium_lifetime"

        @Volatile
        private var INSTANCE: BillingManager? = null

        fun getInstance(context: Context): BillingManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: BillingManager(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    private var billingClient: BillingClient = BillingClient.newBuilder(context)
        .setListener(this)
        .enablePendingPurchases()
        .build()

    private val firestore = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    private val coroutineScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    // Add these properties to track loading state
    private var subscriptionProductsLoaded = false
    private var inAppProductsLoaded = false

    // LiveData for UI observation
    private val _availableProducts = MutableLiveData<List<ProductDetails>>(emptyList())
    val availableProducts: LiveData<List<ProductDetails>> = _availableProducts

    private val _purchaseResult = MutableLiveData<PurchaseResult?>(null)
    val purchaseResult: LiveData<PurchaseResult?> = _purchaseResult

    private val _isSubscribed = MutableLiveData<Boolean>(false)
    val isSubscribed: LiveData<Boolean> = _isSubscribed

    private val _subscriptionStatus = MutableLiveData<SubscriptionStatus?>(null)
    val subscriptionStatus: LiveData<SubscriptionStatus?> = _subscriptionStatus

    private val _isLoading = MutableLiveData<Boolean>(true)
    val isLoading: LiveData<Boolean> = _isLoading

    sealed class PurchaseResult {
        object Success : PurchaseResult()
        object Canceled : PurchaseResult()
        data class Error(val message: String) : PurchaseResult()
    }

    data class SubscriptionStatus(
        val isActive: Boolean,
        val subscriptionId: String?,
        val expiryTime: Long?,
        val productType: String? // "subscription" or "one_time"
    )

    init {
        startConnection()
    }

    private var connectionRetryCount = 0
    private val MAX_RETRIES = 3

    fun startConnection() {
        Log.d(TAG, "Starting billing client connection (attempt ${connectionRetryCount + 1})...")
        _isLoading.value = true

        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    Log.d(TAG, "Billing client connected successfully")
                    connectionRetryCount = 0
                    loadAvailableProducts()
                    queryAndAcknowledgeExistingPurchases()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        checkBackendSubscriptionStatus()
                    }
                } else {
                    Log.e(TAG, "Failed to connect to billing client: ${billingResult.debugMessage}")
                    _isLoading.value = false
                    connectionRetryCount++
                    if (connectionRetryCount < MAX_RETRIES) {
                        coroutineScope.launch {
                            delay(3000)
                            startConnection()
                        }
                    } else {
                        Log.e(TAG, "Max retries reached for billing connection")
                        _purchaseResult.value = PurchaseResult.Error("Unable to connect to billing service")
                    }
                }
            }

            override fun onBillingServiceDisconnected() {
                Log.d(TAG, "Billing service disconnected")
                _isLoading.value = true
                connectionRetryCount++
                if (connectionRetryCount < MAX_RETRIES) {
                    coroutineScope.launch {
                        delay(2000)
                        startConnection()
                    }
                } else {
                    Log.e(TAG, "Max retries reached for billing reconnection")
                    _purchaseResult.value = PurchaseResult.Error("Billing service disconnected")
                }
            }
        })
    }

    fun loadAvailableProducts() {
        if (!billingClient.isReady) {
            Log.d(TAG, "Billing client not ready, starting connection...")
            _isLoading.value = true
            startConnection()
            return
        }

        Log.d(TAG, "Loading available products...")
        _isLoading.value = true

        // Reset loading flags
        subscriptionProductsLoaded = false
        inAppProductsLoaded = false

        // Clear existing products
        _availableProducts.value = emptyList()

        // Load both subscriptions and in-app products
        loadSubscriptionProducts()
        loadInAppProducts()
    }

    private fun loadSubscriptionProducts() {
        try {
            val subscriptionProducts = mutableListOf<QueryProductDetailsParams.Product>()

            // Add monthly subscription
            subscriptionProducts.add(
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(MONTHLY_SUBSCRIPTION)
                    .setProductType(BillingClient.ProductType.SUBS)
                    .build()
            )

            // Add yearly subscription if available
            if (hasYearlySubscription()) {
                subscriptionProducts.add(
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(YEARLY_SUBSCRIPTION)
                        .setProductType(BillingClient.ProductType.SUBS)
                        .build()
                )
            }

            if (subscriptionProducts.isNotEmpty()) {
                val params = QueryProductDetailsParams.newBuilder()
                    .setProductList(subscriptionProducts)
                    .build()

                billingClient.queryProductDetailsAsync(params) { billingResult, productDetailsList ->
                    try {
                        Log.d(
                            TAG,
                            "Subscription query result: ${billingResult.responseCode}, products: ${productDetailsList.size}"
                        )

                        // Enhanced debugging
                        productDetailsList.forEach { product ->
                            Log.d(TAG, "Found product: ${product.productId}, type: ${product.productType}")
                            Log.d(TAG, "Subscription offers: ${product.subscriptionOfferDetails?.size}")
                        }

                        // Switch to main thread for UI updates
                        coroutineScope.launch(Dispatchers.Main) {
                            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                                Log.d(TAG, "Processing ${productDetailsList.size} subscription products")
                                val currentProducts =
                                    _availableProducts.value?.toMutableList() ?: mutableListOf()
                                Log.d(TAG, "Current products before adding: ${currentProducts.size}")
                                currentProducts.addAll(productDetailsList)
                                _availableProducts.value = currentProducts
                                Log.d(
                                    TAG,
                                    "Added ${productDetailsList.size} subscription products, total now: ${currentProducts.size}"
                                )
                            } else {
                                Log.e(TAG, "Failed to load subscriptions: ${billingResult.debugMessage}")
                            }

                            subscriptionProductsLoaded = true
                            Log.d(TAG, "Setting subscriptionProductsLoaded = true")
                            updateLoadingState()
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error in subscription products callback", e)
                        subscriptionProductsLoaded = true
                        updateLoadingState()
                    }
                }
            } else {
                subscriptionProductsLoaded = true
                updateLoadingState()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading subscription products", e)
            subscriptionProductsLoaded = true
            updateLoadingState()
        }
    }

    private fun loadInAppProducts() {
        try {
            if (!hasOneTimePurchase()) {
                inAppProductsLoaded = true
                updateLoadingState()
                return
            }

            val inAppProducts = listOf(
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(ONE_TIME_PURCHASE)
                    .setProductType(BillingClient.ProductType.INAPP)
                    .build()
            )

            val params = QueryProductDetailsParams.newBuilder()
                .setProductList(inAppProducts)
                .build()

            billingClient.queryProductDetailsAsync(params) { billingResult, productDetailsList ->
                try {
                    Log.d(
                        TAG,
                        "In-app query result: ${billingResult.responseCode}, products: ${productDetailsList.size}"
                    )

                    // Switch to main thread for UI updates
                    coroutineScope.launch(Dispatchers.Main) {
                        if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                            val currentProducts =
                                _availableProducts.value?.toMutableList() ?: mutableListOf()
                            currentProducts.addAll(productDetailsList)
                            _availableProducts.value = currentProducts
                            Log.d(TAG, "Added ${productDetailsList.size} in-app products")
                        } else {
                            Log.e(TAG, "Failed to load in-app products: ${billingResult.debugMessage}")
                        }

                        inAppProductsLoaded = true
                        updateLoadingState()
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error in in-app products callback", e)
                    inAppProductsLoaded = true
                    updateLoadingState()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading in-app products", e)
            inAppProductsLoaded = true
            updateLoadingState()
        }
    }

    // ✅ FIXED: Use postValue instead of setValue for thread safety
    private fun updateLoadingState() {
        Log.d(TAG, "updateLoadingState called - subscriptionProductsLoaded: $subscriptionProductsLoaded, inAppProductsLoaded: $inAppProductsLoaded")

        if (subscriptionProductsLoaded && inAppProductsLoaded) {
            Log.d(TAG, "All products loaded. Total: ${_availableProducts.value?.size ?: 0}")
            _isLoading.postValue(false) // Use postValue for thread safety
        } else {
            Log.d(TAG, "Still loading products...")
        }
    }

    // Helper methods to check if products exist
    private fun hasYearlySubscription(): Boolean {
        // Return true if you have created yearly subscription in Google Play Console
        // Change this to false to test only monthly subscription
        return false // Set to false for testing only monthly
    }

    private fun hasOneTimePurchase(): Boolean {
        // Return true if you have created one-time purchase in Google Play Console
        // Change this to false to test only subscriptions
        return false // Set to false for testing only subscriptions
    }

    fun isReady(): Boolean {
        return billingClient.isReady
    }

    fun retryLoadProducts() {
        Log.d(TAG, "Retrying to load products...")
        if (billingClient.isReady) {
            // Clear current products
            _availableProducts.value = emptyList()
            loadAvailableProducts()
        } else {
            startConnection()
        }
    }

    fun debugBillingState() {
        Log.d(TAG, "=== Billing Debug Info ===")
        Log.d(TAG, "Billing client ready: ${billingClient.isReady}")
        Log.d(TAG, "Available products count: ${_availableProducts.value?.size}")
        Log.d(TAG, "Is loading: ${_isLoading.value}")
        Log.d(TAG, "Products: ${_availableProducts.value?.map { it.productId }}")
        Log.d(TAG, "=== End Debug Info ===")
    }

    fun launchBillingFlow(activity: Activity, productDetails: ProductDetails) {
        if (!billingClient.isReady) {
            Log.e(TAG, "Billing client not ready, attempting to reconnect")
            _purchaseResult.value = PurchaseResult.Error("Billing service not ready, retrying...")
            return
        }
        val currentUser = auth.currentUser
        if (currentUser == null) {
            _purchaseResult.value = PurchaseResult.Error("User not authenticated")
            return
        }

        Log.d(TAG, "Launching billing flow for product: ${productDetails.productId}")

        val productDetailsParamsList =
            if (productDetails.productType == BillingClient.ProductType.SUBS) {
                // For subscriptions
                val offerDetails = productDetails.subscriptionOfferDetails?.firstOrNull()
                if (offerDetails == null) {
                    Log.e(TAG, "No subscription offer available for ${productDetails.productId}")
                    _purchaseResult.value = PurchaseResult.Error("No subscription offer available")
                    return
                }

                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(productDetails)
                        .setOfferToken(offerDetails.offerToken)
                        .build()
                )
            } else {
                // For one-time purchases
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(productDetails)
                        .build()
                )
            }

        val billingFlowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(productDetailsParamsList)
            .build()

        val billingResult = billingClient.launchBillingFlow(activity, billingFlowParams)
        if (billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
            Log.e(TAG, "Failed to launch billing flow: ${billingResult.debugMessage}")
            _purchaseResult.value =
                PurchaseResult.Error(billingResult.debugMessage ?: "Unknown error")
        }
    }

    override fun onPurchasesUpdated(
        billingResult: BillingResult,
        purchases: MutableList<Purchase>?
    ) {
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                purchases?.forEach { purchase ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        handlePurchase(purchase)
                    } else {
                        handlePurchaseLegacy(purchase)
                    }
                }
            }

            BillingClient.BillingResponseCode.USER_CANCELED -> {
                Log.d(TAG, "User canceled purchase")
                _purchaseResult.value = PurchaseResult.Canceled
            }

            else -> {
                Log.e(TAG, "Purchase failed: ${billingResult.debugMessage}")
                _purchaseResult.value =
                    PurchaseResult.Error(billingResult.debugMessage ?: "Purchase failed")
            }
        }
    }

    private fun handlePurchase(purchase: Purchase) {
        Log.d(TAG, "Processing purchase: ${purchase.originalJson}")

        val currentUser = auth.currentUser
        if (currentUser == null) {
            Log.e(TAG, "No authenticated user for purchase")
            _purchaseResult.value = PurchaseResult.Error("User not authenticated")
            return
        }

        if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
            // --- 1. Acknowledge immediately ---
            if (!purchase.isAcknowledged) {
                val acknowledgeParams = AcknowledgePurchaseParams.newBuilder()
                    .setPurchaseToken(purchase.purchaseToken)
                    .build()

                billingClient.acknowledgePurchase(acknowledgeParams) { result ->
                    if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                        Log.d(TAG, "✅ Purchase acknowledged immediately")
                    } else {
                        Log.e(TAG, "❌ Failed to acknowledge: ${result.debugMessage}")
                    }
                }
            }

            // --- 2. Always send to backend ---
            sendPurchaseToBackend(purchase, currentUser.uid)

            // --- 3. (Optional) Refresh subscription status ---
            coroutineScope.launch {
                delay(2000) // give backend time
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    checkBackendSubscriptionStatus()
                }
            }

            _purchaseResult.value = PurchaseResult.Success
        } else {
            Log.d(TAG, "Purchase not in purchased state: ${purchase.purchaseState}")
            _purchaseResult.value = PurchaseResult.Error("Purchase not completed")
        }
    }

    private fun handlePurchaseLegacy(purchase: Purchase) {
        Log.d(TAG, "Processing purchase (legacy): ${purchase.originalJson}")

        val currentUser = auth.currentUser
        if (currentUser == null) {
            Log.e(TAG, "No authenticated user for purchase")
            _purchaseResult.value = PurchaseResult.Error("User not authenticated")
            return
        }

        if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
            // Acknowledge immediately
            if (!purchase.isAcknowledged) {
                val acknowledgeParams = AcknowledgePurchaseParams.newBuilder()
                    .setPurchaseToken(purchase.purchaseToken)
                    .build()

                billingClient.acknowledgePurchase(acknowledgeParams) { result ->
                    if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                        Log.d(TAG, "✅ Purchase acknowledged immediately")
                    } else {
                        Log.e(TAG, "❌ Failed to acknowledge: ${result.debugMessage}")
                    }
                }
            }

            // Send to backend
            sendPurchaseToBackend(purchase, currentUser.uid)

            // Refresh subscription status
            coroutineScope.launch {
                delay(2000)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    checkBackendSubscriptionStatus()
                }
            }

            _purchaseResult.value = PurchaseResult.Success
        } else {
            Log.d(TAG, "Purchase not in purchased state: ${purchase.purchaseState}")
            _purchaseResult.value = PurchaseResult.Error("Purchase not completed")
        }
    }

    // ✅ FIXED: sendPurchaseToBackend with correct productType
    private fun sendPurchaseToBackend(purchase: Purchase, userId: String) {
        Log.d(TAG, "Sending purchase to backend for user: $userId")

        val productId = purchase.products.firstOrNull() ?: ""

        // Fixed productType determination
        val productType = when {
            productId.contains("monthly", ignoreCase = true) ||
                    productId.contains("yearly", ignoreCase = true) -> "subs"
            else -> "inapp"
        }

        val purchaseData = mapOf(
            "userId" to userId,
            "purchaseToken" to purchase.purchaseToken,
            "productIds" to purchase.products,
            "productId" to productId,
            "productType" to productType,
            "purchaseTime" to purchase.purchaseTime,
            "orderId" to (purchase.orderId ?: ""),
            "packageName" to purchase.packageName,
            "purchaseState" to purchase.purchaseState,
            "isAcknowledged" to purchase.isAcknowledged,
            "timestamp" to System.currentTimeMillis(),
            "originalJson" to purchase.originalJson,
            "signature" to purchase.signature,
            "verificationStatus" to "pending"
        )

        // **FIX: Use deterministic document ID to prevent duplicates**
        val docId = "${userId}_${purchase.purchaseToken.take(12)}"

        Log.d(TAG, "Using deterministic docId: $docId")
        Log.d(TAG, "Purchase data being sent - productType:$productType, productId:$productId")

        // **CHANGED: Use .set() with merge instead of .add()**
        firestore.collection("purchase_verifications")
            .document(docId)
            .set(purchaseData, SetOptions.merge())
            .addOnSuccessListener {
                Log.d(TAG, "Purchase data sent to backend with docId: $docId")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    monitorVerificationResult(docId, userId, purchase)
                }
            }
            .addOnFailureListener { exception ->
                Log.e(TAG, "Failed to send purchase to backend", exception)
                _purchaseResult.value = PurchaseResult.Error("Failed to verify purchase: ${exception.message}")
            }
    }

    // ✅ FIXED: Enhanced monitoring with purchase state checking
    private fun monitorVerificationResult(
        verificationId: String,
        userId: String,
        purchase: Purchase
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            Log.w(TAG, "Monitoring not supported on this API level")
            _purchaseResult.value = PurchaseResult.Success
            return
        }

        Log.d(TAG, "Monitoring verification result for: $verificationId")

        val verificationRef = firestore.collection("purchase_verifications").document(verificationId)
        var listenerRemoved = false

        val listener = verificationRef.addSnapshotListener { snapshot, error ->
            if (listenerRemoved) return@addSnapshotListener

            if (error != null) {
                Log.e(TAG, "Error monitoring verification", error)
                _purchaseResult.value = PurchaseResult.Error("Verification failed: ${error.message}")
                return@addSnapshotListener
            }

            if (snapshot != null && snapshot.exists()) {
                val status = snapshot.getString("verificationStatus")
                val isActive = snapshot.getBoolean("isActive") ?: false
                val acknowledged = snapshot.getBoolean("acknowledged") ?: false
                val purchaseState = snapshot.getLong("purchaseState")?.toInt() ?: -1
                val errorMessage = snapshot.getString("errorMessage")

                Log.d(TAG, "Verification update:")
                Log.d(TAG, "  - Status: $status")
                Log.d(TAG, "  - IsActive: $isActive")
                Log.d(TAG, "  - Acknowledged: $acknowledged")
                Log.d(TAG, "  - PurchaseState: $purchaseState")
                Log.d(TAG, "  - ErrorMessage: $errorMessage")

                when (status) {
                    "verified" -> {
                        if (isActive && purchaseState == 0) {
                            Log.d(TAG, "✅ Purchase verified and active!")
                            _purchaseResult.value = PurchaseResult.Success

                            // Refresh backend status after verification
                            coroutineScope.launch {
                                delay(3000) // Give backend time to update user_subscriptions
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    checkBackendSubscriptionStatus()
                                }
                            }
                        } else {
                            val reason = when {
                                purchaseState == 1 -> "Subscription was canceled"
                                !isActive -> "Subscription is not active"
                                else -> "Unknown issue"
                            }
                            Log.w(TAG, "Purchase verified but not usable: $reason")
                            _purchaseResult.value = PurchaseResult.Error(reason)
                        }
                        listenerRemoved = true
                    }
                    "failed" -> {
                        val message = errorMessage ?: "Verification failed"
                        Log.e(TAG, "Purchase verification failed: $message")
                        _purchaseResult.value = PurchaseResult.Error(message)
                        listenerRemoved = true
                    }
                    "pending" -> {
                        Log.d(TAG, "Verification still pending...")
                        // Continue monitoring
                    }
                }
            }
        }

        // Timeout handling
        coroutineScope.launch {
            delay(180000) // 3 minutes timeout
            if (!listenerRemoved) {
                listener.remove()
                listenerRemoved = true
                Log.e(TAG, "Verification timeout after 3 minutes")

                // On timeout, still check backend status in case verification completed
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    checkBackendSubscriptionStatus()
                }

                _purchaseResult.value = PurchaseResult.Error("Verification timeout - please restart the app")
            }
        }
    }

    // ✅ Add function to check subscription validity
    fun isSubscriptionValid(): Boolean {
        val status = _subscriptionStatus.value
        val isSubscribed = _isSubscribed.value ?: false

        Log.d(TAG, "Checking subscription validity:")
        Log.d(TAG, "  - isSubscribed: $isSubscribed")
        Log.d(TAG, "  - status.isActive: ${status?.isActive}")

        return isSubscribed && status?.isActive == true
    }

    // ✅ FIXED: Safer checkBackendSubscriptionStatus with null checks
    fun checkBackendSubscriptionStatus() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            Log.w(TAG, "Backend status check not supported on this API level")
            return
        }

        val currentUser = auth.currentUser
        if (currentUser == null) {
            Log.d(TAG, "No authenticated user, setting subscription to false")
            _isSubscribed.postValue(false)
            _subscriptionStatus.postValue(SubscriptionStatus(false, null, null, null))
            return
        }

        Log.d(TAG, "Checking backend subscription status for user: ${currentUser.uid}")

        try {
            firestore.collection("user_subscriptions")
                .document(currentUser.uid)
                .get()
                .addOnSuccessListener { document ->
                    try {
                        if (document != null && document.exists()) {
                            val isActive = document.getBoolean("isActive") ?: false
                            val subscriptionId = document.getString("subscriptionId")
                            val expiryTime = document.getLong("expiryTime")
                            val productType = document.getString("productType")

                            val acknowledged = document.getBoolean("acknowledged") ?: false
                            val isAcknowledged = document.getBoolean("isAcknowledged") ?: false
                            val finalAcknowledged = acknowledged || isAcknowledged

                            val isSubscribed = document.getBoolean("isSubscribed") ?: false
                            val purchaseState = document.getLong("purchaseState")?.toInt() ?: -1

                            Log.d(TAG, "Backend subscription data: isActive=$isActive, acknowledged=$finalAcknowledged, purchaseState=$purchaseState")

                            val finalSubscriptionStatus = isActive && purchaseState == 0 && finalAcknowledged

                            val status = SubscriptionStatus(finalSubscriptionStatus, subscriptionId, expiryTime, productType)
                            _subscriptionStatus.postValue(status)
                            _isSubscribed.postValue(finalSubscriptionStatus)

                            if (finalSubscriptionStatus) {
                                Log.d(TAG, "✅ User is fully subscribed!")
                            } else {
                                Log.d(TAG, "❌ User subscription not valid")
                                // Try to recover only if not already canceled
                                if (purchaseState != 1 && isActive) {
                                    attemptSubscriptionRecovery(currentUser.uid)
                                }
                            }
                        } else {
                            Log.d(TAG, "No subscription document found")
                            _subscriptionStatus.postValue(SubscriptionStatus(false, null, null, null))
                            _isSubscribed.postValue(false)

                            // Try account linking only if user has been logged in for a while
                            coroutineScope.launch {
                                delay(5000) // Wait 5 seconds before attempting linking
                                linkUserAccount()
                            }
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error processing subscription document", e)
                        handleSubscriptionError()
                    }
                }
                .addOnFailureListener { exception ->
                    Log.e(TAG, "Failed to check subscription status", exception)
                    handleSubscriptionError()
                }
        } catch (e: Exception) {
            Log.e(TAG, "Error in checkBackendSubscriptionStatus", e)
            handleSubscriptionError()
        }
    }

    // ✅ NEW: Helper method to handle subscription errors safely
    private fun handleSubscriptionError() {
        try {
            _isSubscribed.postValue(false)
            _subscriptionStatus.postValue(SubscriptionStatus(false, null, null, null))

            // Retry after delay only if user is still authenticated
            coroutineScope.launch {
                delay(10000) // Wait 10 seconds before retry
                val currentUser = auth.currentUser
                if (currentUser != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    Log.d(TAG, "Retrying subscription status check after error")
                    checkBackendSubscriptionStatus()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in handleSubscriptionError", e)
        }
    }

    // ✅ NEW: Safer subscription recovery method
    private fun attemptSubscriptionRecovery(userId: String) {
        try {
            Log.d(TAG, "Attempting subscription recovery for user: $userId")

            firestore.collection("purchase_verifications")
                .whereEqualTo("userId", userId)
                .whereEqualTo("verificationStatus", "verified")
                .whereEqualTo("isActive", true)
                .orderBy("timestamp", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(1)
                .get()
                .addOnSuccessListener { querySnapshot ->
                    try {
                        if (!querySnapshot.isEmpty) {
                            val purchaseDoc = querySnapshot.documents[0]
                            val purchaseToken = purchaseDoc.getString("purchaseToken")
                            val productId = purchaseDoc.getString("productId")

                            if (purchaseToken != null && productId != null && billingClient.isReady) {
                                Log.d(TAG, "Found purchase to recover: $productId")

                                val acknowledgeParams = AcknowledgePurchaseParams.newBuilder()
                                    .setPurchaseToken(purchaseToken)
                                    .build()

                                billingClient.acknowledgePurchase(acknowledgeParams) { result ->
                                    if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                                        Log.d(TAG, "✅ Recovery acknowledgment successful")
                                        coroutineScope.launch {
                                            delay(3000)
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                                checkBackendSubscriptionStatus()
                                            }
                                        }
                                    } else {
                                        Log.e(TAG, "❌ Recovery acknowledgment failed: ${result.debugMessage}")
                                    }
                                }
                            }
                        } else {
                            Log.d(TAG, "No recoverable purchases found, trying account linking")
                            coroutineScope.launch {
                                delay(2000)
                                linkUserAccount()
                            }
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error in recovery attempt callback", e)
                    }
                }
                .addOnFailureListener { e ->
                    Log.e(TAG, "Failed to query for recovery", e)
                }
        } catch (e: Exception) {
            Log.e(TAG, "Error in attemptSubscriptionRecovery", e)
        }
    }

    fun clearPurchaseResult() {
        _purchaseResult.value = null
    }

    fun disconnect() {
        try {
            coroutineScope.cancel()
            if (billingClient.isReady) {
                billingClient.endConnection()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error disconnecting billing client", e)
        }
    }

    // Add this function to BillingManager.kt
    fun queryAndAcknowledgeExistingPurchases() {
        if (!billingClient.isReady) {
            Log.d(TAG, "Billing client not ready, cannot query purchases")
            return
        }

        Log.d(TAG, "Querying existing purchases...")

        // Query subscription purchases
        val subsParams = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()

        billingClient.queryPurchasesAsync(subsParams) { billingResult, purchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                Log.d(TAG, "Found ${purchases.size} subscription purchases")
                purchases.forEach { purchase ->
                    Log.d(TAG, "Processing existing subscription: ${purchase.products}")
                    handleExistingPurchase(purchase)
                }
            } else {
                Log.e(TAG, "Failed to query subscription purchases: ${billingResult.debugMessage}")
            }
        }

        // Query in-app purchases
        val inAppParams = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()

        billingClient.queryPurchasesAsync(inAppParams) { billingResult, purchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                Log.d(TAG, "Found ${purchases.size} in-app purchases")
                purchases.forEach { purchase ->
                    Log.d(TAG, "Processing existing in-app purchase: ${purchase.products}")
                    handleExistingPurchase(purchase)
                }
            } else {
                Log.e(TAG, "Failed to query in-app purchases: ${billingResult.debugMessage}")
            }
        }
    }

    // ✅ FIXED: Enhanced handleExistingPurchase with proper state checking
    private fun handleExistingPurchase(purchase: Purchase) {
        val currentUser = auth.currentUser
        if (currentUser == null) {
            Log.e(TAG, "No authenticated user for existing purchase")
            return
        }

        Log.d(TAG, "Handling existing purchase:")
        Log.d(TAG, "  - Order ID: ${purchase.orderId}")
        Log.d(TAG, "  - Products: ${purchase.products}")
        Log.d(TAG, "  - Purchase State: ${purchase.purchaseState}")
        Log.d(TAG, "  - Acknowledged: ${purchase.isAcknowledged}")

        if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
            Log.d(TAG, "Purchase state is PURCHASED")

            // ✅ Always send to backend for verification, let backend decide if it's active
            if (!purchase.isAcknowledged) {
                Log.d(TAG, "Purchase not acknowledged, sending to backend for verification")
                sendPurchaseToBackend(purchase, currentUser.uid)
            } else {
                Log.d(TAG, "Purchase already acknowledged, but verifying backend status...")
                // Even if acknowledged, send to backend to verify it's still active
                sendPurchaseToBackend(purchase, currentUser.uid)
            }
        } else {
            Log.w(TAG, "Purchase state is not PURCHASED: ${purchase.purchaseState}")
            // Still check backend in case there are other valid purchases
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                checkBackendSubscriptionStatus()
            }
        }
    }

    // ✅ FIXED: Safer purchase startup check
    fun checkPurchasesOnStartup() {
        try {
            Log.d(TAG, "Checking purchases on app startup")

            val currentUser = auth.currentUser
            if (currentUser == null) {
                Log.d(TAG, "No user authenticated, skipping purchase check")
                return
            }

            if (!billingClient.isReady) {
                Log.d(TAG, "Billing client not ready, starting connection first")
                startConnection()
                return
            }

            // Use coroutine to add delay and error handling
            coroutineScope.launch {
                try {
                    delay(1000) // Give billing client time to be fully ready
                    queryAndAcknowledgeExistingPurchases()

                    delay(3000) // Give queries time to complete
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        checkBackendSubscriptionStatus()
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error in startup purchase check", e)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in checkPurchasesOnStartup", e)
        }
    }

    // ✅ FIXED: Safer linkUserAccount
    fun linkUserAccount() {
        try {
            val currentUser = auth.currentUser
            if (currentUser == null) {
                Log.d(TAG, "No authenticated user for account linking")
                return
            }

            Log.d(TAG, "Attempting to link user account for: ${currentUser.uid}")

            val functions = FirebaseFunctions.getInstance()
            val linkAccountFunction = functions.getHttpsCallable("linkUserAccount")

            linkAccountFunction.call()
                .addOnSuccessListener { result ->
                    try {
                        val data = result.data as? Map<String, Any>
                        val success = data?.get("success") as? Boolean ?: false
                        val message = data?.get("message") as? String ?: "Unknown result"

                        Log.d(TAG, "Account linking result: success=$success, message=$message")

                        if (success) {
                            coroutineScope.launch {
                                delay(3000)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    checkBackendSubscriptionStatus()
                                }
                            }
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error processing link account result", e)
                    }
                }
                .addOnFailureListener { exception ->
                    Log.e(TAG, "Account linking failed", exception)
                    // Don't retry immediately to avoid loops
                    coroutineScope.launch {
                        delay(30000) // Wait 30 seconds before any retry
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            checkBackendSubscriptionStatus()
                        }
                    }
                }
        } catch (e: Exception) {
            Log.e(TAG, "Error in linkUserAccount", e)
        }
    }


    // ✅ FIXED: Safer forceRefreshSubscriptionStatus
    fun forceRefreshSubscriptionStatus() {
        try {
            Log.d(TAG, "Force refreshing subscription status...")

            val currentUser = auth.currentUser
            if (currentUser == null) {
                Log.d(TAG, "No authenticated user for refresh")
                _isSubscribed.postValue(false)
                _subscriptionStatus.postValue(SubscriptionStatus(false, null, null, null))
                return
            }

            // Clear cache first
            clearSubscriptionCache()

            coroutineScope.launch {
                try {
                    // Query purchases first if billing client is ready
                    if (billingClient.isReady) {
                        queryAndAcknowledgeExistingPurchases()
                        delay(2000)
                    }

                    // Then check backend
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        checkBackendSubscriptionStatus()
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error in force refresh", e)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in forceRefreshSubscriptionStatus", e)
        }
    }

    // ✅ Add function to clear subscription cache (useful for testing)
    fun clearSubscriptionCache() {
        _isSubscribed.value = false
        _subscriptionStatus.value = SubscriptionStatus(false, null, null, null)
        _purchaseResult.value = null
    }
}
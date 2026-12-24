package com.trendoc.pdflite.billing

import com.trendoc.pdflite.R
import android.app.Activity
import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

const val REMOVE_ADS_PRODUCT_ID = "remove_ads"

data class BillingUiState(
    val isConnecting: Boolean = true,
    val priceText: String? = null,
    val isPurchasing: Boolean = false,
    val justGranted: Boolean = false,
    val billingUnavailable: Boolean = false,
    val errorMessage: String? = null
)

class BillingRepository(
    context: Context,
    private val entitlementRepository: EntitlementRepository
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _uiState = MutableStateFlow(BillingUiState())
    val uiState: StateFlow<BillingUiState> = _uiState.asStateFlow()

    private var productDetails: ProductDetails? = null

    private val purchasesUpdatedListener = PurchasesUpdatedListener { result, purchases ->
        when {
            result.responseCode == BillingClient.BillingResponseCode.OK && purchases != null ->
                purchases.forEach { handlePurchase(it) }
            result.responseCode == BillingClient.BillingResponseCode.USER_CANCELED ->
                _uiState.update { it.copy(isPurchasing = false) }
            else ->
                _uiState.update {
                    it.copy(isPurchasing = false, errorMessage = appContext.getString(R.string.billing_purchase_failed))
                }
        }
    }

    private val billingClient = BillingClient.newBuilder(appContext)
        .setListener(purchasesUpdatedListener)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()
        )
        .build()

    fun start() {
        _uiState.update { it.copy(isConnecting = true, billingUnavailable = false, errorMessage = null) }
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    loadProductDetails()
                } else {
                    _uiState.update { it.copy(isConnecting = false, billingUnavailable = true) }
                }
            }

            override fun onBillingServiceDisconnected() {
            }
        })
    }

    private fun loadProductDetails() {
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                listOf(
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(REMOVE_ADS_PRODUCT_ID)
                        .setProductType(BillingClient.ProductType.INAPP)
                        .build()
                )
            )
            .build()

        billingClient.queryProductDetailsAsync(params) { result, queryResult ->
            val details = queryResult.productDetailsList.firstOrNull()
            if (result.responseCode == BillingClient.BillingResponseCode.OK && details != null) {
                productDetails = details
                _uiState.update {
                    it.copy(
                        isConnecting = false,
                        priceText = details.oneTimePurchaseOfferDetails?.formattedPrice
                    )
                }
            } else {
                _uiState.update { it.copy(isConnecting = false, billingUnavailable = true) }
            }
        }
    }

    fun launchPurchaseFlow(activity: Activity) {
        val details = productDetails
        if (details == null) {
            _uiState.update { it.copy(billingUnavailable = true) }
            return
        }
        _uiState.update { it.copy(isPurchasing = true, errorMessage = null, justGranted = false) }
        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .build()
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
            .build()
        billingClient.launchBillingFlow(activity, flowParams)
    }

    private fun handlePurchase(purchase: Purchase) {
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) return
        if (!purchase.products.contains(REMOVE_ADS_PRODUCT_ID)) return

        scope.launch { entitlementRepository.grantAdFreeFor(PAID_REMOVAL_DURATION_MILLIS) }
        _uiState.update { it.copy(isPurchasing = false, justGranted = true, errorMessage = null) }

        val consumeParams = ConsumeParams.newBuilder()
            .setPurchaseToken(purchase.purchaseToken)
            .build()
        billingClient.consumeAsync(consumeParams) { _, _ -> }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun close() {
        billingClient.endConnection()
        scope.cancel()
    }
}

const val PAID_REMOVAL_DURATION_MILLIS = 24L * 60 * 60 * 1000

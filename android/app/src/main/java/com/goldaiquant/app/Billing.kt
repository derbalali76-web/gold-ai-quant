package com.goldaiquant.app

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Google Play Billing (owner 2026-12-20): one subscription «aiquant_pro», base plans weekly (2026-12-25) / monthly / quarterly / yearly.
 *  Every purchase goes to the server, which checks it with Google before unlocking anything. */
object Billing {
    const val PRODUCT = "aiquant_pro"
    data class Plan(val id: String, val price: String, val offerToken: String)

    private val _plans = MutableStateFlow<List<Plan>>(emptyList())
    val plans: StateFlow<List<Plan>> = _plans
    private var client: BillingClient? = null
    private var details: ProductDetails? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun start(ctx: Context) {
        if (client?.isReady == true) return
        val app = ctx.applicationContext
        val c = BillingClient.newBuilder(app)
            .setListener { r, purchases -> if (r.responseCode == BillingClient.BillingResponseCode.OK) purchases?.forEach { handle(app, it) } }
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .build()
        client = c
        c.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(r: BillingResult) {
                if (r.responseCode != BillingClient.BillingResponseCode.OK) return
                query(c)
                c.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()) { _, list ->
                    list.forEach { handle(app, it) }
                }
            }
            override fun onBillingServiceDisconnected() {}
        })
    }

    private fun query(c: BillingClient) {
        val p = QueryProductDetailsParams.newBuilder().setProductList(listOf(QueryProductDetailsParams.Product.newBuilder()
            .setProductId(PRODUCT).setProductType(BillingClient.ProductType.SUBS).build())).build()
        // Play Billing 8 (2026-12-22, Play Console: «version 8.0.0 ou ultérieure»): the result carries the list
        c.queryProductDetailsAsync(p) { r, res ->
            if (r.responseCode != BillingClient.BillingResponseCode.OK) return@queryProductDetailsAsync
            val d = res.productDetailsList.firstOrNull() ?: return@queryProductDetailsAsync
            details = d
            _plans.value = d.subscriptionOfferDetails.orEmpty().mapNotNull { o ->
                val ph = o.pricingPhases.pricingPhaseList.lastOrNull() ?: return@mapNotNull null
                Plan(o.basePlanId, ph.formattedPrice, o.offerToken)
            }.distinctBy { it.id }
        }
    }

    /** Opens Google Play's purchase sheet for a base plan; false when the store is not ready (product not created yet). */
    fun buy(activity: Activity, planId: String): Boolean {
        val c = client ?: return false
        val d = details ?: return false
        val p = _plans.value.firstOrNull { it.id == planId } ?: return false
        val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(
            BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(d).setOfferToken(p.offerToken).build())).build()
        return c.launchBillingFlow(activity, params).responseCode == BillingClient.BillingResponseCode.OK
    }

    private fun handle(ctx: Context, p: Purchase) {
        if (p.purchaseState != Purchase.PurchaseState.PURCHASED) return
        scope.launch {
            Account.recordPurchase(ctx, p.purchaseToken)
            if (!p.isAcknowledged) client?.acknowledgePurchase(
                AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build()) {}
        }
    }
}

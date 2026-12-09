package com.embel.android.data

import android.app.Activity
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume

/**
 * The plans sold through Google Play Billing: one subscription per paid plan, each with one
 * auto-renewing monthly base plan, at the website's prices (Pro $7.99, Studio $27.99).
 */
object PlayProducts {
    const val PRO = "embel_pro"
    const val STUDIO = "embel_studio"
    const val BASE_PLAN = "monthly"
    val all = listOf(PRO, STUDIO)

    fun planId(productId: String): String? = when (productId) {
        PRO -> "pro"
        STUDIO -> "studio"
        else -> null
    }

    fun productId(planId: String): String? = when (planId) {
        "pro" -> PRO
        "studio" -> STUDIO
        else -> null
    }

    /** Pro below Studio: moving up takes effect at once, moving down at the next renewal. */
    fun rank(planId: String?): Int = when (planId) {
        "pro" -> 1
        "studio" -> 2
        else -> 0
    }

    /** Google Play's own page for managing a subscription of this app. */
    fun manageUrl(productId: String?, packageName: String): String =
        if (productId == null) "https://play.google.com/store/account/subscriptions"
        else "https://play.google.com/store/account/subscriptions?sku=$productId&package=$packageName"
}

/** A plan as Google Play sells it on this device, with its price in the person's currency. */
data class PlanProduct(val details: ProductDetails, val offerToken: String, val price: String)

/**
 * Buying a plan through Google Play. Every purchase goes to the server
 * (`POST /api/billing/google/purchases`), which checks it with Google; the app acknowledges it
 * only after the server recorded it. A purchase the server never confirms is refunded by Google
 * after 3 days, and one that couldn't reach the server is sent again the next time Embel opens.
 */
class Purchases(context: Context) : PurchasesUpdatedListener {
    sealed interface Outcome {
        data class Recorded(val billing: BillingSummary) : Outcome
        /** Paid with a slow method (cash, some cards): the plan starts once Google confirms it. */
        data object Pending : Outcome
        data object Cancelled : Outcome
    }

    /** Google Play's products by plan id ("pro", "studio"); empty until loaded. */
    var products: Map<String, PlanProduct> by mutableStateOf(emptyMap())
        private set
    var productsFailed by mutableStateOf(false)
        private set
    /** The last plan the server recorded outside a screen's own purchase (a pending payment that cleared, a retry). */
    var lastRecorded: BillingSummary? by mutableStateOf(null)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val connecting = Mutex()
    private var api: EmbelWebApi? = null
    private var waiting: CompletableDeferred<Pair<BillingResult, List<Purchase>?>>? = null
    /** Purchases the server refused for good during this run; they are not sent again. */
    private val refused = mutableSetOf<String>()

    private val client: BillingClient = BillingClient.newBuilder(context.applicationContext)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    /** Starts for the signed-in person, and sends any purchase that didn't reach the server last time. */
    fun start(api: EmbelWebApi) {
        if (this.api === api) return
        this.api = api
        scope.launch { runCatching { sendUnconfirmed() } }
    }

    fun stop() {
        api = null
    }

    fun close() {
        scope.cancel()
        if (client.isReady) client.endConnection()
    }

    suspend fun loadProducts() {
        if (products.isNotEmpty()) return
        if (!connect()) {
            productsFailed = true
            return
        }
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(PlayProducts.all.map {
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(it)
                    .setProductType(BillingClient.ProductType.SUBS)
                    .build()
            })
            .build()
        val (result, details) = suspendCancellableCoroutine { continuation ->
            client.queryProductDetailsAsync(params) { billingResult, answer ->
                if (continuation.isActive) continuation.resume(billingResult to answer.productDetailsList)
            }
        }
        if (result.responseCode != BillingResponseCode.OK) {
            productsFailed = true
            return
        }
        val byPlan = mutableMapOf<String, PlanProduct>()
        for (product in details) {
            val plan = PlayProducts.planId(product.productId) ?: continue
            val offer = product.subscriptionOfferDetails
                ?.firstOrNull { it.basePlanId == PlayProducts.BASE_PLAN && it.offerId == null }
                ?: continue
            val price = offer.pricingPhases.pricingPhaseList.lastOrNull()?.formattedPrice ?: continue
            byPlan[plan] = PlanProduct(product, offer.offerToken, price)
        }
        products = byPlan
        productsFailed = byPlan.isEmpty()
    }

    /**
     * Buys [plan] for a workspace. The workspace id travels with the purchase (obfuscated account
     * id), so a purchase that reaches the server later still names the workspace it pays for. When
     * the person's Google account already pays for an Embel plan, the purchase replaces it: a
     * larger plan starts at once, a smaller one at the next renewal.
     */
    suspend fun buy(activity: Activity, plan: String, workspaceId: String, switching: Boolean): Outcome {
        val product = products[plan] ?: throw GooglePurchaseFailure(null, "product_unavailable")
        if (!connect()) throw GooglePurchaseFailure(null, "billing_unavailable")
        val current = owned().firstOrNull()
        if (switching && current == null) throw GooglePurchaseFailure(null, "google_other_account")

        val builder = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(
                BillingFlowParams.ProductDetailsParams.newBuilder()
                    .setProductDetails(product.details)
                    .setOfferToken(product.offerToken)
                    .build(),
            ))
            .setObfuscatedAccountId(workspaceId.lowercase())
        if (current != null) {
            val currentPlan = current.products.firstNotNullOfOrNull(PlayProducts::planId)
            if (currentPlan == plan) return Outcome.Recorded(record(current, workspaceId))
            val mode = if (PlayProducts.rank(plan) > PlayProducts.rank(currentPlan)) {
                BillingFlowParams.SubscriptionUpdateParams.ReplacementMode.CHARGE_FULL_PRICE
            } else {
                BillingFlowParams.SubscriptionUpdateParams.ReplacementMode.DEFERRED
            }
            builder.setSubscriptionUpdateParams(
                BillingFlowParams.SubscriptionUpdateParams.newBuilder()
                    .setOldPurchaseToken(current.purchaseToken)
                    .setSubscriptionReplacementMode(mode)
                    .build(),
            )
        }

        val waiter = CompletableDeferred<Pair<BillingResult, List<Purchase>?>>()
        waiting = waiter
        val launched = client.launchBillingFlow(activity, builder.build())
        if (launched.responseCode != BillingResponseCode.OK) {
            waiting = null
            return failedLaunch(launched)
        }
        val (result, purchases) = try {
            waiter.await()
        } finally {
            if (waiting === waiter) waiting = null
        }
        when (result.responseCode) {
            BillingResponseCode.OK -> Unit
            BillingResponseCode.USER_CANCELED -> return Outcome.Cancelled
            BillingResponseCode.ITEM_ALREADY_OWNED -> return restore(workspaceId)?.let(Outcome::Recorded) ?: Outcome.Cancelled
            BillingResponseCode.BILLING_UNAVAILABLE, BillingResponseCode.SERVICE_UNAVAILABLE ->
                throw GooglePurchaseFailure(null, "billing_unavailable")
            else -> throw GooglePurchaseFailure(null, "purchase_failed")
        }
        val purchase = purchases?.firstOrNull { product.details.productId in it.products }
            ?: purchases?.firstOrNull()
            ?: return restore(workspaceId)?.let(Outcome::Recorded) ?: Outcome.Pending
        if (purchase.purchaseState == Purchase.PurchaseState.PENDING) return Outcome.Pending
        return Outcome.Recorded(record(purchase, workspaceId))
    }

    /**
     * Restore purchases: sends every Embel plan this Google account pays for to the server. Returns
     * the last billing the server answered, or null when the account has no plan.
     */
    suspend fun restore(workspaceId: String): BillingSummary? {
        var latest: BillingSummary? = null
        var firstFailure: Exception? = null
        for (purchase in owned()) {
            val target = purchase.accountIdentifiers?.obfuscatedAccountId ?: workspaceId
            try {
                latest = record(purchase, target)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                firstFailure = firstFailure ?: error
            }
        }
        if (latest == null && firstFailure != null) throw firstFailure
        return latest
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        val waiter = waiting
        if (waiter != null && !waiter.isCompleted) {
            waiter.complete(result to purchases)
            return
        }
        // A payment that cleared later, or a change made while no purchase screen was waiting.
        if (result.responseCode != BillingResponseCode.OK || purchases == null) return
        scope.launch {
            for (purchase in purchases) {
                if (!needsSending(purchase)) continue
                val workspaceId = purchase.accountIdentifiers?.obfuscatedAccountId ?: continue
                runCatching { record(purchase, workspaceId) }.onSuccess { lastRecorded = it }
            }
        }
    }

    // Internals

    private suspend fun sendUnconfirmed() {
        for (purchase in owned()) {
            if (!needsSending(purchase)) continue
            val workspaceId = purchase.accountIdentifiers?.obfuscatedAccountId ?: continue
            runCatching { record(purchase, workspaceId) }.onSuccess { lastRecorded = it }
        }
    }

    private fun needsSending(purchase: Purchase): Boolean =
        purchase.purchaseState == Purchase.PurchaseState.PURCHASED &&
            !purchase.isAcknowledged &&
            purchase.purchaseToken !in refused &&
            purchase.products.any { PlayProducts.planId(it) != null }

    /** Sends a purchase to the server, then acknowledges it with Google once the server recorded it. */
    private suspend fun record(purchase: Purchase, workspaceId: String): BillingSummary {
        val connection = api ?: throw GooglePurchaseFailure(null, null)
        val productId = purchase.products.firstOrNull { PlayProducts.planId(it) != null }
            ?: throw GooglePurchaseFailure(null, "product_unavailable")
        try {
            val billing = connection.recordGooglePurchase(productId, purchase.purchaseToken, workspaceId)
            if (!purchase.isAcknowledged) acknowledge(purchase.purchaseToken)
            return billing
        } catch (failure: GooglePurchaseFailure) {
            // Left unacknowledged on purpose: Google refunds it after 3 days.
            if (failure.definite) refused += purchase.purchaseToken
            throw failure
        }
    }

    private suspend fun acknowledge(token: String) {
        val params = AcknowledgePurchaseParams.newBuilder().setPurchaseToken(token).build()
        // The server acknowledges too; this is a second chance, so its answer doesn't matter.
        suspendCancellableCoroutine { continuation ->
            client.acknowledgePurchase(params) { if (continuation.isActive) continuation.resume(Unit) }
        }
    }

    /** The Embel subscriptions this Google account pays for now. */
    private suspend fun owned(): List<Purchase> {
        if (!connect()) throw GooglePurchaseFailure(null, "billing_unavailable")
        val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()
        val (result, purchases) = suspendCancellableCoroutine { continuation ->
            client.queryPurchasesAsync(params) { billingResult, list ->
                if (continuation.isActive) continuation.resume(billingResult to list)
            }
        }
        if (result.responseCode != BillingResponseCode.OK) throw GooglePurchaseFailure(null, "billing_unavailable")
        return purchases.filter { purchase ->
            purchase.purchaseState == Purchase.PurchaseState.PURCHASED &&
                purchase.products.any { PlayProducts.planId(it) != null }
        }
    }

    private suspend fun connect(): Boolean {
        if (client.isReady) return true
        return connecting.withLock {
            if (client.isReady) return@withLock true
            suspendCancellableCoroutine { continuation ->
                client.startConnection(object : BillingClientStateListener {
                    override fun onBillingSetupFinished(result: BillingResult) {
                        if (continuation.isActive) continuation.resume(result.responseCode == BillingResponseCode.OK)
                    }

                    override fun onBillingServiceDisconnected() {
                        if (continuation.isActive) continuation.resume(false)
                    }
                })
            }
        }
    }

    private fun failedLaunch(result: BillingResult): Outcome = when (result.responseCode) {
        BillingResponseCode.USER_CANCELED -> Outcome.Cancelled
        BillingResponseCode.BILLING_UNAVAILABLE, BillingResponseCode.SERVICE_UNAVAILABLE,
        BillingResponseCode.SERVICE_DISCONNECTED -> throw GooglePurchaseFailure(null, "billing_unavailable")
        BillingResponseCode.ITEM_UNAVAILABLE -> throw GooglePurchaseFailure(null, "product_unavailable")
        else -> throw GooglePurchaseFailure(null, "purchase_failed")
    }
}

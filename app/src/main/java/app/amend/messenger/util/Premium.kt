package app.amend.messenger.util

import android.app.Activity
import android.content.Context
import android.util.Base64
import app.amend.messenger.BuildConfig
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

/**
 * One-time purchases through Google Play: premium sticker packs, bought once and kept forever.
 *
 * Privacy: Google Play handles the payment. amend only learns which packs this Google account
 * owns; nothing about a purchase is sent anywhere by amend. Owning a pack is remembered on the
 * phone so the stickers work offline, and Play restores it after a reinstall.
 */
object Premium {
    /** Product IDs, exactly as created in Play Console → Monetise → In-app products. */
    const val CHRISTMAS_2026 = "stickers_christmas_2026"
    private val PRODUCTS = listOf(CHRISTMAS_2026)

    enum class Status { CONNECTING, READY, UNAVAILABLE }

    private val _status = MutableStateFlow(Status.CONNECTING)
    val status: StateFlow<Status> = _status
    private val _owned = MutableStateFlow<Set<String>>(emptySet())
    val owned: StateFlow<Set<String>> = _owned
    /** Local prices from Play ("€1.99", "৳220"…). */
    private val _prices = MutableStateFlow<Map<String, String>>(emptyMap())
    val prices: StateFlow<Map<String, String>> = _prices

    private const val PREFS = "amend_premium"
    private var client: BillingClient? = null
    private val details = HashMap<String, ProductDetails>()
    private var context: Context? = null

    fun init(context: Context) {
        val app = context.applicationContext
        this.context = app
        _owned.value = runCatching { app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet("owned", emptySet())?.toSet() }.getOrNull() ?: emptySet()
        runCatching { connect(app) }.onFailure { _status.value = Status.UNAVAILABLE }
    }

    private fun connect(app: Context) {
        val c = BillingClient.newBuilder(app)
            .setListener { result, purchases ->
                if (result.responseCode == BillingClient.BillingResponseCode.OK && purchases != null) handle(purchases, replace = false)
            }
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection()
            .build()
        client = c
        c.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    _status.value = Status.READY
                    refresh()
                } else {
                    // not installed from Google Play, no Play Store, or Play can't sell here
                    _status.value = Status.UNAVAILABLE
                }
            }

            override fun onBillingServiceDisconnected() {
                // the client reconnects by itself (enableAutoServiceReconnection)
            }
        })
    }

    /** Asks Play what this account owns and what the packs cost. Also used by "Restore purchases". */
    fun refresh() {
        val c = client ?: return
        runCatching {
            c.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()) { result, purchases ->
                if (result.responseCode == BillingClient.BillingResponseCode.OK) handle(purchases, replace = true)
            }
            val params = QueryProductDetailsParams.newBuilder().setProductList(
                PRODUCTS.map {
                    QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(BillingClient.ProductType.INAPP).build()
                }
            ).build()
            c.queryProductDetailsAsync(params) { result, found ->
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    synchronized(details) { found.productDetailsList.forEach { d -> details[d.productId] = d } }
                    _prices.value = synchronized(details) { details.mapValues { it.value.oneTimePurchaseOfferDetails?.formattedPrice ?: "" } }
                }
            }
        }
    }

    /** Opens Google Play's purchase sheet. Returns false if the pack can't be bought here right now. */
    fun buy(activity: Activity, productId: String): Boolean {
        val c = client ?: return false
        val d = synchronized(details) { details[productId] } ?: return false
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(d).build()))
            .build()
        return runCatching { c.launchBillingFlow(activity, params).responseCode == BillingClient.BillingResponseCode.OK }.getOrDefault(false)
    }

    fun owns(productId: String) = productId in _owned.value

    private fun handle(purchases: List<Purchase>, replace: Boolean) {
        val good = purchases.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED && verify(it) }
        good.filter { !it.isAcknowledged }.forEach { p ->
            // a purchase that isn't acknowledged within three days is refunded by Google
            runCatching {
                client?.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build()) { }
            }
        }
        val ids = good.flatMap { it.products }.filter { it in PRODUCTS }.toSet()
        val now = if (replace) ids else _owned.value + ids
        _owned.value = now
        runCatching { context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putStringSet("owned", now)?.apply() }
    }

    /** Checks Google Play's signature on the purchase, when the app's licence key is set. */
    private fun verify(p: Purchase): Boolean {
        val key = BuildConfig.PLAY_LICENSE_KEY
        if (key.isBlank()) return true
        return runCatching {
            val pub = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.decode(key, Base64.DEFAULT)))
            Signature.getInstance("SHA1withRSA").run {
                initVerify(pub)
                update(p.originalJson.toByteArray())
                verify(Base64.decode(p.signature, Base64.DEFAULT))
            }
        }.getOrDefault(false)
    }
}

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.tmrmn.kinn

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import com.android.billingclient.api.*
import com.android.billingclient.api.BillingClient.BillingResponseCode.OK
import com.android.billingclient.api.BillingClient.BillingResponseCode.USER_CANCELED
import com.android.billingclient.api.BillingClient.ProductType.INAPP

// Play build: About's rating row, in the Play Store app or, without one, on the web.
val Rate:(@Composable (ListItemShapes)->Unit)? = { shapes ->
    val c = context()
    Item(shapes,null,string(R.string.rate),string(R.string.rate_summary),{
        try { c.browse("market://details?id=${c.packageName}") }
        catch(_:ActivityNotFoundException) { c.browse("https://play.google.com/store/apps/details?id=${c.packageName}") }
    },Out)
}

// Play build: one optional tip, the one-time product "tip" from Play Console. It is kept (acknowledged, not consumed), so
// Play remembers it on the account and the row says thank you for good, also after a reinstall or on a new phone; each
// account can tip once. Until Play knows the product (not set up yet, or a sideloaded build) the row shows no price
// and does nothing.
@Composable
fun Support(shapes:ListItemShapes) {
    val c = context()
    val activity = LocalActivity.current
    val tip = tip(c)

    if(tip.given.value) return Item(shapes,R.drawable.ic_coffee,string(R.string.tip_thanks),string(R.string.tip_given),null)
    val price = tip.product.value?.oneTimePurchaseOfferDetails?.formattedPrice
    Item(shapes,R.drawable.ic_coffee,string(R.string.tip),string(R.string.tip_summary),
        if(price==null || activity==null) null else {{ tip.buy(activity) }},price?.let { {Text(it)} })
}

// One client for the app's life, started by Main: a tip still pending when Kinn closed must be acknowledged within three
// days, also when Settings is never scrolled down to this row.
private var shared:Tip?=null
fun settle(c:Context) { tip(c) }
private fun tip(c:Context) = shared ?: Tip(c.applicationContext).also { shared=it; it.start() }

// shortcut: no server-side verification, since a tip unlocks nothing; add it if a tip ever grants something.
private class Tip(private val context:Context):PurchasesUpdatedListener,BillingClientStateListener {
    val product = mutableStateOf<ProductDetails?>(null)
    val given = mutableStateOf(false)
    private val client = BillingClient.newBuilder(context).setListener(this).enableAutoServiceReconnection()
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()).build()

    fun start() = client.startConnection(this)

    fun buy(activity:Activity) {
        val details = product.value ?: return
        client.launchBillingFlow(activity,BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).build())).build())
    }

    override fun onBillingSetupFinished(result:BillingResult) {
        if(result.responseCode!=OK) return

        val query = QueryProductDetailsParams.Product.newBuilder().setProductId("tip").setProductType(INAPP).build()
        client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(listOf(query)).build()) { _,details ->
            product.value = details.productDetailsList.firstOrNull()
        }
        // An earlier tip (this phone or another): thank. One still pending when Kinn closed may have gone through since:
        // acknowledge it, or Play refunds it after three days.
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(INAPP).build()) { _,purchases -> keep(purchases,false) }
    }

    override fun onBillingServiceDisconnected() {}

    override fun onPurchasesUpdated(result:BillingResult, purchases:List<Purchase>?) = when(result.responseCode) {
        OK -> keep(purchases.orEmpty(),true)
        USER_CANCELED -> {}
        else -> say(R.string.tip_failed)
    }

    // Acknowledged, not consumed: Play keeps the tip on the account.
    private fun keep(purchases:List<Purchase>, fresh:Boolean) = purchases.filter { "tip" in it.products }.forEach { p ->
        when(p.purchaseState) {
            Purchase.PurchaseState.PURCHASED -> {
                context.mainExecutor.execute { given.value = true }
                if(!p.isAcknowledged) client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build()) {}
                if(fresh) say(R.string.tip_thanks)
            }
            Purchase.PurchaseState.PENDING -> if(fresh) say(R.string.tip_pending)
        }
    }

    // Billing callbacks may come on a background thread.
    private fun say(id:Int) = context.mainExecutor.execute { Toast.makeText(context,context.getString(id),Toast.LENGTH_LONG).show() }
}

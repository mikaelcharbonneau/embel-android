package com.embel.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BillingTest {
    @Test
    fun playProductsMapToPlans() {
        assertEquals("pro", PlayProducts.planId("embel_pro"))
        assertEquals("studio", PlayProducts.planId("embel_studio"))
        assertNull(PlayProducts.planId("com.embel.ios.pro.monthly"))
        assertEquals("embel_studio", PlayProducts.productId("studio"))
        assertNull(PlayProducts.productId("free"))
        assertTrue(PlayProducts.rank("studio") > PlayProducts.rank("pro"))
        assertEquals(
            "https://play.google.com/store/account/subscriptions?sku=embel_pro&package=com.embel.android",
            PlayProducts.manageUrl("embel_pro", "com.embel.android"),
        )
    }

    @Test
    fun onlyAFinalServerAnswerIsDefinite() {
        assertTrue(GooglePurchaseFailure(400, "invalid_input").definite)
        assertTrue(GooglePurchaseFailure(409, "billing_active_stripe").definite)
        assertFalse(GooglePurchaseFailure(401, null).definite)
        assertFalse(GooglePurchaseFailure(429, null).definite)
        assertFalse(GooglePurchaseFailure(503, "integration_unavailable").definite)
        assertFalse(GooglePurchaseFailure(null, null).definite)
        assertEquals(
            "This workspace already pays for its plan on the Embel website. Manage it there.",
            GooglePurchaseFailure(409, "billing_active_stripe").text,
        )
    }

    @Test
    fun billingSummaryReadsTheStoreAndPlans() {
        val text = """
            {"planId":"pro","balance":120,"periodEnd":"2027-01-08T00:00:00Z","store":"google",
             "subscription":{"planId":"pro","status":"active","cancelAtPeriodEnd":false,
               "currentPeriodEnd":"2027-01-08T00:00:00Z","pendingPlanId":null,"googleProductId":"embel_pro"},
             "workspace":{"id":"w","name":"Acme","memberCount":1,"maxMembers":3,"freeAllowance":true,"monthlyCredits":150},
             "plans":[{"id":"free","name":"Free","monthlyCredits":30,"maxMembers":1},
                      {"id":"pro","name":"Pro","monthlyCredits":150,"maxMembers":3}]}
        """.trimIndent()
        val summary = Http.json.decodeFromString(BillingSummary.serializer(), text)
        assertEquals("google", summary.store)
        assertEquals("embel_pro", summary.subscription?.googleProductId)
        assertNull(summary.subscription?.pendingPlanId)
        assertEquals(2, summary.plans?.size)
        assertEquals("Pro", summary.planName)
    }
}

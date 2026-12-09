package com.embel.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Creating an account and resetting a password: the same checks and links as on iPhone. */
class AccountTest {
    @Test
    fun readsEmailLinks() {
        assertEquals(EmailLinkKind.Recovery, EmailLinkKind.of("access_token=a&refresh_token=b&type=recovery", null))
        assertEquals(EmailLinkKind.Confirmation, EmailLinkKind.of("access_token=a&type=signup", null))
        assertEquals(EmailLinkKind.Refused, EmailLinkKind.of("error=access_denied&error_code=otp_expired", null))
        assertEquals(EmailLinkKind.Refused, EmailLinkKind.of(null, "error_description=Email+link+is+invalid"))
        // Google's return carries no type.
        assertEquals(EmailLinkKind.None, EmailLinkKind.of("access_token=a&provider_token=b", null))
        assertEquals(EmailLinkKind.None, EmailLinkKind.of(null, null))
    }

    @Test
    fun checksTheForm() {
        assertEquals("Enter your email address.", AccountRules.emailProblem(""))
        assertEquals("Enter a valid email address, like name@example.com.", AccountRules.emailProblem("name@example"))
        assertNull(AccountRules.emailProblem("name@example.com"))
        assertEquals("This password has 1 character. Use at least 12.", AccountRules.newPasswordProblem("a"))
        assertEquals("Create a password of at least 12 characters.", AccountRules.newPasswordProblem(""))
        assertNull(AccountRules.newPasswordProblem("a".repeat(12)))
    }
}

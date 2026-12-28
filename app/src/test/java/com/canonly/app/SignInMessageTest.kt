package com.canonly.app

import com.canonly.app.data.sync.signInSetupErrorMessage
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignInMessageTest {
    @Test
    fun setupProblemIsShownWithItsCode() {
        assertTrue(signInSetupErrorMessage("[16] Account reauth failed.")!!.contains("code 16"))
    }

    @Test
    fun realCancelStaysQuiet() {
        assertNull(signInSetupErrorMessage("activity is cancelled by the user."))
        assertNull(signInSetupErrorMessage(null))
    }
}

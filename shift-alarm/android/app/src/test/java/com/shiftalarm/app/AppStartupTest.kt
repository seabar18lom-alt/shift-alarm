package com.shiftalarm.app

import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The app must still open after the OCR library is added to the project. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AppStartupTest {

    @Test
    fun mainScreenOpens() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertNotNull(activity)
        assertNotNull(activity.window.decorView)
    }
}

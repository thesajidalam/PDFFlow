package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.pdf.CloudSyncManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("PDF Studio", appName)
    }

    @Test
    fun `cloud providers initialization`() {
        val providers = CloudSyncManager.getInitialProviders()
        assertTrue(providers.isNotEmpty())
        val gdrive = providers.find { it.id == "gdrive" }
        assertNotNull(gdrive)
        assertTrue(gdrive!!.isConnected)
    }
}

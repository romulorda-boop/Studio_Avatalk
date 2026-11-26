package com.example

import androidx.test.core.app.ActivityScenario
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MainActivityStartupTest {
  @Test
  fun `main activity starts without Tavus API key configuration`() {
    val hasTavusApiKeyField = BuildConfig::class.java.declaredFields.any {
      it.name == "TAVUS_API_KEY"
    }
    assertFalse("Tavus API key must not be generated into BuildConfig", hasTavusApiKeyField)

    val scenario = ActivityScenario.launch(MainActivity::class.java)
    scenario.onActivity { activity ->
      assertTrue(activity.isFinishing.not())
    }
    scenario.close()
  }
}

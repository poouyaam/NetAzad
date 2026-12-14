package com.example

import com.example.core.network.classifyVerificationStatus
import com.example.data.model.VerificationOverallStatus
import org.junit.Assert.*
import org.junit.Test

/**
 * Example local unit test, which will execute on the development machine (host).
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun verificationRequiresYouTubeToPassBeforeCallingAccessUnfiltered() {
    assertEquals(
      VerificationOverallStatus.PARTIAL_ACCESS,
      classifyVerificationStatus(
        tunnelPassed = true,
        cleanDnsPassed = true,
        globalWebPassed = true,
        youtubePassed = false,
        githubPassed = true,
        hasEgressIp = true
      )
    )
    assertEquals(
      VerificationOverallStatus.VERIFIED_UNFILTERED,
      classifyVerificationStatus(
        tunnelPassed = true,
        cleanDnsPassed = false,
        globalWebPassed = true,
        youtubePassed = true,
        githubPassed = false,
        hasEgressIp = true
      )
    )
  }
}

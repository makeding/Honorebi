package com.beeregg2001.komorebi.viewmodel

import android.app.Application
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.model.RecordedVideo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class ProgramOpenLookupTest {

    @Test
    fun retriesTransientNetworkFailureAndSucceeds() = runTest {
        val program = recordedProgram(42)
        var attempts = 0
        val sleeps = mutableListOf<Long>()

        val result = resolveProgramOpenLookup(
            videoId = 42,
            isExclusionLoaded = { true },
            isExcluded = { false },
            load = {
                attempts++
                if (attempts == 1) {
                    Result.failure(Exception("wrapped", IOException("connection reset")))
                } else {
                    Result.success(program)
                }
            },
            retryDelaysMs = listOf(300L, 700L),
            sleep = { sleeps += it },
        )

        assertEquals(ProgramOpenLookup.Found(program), result)
        assertEquals(2, attempts)
        assertEquals(listOf(300L), sleeps)
    }

    @Test
    fun http404ReturnsNotFoundWithoutRetry() = runTest {
        var attempts = 0
        val notFound = HttpException(
            Response.error<Any>(404, """{"detail":"Not found"}""".toResponseBody("application/json".toMediaType())),
        )

        val result = resolveProgramOpenLookup(
            videoId = 404,
            isExclusionLoaded = { true },
            isExcluded = { false },
            load = {
                attempts++
                Result.failure(Exception("wrapped", notFound))
            },
            sleep = { fail("HTTP 404 must not retry") },
        )

        assertEquals(ProgramOpenLookup.NotFound, result)
        assertEquals(1, attempts)
    }

    @Test
    fun http401ReturnsFailureWithoutRetry() = runTest {
        var attempts = 0
        val unauthorized = HttpException(
            Response.error<Any>(401, """{"detail":"Unauthorized"}""".toResponseBody("application/json".toMediaType())),
        )

        val result = resolveProgramOpenLookup(
            videoId = 401,
            isExclusionLoaded = { true },
            isExcluded = { false },
            load = {
                attempts++
                Result.failure(Exception("wrapped", unauthorized))
            },
            sleep = { fail("HTTP 401 must not retry") },
        )

        assertTrue(result is ProgramOpenLookup.Failure)
        assertEquals("HTTP_401", (result as ProgramOpenLookup.Failure).failure.code)
        assertEquals(1, attempts)
    }

    @Test
    fun exhaustedRetriesReturnSafeNetworkOrTimeoutCode() = runTest {
        var attempts = 0
        val networkResult = resolveProgramOpenLookup(
            videoId = 10,
            isExclusionLoaded = { true },
            isExcluded = { false },
            load = {
                attempts++
                Result.failure(Exception("wrapped", IOException("broken pipe")))
            },
            retryDelaysMs = listOf(100L, 200L),
            sleep = { },
        )
        assertEquals(3, attempts)
        assertEquals("RECORDING_LOOKUP_FAILED_NETWORK", (networkResult as ProgramOpenLookup.Failure).failure.code)

        var timeoutAttempts = 0
        val timeoutResult = resolveProgramOpenLookup(
            videoId = 11,
            isExclusionLoaded = { true },
            isExcluded = { false },
            load = {
                timeoutAttempts++
                awaitCancellation()
            },
            retryDelaysMs = listOf(10L),
            attemptTimeoutMs = 50L,
            sleep = { },
        )
        assertEquals(2, timeoutAttempts)
        assertEquals("RECORDING_LOOKUP_FAILED_TIMEOUT", (timeoutResult as ProgramOpenLookup.Failure).failure.code)
    }

    @Test
    fun excludedProgramReturnsExcludedAndCancellationPropagates() = runTest {
        val program = recordedProgram(99)
        val excluded = resolveProgramOpenLookup(
            videoId = 99,
            isExclusionLoaded = { true },
            isExcluded = { true },
            load = { Result.success(program) },
            sleep = { },
        )
        assertEquals(ProgramOpenLookup.Excluded, excluded)

        try {
            resolveProgramOpenLookup(
                videoId = 99,
                isExclusionLoaded = { true },
                isExcluded = { false },
                load = { throw CancellationException("cancelled") },
                sleep = { },
            )
            fail("Cancellation must propagate")
        } catch (_: CancellationException) {
        }
    }

    private fun recordedProgram(id: Int) = RecordedProgram(
        id = id,
        title = "Program $id",
        description = "",
        startTime = "2026-12-27T12:00:00+09:00",
        endTime = "2026-12-27T12:30:00+09:00",
        duration = 1800.0,
        isPartiallyRecorded = false,
        recordedVideo = RecordedVideo(
            id = id,
            status = "Recorded",
            filePath = "/recordings/$id.ts",
            duration = 1800.0,
            containerFormat = "MPEG-TS",
            videoCodec = "H.264",
            audioCodec = "AAC-LC",
        ),
    )
}

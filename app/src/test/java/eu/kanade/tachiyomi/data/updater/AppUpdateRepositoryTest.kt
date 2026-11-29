package eu.kanade.tachiyomi.data.updater

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tachiyomi.domain.release.interactor.GetApplicationRelease
import tachiyomi.domain.release.model.Release
import tachiyomi.domain.release.service.ReleaseService

class AppUpdateRepositoryTest {

    @Test
    fun `updates are fetched from the official Project Nox repository`() {
        assertEquals("ProjectNox-org/nox-app", GITHUB_REPO)
        assertTrue(RELEASE_URL.startsWith("https://github.com/ProjectNox-org/nox-app/releases/tag/v"))
        assertFalse(GITHUB_REPO.contains("yomotsu", ignoreCase = true))
        assertFalse(GITHUB_REPO.contains("mihon", ignoreCase = true))
    }

    @Test
    fun `updater detects newer Nox release with notes and apk download link`() = runTest {
        val releaseService = mockk<ReleaseService>()
        val expectedRelease = Release(
            version = "v0.2.8",
            info = "Melhorias no catálogo e estabilidade do Nox.",
            releaseLink = "https://github.com/ProjectNox-org/nox-app/releases/tag/v0.2.8",
            downloadLink = "https://github.com/ProjectNox-org/nox-app/releases/download/v0.2.8/Nox-arm64-v8a-0.2.8.apk",
        )
        coEvery { releaseService.latest(any()) } returns expectedRelease

        val interactor = GetApplicationRelease(releaseService)
        val result = interactor.await(
            GetApplicationRelease.Arguments(
                isFoss = false,
                isPreview = false,
                commitCount = 9,
                versionName = "0.2.7",
                repository = GITHUB_REPO,
                forceCheck = true,
            ),
        )

        assertTrue(result is GetApplicationRelease.Result.NewUpdate)
        val update = (result as GetApplicationRelease.Result.NewUpdate).release
        assertEquals("v0.2.8", update.version)
        assertEquals(expectedRelease.downloadLink, update.downloadLink)
        coVerify(exactly = 1) {
            releaseService.latest(match { it.repository == "ProjectNox-org/nox-app" && it.forceCheck })
        }
    }

    @Test
    fun `updater returns no new update when installed version matches latest release`() = runTest {
        val releaseService = mockk<ReleaseService>()
        coEvery { releaseService.latest(any()) } returns Release(
            version = "v0.2.7",
            info = "Base release",
            releaseLink = "https://github.com/ProjectNox-org/nox-app/releases/tag/v0.2.7",
            downloadLink = "https://github.com/ProjectNox-org/nox-app/releases/download/v0.2.7/Nox-arm64-v8a-0.2.7.apk",
        )

        val interactor = GetApplicationRelease(releaseService)
        val result = interactor.await(
            GetApplicationRelease.Arguments(
                isFoss = false,
                isPreview = false,
                commitCount = 9,
                versionName = "0.2.7",
                repository = GITHUB_REPO,
            ),
        )

        assertEquals(GetApplicationRelease.Result.NoNewUpdate, result)
    }
}

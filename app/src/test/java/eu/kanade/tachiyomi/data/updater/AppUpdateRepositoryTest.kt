package eu.kanade.tachiyomi.data.updater

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tachiyomi.data.release.GitHubAsset
import tachiyomi.data.release.GithubRelease
import tachiyomi.data.release.ReleaseServiceImpl
import tachiyomi.domain.release.interactor.GetApplicationRelease
import tachiyomi.domain.release.model.Release
import tachiyomi.domain.release.service.ReleaseService

class AppUpdateRepositoryTest {

    @Test
    fun `updates are fetched from the official Project Nox repository`() {
        assertEquals("ProjectNox-org/project-nox-app", GITHUB_REPO)
        assertTrue(RELEASE_URL.startsWith("https://github.com/ProjectNox-org/project-nox-app/releases/tag/v"))
        assertFalse(GITHUB_REPO.contains("yomotsu", ignoreCase = true))
        assertFalse(GITHUB_REPO.contains("mihon", ignoreCase = true))
    }

    @Test
    fun `updater detects newer Nox release with notes and apk download link`() = runTest {
        val releaseService = mockk<ReleaseService>()
        val expectedRelease = Release(
            version = "v0.3.0",
            info = "Project Nox 0.3.0 — BETA",
            releaseLink = "https://github.com/ProjectNox-org/project-nox-app/releases/tag/v0.3.0",
            downloadLink = "https://github.com/ProjectNox-org/project-nox-app/releases/download/v0.3.0/Project-Nox-0.3.0-arm64-v8a.apk",
        )
        coEvery { releaseService.latest(any()) } returns expectedRelease

        val interactor = GetApplicationRelease(releaseService)
        val result = interactor.await(
            GetApplicationRelease.Arguments(
                isFoss = false,
                isPreview = false,
                commitCount = 20,
                versionName = "0.2.12",
                repository = GITHUB_REPO,
                forceCheck = true,
            ),
        )

        assertTrue(result is GetApplicationRelease.Result.NewUpdate)
        val update = (result as GetApplicationRelease.Result.NewUpdate).release
        assertEquals("v0.3.0", update.version)
        assertEquals(expectedRelease.downloadLink, update.downloadLink)
        coVerify(exactly = 1) {
            releaseService.latest(match { it.repository == "ProjectNox-org/project-nox-app" && it.forceCheck })
        }
    }

    @Test
    fun `updater returns no new update when installed version matches latest release`() = runTest {
        val releaseService = mockk<ReleaseService>()
        coEvery { releaseService.latest(any()) } returns Release(
            version = "v0.3.0",
            info = "BETA release",
            releaseLink = "https://github.com/ProjectNox-org/project-nox-app/releases/tag/v0.3.0",
            downloadLink = "https://github.com/ProjectNox-org/project-nox-app/releases/download/v0.3.0/Project-Nox-0.3.0-arm64-v8a.apk",
        )

        val interactor = GetApplicationRelease(releaseService)
        val result = interactor.await(
            GetApplicationRelease.Arguments(
                isFoss = false,
                isPreview = false,
                commitCount = 20,
                versionName = "0.3.0",
                repository = GITHUB_REPO,
            ),
        )

        assertEquals(GetApplicationRelease.Result.NoNewUpdate, result)
    }

    @Test
    fun `release service selects matching ABI or universal apk and ignores checksum files`() {
        val service = ReleaseServiceImpl(
            networkService = mockk(relaxed = true),
            json = Json { ignoreUnknownKeys = true },
        )
        val release = GithubRelease(
            version = "v0.3.0",
            info = "Project Nox 0.3.0 — BETA",
            releaseLink = "https://github.com/ProjectNox-org/project-nox-app/releases/tag/v0.3.0",
            prerelease = true,
            assets = listOf(
                GitHubAsset("SHA256SUMS.txt", "https://example.com/SHA256SUMS.txt"),
                GitHubAsset("Project-Nox-0.3.0-universal.apk", "https://example.com/Project-Nox-0.3.0-universal.apk"),
                GitHubAsset("Project-Nox-0.3.0-arm64-v8a.apk", "https://example.com/Project-Nox-0.3.0-arm64-v8a.apk"),
                GitHubAsset("Project-Nox-0.3.0-x86_64.apk", "https://example.com/Project-Nox-0.3.0-x86_64.apk"),
            ),
        )

        assertEquals(
            "https://example.com/Project-Nox-0.3.0-arm64-v8a.apk",
            service.getDownloadLink(release, isFoss = false, supportedAbis = arrayOf("arm64-v8a")),
        )
        assertEquals(
            "https://example.com/Project-Nox-0.3.0-x86_64.apk",
            service.getDownloadLink(release, isFoss = false, supportedAbis = arrayOf("x86_64")),
        )
        assertEquals(
            "https://example.com/Project-Nox-0.3.0-universal.apk",
            service.getDownloadLink(release, isFoss = false, supportedAbis = arrayOf("riscv64")),
        )
        assertTrue(ReleaseServiceImpl.isBetaChannel("0.3.0"))
        assertFalse(ReleaseServiceImpl.isBetaChannel("0.4.0"))
    }
}

package me.nathanfallet.reelay.domain.usecases.metrics

import kotlinx.coroutines.test.runTest
import me.nathanfallet.reelay.domain.models.metrics.RetentionCurve
import me.nathanfallet.reelay.domain.models.metrics.RetentionPoint
import me.nathanfallet.reelay.domain.models.metrics.RetentionSource
import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.services.RetentionResampler
import me.nathanfallet.reelay.domain.testing.FakePlatformAdapter
import me.nathanfallet.reelay.domain.testing.PublishingFixture
import kotlin.math.abs
import kotlin.test.*
import kotlin.time.Duration.Companion.days

class RetentionUseCasesTest {

    private val youtube = FakePlatformAdapter(
        platform = Platform.YOUTUBE,
        capabilities = setOf(Capability.PUBLISH_VIDEO, Capability.METRICS, Capability.RETENTION_CURVE),
    )
    private val f = PublishingFixture(adapters = listOf(FakePlatformAdapter(), youtube))

    private fun close(expected: Double, actual: Double) = assertTrue(abs(expected - actual) < 1e-9, "expected $expected, got $actual")

    @Test
    fun `resampling gives 100 evenly spread points by linear interpolation`() {
        val raw = listOf(RetentionPoint(0.0, 0.0, 100.0), RetentionPoint(10.0, 1.0, 50.0))

        val points = RetentionResampler.resample(raw, 10.0)

        assertEquals(RetentionCurve.POINTS, points.size)
        close(0.0, points.first().fraction)
        close(1.0, points.last().fraction)
        close(100.0 - 50.0 * (33.0 / 99), points[33].percent)
        close(10.0 * 33 / 99, points[33].seconds)
    }

    @Test
    fun `values past the last raw point hold it, rewatches above 100 percent are kept`() {
        val raw = listOf(RetentionPoint(0.0, 0.0, 120.0), RetentionPoint(5.0, 0.5, 80.0))

        val points = RetentionResampler.resample(raw, 10.0)

        close(120.0, points.first().percent)
        close(80.0, points.last().percent)
    }

    @Test
    fun `a single point is not a curve`() {
        assertFailsWith<IllegalArgumentException> { RetentionResampler.resample(listOf(RetentionPoint(0.0, 0.0, 100.0)), 10.0) }
    }

    @Test
    fun `the platform curve is stored with its raw points`() = runTest {
        val publication = f.livePublication(f.accounts.add(platform = Platform.YOUTUBE))
        youtube.retention = { _, duration -> listOf(RetentionPoint(0.0, 0.0, 100.0), RetentionPoint(duration, 1.0, 40.0)) }

        val curve = assertNotNull(f.captureRetention(publication.id))

        assertEquals(RetentionSource.API, curve.source)
        assertEquals(20.0, curve.durationSeconds)
        assertEquals(2, curve.rawPoints.size)
        assertEquals(RetentionCurve.POINTS, curve.points.size)
    }

    @Test
    fun `no curve is asked from a platform that has none`() = runTest {
        val publication = f.livePublication(f.accounts.add())

        assertNull(f.captureRetention(publication.id))
    }

    @Test
    fun `the D3 reading also reads the retention curve`() = runTest {
        val publication = f.livePublication(f.accounts.add(platform = Platform.YOUTUBE))
        youtube.retention = { _, _ -> listOf(RetentionPoint(0.0, 0.0, 100.0), RetentionPoint(20.0, 1.0, 30.0)) }
        f.clock.now = publication.publishedAt!! + 3.days

        f.captureSnapshot(publication.id)

        assertEquals(1, f.retentionCurves.curves.size)
    }
}

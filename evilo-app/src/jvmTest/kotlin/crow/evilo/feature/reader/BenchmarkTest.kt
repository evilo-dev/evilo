package crow.evilo.feature.reader

class BenchmarkTest {
    @kotlin.test.Test
    fun percentileSingleAndMultiElementDistributions() {
        kotlin.test.assertEquals(42.0, percentile(listOf(42.0), 0.0), 1e-9)
        kotlin.test.assertEquals(42.0, percentile(listOf(42.0), 50.0), 1e-9)
        kotlin.test.assertEquals(42.0, percentile(listOf(42.0), 95.0), 1e-9)
        kotlin.test.assertEquals(42.0, percentile(listOf(42.0), 100.0), 1e-9)

        val oddUnsorted = listOf(50.0, 10.0, 40.0, 20.0, 30.0)
        kotlin.test.assertEquals(10.0, percentile(oddUnsorted, 0.0), 1e-9)
        kotlin.test.assertEquals(30.0, percentile(oddUnsorted, 50.0), 1e-9)
        kotlin.test.assertEquals(48.0, percentile(oddUnsorted, 95.0), 1e-9)
        kotlin.test.assertEquals(50.0, percentile(oddUnsorted, 100.0), 1e-9)
        kotlin.test.assertEquals(listOf(50.0, 10.0, 40.0, 20.0, 30.0), oddUnsorted)

        val evenValues = listOf(10.0, 20.0, 30.0, 40.0)
        kotlin.test.assertEquals(25.0, percentile(evenValues, 50.0), 1e-9)
        kotlin.test.assertEquals(38.5, percentile(evenValues, 95.0), 1e-9)

        val grid = (0..20).map { it * 5.0 }
        kotlin.test.assertEquals(50.0, percentile(grid, 50.0), 1e-9)
        kotlin.test.assertEquals(95.0, percentile(grid, 95.0), 1e-9)

        kotlin.test.assertEquals(20.0, percentile(doubleArrayOf(30.0, 10.0, 20.0), 50.0), 1e-9)
    }

    @kotlin.test.Test
    fun percentileValidatesInputs() {
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            percentile(emptyList(), 50.0)
        }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            percentile(listOf(1.0, 2.0), -0.01)
        }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            percentile(listOf(1.0, 2.0), 100.01)
        }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            percentile(listOf(1.0, 2.0), Double.NaN)
        }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            percentile(listOf(1.0, Double.NaN), 50.0)
        }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            percentile(listOf(1.0, Double.POSITIVE_INFINITY), 50.0)
        }
    }

    @kotlin.test.Test
    fun benchmarkInvocationCountsWithDefaultsCustomAndZeroWarmups() {
        var defaultCalls = 0
        val recordedIndices = mutableListOf<Int>()
        benchmark("default-counts", iterations = 6) { i ->
            defaultCalls++
            recordedIndices.add(i)
            i
        }
        kotlin.test.assertEquals((5 + 15) * 6, defaultCalls)
        kotlin.test.assertEquals(List(20) { (0 until 6).toList() }.flatten(), recordedIndices)

        var customCalls = 0
        benchmark("custom-counts", warmups = 2, samples = 4, iterations = 7) { i ->
            customCalls++
            i * 2
        }
        kotlin.test.assertEquals((2 + 4) * 7, customCalls)

        var zeroWarmupCalls = 0
        benchmark("zero-warmup", warmups = 0, samples = 3, iterations = 5) { i ->
            zeroWarmupCalls++
            i + 1
        }
        kotlin.test.assertEquals(3 * 5, zeroWarmupCalls)
    }

    @kotlin.test.Test
    fun benchmarkReportsMedianP95ChecksumAndUpdatesVolatileSink() {
        val report = benchmark("sum-op", warmups = 2, samples = 5, iterations = 10) { i -> i + 1 }
        val expectedChecksum = (2 + 5) * 55L

        kotlin.test.assertTrue(report.startsWith("sum-op:"))
        kotlin.test.assertTrue(report.contains("ns/op"))
        kotlin.test.assertTrue(report.contains("checksum=$expectedChecksum"))
        kotlin.test.assertEquals(10, BenchmarkSink.intSink)
        kotlin.test.assertEquals(expectedChecksum, BenchmarkSink.longSink)

        val match = kotlin.test.assertNotNull(
            Regex("""median=(\d+\.\d+) ns/op, p95=(\d+\.\d+) ns/op""").find(report)
        )
        val median = match.groupValues[1].toDouble()
        val p95 = match.groupValues[2].toDouble()
        kotlin.test.assertTrue(median >= 0.0)
        kotlin.test.assertTrue(p95 >= median)
    }

    @kotlin.test.Test
    fun benchmarkAccumulatesWideChecksum() {
        val largeReport = benchmark("wide-sum", warmups = 0, samples = 2, iterations = 2) { Int.MAX_VALUE }
        val expectedWide = 4L * Int.MAX_VALUE.toLong()
        kotlin.test.assertTrue(largeReport.contains("checksum=$expectedWide"))

    }

    @kotlin.test.Test
    fun benchmarkValidatesInputsBeforeRunningWork() {
        var calls = 0
        val work: (Int) -> Int = {
            calls++
            it
        }

        kotlin.test.assertFailsWith<IllegalArgumentException> {
            benchmark("", iterations = 10, work = work)
        }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            benchmark("   ", iterations = 10, work = work)
        }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            benchmark("neg-warmup", warmups = -1, samples = 5, iterations = 10, work = work)
        }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            benchmark("zero-samples", warmups = 1, samples = 0, iterations = 10, work = work)
        }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            benchmark("neg-samples", warmups = 1, samples = -2, iterations = 10, work = work)
        }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            benchmark("zero-iter", warmups = 1, samples = 5, iterations = 0, work = work)
        }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            benchmark("neg-iter", warmups = 1, samples = 5, iterations = -3, work = work)
        }
        kotlin.test.assertEquals(0, calls)
    }
}

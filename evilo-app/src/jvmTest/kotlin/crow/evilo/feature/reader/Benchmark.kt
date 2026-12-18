package crow.evilo.feature.reader

internal object BenchmarkSink {
    @Volatile
    var intSink: Int = 0

    @Volatile
    var longSink: Long = 0L

    fun consume(value: Int) {
        intSink = value
    }

    fun consume(value: Long) {
        longSink = value
    }

}

internal data class BenchmarkResult(
    val name: String,
    val warmups: Int,
    val samples: Int,
    val iterations: Int,
    val sampleNsPerOp: List<Double>,
    val medianNsPerOp: Double,
    val p95NsPerOp: Double,
    val checksum: Long
) {
    fun format(): String =
        "%s: median=%.2f ns/op, p95=%.2f ns/op, checksum=%d (warmups=%d, samples=%d, iterations=%d)".format(
            java.util.Locale.US,
            name,
            medianNsPerOp,
            p95NsPerOp,
            checksum,
            warmups,
            samples,
            iterations
        )
}

internal fun percentile(values: List<Double>, p: Double): Double {
    require(values.isNotEmpty()) { "values must not be empty" }
    require(values.all { it.isFinite() }) { "values must contain only finite numbers" }
    require(p.isFinite() && p in 0.0..100.0) { "p must be in 0.0..100.0, got $p" }

    val sorted = values.sorted()
    if (sorted.size == 1) return sorted[0]

    val rank = (p / 100.0) * (sorted.size - 1)
    val lowerIndex = rank.toInt()
    val upperIndex = minOf(lowerIndex + 1, sorted.lastIndex)
    val lower = sorted[lowerIndex]
    val upper = sorted[upperIndex]
    if (lowerIndex == upperIndex || lower == upper) return lower
    val fraction = rank - lowerIndex.toDouble()
    return lower + fraction * (upper - lower)
}

internal fun percentile(values: DoubleArray, p: Double): Double =
    percentile(values.asList(), p)

private fun validateBenchmarkInputs(name: String, warmups: Int, samples: Int, iterations: Int) {
    require(name.isNotBlank()) { "name must not be blank" }
    require(warmups >= 0) { "warmups must be >= 0, got $warmups" }
    require(samples > 0) { "samples must be > 0, got $samples" }
    require(iterations > 0) { "iterations must be > 0, got $iterations" }
}

private fun runIntBatch(iterations: Int, work: (Int) -> Int): Long {
    var batchSum = 0L
    for (i in 0 until iterations) {
        val result = work(i)
        BenchmarkSink.consume(result)
        batchSum += result.toLong()
    }
    BenchmarkSink.consume(batchSum)
    return batchSum
}

internal fun measureBenchmark(
    name: String,
    warmups: Int = 5,
    samples: Int = 15,
    iterations: Int,
    work: (Int) -> Int
): BenchmarkResult {
    validateBenchmarkInputs(name, warmups, samples, iterations)

    var checksum = 0L
    repeat(warmups) {
        checksum += runIntBatch(iterations, work)
    }

    val timingsNsPerOp = ArrayList<Double>(samples)
    repeat(samples) {
        val startNs = System.nanoTime()
        val batchSum = runIntBatch(iterations, work)
        val elapsedNs = (System.nanoTime() - startNs).coerceAtLeast(0L)
        checksum += batchSum
        timingsNsPerOp.add(elapsedNs.toDouble() / iterations.toDouble())
    }

    BenchmarkSink.consume(checksum)
    return BenchmarkResult(
        name = name,
        warmups = warmups,
        samples = samples,
        iterations = iterations,
        sampleNsPerOp = timingsNsPerOp,
        medianNsPerOp = percentile(timingsNsPerOp, 50.0),
        p95NsPerOp = percentile(timingsNsPerOp, 95.0),
        checksum = checksum
    )
}

internal fun benchmark(
    name: String,
    warmups: Int = 5,
    samples: Int = 15,
    iterations: Int,
    work: (Int) -> Int
): String = measureBenchmark(
    name = name,
    warmups = warmups,
    samples = samples,
    iterations = iterations,
    work = work
).format()

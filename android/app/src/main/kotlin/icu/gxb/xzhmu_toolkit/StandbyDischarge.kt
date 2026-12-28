package icu.gxb.xzhmu_toolkit

import kotlin.math.roundToLong

// 只统计待机页连续使用电池的时段。使用开机后的经过时间，避免校时影响耗电速度。
internal class StandbyDischarge {
    private data class Sample(val elapsed: Long, val percent: Int, val chargeUah: Int?)
    private val samples = ArrayDeque<Sample>()

    fun clear() = samples.clear()

    fun record(elapsedMillis: Long, percent: Int, chargeUah: Int?): Long? {
        require(percent in 0..100)
        val last = samples.lastOrNull()
        if (last != null && (elapsedMillis - last.elapsed !in 1..600_000L || percent > last.percent)) clear()
        samples.addLast(Sample(elapsedMillis, percent, chargeUah?.takeIf { it > 0 }))
        // 通常取最近六小时。放电很慢时保留更早的记录，直到能观察到两个百分点的变化。
        while (samples.size > 1) {
            val age = elapsedMillis - samples.first().elapsed
            if (age <= 6 * 3_600_000L || (age <= 24 * 3_600_000L && samples[1].percent - percent < 2)) break
            samples.removeFirst()
        }
        val first = samples.first()
        if (elapsedMillis - first.elapsed < 30 * 60_000L || first.percent - percent < 2) return null

        // 对整段采样做线性回归，减小电量计分级跳动对续航估计的影响。
        val measured = samples.all { it.chargeUah != null } &&
            checkNotNull(first.chargeUah) > checkNotNull(samples.last().chargeUah)
        fun Sample.level() = if (measured) checkNotNull(this.chargeUah) else this.percent
        val remaining = samples.last().level()
        var sumTime = 0.0
        var sumLevel = 0.0
        var sumProduct = 0.0
        var sumSquare = 0.0
        for (sample in samples) {
            val minutesAgo = (elapsedMillis - sample.elapsed) / 60_000.0
            val spent = sample.level() - remaining
            sumTime += minutesAgo
            sumLevel += spent
            sumProduct += minutesAgo * spent
            sumSquare += minutesAgo * minutesAgo
        }
        val rate = (sumProduct - sumTime * sumLevel / samples.size) / (sumSquare - sumTime * sumTime / samples.size)
        return if (rate > 0) (remaining / rate).roundToLong() else null
    }
}

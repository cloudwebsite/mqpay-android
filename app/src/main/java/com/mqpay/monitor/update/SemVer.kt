package com.mqpay.monitor.update

/**
 * 卡栈同款语义化版本比较（与 go-api / kazhan `CompareSemver` 对齐）。
 *
 * 正式版：`vMAJOR.MINOR.PATCH`（`v` 可省略）；尝鲜版可选 `-beta.N`（N≥0）。
 * `-rc` 及其它后缀一律非法。同 X.Y.Z 时：正式版 > 任意 beta；beta 之间比 N。
 */
object SemVer {
    private val re = Regex("""^v?(\d+)\.(\d+)\.(\d+)(?:-beta\.(\d+))?$""")

    data class Parts(val major: Int, val minor: Int, val patch: Int, val pre: Int) {
        /** pre 为 -1 表示正式版；pre ≥ 0 表示 -beta.pre */
        val isValid: Boolean get() = major >= 0
    }

    fun parse(raw: String): Parts {
        val m = re.matchEntire(raw.trim()) ?: return Parts(-1, -1, -1, -1)
        val pre = m.groupValues[4].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: -1
        return Parts(
            major = m.groupValues[1].toInt(),
            minor = m.groupValues[2].toInt(),
            patch = m.groupValues[3].toInt(),
            pre = pre,
        )
    }

    fun isSemver(v: String): Boolean = parse(v).isValid

    /** 比较 a、b：-1 / 0 / 1。任一非法视为最小。 */
    fun compare(a: String, b: String): Int {
        val sa = parse(a)
        val sb = parse(b)
        if (!sa.isValid && !sb.isValid) return 0
        if (!sa.isValid) return -1
        if (!sb.isValid) return 1
        when {
            sa.major != sb.major -> return sa.major.compareTo(sb.major)
            sa.minor != sb.minor -> return sa.minor.compareTo(sb.minor)
            sa.patch != sb.patch -> return sa.patch.compareTo(sb.patch)
        }
        // 正式版用极大值，保证 1.0.0 > 1.0.0-beta.9
        val pa = if (sa.pre < 0) Int.MAX_VALUE else sa.pre
        val pb = if (sb.pre < 0) Int.MAX_VALUE else sb.pre
        return pa.compareTo(pb)
    }

    /** 目标版本是否新于当前（均须为可比 semver）。 */
    fun hasUpdate(latest: String, current: String): Boolean = compare(latest, current) > 0
}

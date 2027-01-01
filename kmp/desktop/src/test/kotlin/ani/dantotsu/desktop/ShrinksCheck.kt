package ani.dantotsu.desktop

/** The panel takes columns away and never changes their width; a small window makes everything smaller. */
fun main() {
    for (page in 300..2400 step 7) for (taken in 0..296 step 8) {
        val (usual) = steadyColumns(page, 0, 148, 16)
        val (size, count) = steadyColumns(page - taken, taken, 148, 16)
        check(size == usual.coerceAtMost(page - taken)) { "$page with $taken taken: $size instead of $usual" }
        check(size * count + 16 * (count - 1) <= page - taken) { "$page with $taken taken: $count columns don't fit" }
    }
    check(sizeIn(1180.0, 780.0) == 1.0 && sizeIn(2500.0, 1400.0) == 1.0)
    check(sizeIn(1000.0, 780.0) in 0.84..0.85 && sizeIn(300.0, 300.0) == LEAST_SIZE)
    println("covers keep their width beside the panel; small windows shrink everything")
}

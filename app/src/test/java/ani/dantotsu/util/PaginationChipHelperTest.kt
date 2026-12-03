package ani.dantotsu.util

import org.junit.Assert.assertEquals
import org.junit.Test

class PaginationChipHelperTest {

    @Test
    fun shortListsHidePaginationChips() {
        assertEquals(emptyList<IntRange>(), PaginationChipHelper.computeBuckets(0))
        assertEquals(emptyList<IntRange>(), PaginationChipHelper.computeBuckets(12))
        assertEquals(emptyList<IntRange>(), PaginationChipHelper.computeBuckets(26))
        assertEquals(emptyList<IntRange>(), PaginationChipHelper.computeBuckets(50))
        // 51..60 absorb the small trailing remainder into the first 50 -> single bucket -> hidden.
        assertEquals(emptyList<IntRange>(), PaginationChipHelper.computeBuckets(51))
        assertEquals(emptyList<IntRange>(), PaginationChipHelper.computeBuckets(60))
    }

    @Test
    fun mediumListsUse50WithTailAbsorption() {
        assertEquals(
            listOf(0..49, 50..60),
            PaginationChipHelper.computeBuckets(61),
        )
        assertEquals(
            listOf(0..49, 50..99, 100..149, 150..200),
            PaginationChipHelper.computeBuckets(201),
        )
        assertEquals(
            listOf(0..49, 50..99, 100..149, 150..209),
            PaginationChipHelper.computeBuckets(210),
        )
        assertEquals(
            listOf(0..49, 50..99, 100..149, 150..199, 200..210),
            PaginationChipHelper.computeBuckets(211),
        )
    }

    @Test
    fun longListsUse100WithTailAbsorption() {
        assertEquals(
            listOf(0..99, 100..199, 200..290),
            PaginationChipHelper.computeBuckets(291),
        )
        assertEquals(
            listOf(0..99, 100..199, 200..314),
            PaginationChipHelper.computeBuckets(315),
        )
        assertEquals(
            listOf(0..99, 100..199, 200..299, 300..315),
            PaginationChipHelper.computeBuckets(316),
        )
    }
}

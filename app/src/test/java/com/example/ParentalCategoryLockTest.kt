package com.example

import com.example.data.prefs.ParentalPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ParentalCategoryLockTest {

    @Test
    fun `blocks categories locked explicitly regardless of case`() {
        val locked = setOf("TR | SİNEMA +18", "Gece Kanalları")
        assertTrue(
            ParentalPolicy.isCategoryBlocked(
                categoryName = "tr | sinema +18",
                parentalEnabled = true,
                blockedKeywordsRaw = "",
                lockedCategories = locked
            )
        )
        assertTrue(
            ParentalPolicy.isItemBlocked(
                itemName = "Gece Yayını",
                categoryName = "GECE KANALLARI",
                parentalEnabled = true,
                blockedKeywordsRaw = "",
                lockedCategories = locked
            )
        )
        assertFalse(
            ParentalPolicy.isItemBlocked(
                itemName = "TRT 1",
                categoryName = "Ulusal",
                parentalEnabled = true,
                blockedKeywordsRaw = "adult,xxx",
                lockedCategories = locked
            )
        )
    }

    @Test
    fun `does not block anything when parentalEnabled is false`() {
        assertFalse(
            ParentalPolicy.isItemBlocked(
                itemName = "Adult Channel",
                categoryName = "Locked Cat",
                parentalEnabled = false,
                blockedKeywordsRaw = "adult",
                lockedCategories = setOf("Locked Cat")
            )
        )
    }

    @Test
    fun `still blocks keyword matches alongside category locks`() {
        assertTrue(
            ParentalPolicy.isItemBlocked(
                itemName = "Special 18+ Stream",
                categoryName = "Genel",
                parentalEnabled = true,
                blockedKeywordsRaw = "adult, 18+",
                lockedCategories = emptySet()
            )
        )
    }
}

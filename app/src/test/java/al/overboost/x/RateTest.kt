package al.overboost.x

import org.junit.Assert.assertEquals
import org.junit.Test

class RateTest {
    private val poco = listOf(60f, 90f, 120.00001f)

    @Test fun takesTheRateTheDisplayHas() = assertEquals(120.00001f, DeviceStats.pickRate(poco, 120), 0f)
    @Test fun neverGoesOverTheWish() = assertEquals(60f, DeviceStats.pickRate(listOf(60f, 120f), 90), 0f)
    @Test fun asksForTheBestWhenTheWishIsTooHigh() = assertEquals(90f, DeviceStats.pickRate(listOf(60f, 90f), 120), 0f)
    @Test fun acceptsUnevenRates() = assertEquals(59.94f, DeviceStats.pickRate(listOf(59.94f, 119.88f), 60), 0f)
    @Test fun takesTheLowestWhenAllAreHigher() = assertEquals(60f, DeviceStats.pickRate(listOf(60f, 120f), 30), 0f)
}

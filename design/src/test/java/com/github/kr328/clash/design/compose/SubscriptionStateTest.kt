package com.github.kr328.clash.design.compose

import com.github.kr328.clash.design.compose.screen.SubscriptionState
import com.github.kr328.clash.design.compose.screen.expiryState
import com.github.kr328.clash.design.compose.screen.lowTrafficPercent
import com.github.kr328.clash.design.compose.screen.subscriptionState
import com.github.kr328.clash.design.compose.screen.trafficState
import com.github.kr328.clash.service.model.PanelInfo
import com.github.kr328.clash.service.model.Profile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.UUID
import java.util.concurrent.TimeUnit

class SubscriptionStateTest {
    private val now = 1_760_000_000_000L

    private val threeDays = TimeUnit.DAYS.toMillis(3)

    private val gigabyte = 1024L * 1024 * 1024

    private fun traffic(used: Long, total: Long, expire: Long = 0) = profile(expire).copy(
        upload = used / 4,
        download = used - used / 4,
        total = total,
    )

    private fun profile(expire: Long) = Profile(
        uuid = UUID.fromString("11111111-2222-3333-4444-555555555555"),
        name = "подписка",
        type = Profile.Type.Url,
        source = "https://example.com/sub",
        active = true,
        interval = 0,
        upload = 0,
        download = 0,
        total = 0,
        expire = expire,
        imported = true,
        pending = false,
    )

    @Test
    fun threeDaysLeftIsExpiring() {
        assertEquals(SubscriptionState.Expiring, subscriptionState(profile(now + threeDays), now))
    }

    @Test
    fun activeMeansMoreThanThreeDaysLeft() {
        assertEquals(SubscriptionState.Active, subscriptionState(profile(now + threeDays + 1), now))
    }

    @Test
    fun noExpiryIsActive() {
        assertEquals(SubscriptionState.Active, subscriptionState(profile(0), now))
    }

    @Test
    fun lowTrafficThresholdIsTheHighestReminderBelowFull() {
        assertEquals(90, lowTrafficPercent(null))
        assertEquals(90, lowTrafficPercent(PanelInfo()))
        assertEquals(50, lowTrafficPercent(PanelInfo(notifyTrafficPercent = listOf(100, 50))))
        assertEquals(75, lowTrafficPercent(PanelInfo(notifyTrafficPercent = listOf(75))))
    }

    @Test
    fun noReminderBelowFullMeansNoLowTraffic() {
        assertNull(lowTrafficPercent(PanelInfo(notifyTrafficPercent = emptyList())))
        assertNull(lowTrafficPercent(PanelInfo(notifyTrafficPercent = listOf(100))))
        assertNull(lowTrafficPercent(PanelInfo(notifyTrafficPercent = listOf(0, 120))))
    }

    @Test
    fun lowTrafficFromTheThreshold() {
        assertEquals(SubscriptionState.LowTraffic, subscriptionState(traffic(90 * gigabyte, 100 * gigabyte), now, 90))
        assertEquals(SubscriptionState.Active, subscriptionState(traffic(89 * gigabyte, 100 * gigabyte), now, 90))
    }

    @Test
    fun withoutThresholdThereIsNoLowTraffic() {
        assertEquals(SubscriptionState.Active, subscriptionState(traffic(99 * gigabyte, 100 * gigabyte), now))
    }

    @Test
    fun unlimitedTrafficIsNeverLow() {
        assertEquals(SubscriptionState.Active, subscriptionState(traffic(500 * gigabyte, 0), now, 90))
    }

    @Test
    fun exhaustedAndExpiringOutrankLowTraffic() {
        assertEquals(SubscriptionState.Exhausted, subscriptionState(traffic(100 * gigabyte, 100 * gigabyte), now, 90))
        assertEquals(
            SubscriptionState.Expiring,
            subscriptionState(traffic(95 * gigabyte, 100 * gigabyte, expire = now + threeDays), now, 90),
        )
    }

    @Test
    fun trafficAndExpiryTroublesAreSeenSeparately() {
        // Истекает и мало трафика сразу: общая метка одна, а плитки подсвечены обе
        val both = traffic(95 * gigabyte, 100 * gigabyte, expire = now + threeDays)

        assertEquals(SubscriptionState.Expiring, subscriptionState(both, now, 90))
        assertEquals(SubscriptionState.Expiring, expiryState(both, now))
        assertEquals(SubscriptionState.LowTraffic, trafficState(both, 90))
    }

    @Test
    fun separateTroublesKeepTheirOwnOrder() {
        assertEquals(SubscriptionState.Expired, expiryState(profile(now - 1), now))
        assertNull(expiryState(profile(0), now))
        assertNull(expiryState(profile(now + threeDays + 1), now))
        assertEquals(SubscriptionState.Exhausted, trafficState(traffic(100 * gigabyte, 100 * gigabyte), 90))
        assertNull(trafficState(traffic(99 * gigabyte, 100 * gigabyte)))
        assertNull(trafficState(traffic(500 * gigabyte, 0), 90))
    }

    @Test
    fun expiredOutranksExhaustedAndExhaustedOutranksExpiring() {
        assertEquals(
            SubscriptionState.Expired,
            subscriptionState(traffic(100 * gigabyte, 100 * gigabyte, expire = now - 1), now, 90),
        )
        assertEquals(
            SubscriptionState.Exhausted,
            subscriptionState(traffic(100 * gigabyte, 100 * gigabyte, expire = now + threeDays), now, 90),
        )
    }
}

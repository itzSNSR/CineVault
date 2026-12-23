package com.example.seasonal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChristmasConfigTest {

    @Test fun seasonWindowIsDec22_2026ThroughJan15_2027() {
        assertFalse(ChristmasConfig.isSeasonActive(2026, 12, 21))
        assertTrue(ChristmasConfig.isSeasonActive(2026, 12, 22))
        assertTrue(ChristmasConfig.isSeasonActive(2026, 12, 25))
        assertTrue(ChristmasConfig.isSeasonActive(2026, 12, 31))
        assertTrue(ChristmasConfig.isSeasonActive(2027, 1, 1))
        assertTrue(ChristmasConfig.isSeasonActive(2027, 1, 15))
        assertFalse(ChristmasConfig.isSeasonActive(2027, 1, 16))
        assertFalse(ChristmasConfig.isSeasonActive(2026, 11, 25))
    }

    @Test fun greetingDateIsDecember25Only() {
        assertFalse(ChristmasConfig.isGreetingDate(12, 24))
        assertTrue(ChristmasConfig.isGreetingDate(12, 25))
        assertFalse(ChristmasConfig.isGreetingDate(12, 26))
        assertFalse(ChristmasConfig.isGreetingDate(1, 1))
    }
}

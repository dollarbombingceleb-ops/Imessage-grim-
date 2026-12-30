package com.grimsystems.ioslauncher

import org.junit.Assert.assertEquals
import org.junit.Test

class CalcTest {
    private fun type(keys: String) = keys.split(" ").fold("0", ::press)
    @Test fun precedence() = assertEquals("14", type("2 + 3 × 4 ="))
    @Test fun decimals() = assertEquals("0.3", type(". 1 + . 2 ="))
    @Test fun divideByZero() = assertEquals("Error", type("5 ÷ 0 ="))
    @Test fun recoversAfterError() = assertEquals("7", type("5 ÷ 0 = 7"))
    @Test fun signAndPercent() = assertEquals("-0.5", type("5 0 % ±"))
    @Test fun negativeResultContinues() = assertEquals("1", type("2 − 5 = + 4 ="))
}

package org.wastingnotime.motolog

import org.junit.Assert.assertEquals
import org.junit.Test
import org.wastingnotime.motolog.feature.fuel.unitPriceFromDigits

class UnitPriceInputTest {
    @Test fun digitsPreserveExactThreeDecimalOperand() {
        assertEquals("", unitPriceFromDigits(""))
        assertEquals("0.006", unitPriceFromDigits("6"))
        assertEquals("0.068", unitPriceFromDigits("68"))
        assertEquals("0.689", unitPriceFromDigits("689"))
        assertEquals("6.893", unitPriceFromDigits("6893"))
        assertEquals("10.123", unitPriceFromDigits("10123"))
        assertEquals("6.000", unitPriceFromDigits("6000"))
        assertEquals("999999999999.999", unitPriceFromDigits("999999999999999"))
    }
}

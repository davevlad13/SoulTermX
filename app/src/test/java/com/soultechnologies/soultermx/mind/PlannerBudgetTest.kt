package com.soultechnologies.soultermx.mind

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlannerBudgetTest {

    @Test
    fun aSequencedRequestBecomesSteps() {
        val steps = Planner.plan("افحص الشبكة ثم اكتب تقرير")
        assertEquals(2, steps.size)
        assertEquals("افحص الشبكة", steps[0].text)
        assertEquals("اكتب تقرير", steps[1].text)
        assertTrue(Planner.isMulti("افحص الشبكة ثم اكتب تقرير"))
    }

    @Test
    fun numberingAndBulletsAreStripped() {
        val steps = Planner.plan("1. امسح\n2. احفظ\n- اصدّر")
        assertEquals(3, steps.size)
        assertEquals("امسح", steps[0].text)
        assertEquals("احفظ", steps[1].text)
        assertEquals("اصدّر", steps[2].text)
    }

    @Test
    fun oneClauseStaysOneStep() {
        val steps = Planner.plan("اعمل سرعة النت")
        assertEquals(1, steps.size)
        assertFalse(Planner.isMulti("اعمل سرعة النت"))
        assertEquals(emptyList<Planner.Step>(), Planner.plan("   "))
    }

    @Test
    fun theKindFollowsTheRequest() {
        assertEquals(Budget.Kind.SHORT, Budget.kind("speed test"))
        assertEquals(Budget.Kind.LONG, Budget.kind("اشرح الفرق بين WPA2 وWPA3 بالتفصيل"))
        assertEquals(Budget.Kind.SHORT, Budget.kind("افتح الإعدادات"))
    }

    @Test
    fun aLowBatteryCutsTheBudgetAndChargingRestoresIt() {
        val base = Budget.baseCap(Budget.Kind.LONG)
        assertEquals(base, Budget.cap(Budget.Kind.LONG, 80, false))
        assertEquals(base, Budget.cap(Budget.Kind.LONG, 10, true))
        assertTrue(Budget.cap(Budget.Kind.LONG, 10, false) < base)
        assertTrue(Budget.cap(Budget.Kind.LONG, 3, false) >= 24)
        assertTrue(Budget.describe(Budget.Kind.LONG, 10, false).contains("قللت الحد"))
    }
}

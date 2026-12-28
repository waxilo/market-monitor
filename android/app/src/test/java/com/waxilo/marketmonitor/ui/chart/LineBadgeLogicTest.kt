package com.waxilo.marketmonitor.ui.chart

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LineBadgeLogicTest {

    @Test
    fun `平时未开 showBadge 不挂价位牌`() {
        assertFalse(lineBadgeShouldShow(showBadge = false, highlighted = false))
    }

    @Test
    fun `拖动或选中时即使未开 showBadge 也临时亮牌`() {
        assertTrue(lineBadgeShouldShow(showBadge = false, highlighted = true))
    }

    @Test
    fun `手动开了 showBadge 的线常驻亮牌`() {
        assertTrue(lineBadgeShouldShow(showBadge = true, highlighted = false))
        assertTrue(lineBadgeShouldShow(showBadge = true, highlighted = true))
    }
}

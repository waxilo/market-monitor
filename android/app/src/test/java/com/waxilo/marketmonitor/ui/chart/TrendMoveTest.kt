package com.waxilo.marketmonitor.ui.chart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 整根平移的口径 —— [moveTrendBy]。
 *
 * 用户报的原话（2026-12-02）：「app 端的直线，移动，线会变成垂直的」。
 * 根因是旧写法把两个端点**各自**从像素反算回数据：映射一旦在拖动途中变过一次，
 * 两端按不同比例折回去，下标差被压缩而价差不变 ⇒ 斜率被改写，极端情况下两端落到同一格。
 *
 * 所以断言必须是**斜率不变量**（下标差 / 价差逐字不变），不是「位置动了」：
 * 只要这条不成立的写法回潮，就会立刻红。
 */
class TrendMoveTest {

    private val a = TrendAnchor(index = 100.25, price = 62_000.0)
    private val b = TrendAnchor(index = 148.75, price = 66_400.0)
    private val base = a to b

    @Test
    fun `整根平移后两端下标差与价差逐字不变（斜率保真）`() {
        val moved = moveTrendBy(base, dIndex = 37.5, dPrice = -1_250.0)
        assertNotNull(moved)
        val (m1, m2) = moved!!

        val oldSpan = b.index - a.index
        val newSpan = m2.index - m1.index
        assertEquals("下标差必须一动不动", oldSpan, newSpan, 0.0)

        val oldSlope = b.price - a.price
        val newSlope = m2.price - m1.price
        assertEquals("价差必须一动不动", oldSlope, newSlope, 0.0)
    }

    @Test
    fun `增量确实加在两端上（不是只挪一头）`() {
        val (m1, m2) = moveTrendBy(base, dIndex = 12.0, dPrice = 340.0)!!
        assertEquals(a.index + 12.0, m1.index, 0.0)
        assertEquals(a.price + 340.0, m1.price, 0.0)
        assertEquals(b.index + 12.0, m2.index, 0.0)
        assertEquals(b.price + 340.0, m2.price, 0.0)
    }

    @Test
    fun `来回拖到原点：增量抵消后与抓取时逐字相等`() {
        val there = moveTrendBy(base, dIndex = 9.5, dPrice = -88.0)!!
        val back = moveTrendBy(there, dIndex = -9.5, dPrice = 88.0)!!
        assertEquals(a, back.first)
        assertEquals(b, back.second)
    }

    @Test
    fun `增量非有限时整帧丢弃（不许拿 NaN 污染锚点）`() {
        assertNull(moveTrendBy(base, dIndex = Double.NaN, dPrice = 1.0))
        assertNull(moveTrendBy(base, dIndex = 1.0, dPrice = Double.NEGATIVE_INFINITY))
        assertNull(moveTrendBy(base, dIndex = Double.POSITIVE_INFINITY, dPrice = 1.0))
    }

    @Test
    fun `零增量是恒等：锚点一个数位都不动`() {
        val (m1, m2) = moveTrendBy(base, dIndex = 0.0, dPrice = 0.0)!!
        assertEquals(a, m1)
        assertEquals(b, m2)
    }

    @Test
    fun `起点就是垂线（两端同下标）时不假装能救回来，只保证照原样平移`() {
        val vertical = a to a.copy(price = 59_000.0)
        val (m1, m2) = moveTrendBy(vertical, dIndex = 4.0, dPrice = 120.0)!!
        assertEquals(m1.index, m2.index, 0.0)
        assertEquals(59_000.0 + 120.0, m2.price, 0.0)
    }
}

package com.waxilo.marketmonitor.ui.detail

import com.waxilo.marketmonitor.domain.model.MarketType
import com.waxilo.marketmonitor.domain.model.SymbolId
import org.junit.Assert.assertEquals
import org.junit.Test

/** 全屏标的下拉的候选项：自选列表原序；当前标的不在自选时置顶，保证当前项始终可见可勾。 */
class SymbolPickerOptionsTest {

    private val market = MarketType.entries.first()
    private fun id(s: String) = SymbolId(market, s)

    @Test
    fun `当前标的在自选里 保持自选原序`() {
        val list = listOf(id("ETHUSDT"), id("BTCUSDT"), id("SOLUSDT"))
        assertEquals(list, symbolPickerOptions(id("BTCUSDT"), list))
    }

    @Test
    fun `当前标的不在自选 置顶`() {
        val list = listOf(id("ETHUSDT"), id("SOLUSDT"))
        assertEquals(
            listOf(id("BTCUSDT"), id("ETHUSDT"), id("SOLUSDT")),
            symbolPickerOptions(id("BTCUSDT"), list),
        )
    }

    @Test
    fun `自选为空 只有当前标的`() {
        assertEquals(listOf(id("BTCUSDT")), symbolPickerOptions(id("BTCUSDT"), emptyList()))
    }

    @Test
    fun `自选有重复 去重`() {
        val list = listOf(id("BTCUSDT"), id("ETHUSDT"), id("BTCUSDT"))
        assertEquals(listOf(id("BTCUSDT"), id("ETHUSDT")), symbolPickerOptions(id("ETHUSDT"), list))
    }
}

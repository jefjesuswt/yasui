package com.yasui

import com.yasui.data.agent.AgentTools
import com.yasui.data.agent.chartFrom
import com.yasui.domain.ChartKind
import com.yasui.domain.ChartSeries
import com.yasui.ui.chat.chartNumber
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test

class ChartTest {
    private fun args(s: String) = Json.parseToJsonElement(s).jsonObject

    @Test fun barKeepsSeriesThatMatchTheLabels() {
        val c = chartFrom(args("""{"kind":"bar","title":"VRAM","labels":["3060","3090","4060"],
            "series":[{"name":"GB","values":[12,24,8,99]},{"name":"short","values":[1]}]}"""))!!
        assertEquals(ChartKind.BAR, c.kind)
        assertEquals(listOf(ChartSeries("GB", listOf(12.0, 24.0, 8.0))), c.series, "recortada a las etiquetas; la corta fuera")
        assertNull(chartFrom(args("""{"kind":"bar","labels":["a"],"series":[{"name":"x","values":[1]}]}""")), "una sola barra")
        assertNull(chartFrom(args("""{"kind":"pie","labels":["a","b"],"series":[{"name":"x","values":[1,2]}]}""")))
    }

    @Test fun radarNeedsThreeAxesAndScatterTwoPoints() {
        assertNull(chartFrom(args("""{"kind":"radar","labels":["a","b"],"series":[{"name":"x","values":[1,2]}]}""")))
        val r = chartFrom(args("""{"kind":"radar","labels":["a","b","c"],"series":[{"name":"x","values":[1,2,3]}]}"""))!!
        assertEquals(3, r.labels.size)
        val s = chartFrom(args("""{"kind":"scatter","points":[{"label":"A","x":12,"y":300},{"label":"B","x":"no","y":1},{"label":"C","x":24,"y":800}]}"""))!!
        assertEquals(listOf("A", "C"), s.points.map { it.label })
        assertNull(chartFrom(args("""{"kind":"scatter","points":[{"label":"A","x":1,"y":2}]}""")))
        val many = (1..40).joinToString(",") { """{"label":"$it","x":$it,"y":$it}""" }
        assertEquals(AgentTools.MAX_CHART_POINTS, chartFrom(args("""{"kind":"scatter","points":[$many]}"""))!!.points.size)
    }

    @Test fun numbersAreCompact() {
        assertEquals("35", chartNumber(35.0))
        assertEquals("4.5", chartNumber(4.5))
        assertEquals("0.25", chartNumber(0.25))
        assertEquals("12.3", chartNumber(12.34))
        assertEquals("1.2k", chartNumber(1234.0))
        assertEquals("2k", chartNumber(2000.0))
        assertEquals("15k", chartNumber(15_200.0))
    }
}

package com.wallosapp.core

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class DashboardWidgetsTest {

    @Test
    fun savedOrderKeepsWhatItDoesNotMention() {
        val saved = Json.parseToJsonElement(
            """[{"widget_id":"savings","enabled":false},{"widget_id":"nonsense","enabled":true},{"widget_id":"upcoming","enabled":true},{"widget_id":"savings","enabled":true}]""",
        )
        val layout = widgetLayout(saved)
        assertEquals(WidgetChoice(Widget.SAVINGS, false), layout[0])
        assertEquals(WidgetChoice(Widget.UPCOMING), layout[1])
        assertEquals(Widget.entries.size, layout.size)
        assertEquals(layout, widgetLayout(layout.toJson()))
        assertEquals(DEFAULT_WIDGETS, widgetLayout(null))
    }
}

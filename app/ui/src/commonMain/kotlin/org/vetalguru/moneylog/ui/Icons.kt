package org.vetalguru.moneylog.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The app's own line icons, 24 by 24. */
object Icons {
    private val paths = mapOf(
        "entry" to "M12 5v14M5 12h14",
        "operations" to "M9 6h11M9 12h11M9 18h11M4 6h.01M4 12h.01M4 18h.01",
        "budget" to "M5 20v-8M12 20V4M19 20v-5",
        "family" to "M9 11a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7zM2.5 20c0-3.6 2.9-6 6.5-6s6.5 2.4 6.5 6M16 4.5a3.5 3.5 0 0 1 0 6.5" +
            "M18 14.4c2.2.8 3.5 2.9 3.5 5.6",
        "accounts" to "M4 7.5A2.5 2.5 0 0 1 6.5 5H17v3M4 7.5V17a2 2 0 0 0 2 2h14V8H6.5M16 13.5h.01",
        "settings" to "M4 7h16M4 12h16M4 17h16",
        "close" to "M6 6l12 12M18 6L6 18",
        "back" to "M15 5l-7 7 7 7",
        "check" to "M5 12.5l4.5 4.5L19 7.5",
        "forward" to "M9 5l7 7-7 7",
        "erase" to "M9 6h11v12H9l-6-6zM12 9.5l5 5M17 9.5l-5 5",
        "transfer" to "M4 9h13l-3.5-3.5M20 15H7l3.5 3.5",
        "person" to "M12 11a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7zM5.5 20c0-3.6 2.9-6 6.5-6s6.5 2.4 6.5 6",
        "groceries" to "M3 4h2l2.4 11h10.2L20 7.5H6.2M9 20h.01M17 20h.01",
        "cafe" to "M5 9h11v5a5 5 0 0 1-5 5h-1a5 5 0 0 1-5-5zM16 10h2a2 2 0 0 1 0 5h-2M8 3v2.5M12 3v2.5",
        "car" to "M4 16v-3.5l2-5.5h12l2 5.5V16M4 16h16M4 16v2.5M20 16v2.5M7.5 13h.01M16.5 13h.01",
        "home" to "M4 11l8-7 8 7v9H4zM10 20v-6h4v6",
        "health" to "M12 20s-7.5-4.6-7.5-10A4.2 4.2 0 0 1 12 7.5 4.2 4.2 0 0 1 19.5 10c0 5.4-7.5 10-7.5 10z",
        "bills" to "M13 3L5 14h6l-1 7 8-11h-6z",
        "clothes" to "M8 4l4 2 4-2 5 4-3 3v9H6v-9L3 8z",
        "hobby" to "M12 4l2.4 5 5.6.8-4 3.9 1 5.5-5-2.7-5 2.7 1-5.5-4-3.9 5.6-.8z",
        "children" to "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM10.5 8h.01M13.5 8h.01M6 20c0-4 2.5-6 6-6s6 2 6 6",
        "gifts" to
            "M4 9h16v4H4zM5.5 13v7h13v-7M12 9v11M12 9C9 9 7.500 7.800 7.500 6.300 7.500 4 11 4 12 9 13 4 16.500 4 16.500 6.300 16.500 7.800 15 9 12 9z",
        "travel" to "M4 8h16v11H4zM9 8V5h6v3M9 8v11M15 8v11",
        "salary" to "M4 7h16v11H4zM4 11h16M8 15h3",
        "interest" to "M5 19L19 5M7.5 9a2 2 0 1 0 0-4 2 2 0 0 0 0 4zM16.5 19a2 2 0 1 0 0-4 2 2 0 0 0 0 4z",
        "other" to "M6 12h.01M12 12h.01M18 12h.01",
    )

    private val built = HashMap<String, ImageVector>()

    fun of(name: String?): ImageVector {
        val key = if (name in paths) name!! else "other"
        return built.getOrPut(key) {
            ImageVector.Builder(name = key, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
                .addPath(
                    pathData = addPathNodes(paths.getValue(key)),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 1.9f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                ).build()
        }
    }
}

@Composable
fun LineIcon(name: String?, tint: Color, modifier: Modifier = Modifier, size: Dp = 24.dp, description: String? = null) {
    Icon(Icons.of(name), contentDescription = description, tint = tint, modifier = modifier.size(size))
}

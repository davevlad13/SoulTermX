package com.soultechnologies.soultermx.tools

/**
 * Item 92: a picture of his own network, from what the app already knows.
 *
 * The gateway in the middle, this phone next to it, and every device the radio has seen around
 * them. It is drawn from recorded observations, not probed live, so the card says that the picture
 * is what was seen and when, not a scan happening now.
 */
object Topology {

    data class Node(val label: String, val x: Float, val y: Float, val self: Boolean)

    /** Places [labels] on a ring around the middle, with the phone first. */
    fun layout(labels: List<String>, width: Float, height: Float): List<Node> {
        if (labels.isEmpty()) return emptyList()
        val cx = width / 2f
        val cy = height / 2f
        val radius = minOf(width, height) * 0.36f
        return labels.mapIndexed { i, label ->
            val angle = (2 * Math.PI * i / labels.size) - Math.PI / 2
            Node(
                label = label,
                x = cx + (radius * Math.cos(angle)).toFloat(),
                y = cy + (radius * Math.sin(angle)).toFloat(),
                self = i == 0,
            )
        }
    }

    /** The lines the card shows under the picture: what is known, and how much is missing. */
    fun summary(gateway: String?, devices: Int, seenAgoMinutes: Int?): String = buildString {
        append(if (gateway.isNullOrBlank()) "الجيت واي مش معروف" else "الجيت واي $gateway")
        append(" · $devices جهاز متسجل")
        if (seenAgoMinutes != null) append(" · آخر مشاهدة قبل $seenAgoMinutes دقيقة")
        append(". الرسم من اللي اتسجل، مش مسح بيحصل دلوقتي.")
    }
}

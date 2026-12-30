package com.rudnam.wallet.core.designsystem.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * The app's icons, the website's (docs/design): lines on its own controls, solid on what's the
 * user's (a category, an account, a goal). Their outlines are in Shapes.kt.
 */
object WalletIcons {
    private val cache = HashMap<String, ImageVector>()

    /** An icon from its outline; [bold], a little thicker, for a line drawn small or on a dark button. */
    fun icon(d: String, bold: Boolean = false): ImageVector = cache.getOrPut("$bold:$d") {
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 256f, viewportHeight = 256f)
            .addPath(
                pathData = PathParser().parsePathString(d).toNodes(),
                fill = SolidColor(Color.Black),
                stroke = if (bold) SolidColor(Color.Black) else null,
                strokeLineWidth = if (bold) 7f else 0f,
                strokeLineJoin = StrokeJoin.Round,
            )
            .build()
    }

    const val home = Shapes.home
    const val homeOn = Shapes.homeOn
    const val records = Shapes.records
    const val recordsOn = Shapes.recordsOn
    const val stats = Shapes.stats
    const val statsOn = Shapes.statsOn
    const val goals = Shapes.goals
    const val goalsOn = Shapes.goalsOn
    const val settings = Shapes.settings
    const val settingsOn = Shapes.settingsOn
    const val search = Shapes.search
    const val select = Shapes.select
    const val chevron = Shapes.chevron
    const val copy = Shapes.copy
    const val back = Shapes.back
    const val expand = Shapes.expand
    const val level = Shapes.level
    const val plus = Shapes.plus
    const val minus = Shapes.minus
    const val check = Shapes.check
    const val close = Shapes.close
    const val more = Shapes.more
    const val dot = Shapes.dot
    const val question = Shapes.question
    const val edit = Shapes.edit
    const val backspace = Shapes.backspace
    const val calendar = Shapes.calendar
    const val mail = Shapes.mail
    const val download = Shapes.download
    const val link = Shapes.link
    const val globe = Shapes.globe
    const val appearance = Shapes.appearance
    const val repeat = Shapes.repeat
    const val eye = Shapes.eye
    const val eyeOff = Shapes.eyeOff
    const val transfer = Shapes.transfer
    const val budgets = Shapes.budgets
    const val warning = Shapes.warning

    /** Icons a category can wear, by the key stored in its icon field. */
    val glyphs: Map<String, String> get() = Shapes.glyphs

    /** Categories made before the app had its own icons stored an emoji; each maps to its closest glyph. */
    private val fromEmoji: Map<String, String> = mapOf(
        "🍜" to "food", "🍔" to "food", "🍽" to "food", "🍱" to "food", "🍣" to "food", "🍕" to "food",
        "🛒" to "grocery", "🛍" to "shopping", "👕" to "clothes", "👗" to "clothes",
        "🚆" to "transit", "🚃" to "transit", "🚌" to "transit", "🚇" to "transit", "🚕" to "car", "🚗" to "car", "⛽" to "car",
        "🏠" to "home", "🏡" to "home", "💡" to "bills", "🧾" to "bills", "💊" to "health", "🏥" to "health", "❤" to "health",
        "🎬" to "fun", "🎮" to "fun", "🎵" to "fun", "✈" to "travel", "🧳" to "travel", "📦" to "other",
        "💼" to "salary", "💰" to "money", "💴" to "money", "💵" to "money", "☕" to "coffee", "🎁" to "gift",
        "📚" to "school", "🎓" to "school", "📱" to "phone", "🏋" to "sport", "⚽" to "sport", "💄" to "beauty",
        "💳" to "card", "🏦" to "bank", "🐷" to "savings", "👶" to "kids", "🐶" to "pet", "🐱" to "pet",
    )

    /** The glyph's path for a category's stored icon, or null if it has none. */
    fun glyph(icon: String?): String? = glyphKey(icon)?.let(glyphs::get)

    /** The glyph key for a category's stored icon (an emoji maps to its closest), or null. */
    fun glyphKey(icon: String?): String? {
        if (icon.isNullOrEmpty()) return null
        if (icon in glyphs) return icon
        return fromEmoji[icon.replace("️", "").replace("‍", "")]
    }
}

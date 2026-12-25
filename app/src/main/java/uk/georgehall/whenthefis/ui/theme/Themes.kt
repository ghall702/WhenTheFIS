package uk.georgehall.whenthefis.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import uk.georgehall.whenthefis.R

enum class Texture { None, Wood }

/**
 * One whole look for the app. Every screen reads its colours, type and shapes from the current theme
 * (through [Aurora] and [AuroraTheme]), so switching is instant everywhere.
 *
 * [people] maps the server's colour names, in order: slate, teal, indigo, amber, rose, green.
 */
data class AppTheme(
    val id: String,
    val name: String,
    val blurb: String,
    val dark: Boolean = false,
    val canvas: Color,
    val canvasSoft: Color = canvas,
    val card: Color,
    val ink: Color,
    val body: Color = ink,
    val muted: Color,
    val border: Color,
    val accent: Color,
    val accentLight: Color = accent,
    val accentWash: Color,
    val onAccent: Color = Color.White,
    val banner: List<Color>,
    val onBanner: Color,
    val bannerAnimated: Boolean = false,
    val people: List<Color>,
    val head: FontFamily,
    val bodyFont: FontFamily,
    val headWeight: FontWeight = FontWeight.SemiBold,
    val caps: Boolean = false,
    val radius: Dp = 20.dp,
    val pill: Dp = 999.dp,
    val borderWidth: Dp = 1.dp,
    /** A solid offset shadow (brutalist / sticker styles), drawn [shadowOffset] down and right. */
    val hardShadow: Color? = null,
    val shadowOffset: Dp = 4.dp,
    val texture: Texture = Texture.None,
    val rainbowStripe: Boolean = false,
) {
    val isRound get() = pill >= 100.dp
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun variable(res: Int, vararg weights: Int) = FontFamily(
    weights.map { w -> Font(res, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w))) },
)

object Fonts {
    val Nunito = variable(R.font.t_nunito, 400, 500, 600, 700, 800)
    val SpaceGrotesk = variable(R.font.t_space_grotesk, 400, 500, 600, 700)
    val Manrope = variable(R.font.t_manrope, 400, 500, 600, 700, 800)
    val Fraunces = variable(R.font.t_fraunces, 400, 600, 700, 800, 900)
    val WorkSans = variable(R.font.t_work_sans, 400, 500, 600, 700)
    val Playfair = variable(R.font.t_playfair, 400, 600, 700, 800, 900)
    val Baloo = variable(R.font.t_baloo2, 400, 500, 600, 700, 800)
    val Mono = variable(R.font.t_jetbrains_mono, 400, 500, 600, 700)
    val DmSerif = FontFamily(Font(R.font.t_dm_serif, FontWeight.Normal))
    val DmSans = variable(R.font.t_dm_sans, 400, 500, 600, 700)
    val Lora = variable(R.font.t_lora, 400, 500, 600, 700)
    val Fredoka = variable(R.font.t_fredoka, 400, 500, 600, 700)
    val ZillaSlab = FontFamily(Font(R.font.t_zilla_slab_bold, FontWeight.Bold))
    val Outfit = variable(R.font.t_outfit, 300, 400, 500, 600, 700)
    val Bitter = variable(R.font.t_bitter, 400, 500, 600, 700, 800)
    val Roboto = FontFamily.SansSerif
}

private fun c(hex: Long) = Color(hex)

object Themes {
    val Android14 = AppTheme(
        id = "android14", name = "Android 14", blurb = "The original look: violet, pink and sky, with a shimmering banner.",
        canvas = c(0xFFF5F3FF), canvasSoft = c(0xFFFAF8FF), card = Color.White, ink = c(0xFF1E1B2E), body = c(0xFF474459),
        muted = c(0xFF6B6880), border = c(0xFFE4E4E7), accent = c(0xFF7C3AED), accentLight = c(0xFF8B5CF6), accentWash = c(0xFFEDE9FE),
        banner = listOf(c(0xFFF472B6), c(0xFF8B5CF6), c(0xFF38BDF8)), onBanner = Color.White, bannerAnimated = true,
        people = listOf(c(0xFF7C3AED), c(0xFF2B6CD4), c(0xFFE0622A), c(0xFFB7791F), c(0xFFBE3A5C), c(0xFF2F7D4A)),
        head = Poppins, bodyFont = Inter,
    )

    val all: List<AppTheme> = listOf(
        Android14,
        AppTheme(
            id = "cosy", name = "Cosy paper", blurb = "Cream, soft pastels and big round shapes.",
            canvas = c(0xFFFBF7F1), card = Color.White, ink = c(0xFF2B2622), body = c(0xFF3D3631), muted = c(0xFF6E655C), border = c(0xFFECE4D8),
            accent = c(0xFFB4512F), accentLight = c(0xFFD9725A), accentWash = c(0xFFFBE6DF),
            banner = listOf(c(0xFFFBE6DF)), onBanner = c(0xFF2B2622),
            people = listOf(c(0xFFD9725A), c(0xFF4F7FC4), c(0xFF5E8F6C), c(0xFFC48A2C), c(0xFFB85C7A), c(0xFF4F8A5B)),
            head = Fonts.Nunito, bodyFont = Fonts.Nunito, headWeight = FontWeight.ExtraBold, radius = 24.dp, borderWidth = 0.dp,
        ),
        AppTheme(
            id = "nordic", name = "Nordic calm", blurb = "Quiet greys, hairline borders and muted colour.",
            canvas = c(0xFFF4F5F6), card = Color.White, ink = c(0xFF1F2933), muted = c(0xFF5B6672), border = c(0xFFDDE1E5),
            accent = c(0xFF1F2933), accentLight = c(0xFF4D6A85), accentWash = c(0xFFE6EAEE),
            banner = listOf(Color.White), onBanner = c(0xFF1F2933),
            people = listOf(c(0xFF9A6B52), c(0xFF4D6A85), c(0xFF5F7A6A), c(0xFF9A7B3F), c(0xFF8A5A6A), c(0xFF4F6F5A)),
            head = Inter, bodyFont = Inter, radius = 12.dp, pill = 8.dp,
        ),
        AppTheme(
            id = "brutal", name = "Bold brutalist", blurb = "Thick black outlines, hard shadows, loud flat colour.",
            canvas = c(0xFFFFFDF5), card = Color.White, ink = Color.Black, body = Color.Black, muted = c(0xFF333333), border = Color.Black,
            accent = Color.Black, accentLight = c(0xFF5B8CFF), accentWash = c(0xFFFFE14D),
            banner = listOf(c(0xFFFFE14D)), onBanner = Color.Black,
            people = listOf(c(0xFFFF6A3D), c(0xFF5B8CFF), c(0xFF22C38E), c(0xFFFFB800), c(0xFFFF5FA2), c(0xFF00A66E)),
            head = Fonts.SpaceGrotesk, bodyFont = Fonts.SpaceGrotesk, headWeight = FontWeight.Bold, caps = true,
            radius = 0.dp, pill = 0.dp, borderWidth = 2.5.dp, hardShadow = Color.Black, shadowOffset = 4.dp,
        ),
        AppTheme(
            id = "glass", name = "Night glass", blurb = "Deep navy, frosted panels and glowing colour.", dark = true,
            canvas = c(0xFF0E1424), canvasSoft = c(0xFF121A2E), card = c(0xFF18213A), ink = c(0xFFEEF2FF), body = c(0xFFD5DBEE),
            muted = c(0xFFA9B3CF), border = c(0xFF2A3656), accent = c(0xFF7FB2FF), accentLight = c(0xFF9CC3FF),
            accentWash = c(0xFF1F2C4A), onAccent = c(0xFF0E1424),
            banner = listOf(c(0xFF22305A), c(0xFF2C2350)), onBanner = c(0xFFEEF2FF),
            people = listOf(c(0xFFFF9A7A), c(0xFF7FB2FF), c(0xFF6EDDA8), c(0xFFFFD27A), c(0xFFFF8FC1), c(0xFF8FE3B0)),
            head = Fonts.Manrope, bodyFont = Fonts.Manrope, headWeight = FontWeight.ExtraBold, radius = 22.dp,
        ),
        AppTheme(
            id = "retro", name = "70s retro", blurb = "Mustard, burnt orange and brown, with a chunky serif.",
            canvas = c(0xFFF3E3C3), card = c(0xFFFFF6E5), ink = c(0xFF3B2414), muted = c(0xFF6B4A33), border = c(0xFF3B2414),
            accent = c(0xFFB5442E), accentLight = c(0xFFD06A3A), accentWash = c(0xFFF2B36B),
            banner = listOf(c(0xFFF2B36B), c(0xFFE9C46A)), onBanner = c(0xFF3B2414),
            people = listOf(c(0xFFB5442E), c(0xFF2F6B6B), c(0xFF8A5A12), c(0xFFC28A1E), c(0xFF9C3D52), c(0xFF5E7A2E)),
            head = Fonts.Fraunces, bodyFont = Fonts.WorkSans, headWeight = FontWeight.Black, radius = 28.dp, borderWidth = 2.dp,
        ),
        AppTheme(
            id = "editorial", name = "Editorial", blurb = "Big serif headlines and thin rules, like a printed planner.",
            canvas = c(0xFFFAF8F3), card = c(0xFFFAF8F3), ink = c(0xFF111111), muted = c(0xFF5A554D), border = c(0xFFD8D2C6),
            accent = c(0xFF111111), accentLight = c(0xFF9C3D2E), accentWash = c(0xFFEFEAE0),
            banner = listOf(c(0xFF111111)), onBanner = c(0xFFFAF8F3),
            people = listOf(c(0xFF9C3D2E), c(0xFF1F4E79), c(0xFF3D6B47), c(0xFF8A6A1F), c(0xFF7A2E4E), c(0xFF2E5E3E)),
            head = Fonts.Playfair, bodyFont = Inter, headWeight = FontWeight.Black, radius = 2.dp, pill = 2.dp,
        ),
        AppTheme(
            id = "playful", name = "Playful", blurb = "Bright, chunky and bouncy. Kids will want to tick things.",
            canvas = c(0xFFFFF4D6), card = Color.White, ink = c(0xFF2D1E5F), muted = c(0xFF5A4C86), border = c(0xFF2D1E5F),
            accent = c(0xFF2D1E5F), accentLight = c(0xFF7DB4FF), accentWash = c(0xFFC4DBFF),
            banner = listOf(c(0xFFC4DBFF)), onBanner = c(0xFF2D1E5F),
            people = listOf(c(0xFFFF8A80), c(0xFF7DB4FF), c(0xFF5FD68A), c(0xFFFFC94D), c(0xFFFF8AD8), c(0xFF3FC47A)),
            head = Fonts.Baloo, bodyFont = Fonts.Baloo, headWeight = FontWeight.ExtraBold, radius = 26.dp, borderWidth = 2.5.dp,
            hardShadow = c(0xFF2D1E5F), shadowOffset = 3.dp,
        ),
        AppTheme(
            id = "tonal", name = "Tonal Android", blurb = "Soft tinted surfaces and big rounded containers.",
            canvas = c(0xFFFEF7FF), card = c(0xFFFFFBFE), ink = c(0xFF1D1B20), muted = c(0xFF49454F), border = c(0xFFE7E0EC),
            accent = c(0xFF6750A4), accentLight = c(0xFF7F67BE), accentWash = c(0xFFEADDFF),
            banner = listOf(c(0xFFEADDFF)), onBanner = c(0xFF21005D),
            people = listOf(c(0xFF6750A4), c(0xFF0B57D0), c(0xFF146C2E), c(0xFF8C5000), c(0xFFB3261E), c(0xFF006A6A)),
            head = Fonts.Roboto, bodyFont = Fonts.Roboto, headWeight = FontWeight.Medium, radius = 28.dp,
        ),
        AppTheme(
            id = "terminal", name = "Terminal", blurb = "Monospace, black and phosphor green.", dark = true,
            canvas = c(0xFF0B0F0C), card = c(0xFF0F1611), ink = c(0xFFC8F7C5), body = c(0xFFB2E6AF), muted = c(0xFF7FAE7C), border = c(0xFF2B4A2E),
            accent = c(0xFF7CFF6B), accentLight = c(0xFF58C4FF), accentWash = c(0xFF15301A), onAccent = c(0xFF0B0F0C),
            banner = listOf(c(0xFF0F1611)), onBanner = c(0xFFC8F7C5),
            people = listOf(c(0xFFFFB000), c(0xFF58C4FF), c(0xFF7CFF6B), c(0xFFFFE066), c(0xFFFF7AC6), c(0xFF4DFFB8)),
            head = Fonts.Mono, bodyFont = Fonts.Mono, headWeight = FontWeight.Bold, caps = true, radius = 0.dp, pill = 0.dp,
        ),
        AppTheme(
            id = "botanical", name = "Botanical", blurb = "Linen, sage and terracotta, with an elegant serif.",
            canvas = c(0xFFF1EDE4), card = c(0xFFFBF9F4), ink = c(0xFF23301F), muted = c(0xFF56614F), border = c(0xFFDDD6C8),
            accent = c(0xFF4F7A4A), accentLight = c(0xFFA0522D), accentWash = c(0xFFDCE5D2),
            banner = listOf(c(0xFFDCE5D2)), onBanner = c(0xFF23301F),
            people = listOf(c(0xFFA0522D), c(0xFF4A6C8C), c(0xFF4F7A4A), c(0xFF9A7B2F), c(0xFF8C4A5E), c(0xFF3F6B4A)),
            head = Fonts.DmSerif, bodyFont = Fonts.DmSans, headWeight = FontWeight.Normal, radius = 22.dp, borderWidth = 0.dp,
        ),
        AppTheme(
            id = "hearth", name = "Hearth", blurb = "Really cosy, for evenings: firelight browns, honey and candle glow.", dark = true,
            canvas = c(0xFF33241B), card = c(0xFF433026), ink = c(0xFFF6E7D3), body = c(0xFFEBD8C0), muted = c(0xFFCDB59A), border = c(0xFF5A4233),
            accent = c(0xFFF0A66E), accentLight = c(0xFFEBC774), accentWash = c(0xFF4A3428), onAccent = c(0xFF33241B),
            banner = listOf(c(0xFF4A3428), c(0xFF5A3A26)), onBanner = c(0xFFF6E7D3),
            people = listOf(c(0xFFF0A66E), c(0xFFEBC774), c(0xFFA9C994), c(0xFFE8B48A), c(0xFFE39A9A), c(0xFF9DC9A0)),
            head = Fonts.Lora, bodyFont = Fonts.Nunito, headWeight = FontWeight.Bold, radius = 26.dp, borderWidth = 0.dp,
        ),
        AppTheme(
            id = "oat", name = "Oat and blush", blurb = "Really cosy, for daytime: oatmeal, blush and sage, pillowy shapes.",
            canvas = c(0xFFF5EEE6), card = c(0xFFFFFBF7), ink = c(0xFF4A3B35), muted = c(0xFF6E5C54), border = c(0xFFE8DCD0),
            accent = c(0xFFA85F54), accentLight = c(0xFFC47A6E), accentWash = c(0xFFF4DCD3),
            banner = listOf(c(0xFFF4DCD3)), onBanner = c(0xFF4A3B35),
            people = listOf(c(0xFFC47A6E), c(0xFF9E8260), c(0xFF6F9170), c(0xFFB8955A), c(0xFFB0707E), c(0xFF6A8A6E)),
            head = Fonts.Fredoka, bodyFont = Fonts.Fredoka, radius = 30.dp, borderWidth = 0.dp,
        ),
        AppTheme(
            id = "rustic", name = "Rustic farmhouse", blurb = "Kraft paper, barn wood and forest green, with slab type.",
            canvas = c(0xFFE9DCC4), card = c(0xFFF6EEDD), ink = c(0xFF2F2418), muted = c(0xFF5C4A36), border = c(0xFF8B6B4A),
            accent = c(0xFF3F6B3A), accentLight = c(0xFF9A3F26), accentWash = c(0xFFDCC9A6),
            banner = listOf(c(0xFF3F6B3A)), onBanner = c(0xFFF6EEDD),
            people = listOf(c(0xFF9A3F26), c(0xFF3E5C76), c(0xFF3F6B3A), c(0xFF8A6A2A), c(0xFF7A3E4E), c(0xFF4E6B3A)),
            head = Fonts.ZillaSlab, bodyFont = Fonts.WorkSans, headWeight = FontWeight.Bold, radius = 8.dp, pill = 6.dp, borderWidth = 1.5.dp,
        ),
        AppTheme(
            id = "rainbow", name = "Muted rainbow", blurb = "A soft, dusty rainbow: every colour, none of them shouting.",
            canvas = c(0xFFFBFAF8), card = Color.White, ink = c(0xFF3A3644), muted = c(0xFF6D6878), border = c(0xFFECE9F0),
            accent = c(0xFF3A3644), accentLight = c(0xFF9EC1E0), accentWash = c(0xFFE4DCF1),
            banner = listOf(c(0xFFF6D5D1), c(0xFFF8E6C6), c(0xFFD6E8D6), c(0xFFD3E3F2), c(0xFFE4DCF1)), onBanner = c(0xFF3A3644),
            people = listOf(c(0xFFC4706A), c(0xFF6C8FB8), c(0xFF5E9468), c(0xFFB98A3E), c(0xFF9A7AB8), c(0xFF5E9490)),
            head = Fonts.Outfit, bodyFont = Fonts.Outfit, headWeight = FontWeight.Bold, radius = 22.dp, rainbowStripe = true,
        ),
        AppTheme(
            id = "minimal", name = "Minimal", blurb = "White space, black type, one small dot of colour per person.",
            canvas = Color.White, card = Color.White, ink = c(0xFF111111), muted = c(0xFF6B6B6B), border = c(0xFFEEEEEE),
            accent = c(0xFF111111), accentLight = c(0xFF444444), accentWash = c(0xFFF4F4F4),
            banner = listOf(c(0xFFF6F6F6)), onBanner = c(0xFF111111),
            people = listOf(c(0xFFE4572E), c(0xFF2E86AB), c(0xFF4C956C), c(0xFFC9A227), c(0xFFB8336A), c(0xFF3C8D5A)),
            head = Inter, bodyFont = Inter, headWeight = FontWeight.Medium, radius = 6.dp,
        ),
        AppTheme(
            id = "sticker", name = "Sticker chart", blurb = "For kids: sky blue, sticker colours, white outlines.",
            canvas = c(0xFFDFF3FF), card = Color.White, ink = c(0xFF123A5A), muted = c(0xFF3F6380), border = Color.White,
            accent = c(0xFF123A5A), accentLight = c(0xFFFF6FAE), accentWash = c(0xFFFFE98A),
            banner = listOf(c(0xFFFFE98A), c(0xFFFFC6E0)), onBanner = c(0xFF123A5A),
            people = listOf(c(0xFFFFB400), c(0xFFFF6FAE), c(0xFF5CC93B), c(0xFF4DB8FF), c(0xFFB57BFF), c(0xFF3FBF8F)),
            head = Fonts.Fredoka, bodyFont = Fonts.Fredoka, headWeight = FontWeight.Bold, radius = 30.dp, borderWidth = 3.dp,
            hardShadow = c(0x2E003C78), shadowOffset = 3.dp,
        ),
        AppTheme(
            id = "wood", name = "Woodgrain", blurb = "Maple planks, oak boards and paper tags, like a kitchen noticeboard.",
            canvas = c(0xFFE2C59A), card = c(0xFFFBF4E6), ink = c(0xFF2E1D10), muted = c(0xFF5A3D24), border = c(0xFFC49A64),
            accent = c(0xFF2E1D10), accentLight = c(0xFF8A5A2E), accentWash = c(0xFFD2A872),
            banner = listOf(c(0xFFD2A872), c(0xFFCFA36B)), onBanner = c(0xFF2E1D10),
            people = listOf(c(0xFFA8432A), c(0xFF2F5D86), c(0xFF4A7A3A), c(0xFF9A6A1A), c(0xFF8A3A5A), c(0xFF3F6B3A)),
            head = Fonts.Bitter, bodyFont = Fonts.Nunito, headWeight = FontWeight.ExtraBold, radius = 10.dp, pill = 8.dp,
            hardShadow = c(0xFF9C7040), shadowOffset = 3.dp, texture = Texture.Wood,
        ),
    )

    fun byId(id: String?): AppTheme = all.firstOrNull { it.id == id } ?: Android14

    /** The theme every screen is drawn with. Compose re-draws when it changes. */
    var current: AppTheme by mutableStateOf(Android14)
}

package eu.kanade.domain.ui.model

import dev.icerock.moko.resources.StringResource
import tachiyomi.i18n.MR

enum class AppTheme(val titleRes: StringResource?) {
    NOX_OBSIDIAN_PURPLE(MR.strings.theme_nox_obsidian_purple),
    DEFAULT(MR.strings.label_default),
    MONET(MR.strings.theme_monet),
    CATPPUCCIN(MR.strings.theme_catppuccin),
    GREEN_APPLE(MR.strings.theme_greenapple),
    LAVENDER(MR.strings.theme_lavender),
    MIDNIGHT_DUSK(MR.strings.theme_midnightdusk),
    NORD(MR.strings.theme_nord),
    STRAWBERRY_DAIQUIRI(MR.strings.theme_strawberrydaiquiri),
    TAKO(MR.strings.theme_tako),
    TEALTURQUOISE(MR.strings.theme_tealturquoise),
    TIDAL_WAVE(MR.strings.theme_tidalwave),
    YINYANG(MR.strings.theme_yinyang),
    YOTSUBA(MR.strings.theme_yotsuba),
    TOKYONIGHT(MR.strings.theme_tokyonight),
    MONOCHROME(MR.strings.theme_monochrome),
    ONYX(MR.strings.theme_onyx),
    NEON(MR.strings.theme_neon),
    TWILIGHT(MR.strings.theme_twilight),
    ORCHID(MR.strings.theme_orchid),
    AUTUMN(MR.strings.theme_autumn),

    // Adapted from Tadami (Apache-2.0)
    CLOUDFLARE(MR.strings.theme_cloudflare),
    COTTONCANDY(MR.strings.theme_cottoncandy),
    DOOM(MR.strings.theme_doom),
    MATRIX(MR.strings.theme_matrix),
    MOCHA(MR.strings.theme_mocha),
    SAPPHIRE(MR.strings.theme_sapphire),
    AURORA(MR.strings.theme_aurora),
    AURORA_PRIME(MR.strings.theme_aurora_prime),
    ONYX_GOLD(MR.strings.theme_onyx_gold),
    SAKURA_NOIR(MR.strings.theme_sakura_noir),
    NEBULA_TIDE(MR.strings.theme_nebula_tide),
    EVENT_HORIZON(MR.strings.theme_event_horizon),
    VOID_RED(MR.strings.theme_void_red),
    LATTICE_PROTOCOL(MR.strings.theme_lattice_protocol),

    // Linux community palettes
    CATPPUCCIN_LATTE(MR.strings.theme_catppuccin_latte),
    CATPPUCCIN_FRAPPE(MR.strings.theme_catppuccin_frappe),
    CATPPUCCIN_MACCHIATO(MR.strings.theme_catppuccin_macchiato),
    CATPPUCCIN_MOCHA(MR.strings.theme_catppuccin_mocha),
    DRACULA(MR.strings.theme_dracula),
    GRUVBOX_DARK(MR.strings.theme_gruvbox_dark),
    GRUVBOX_LIGHT(MR.strings.theme_gruvbox_light),
    ROSE_PINE(MR.strings.theme_rose_pine),
    EVERFOREST(MR.strings.theme_everforest),
    KANAGAWA(MR.strings.theme_kanagawa),
    SOLARIZED_DARK(MR.strings.theme_solarized_dark),
    SOLARIZED_LIGHT(MR.strings.theme_solarized_light),

    // Deprecated
    DARK_BLUE(null),
    HOT_PINK(null),
    BLUE(null),
}

package eu.kanade.domain.ui.model

import dev.icerock.moko.resources.StringResource
import tachiyomi.i18n.MR

/**
 * Overall interface layout & navigation style for the application.
 * Kept strictly independent from color theme ([AppTheme]) and ambient background ([AppBackgroundStyle]).
 */
enum class AppLayoutStyle(
    val titleRes: StringResource,
    val descriptionRes: StringResource,
    val isDefault: Boolean = false,
) {
    NOX(
        titleRes = MR.strings.layout_style_nox,
        descriptionRes = MR.strings.layout_style_nox_desc,
        isDefault = true,
    ),
    YOKAI(
        titleRes = MR.strings.layout_style_yokai,
        descriptionRes = MR.strings.layout_style_yokai_desc,
    ),
    TADAMI(
        titleRes = MR.strings.layout_style_tadami,
        descriptionRes = MR.strings.layout_style_tadami_desc,
    ),
    KOMIKKU(
        titleRes = MR.strings.layout_style_komikku,
        descriptionRes = MR.strings.layout_style_komikku_desc,
    ),
    MIHON(
        titleRes = MR.strings.layout_style_mihon,
        descriptionRes = MR.strings.layout_style_mihon_desc,
    ),
}

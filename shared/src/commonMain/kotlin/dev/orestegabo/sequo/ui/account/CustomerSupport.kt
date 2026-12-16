package dev.orestegabo.sequo.ui.account

import dev.orestegabo.sequo.feature.settings.AppLanguage
import io.ktor.http.encodeURLQueryComponent

private const val supportOrigin = "https://www.sequoservice.com"

internal fun sequoHelpUrl(language: AppLanguage): String =
    supportOrigin + if (language == AppLanguage.French) "/aide" else "/en/help"

internal fun sequoContactUrl(language: AppLanguage): String =
    supportOrigin + if (language == AppLanguage.French) "/contact" else "/en/contact"

internal fun sequoReportDraftUrl(subject: String): String =
    "mailto:contact@sequoservice.com?subject=" + subject.encodeURLQueryComponent()

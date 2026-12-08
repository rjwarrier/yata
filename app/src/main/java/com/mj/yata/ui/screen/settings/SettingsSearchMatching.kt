package com.mj.yata.ui.screen.settings

import java.text.Normalizer
import java.util.Locale

private val combiningMarks = Regex("[\\u0300-\\u036f]+")
private val searchWhitespace = Regex("\\s+")

/** Fold once for the index and once per query, independent of the device's casing rules. */
internal fun normalizeSettingsSearchText(text: String): String = combiningMarks
    .replace(Normalizer.normalize(text, Normalizer.Form.NFD), "")
    .lowercase(Locale.ROOT)

internal fun settingsSearchTerms(query: String): List<String> =
    normalizeSettingsSearchText(query).trim().split(searchWhitespace).filter(String::isNotEmpty)

internal fun matchesSettingsSearch(indexedText: String, terms: List<String>): Boolean =
    terms.isNotEmpty() && terms.all(indexedText::contains)

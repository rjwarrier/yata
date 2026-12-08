package com.mj.yata

import com.mj.yata.ui.screen.settings.SettingsDestination
import com.mj.yata.ui.screen.settings.settingsPageKeys
import com.mj.yata.ui.screen.settings.settingsSearchItemIndex
import com.mj.yata.ui.screen.settings.settingsSearchSections
import com.mj.yata.ui.screen.settings.snapSettingsSliderValue
import com.mj.yata.ui.screen.settings.normalizeSettingsSearchText
import com.mj.yata.ui.screen.settings.settingsSearchTerms
import com.mj.yata.ui.screen.settings.matchesSettingsSearch
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class SettingsRedesignTest {
    @Test fun legacyRoutesStillResolve() {
        assertEquals(SettingsDestination.APPEARANCE_DISPLAY, SettingsDestination.fromRouteSegment("display"))
        assertEquals(SettingsDestination.NAVIGATION_FEATURES, SettingsDestination.fromRouteSegment("manage"))
        assertEquals(SettingsDestination.BACKUP_SYNC, SettingsDestination.fromRouteSegment("local_backup"))
        SettingsDestination.entries.forEach {
            assertEquals(it, SettingsDestination.fromRouteSegment(it.routeSegment))
        }
        assertNull(SettingsDestination.fromRouteSegment("unknown"))
    }

    @Test fun everySearchSectionHasAReachableAnchor() {
        assertEquals(settingsSearchSections.size, settingsSearchSections.map { it.key }.toSet().size)
        settingsSearchSections.forEach {
            assertTrue(it.labels.isNotEmpty())
            assertTrue("Missing anchor: ${it.key}", settingsPageKeys.getValue(it.destination).contains(it.key))
            assertNotNull(settingsSearchItemIndex(it.destination, it.key, demoMode = true))
        }
    }

    @Test fun searchOffsetsFollowConditionalBackupNoticeAndLanguagePicker() {
        assertEquals(0, settingsSearchItemIndex(SettingsDestination.LANGUAGE_REGION, "language_app", false))
        assertEquals(1, settingsSearchItemIndex(SettingsDestination.LANGUAGE_REGION, "language_formats", false))
        assertEquals(2, settingsSearchItemIndex(SettingsDestination.LANGUAGE_REGION, "language_voice", false))
        assertEquals(0, settingsSearchItemIndex(SettingsDestination.BACKUP_SYNC, "backup_sync_1", false))
        assertEquals(1, settingsSearchItemIndex(SettingsDestination.BACKUP_SYNC, "backup_sync_1", true))
        assertNull(settingsSearchItemIndex(SettingsDestination.TASK_DEFAULTS, "language_voice", false))
    }

    @Test fun discreteSlidersRoundWithoutTruncationAndClampBounds() {
        assertEquals(12f, snapSettingsSliderValue(11.999999f, 0f..20f, 19), 0.00001f)
        assertEquals(1f, snapSettingsSliderValue(0.999999f, 0.85f..1.3f, 8), 0.00001f)
        assertEquals(0.85f, snapSettingsSliderValue(-1f, 0.85f..1.3f, 8), 0.00001f)
        assertEquals(1.3f, snapSettingsSliderValue(5f, 0.85f..1.3f, 8), 0.00001f)
        assertEquals(0.123456f, snapSettingsSliderValue(0.123456f, 0f..1f, 0), 0.000001f)
    }

    @Test fun localizedSearchHandlesAccentsWhitespaceAndAllWords() {
        val index = normalizeSettingsSearchText("Région et calendrier — Paramètres vocaux")
        assertTrue(matchesSettingsSearch(index, settingsSearchTerms("  REGION   calendrier  ")))
        assertFalse(matchesSettingsSearch(index, settingsSearchTerms("region sauvegarde")))
        assertFalse(matchesSettingsSearch(index, settingsSearchTerms("   ")))
        assertTrue(matchesSettingsSearch(normalizeSettingsSearchText("भाषा और क्षेत्र"), settingsSearchTerms("भाषा")))
        assertEquals("भाषा और क्षेत्र", normalizeSettingsSearchText("भाषा और क्षेत्र"))
    }

    @Test fun searchCaseFoldingDoesNotChangeWithTurkishDeviceLocale() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"))
            assertTrue(matchesSettingsSearch(normalizeSettingsSearchText("VOICE INPUT"), settingsSearchTerms("voice input")))
            assertTrue(matchesSettingsSearch(normalizeSettingsSearchText("İntegrations"), settingsSearchTerms("integrations")))
        } finally {
            Locale.setDefault(original)
        }
    }
}

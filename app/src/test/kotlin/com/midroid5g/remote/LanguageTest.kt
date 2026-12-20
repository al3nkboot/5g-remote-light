package com.midroid5g.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class LanguageTest {
    @Test fun tagsMapToLanguages() {
        assertEquals(AppLanguage.Arabic, AppLanguage.fromTag("ar"))
        assertEquals(AppLanguage.English, AppLanguage.fromTag("en"))
        assertEquals(AppLanguage.System, AppLanguage.fromTag(""))
    }

    @Test fun unknownOrMissingTagFallsBackToSystem() {
        assertEquals(AppLanguage.System, AppLanguage.fromTag(null))
        assertEquals(AppLanguage.System, AppLanguage.fromTag("fr"))
    }
}

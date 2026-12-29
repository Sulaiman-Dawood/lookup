package com.lookup.dictionary

import com.lookup.dictionary.domain.util.TextSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextSanitizerTest {

    @Test
    fun sanitizeSelection_stripsPunctuationSmartQuotesAndPossessives() {
        assertEquals("Resilient", TextSanitizer.sanitizeSelection("  “Resilient,”\n"))
        assertEquals("algorithm", TextSanitizer.sanitizeSelection("algorithm's."))
        assertEquals("clarity", TextSanitizer.sanitizeSelection("(clarity)!"))
        assertEquals("خوارزمية", TextSanitizer.sanitizeSelection("«خوارزمية»،"))
    }

    @Test
    fun normalizeForIndex_lowercasesEnglishAndNormalizesArabic() {
        assertEquals("ephemeral", TextSanitizer.normalizeForIndex("  Ephemeral! "))
        // Strips tashkeel + unifies Alef forms and Alif Maqsura
        assertEquals("ارسل", TextSanitizer.normalizeForIndex("أَرْسَلَ"))
        assertEquals("معني", TextSanitizer.normalizeForIndex("مَعْنَى"))
    }

    @Test
    fun candidateRoots_handlesCommonEnglishInflections() {
        assertTrue(TextSanitizer.candidateRoots("algorithms").contains("algorithm"))
        assertTrue(TextSanitizer.candidateRoots("clarities").contains("clarity"))
        assertTrue(TextSanitizer.candidateRoots("running").contains("run"))
        assertTrue(TextSanitizer.candidateRoots("studied").contains("study"))
        assertTrue(TextSanitizer.candidateRoots("empowering").contains("empower"))
        assertTrue(TextSanitizer.candidateRoots("resiliently").contains("resilient"))
    }

    @Test
    fun buildFtsMatchQuery_neutralizesOperatorsAndAddsPrefixWildcards() {
        assertEquals("\"ephem\"*", TextSanitizer.buildFtsMatchQuery("ephem"))
        // Quotes neutralize FTS5 boolean operators (OR/NOT/AND) while preserving valid prefixes like "or*"
        assertEquals("\"offline\"* \"dict\"* \"or\"*", TextSanitizer.buildFtsMatchQuery("offline: \"dict\"* (OR)"))
        assertEquals("\"not\"*", TextSanitizer.buildFtsMatchQuery("NOT"))
        assertEquals("", TextSanitizer.buildFtsMatchQuery("   !!!   "))
    }

    @Test
    fun containsArabic_detectsScriptAccurately() {
        assertTrue(TextSanitizer.containsArabic("خوارزمية"))
        assertFalse(TextSanitizer.containsArabic("algorithm"))
    }
}

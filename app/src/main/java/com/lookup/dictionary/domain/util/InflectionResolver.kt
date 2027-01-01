package com.lookup.dictionary.domain.util

import com.lookup.dictionary.domain.model.DefinitionGroup
import com.lookup.dictionary.domain.model.DictionaryEntry

/**
 * Detects grammatical "form-of" definitions (e.g. "past participle of write",
 * "plural of box", "simple past and past participle of walk") so lookups can
 * automatically resolve and display the base word's real definitions.
 */
object InflectionResolver {

    data class FormOfMatch(
        val baseWord: String,
        val note: String
    )

    private val FORM_OF_PATTERNS = listOf(
        // "simple past and past participle of walk", "past tense and past participle of write"
        Regex(
            """^(?:\([^)]+\)\s*)*(?:simple\s+past(?:\s+tense)?(?:\s+and\s+past\s+participle)?|past\s+tense(?:\s+and\s+past\s+participle)?|past\s+participle|present\s+participle(?:\s+and\s+gerund)?|gerund(?:\s+and\s+present\s+participle)?|(?:third[- ]person|3rd[- ]person)\s+singular\s+(?:simple\s+)?present(?:\s+indicative)?(?:\s+form)?|(?:first|second|third)[- ]person\s+(?:singular|plural)\s+[\w\s-]*?form|plural(?:\s+form)?|comparative(?:\s+form)?|superlative(?:\s+form)?|inflection|inflected\s+form|alternative\s+(?:form|spelling)|archaic\s+form|obsolete\s+form|dated\s+form|eye\s+dialect|diminutive|feminine|masculine|neuter|passive\s+participle|active\s+participle|participle)\s+of\s+([A-Za-z][A-Za-z'\-]{1,40})\b""",
            RegexOption.IGNORE_CASE
        ),
        // Fallback: "... form of <word>" (e.g., "weak form of ...", "short form of ...")
        Regex(
            """^(?:\([^)]+\)\s*)*[\w\s-]{0,35}\bform\s+of\s+([A-Za-z][A-Za-z'\-]{1,40})\b""",
            RegexOption.IGNORE_CASE
        )
    )

    /**
     * Checks a single definition text and extracts the referenced base word if it is
     * purely a grammatical form-of stub.
     */
    fun extractFormOf(definitionText: String): FormOfMatch? {
        val cleaned = definitionText.trim()
        if (cleaned.isEmpty() || cleaned.length > 140) return null

        for (pattern in FORM_OF_PATTERNS) {
            val match = pattern.find(cleaned) ?: continue
            val baseWord = match.groupValues[1]
                .trim()
                .trimEnd('.', ',', ';', ':', ')', ']', '"', '\'')
            if (baseWord.length >= 2) {
                val note = cleaned.trimEnd('.', ';', ':')
                return FormOfMatch(baseWord = baseWord, note = note)
            }
        }
        return null
    }

    /**
     * Returns true if the definition group is only a grammatical form-of pointer
     * with no substantial standalone meaning.
     */
    fun isFormOfStub(group: DefinitionGroup): Boolean {
        if (group.context.equals("Etymology", ignoreCase = true)) return false
        if (group.arabic.isNotBlank() && group.english.isBlank()) return false
        return extractFormOf(group.english) != null
    }

    /**
     * Analyzes a list of entries for a queried word.
     * Returns a [FormOfMatch] if the entries only (or predominantly) contain form-of stubs
     * pointing to a base lemma different from the queried word.
     */
    fun findPrimaryBaseWord(entries: List<DictionaryEntry>, queriedNormalized: String): FormOfMatch? {
        if (entries.isEmpty()) return null

        val regularDefs = entries.flatMap { entry ->
            entry.definitions.filterNot { it.context.equals("Etymology", ignoreCase = true) }
        }
        if (regularDefs.isEmpty()) return null

        val matches = regularDefs.mapNotNull { def ->
            extractFormOf(def.english)?.takeIf {
                !TextSanitizer.normalizeForIndex(it.baseWord).equals(queriedNormalized, ignoreCase = true)
            }
        }
        if (matches.isEmpty()) return null

        // Resolve whenever all definitions are form-of stubs OR the very first definition is a form-of stub
        // and fewer than 2 real standalone definitions exist.
        val standaloneCount = regularDefs.count { !isFormOfStub(it) }
        return if (standaloneCount == 0 || (isFormOfStub(regularDefs.first()) && standaloneCount <= 1)) {
            matches.first()
        } else {
            null
        }
    }

    /**
     * Merges base-word entries with any real standalone senses of the inflected word,
     * stripping redundant form-of stubs so the user sees actual definitions.
     */
    fun mergeWithBaseEntries(
        originalEntries: List<DictionaryEntry>,
        baseEntries: List<DictionaryEntry>
    ): List<DictionaryEntry> {
        if (baseEntries.isEmpty()) return originalEntries

        // Keep any genuinely useful non-stub definitions from the inflected form
        val usefulOriginal = originalEntries.mapNotNull { entry ->
            val realDefs = entry.definitions.filter { def ->
                def.context.equals("Etymology", ignoreCase = true) || !isFormOfStub(def)
            }
            val nonEtymology = realDefs.filterNot { it.context.equals("Etymology", ignoreCase = true) }
            if (nonEtymology.isNotEmpty()) {
                entry.copy(definitions = realDefs)
            } else {
                null
            }
        }

        return if (usefulOriginal.isEmpty()) {
            baseEntries
        } else {
            baseEntries + usefulOriginal
        }
    }
}

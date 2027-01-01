package io.github.rotalexdev.sweeteditor.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SearchReplaceTest {
    private fun session(
        text: String,
        query: String,
        options: SearchOptions = SearchOptions(),
        fromOffset: Int = 0,
    ): SearchSession = assertIs<SearchResult.Success>(
        SearchSession.search(text, query, options, fromOffset),
    ).session

    @Test
    fun emptyQueryAndEmptyDocumentHaveNoMatches() {
        val emptyQuery = session("foo foo", "")
        assertEquals(0, emptyQuery.matchCount)
        assertEquals(-1, emptyQuery.activeIndex)
        assertNull(emptyQuery.activeMatch)
        assertNull(emptyQuery.activeSelection)

        val emptyDoc = session("", "foo")
        assertEquals(0, emptyDoc.matchCount)
        assertEquals(-1, emptyDoc.activeIndex)

        // Empty query is not an error even in regex mode.
        assertIs<SearchResult.Success>(
            SearchSession.search("foo", "", SearchOptions(regex = true)),
        )
    }

    @Test
    fun noMatchesNextPreviousAndReplaceAreNoOps() {
        val s = session("hello world", "xyz")
        assertEquals(emptyList(), s.matches)
        assertEquals(-1, s.next().activeIndex)
        assertEquals(-1, s.previous().activeIndex)

        val current = s.replaceCurrent("abc")
        assertEquals("hello world", current.text)
        assertEquals(0, current.replacementCount)
        assertNull(current.selection)

        val all = s.replaceAll("abc")
        assertEquals("hello world", all.text)
        assertEquals(0, all.replacementCount)
        assertNull(all.selection)
    }

    @Test
    fun literalMatchesAgreeWithStateSearch() {
        val doc = EditorDocument("foo bar foo")
        val state = SweetEditorState(doc)
        val s = assertIs<SearchResult.Success>(SearchSession.search(doc, "foo")).session
        assertEquals(state.search("foo"), s.matches)
        assertEquals(listOf(SearchMatch(0, 3), SearchMatch(8, 11)), s.matches)
        assertEquals(0, s.activeIndex)
        assertEquals(Selection(0, 0, 0, 3), s.activeSelection)
    }

    @Test
    fun ignoreCaseMatchesBothModes() {
        val literal = session("Foo fOO bar", "foo", SearchOptions(ignoreCase = true))
        assertEquals(listOf(SearchMatch(0, 3), SearchMatch(4, 7)), literal.matches)

        val regex = session("Foo fOO bar", "f.o", SearchOptions(ignoreCase = true, regex = true))
        assertEquals(2, regex.matchCount)
    }

    @Test
    fun wholeWordLiteralSkipsEmbeddedHits() {
        val s = session("cat scatter cat_cat cat.", "cat", SearchOptions(wholeWord = true))
        assertEquals(listOf(SearchMatch(0, 3), SearchMatch(20, 23)), s.matches)
        // Without wholeWord every embedded hit counts.
        assertEquals(5, session("cat scatter cat_cat cat.", "cat").matchCount)
    }

    @Test
    fun wholeWordRegexSkipsEmbeddedHits() {
        val s = session(
            "id42 x42 42",
            "\\d+",
            SearchOptions(wholeWord = true, regex = true),
        )
        assertEquals(listOf(SearchMatch(9, 11)), s.matches)
    }

    @Test
    fun activeStartsAtOrAfterFromOffsetAndWraps() {
        val text = "foo foo foo"
        assertEquals(1, session(text, "foo", fromOffset = 4).activeIndex)
        // Caret inside a match keeps that match active.
        assertEquals(1, session(text, "foo", fromOffset = 5).activeIndex)
        // Past the last match wraps to the first.
        assertEquals(0, session(text, "foo", fromOffset = text.length).activeIndex)
    }

    @Test
    fun nextAndPreviousWrap() {
        val s = session("a a a", "a")
        assertEquals(0, s.activeIndex)
        assertEquals(1, s.next().activeIndex)
        assertEquals(2, s.next().next().activeIndex)
        assertEquals(0, s.next().next().next().activeIndex)
        assertEquals(2, s.previous().activeIndex)
        assertEquals(0, s.previous().next().activeIndex)
        // The original session never moves.
        assertEquals(0, s.activeIndex)
    }

    @Test
    fun replaceCurrentReplacesOnlyActiveAndAdvances() {
        val s = session("foo foo foo", "foo").next()
        val result = s.replaceCurrent("bar")
        assertEquals("foo bar foo", result.text)
        assertEquals(1, result.replacementCount)
        assertEquals(Selection(0, 4, 0, 7), result.selection)
        // Remaining matches recomputed; active is the one after the insert.
        assertEquals(listOf(SearchMatch(0, 3), SearchMatch(8, 11)), result.session.matches)
        assertEquals(1, result.session.activeIndex)
        // Source snapshot untouched.
        assertEquals("foo foo foo", s.document.text)
    }

    @Test
    fun replaceCurrentOnLastMatchWrapsActive() {
        val s = session("foo foo", "foo").next()
        val result = s.replaceCurrent("bar")
        assertEquals("foo bar", result.text)
        assertEquals(0, result.session.activeIndex)
        assertEquals(SearchMatch(0, 3), result.session.activeMatch)
    }

    @Test
    fun replaceAllCountsSelectsLastAndRefreshesSession() {
        val result = session("foo x foo y foo", "foo").replaceAll("longer")
        assertEquals("longer x longer y longer", result.text)
        assertEquals(3, result.replacementCount)
        assertEquals(Selection(0, 18, 0, 24), result.selection)
        assertEquals(0, result.session.matchCount)
        assertEquals(-1, result.session.activeIndex)
        assertEquals("longer x longer y longer", result.session.document.text)
    }

    @Test
    fun replaceAllDoesNotRescanInsertedText() {
        // Replacement contains the query; the pass still terminates with
        // one replacement per original match, and the refreshed session
        // honestly reports the matches the replacement introduced.
        val result = session("a a", "a").replaceAll("aa")
        assertEquals("aa aa", result.text)
        assertEquals(2, result.replacementCount)
        assertEquals(4, result.session.matchCount)
    }

    @Test
    fun regexGroupsExpandInReplaceAll() {
        val s = session("2026-01-01 and 2027-12-31", "(\\d{4})-(\\d{2})-(\\d{2})", SearchOptions(regex = true))
        val result = s.replaceAll("$3/$2/$1")
        assertEquals("01/01/2026 and 31/12/2027", result.text)
        assertEquals(2, result.replacementCount)
    }

    @Test
    fun regexNamedGroupWholeMatchAndEscapedDollar() {
        val s = session("key=value", "(?<name>\\w+)=(\\w+)", SearchOptions(regex = true))
        assertEquals("value:key [$0] $", s.replaceCurrent("$2:${'$'}{name} [$$0] $$").text)
        assertEquals("key=value!", session("key=value", "\\w+=\\w+", SearchOptions(regex = true))
            .replaceCurrent("$0!").text)
    }

    @Test
    fun unknownGroupReferenceStaysLiteralAndUnmatchedGroupIsEmpty() {
        val s = session("ab", "(a)(b)?", SearchOptions(regex = true))
        assertEquals("a-b-\$9-\${nope}", s.replaceCurrent("$1-$2-$9-${'$'}{nope}").text)
        // Group 2 exists in the pattern but did not participate here.
        val partial = session("a", "(a)(b)?", SearchOptions(regex = true))
        assertEquals("a[]", partial.replaceCurrent("$1[$2]").text)
    }

    @Test
    fun literalReplacementIsVerbatim() {
        val result = session("price", "price").replaceAll("$1 $$")
        assertEquals("$1 $$", result.text)
    }

    @Test
    fun invalidRegexIsTypedErrorNotException() {
        val result = SearchSession.search("foo", "([", SearchOptions(regex = true))
        val invalid = assertIs<SearchResult.InvalidPattern>(result)
        assertEquals("([", invalid.query)
        assertTrue(invalid.message?.isNotEmpty() == true)

        assertIs<SearchResult.InvalidPattern>(
            SearchSession.search("foo", "*a", SearchOptions(regex = true, wholeWord = true, ignoreCase = true)),
        )
        // The same text is a perfectly good literal query.
        assertIs<SearchResult.Success>(SearchSession.search("a([b", "(["))
    }

    @Test
    fun regexAnchorsMatchLineBoundaries() {
        val s = session("foo\nbar foo\nfoo", "^foo", SearchOptions(regex = true))
        assertEquals(listOf(SearchMatch(0, 3), SearchMatch(12, 15)), s.matches)
    }

    @Test
    fun multilineMatchAndReplacementSelection() {
        val s = session("ab\ncd\nef", "b\nc")
        assertEquals(listOf(SearchMatch(1, 4)), s.matches)
        assertEquals(Selection(0, 1, 1, 1), s.activeSelection)

        val result = s.replaceCurrent("x\ny\nz")
        assertEquals("ax\ny\nzd\nef", result.text)
        assertEquals(Selection(0, 1, 2, 1), result.selection)
    }

    @Test
    fun documentMetadataSurvivesReplace() {
        val doc = EditorDocument("foo foo", languageId = "kotlin", version = 7)
        val s = assertIs<SearchResult.Success>(SearchSession.search(doc, "foo")).session
        val result = s.replaceAll("bar")
        assertEquals("kotlin", result.session.document.languageId)
        assertEquals(8L, result.session.document.version)
        assertEquals(7L, doc.version)
    }

    @Test
    fun searchSessionFromStateUsesCaret() {
        val state = SweetEditorState(EditorDocument("foo foo foo"))
        state.syncFromNative("foo foo foo", 0, 9, null)
        val s = assertIs<SearchResult.Success>(state.searchSession("foo")).session
        assertEquals(2, s.activeIndex)
        assertEquals(Selection(0, 8, 0, 11), s.activeSelection)
    }

    @Test
    fun emptyRegexMatchesReplaceBetweenCharacters() {
        val s = session("ab", "x*", SearchOptions(regex = true))
        assertEquals(3, s.matchCount)
        val result = s.replaceAll("-")
        assertEquals("-a-b-", result.text)
        assertEquals(3, result.replacementCount)
    }
}

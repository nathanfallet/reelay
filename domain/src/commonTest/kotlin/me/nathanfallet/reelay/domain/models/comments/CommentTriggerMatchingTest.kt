package me.nathanfallet.reelay.domain.models.comments

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class CommentTriggerMatchingTest {

    private fun trigger(keyword: String) = CommentTrigger(1, 1, keyword, "x", null, true, Instant.DISTANT_PAST)

    private fun assertMatches(keyword: String, vararg comments: String) = comments.forEach {
        assertTrue(trigger(keyword).matches(it), "\"$keyword\" should match \"$it\"")
    }

    private fun assertDoesNotMatch(keyword: String, vararg comments: String) = comments.forEach {
        assertFalse(trigger(keyword).matches(it), "\"$keyword\" should not match \"$it\"")
    }

    @Test
    fun `the keyword is found anywhere in the comment, whatever the case`() {
        assertMatches("SAUCE", "Sauce", "sauce", "SAUCE", "la sauce stp", "Je veux la SAUCE")
        assertMatches("free guide", "Send me the FREE GUIDE please")
    }

    @Test
    fun `accents are ignored on both sides`() {
        assertMatches("sauce", "Sâuce", "SAUCÉ", "sauçe")
        assertMatches("creme brulee", "Crème Brûlée !")
        assertMatches("Crème brûlée", "creme brulee", "CREME BRULEE")
        assertMatches("recette", "Récette", "RECETTE")
        // A decomposed accent (letter + combining mark), as some keyboards send it.
        assertMatches("cafe", "café")
        assertMatches("café", "CAFE")
        assertMatches("oeuf", "un œuf")
        assertMatches("niño", "NINO")
    }

    @Test
    fun `a final s or x is optional on both sides`() {
        assertMatches("SAUCE", "sauces", "Les SAUCES !")
        assertMatches("HARICOTS", "haricot", "haricots verts")
        assertMatches("jeu", "les jeux")
        assertMatches("jeux", "un jeu")
        assertMatches("free guide", "free guides")
        assertMatches("link", "links please")
        assertDoesNotMatch("sauce", "saucesx", "sauc")
        // The word left without the s keeps two letters at least.
        assertDoesNotMatch("a", "as")
    }

    @Test
    fun `punctuation, emojis and hashtags around the keyword still match`() {
        assertMatches(
            "sauce",
            "#sauce", "#Sauce🔥", "🔥sauce🔥", "sauce!!!", "\"sauce\"", "(sauce)", "sauce.", "...sauce?",
            "sauce,svp", "@velouta sauce", "🙏🙏 SAUCE 🙏🙏",
        )
        assertMatches("#sauce", "sauce", "#SAUCE")
        assertMatches("LINK", "link please", "LINK!!")
    }

    @Test
    fun `spaces and line breaks between the words of a phrase do not matter`() {
        assertMatches("free guide", "free\nguide", "free   guide", "FREE\r\n GUIDE", "free-guide")
        assertMatches("  sauce  ", "sauce")
        assertDoesNotMatch("free guide", "free the guide", "guide free")
    }

    @Test
    fun `whole words only`() {
        assertDoesNotMatch("link", "unlinked", "linking", "hyperlink")
        assertDoesNotMatch("sauce", "saucepan", "sauceboat", "")
        assertDoesNotMatch("free guide", "free", "guide")
    }

    @Test
    fun `a keyword made of symbols only is looked up as is`() {
        assertMatches("🔥", "so good🔥", "🔥", "trop bien 🔥🔥")
        assertDoesNotMatch("🔥", "so good", "❤️")
    }

    @Test
    fun `an empty keyword matches nothing`() {
        assertDoesNotMatch("", "sauce", "")
        assertDoesNotMatch("   ", "sauce")
    }

}

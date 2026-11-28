package com.zoffcc.applications.trifa;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

/**
 * JVM tests for the helpers extracted out of MainActivity.
 *
 * <p>These run with `:app:testDebugUnitTest`; they need no emulator, which is
 * what makes the refactoring verifiable at all.
 */
public class TrifaTextUtilsTest
{
    @Test
    public void randomStringHasRequestedLength()
    {
        assertEquals(0, TrifaTextUtils.randomString(0).length());
        assertEquals(1, TrifaTextUtils.randomString(1).length());
        assertEquals(32, TrifaTextUtils.randomString(32).length());
        assertEquals(512, TrifaTextUtils.randomString(512).length());
    }

    @Test
    public void randomStringUsesOnlyAllowedCharacters()
    {
        final String generated = TrifaTextUtils.randomString(200);
        for (int i = 0; i < generated.length(); i++)
        {
            assertTrue("unexpected character at " + i,
                       TrifaTextUtils.ALLOWED_CHARACTERS.indexOf(generated.charAt(i)) >= 0);
        }
    }

    @Test
    public void randomStringIsNotEmptyAndVaries()
    {
        final String a = TrifaTextUtils.randomString(32);
        final String b = TrifaTextUtils.randomString(32);
        assertNotEquals(a, b);
    }

    @Test
    public void negativeSizeReturnsEmptyString()
    {
        assertEquals("", TrifaTextUtils.randomString(-1));
        assertEquals("", TrifaTextUtils.randomString(Integer.MIN_VALUE));
    }

    @Test
    public void allowedCharactersAreUniqueAndStable()
    {
        // 10 digits + 26 upper + 26 lower + 16 specials. Pinned because the
        // character set is user visible (generated names).
        assertEquals(78, TrifaTextUtils.ALLOWED_CHARACTERS.length());
        for (int i = 0; i < TrifaTextUtils.ALLOWED_CHARACTERS.length(); i++)
        {
            final char c = TrifaTextUtils.ALLOWED_CHARACTERS.charAt(i);
            assertEquals("duplicate character " + c,
                         i, TrifaTextUtils.ALLOWED_CHARACTERS.indexOf(c));
        }
    }

    @Test
    public void sectionSignIsPartOfTheAlphabet()
    {
        // The original literal contained '§' (U+00A7); keep it so generated
        // names stay byte identical to what older builds produced.
        assertTrue(TrifaTextUtils.ALLOWED_CHARACTERS.indexOf('\u00A7') >= 0);
    }
}

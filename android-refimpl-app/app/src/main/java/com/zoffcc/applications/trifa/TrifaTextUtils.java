package com.zoffcc.applications.trifa;

import java.util.Random;

/**
 * [TRIfA-Suite] Android free text helpers, extracted from MainActivity.
 *
 * <p>These helpers only use plain Java APIs (no Android classes), so they run as
 * ordinary JVM unit tests. That matters for the oldest supported platform: the
 * app keeps {@code minSdk 21}, and anything in here must therefore avoid APIs
 * newer than that (no {@code String.join}, no {@code java.nio.file}, no
 * streams).
 *
 * <p>The character set is intentionally identical to the one that shipped inside
 * MainActivity; generated names are user visible and sometimes referenced, so
 * changing it would be a behaviour change rather than a refactor.
 */
public final class TrifaTextUtils
{
    /** Characters used by {@link #randomString(int)}. */
    public static final String ALLOWED_CHARACTERS =
            "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz!\u00A7$%&()=?,.;:-_+";

    private TrifaTextUtils()
    {
        // no instances
    }

    /**
     * Builds a random string of {@code sizeOfRandomString} characters from
     * {@link #ALLOWED_CHARACTERS}.
     *
     * <p>Returns an empty string for zero or negative sizes instead of throwing,
     * matching the behaviour of the previous inline implementation (which simply
     * produced no characters).
     */
    public static String randomString(final int sizeOfRandomString)
    {
        if (sizeOfRandomString <= 0)
        {
            return "";
        }
        final Random random = new Random();
        final StringBuilder sb = new StringBuilder(sizeOfRandomString);
        for (int i = 0; i < sizeOfRandomString; ++i)
        {
            sb.append(ALLOWED_CHARACTERS.charAt(random.nextInt(ALLOWED_CHARACTERS.length())));
        }
        return sb.toString();
    }
}

package com.ratchetrelay.ui.support;

/**
 * The server's pattern rule for ACL principals and topics ({@code acl_pattern.c}): a pattern that
 * ends in {@code *} matches every value that starts with the bytes before the {@code *}; any other
 * pattern matches only itself.
 */
public final class AclPatterns {

    /** The topic pattern of rules that cover every topic. */
    public static final String ALL = "*";

    private AclPatterns() {}

    /**
     * Whether a pattern matches a value.
     *
     * @param pattern the pattern
     * @param value the value, such as a SPIFFE ID or a topic name
     * @return true when it matches
     */
    public static boolean matches(String pattern, String value) {
        if (!pattern.isEmpty() && pattern.charAt(pattern.length() - 1) == '*') {
            return value.startsWith(pattern.substring(0, pattern.length() - 1));
        }

        return pattern.equals(value);
    }

    /**
     * Whether pattern {@code p} covers pattern {@code q}: every value {@code q} matches, {@code p}
     * matches. The server applies the match to {@code q} as a value.
     *
     * @param p the wider pattern
     * @param q the narrower pattern
     * @return true when {@code p} covers {@code q}
     */
    public static boolean covers(String p, String q) {
        return matches(p, q);
    }

    /**
     * Whether a text is a pattern the server takes: not empty, with {@code *} only as its last
     * character.
     *
     * @param pattern the text
     * @return whether it is a pattern
     */
    public static boolean isPattern(String pattern) {
        if (pattern == null || pattern.isEmpty()) {
            return false;
        }

        int star = pattern.indexOf('*');
        return star < 0 || star == pattern.length() - 1;
    }
}

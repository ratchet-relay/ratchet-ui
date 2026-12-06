package com.ratchetrelay.ui.model.user;

import java.net.IDN;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * The e-mail domains whose addresses may sign in through OIDC and GitHub. Empty allows every
 * domain. The match is exact and ignores case: {@code example.com} does not admit {@code
 * eu.example.com}. Domains are kept in their ASCII (punycode) form.
 */
public final class AllowedDomains {

    private static final AllowedDomains ANY = new AllowedDomains(List.of());
    private static final Pattern LABEL = Pattern.compile("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?");
    private static final int MAX_DOMAINS = 100;

    private final List<String> domains;

    private AllowedDomains(List<String> domains) {
        this.domains = Collections.unmodifiableList(domains);
    }

    /**
     * @return the list that allows every domain
     */
    public static AllowedDomains any() {
        return ANY;
    }

    /**
     * Checks and normalizes domains: lower case, ASCII form, a leading {@code @} dropped,
     * duplicates dropped, sorted.
     *
     * @param values the domains
     * @return the list
     * @throws IllegalArgumentException when one is not a domain, or there are more than 100
     */
    public static AllowedDomains of(Collection<String> values) {
        TreeSet<String> out = new TreeSet<>();

        for (String v : values) {
            if (v == null || v.isBlank()) {
                continue;
            }

            out.add(normalize(v));
        }

        if (out.size() > MAX_DOMAINS) {
            throw new IllegalArgumentException("at most " + MAX_DOMAINS + " allowed domains");
        }

        return out.isEmpty() ? ANY : new AllowedDomains(new ArrayList<>(out));
    }

    /**
     * Reads the stored form: domains separated by commas.
     *
     * @param text the stored form
     * @return the list
     */
    public static AllowedDomains parse(String text) {
        return text == null || text.isBlank() ? ANY : of(List.of(text.split(",")));
    }

    /**
     * @return the stored form: domains separated by commas
     */
    public String format() {
        return String.join(",", domains);
    }

    /**
     * @return the domains, sorted
     */
    public List<String> domains() {
        return domains;
    }

    /**
     * @return true when every domain is allowed
     */
    public boolean allowsAny() {
        return domains.isEmpty();
    }

    /**
     * Whether an e-mail address may sign in. The caller makes sure the address is verified.
     *
     * @param email the address
     * @return true when allowed
     */
    public boolean admits(String email) {
        if (domains.isEmpty()) {
            return true;
        }

        Optional<String> domain = domainOf(email);
        return domain.isPresent() && domains.contains(domain.get());
    }

    /**
     * The domain of an address, in the stored form.
     *
     * @param email the address
     * @return the domain, empty when the address has none that is valid
     */
    public static Optional<String> domainOf(String email) {
        if (email == null) {
            return Optional.empty();
        }

        int at = email.lastIndexOf('@');

        if (at < 1 || at == email.length() - 1) {
            return Optional.empty();
        }

        try {
            return Optional.of(normalize(email.substring(at + 1)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static String normalize(String value) {
        String v = value.strip();

        if (v.startsWith("@")) {
            v = v.substring(1);
        }

        String ascii;

        try {
            ascii = IDN.toASCII(v, IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("\"" + value.strip() + "\" is not a domain");
        }

        String[] labels = ascii.split("\\.", -1);

        if (ascii.length() > 253 || labels.length < 2) {
            throw new IllegalArgumentException(
                    "\"" + value.strip() + "\" is not a domain (such as example.com)");
        }

        for (String label : labels) {
            if (!LABEL.matcher(label).matches()) {
                throw new IllegalArgumentException(
                        "\"" + value.strip() + "\" is not a domain (such as example.com)");
            }
        }

        return ascii;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof AllowedDomains other && domains.equals(other.domains);
    }

    @Override
    public int hashCode() {
        return domains.hashCode();
    }

    @Override
    public String toString() {
        return domains.isEmpty() ? "AllowedDomains{any}" : "AllowedDomains" + domains;
    }
}

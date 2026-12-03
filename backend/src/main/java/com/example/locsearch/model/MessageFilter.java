package com.example.locsearch.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Exact-match filters. A null value means "any". */
public record MessageFilter(String tenant, String locale, String module) {

    public MessageFilter {
        tenant = blankToNull(tenant);
        locale = blankToNull(locale);
        module = blankToNull(module);
    }

    public boolean matches(Message m) {
        return (tenant == null || tenant.equals(m.tenant()))
                && (locale == null || locale.equals(m.locale()))
                && (module == null || module.equals(m.module()));
    }

    /** Stable fingerprint of the filter, used to bind a cursor to the query that produced it. */
    public byte[] fingerprint() {
        String canonical = part(tenant) + "\u0000" + part(locale) + "\u0000" + part(module);
        try {
            return MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String part(String v) {
        // Length-prefix so ("ab", "c") and ("a", "bc") can never collide.
        return v == null ? "-" : v.length() + ":" + v;
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v;
    }
}

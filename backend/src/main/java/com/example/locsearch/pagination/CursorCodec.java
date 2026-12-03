package com.example.locsearch.pagination;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.example.locsearch.config.AppProperties;
import com.example.locsearch.exception.InvalidCursorException;
import com.example.locsearch.model.MessageFilter;

/**
 * Opaque, tamper-evident cursor.
 *
 * <p>Plaintext: version (1 byte) | store generation (8) | last seq (8) | first 16 bytes of the filter fingerprint.
 * The generation ties a position to one lifetime of the store, so a cursor issued before a restart is
 * rejected instead of silently skipping rows that were re-numbered after it.
 * Sealed with AES-256-GCM (random 12-byte IV), then base64url: {@code iv | ciphertext | tag}.
 * Encryption makes it unreadable; the GCM tag makes any modification detectable.
 */
@Component
public class CursorCodec {

    private static final byte VERSION = 2;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int FILTER_BYTES = 16;
    private static final int PLAINTEXT_BYTES = 1 + Long.BYTES + Long.BYTES + FILTER_BYTES;
    private static final int TOKEN_BYTES = IV_BYTES + PLAINTEXT_BYTES + TAG_BITS / 8;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    @Autowired
    public CursorCodec(AppProperties props) {
        this(props.cursorSecret());
    }

    /** Direct constructor for unit tests. */
    public CursorCodec(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("app.cursor-secret (env CURSOR_SECRET) must be set");
        }
        try {
            byte[] keyBytes = MessageDigest.getInstance("SHA-256").digest(secret.getBytes(StandardCharsets.UTF_8));
            this.key = new SecretKeySpec(keyBytes, "AES");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public String encode(long generation, long lastSeq, MessageFilter filter) {
        ByteBuffer plain = ByteBuffer.allocate(PLAINTEXT_BYTES)
                .put(VERSION)
                .putLong(generation)
                .putLong(lastSeq)
                .put(filter.fingerprint(), 0, FILTER_BYTES);
        byte[] iv = new byte[IV_BYTES];
        random.nextBytes(iv);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] sealed = cipher.doFinal(plain.array());
            byte[] token = ByteBuffer.allocate(IV_BYTES + sealed.length).put(iv).put(sealed).array();
            return Base64.getUrlEncoder().withoutPadding().encodeToString(token);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cursor encryption failed", e);
        }
    }

    /** Returns the last seq the cursor points after. Throws {@link InvalidCursorException} for any bad input. */
    public long decode(String token, MessageFilter filter, long generation) {
        byte[] raw;
        try {
            raw = Base64.getUrlDecoder().decode(token);
        } catch (IllegalArgumentException e) {
            throw new InvalidCursorException("Cursor is not valid base64url");
        }
        if (raw.length != TOKEN_BYTES) {
            throw new InvalidCursorException("Cursor has the wrong length");
        }
        byte[] plain;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, raw, 0, IV_BYTES));
            plain = cipher.doFinal(raw, IV_BYTES, raw.length - IV_BYTES);
        } catch (GeneralSecurityException e) {
            // Covers AEADBadTagException: modified bytes, or a cursor issued with another key.
            throw new InvalidCursorException("Cursor failed integrity check");
        }
        ByteBuffer buf = ByteBuffer.wrap(plain);
        if (buf.get() != VERSION) {
            throw new InvalidCursorException("Unsupported cursor version");
        }
        if (buf.getLong() != generation) {
            throw new InvalidCursorException("Cursor was issued before the server restarted; start a new search");
        }
        long lastSeq = buf.getLong();
        byte[] filterBytes = new byte[FILTER_BYTES];
        buf.get(filterBytes);
        if (!MessageDigest.isEqual(filterBytes, Arrays.copyOf(filter.fingerprint(), FILTER_BYTES))) {
            throw new InvalidCursorException("Cursor was issued for different filters; start a new search");
        }
        if (lastSeq < 0) {
            throw new InvalidCursorException("Cursor position is invalid");
        }
        return lastSeq;
    }
}

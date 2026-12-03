package com.example.locsearch.pagination;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;

import org.junit.jupiter.api.Test;

import com.example.locsearch.exception.InvalidCursorException;
import com.example.locsearch.model.MessageFilter;

class CursorCodecTest {

    private final CursorCodec codec = new CursorCodec("unit-test-secret");
    private final MessageFilter filter = new MessageFilter("pb", "en_IN", null);
    private static final long GEN = 7L;

    @Test
    void roundTripsPosition() {
        String token = codec.encode(GEN, 1234L, filter);
        assertThat(codec.decode(token, filter, GEN)).isEqualTo(1234L);
    }

    @Test
    void isOpaque_doesNotRevealPositionOrFilters() {
        String token = codec.encode(GEN, 1234L, filter);
        String decoded = new String(Base64.getUrlDecoder().decode(token), java.nio.charset.StandardCharsets.ISO_8859_1);
        assertThat(token).doesNotContain("1234").doesNotContain("pb").doesNotContain("en_IN");
        assertThat(decoded).doesNotContain("pb").doesNotContain("en_IN");
        // Random IV: the same position never produces the same token twice.
        assertThat(codec.encode(GEN, 1234L, filter)).isNotEqualTo(token);
    }

    @Test
    void rejectsEverySingleByteModification() {
        String token = codec.encode(GEN, 42L, filter);
        byte[] raw = Base64.getUrlDecoder().decode(token);
        for (int i = 0; i < raw.length; i++) {
            byte[] tampered = raw.clone();
            tampered[i] ^= 0x01;
            String t = Base64.getUrlEncoder().withoutPadding().encodeToString(tampered);
            assertThatThrownBy(() -> codec.decode(t, filter, GEN))
                    .as("flipping byte %d must be rejected", i)
                    .isInstanceOf(InvalidCursorException.class);
        }
    }

    @Test
    void rejectsTruncatedAndExtendedTokens() {
        String token = codec.encode(GEN, 42L, filter);
        assertThatThrownBy(() -> codec.decode(token.substring(0, token.length() - 4), filter, GEN))
                .isInstanceOf(InvalidCursorException.class);
        assertThatThrownBy(() -> codec.decode(token + "AAAA", filter, GEN))
                .isInstanceOf(InvalidCursorException.class);
    }

    @Test
    void rejectsGarbage() {
        for (String bad : new String[] {"", "!!!", "not-a-cursor", "%%%", "eyJ2IjoxLCJzIjo1fQ"}) {
            assertThatThrownBy(() -> codec.decode(bad, filter, GEN)).isInstanceOf(InvalidCursorException.class);
        }
    }

    @Test
    void rejectsCursorFromAnotherKey() {
        String foreign = new CursorCodec("some-other-secret").encode(GEN, 42L, filter);
        assertThatThrownBy(() -> codec.decode(foreign, filter, GEN))
                .isInstanceOf(InvalidCursorException.class)
                .hasMessageContaining("integrity");
    }

    @Test
    void rejectsCursorReusedWithDifferentFilters() {
        String token = codec.encode(GEN, 42L, filter);
        assertThatThrownBy(() -> codec.decode(token, new MessageFilter("mz", "en_IN", null), GEN))
                .isInstanceOf(InvalidCursorException.class)
                .hasMessageContaining("different filters");
    }

    @Test
    void rejectsCursorFromAnEarlierStoreGeneration() {
        // Same key, but the store restarted (new generation): the old position no longer means anything.
        String beforeRestart = codec.encode(GEN, 42L, filter);
        assertThatThrownBy(() -> codec.decode(beforeRestart, filter, GEN + 1))
                .isInstanceOf(InvalidCursorException.class)
                .hasMessageContaining("restarted");
    }

    @Test
    void filterFingerprintDistinguishesFieldBoundaries() {
        assertThat(new MessageFilter("ab", "c", null).fingerprint())
                .isNotEqualTo(new MessageFilter("a", "bc", null).fingerprint());
    }

    @Test
    void refusesToStartWithoutSecret() {
        assertThatThrownBy(() -> new CursorCodec(" ")).isInstanceOf(IllegalStateException.class);
    }
}

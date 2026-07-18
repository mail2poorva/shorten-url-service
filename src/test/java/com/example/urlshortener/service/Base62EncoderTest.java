package com.example.urlshortener.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class Base62EncoderTest {

    private final Base62Encoder encoder = new Base62Encoder();

    @Test
    void encodesZeroToFirstAlphabetChar() {
        assertThat(encoder.encode(0)).isEqualTo("0");
    }

    @Test
    void encodesKnownValues() {
        assertThat(encoder.encode(61)).isEqualTo("z");
        assertThat(encoder.encode(62)).isEqualTo("10");
    }

    @Test
    void roundTripsAcrossRange() {
        long[] samples = {1, 61, 62, 100, 1000, 1_000_000, 9_999_999_999L, Long.MAX_VALUE};
        for (long value : samples) {
            String code = encoder.encode(value);
            assertThat(encoder.decode(code)).isEqualTo(value);
        }
    }

    @Test
    void producesUniqueCodesForDistinctIds() {
        String a = encoder.encode(1_000_000);
        String b = encoder.encode(1_000_001);
        assertThat(a).isNotEqualTo(b);
    }

    @Test
    void rejectsNegativeValues() {
        assertThatThrownBy(() -> encoder.encode(-1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsIllegalCharactersOnDecode() {
        assertThatThrownBy(() -> encoder.decode("abc!"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

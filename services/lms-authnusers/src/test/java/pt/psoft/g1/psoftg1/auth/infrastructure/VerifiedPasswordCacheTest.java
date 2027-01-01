package pt.psoft.g1.psoftg1.auth.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.benmanes.caffeine.cache.Caffeine;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class VerifiedPasswordCacheTest {

    private static final String HASH = "$2a$10$storedhash";

    private static final String PASSWORD = "Manuelino123!";

    @Mock private PasswordEncoder delegate;

    private VerifiedPasswordCache encoder;

    @BeforeEach
    void setUp() {
        encoder =
                new VerifiedPasswordCache(
                        delegate,
                        Caffeine.newBuilder().maximumSize(100).build(),
                        new SecretKeySpec(new byte[32], "HmacSHA256"));
    }

    @Test
    void ensureEncodingIsDelegated() {
        when(delegate.encode(PASSWORD)).thenReturn(HASH);

        assertThat(encoder.encode(PASSWORD)).isEqualTo(HASH);
    }

    @Test
    void ensureFirstVerificationIsDelegated() {
        when(delegate.matches(PASSWORD, HASH)).thenReturn(true);

        assertThat(encoder.matches(PASSWORD, HASH)).isTrue();
        verify(delegate).matches(PASSWORD, HASH);
    }

    @Test
    void ensureRepeatedCorrectPasswordIsVerifiedOnce() {
        when(delegate.matches(PASSWORD, HASH)).thenReturn(true);

        encoder.matches(PASSWORD, HASH);

        assertThat(encoder.matches(PASSWORD, HASH)).isTrue();
        verify(delegate, times(1)).matches(PASSWORD, HASH);
    }

    @Test
    void ensureWrongPasswordIsAlwaysDelegated() {
        when(delegate.matches("wrong", HASH)).thenReturn(false);

        encoder.matches("wrong", HASH);

        assertThat(encoder.matches("wrong", HASH)).isFalse();
        verify(delegate, times(2)).matches("wrong", HASH);
    }

    @Test
    void ensureOtherPasswordIsNotAcceptedFromCache() {
        when(delegate.matches(PASSWORD, HASH)).thenReturn(true);
        when(delegate.matches("wrong", HASH)).thenReturn(false);

        encoder.matches(PASSWORD, HASH);

        assertThat(encoder.matches("wrong", HASH)).isFalse();
    }

    @Test
    void ensureChangedHashIsVerifiedAgain() {
        when(delegate.matches(PASSWORD, HASH)).thenReturn(true);
        when(delegate.matches(PASSWORD, "$2a$10$newhash")).thenReturn(false);

        encoder.matches(PASSWORD, HASH);

        assertThat(encoder.matches(PASSWORD, "$2a$10$newhash")).isFalse();
    }

    @Test
    void ensureUpgradeDecisionIsDelegated() {
        when(delegate.upgradeEncoding(HASH)).thenReturn(true);

        assertThat(encoder.upgradeEncoding(HASH)).isTrue();
    }
}

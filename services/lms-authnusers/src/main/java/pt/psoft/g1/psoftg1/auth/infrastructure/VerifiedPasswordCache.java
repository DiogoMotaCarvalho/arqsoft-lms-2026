package pt.psoft.g1.psoftg1.auth.infrastructure;

import com.github.benmanes.caffeine.cache.Cache;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;

@RequiredArgsConstructor
public class VerifiedPasswordCache implements PasswordEncoder {

    private final PasswordEncoder delegate;

    private final Cache<String, byte[]> verified;

    private final SecretKey key;

    @Override
    public String encode(final CharSequence rawPassword) {
        return delegate.encode(rawPassword);
    }

    @Override
    public boolean matches(final CharSequence rawPassword, final String encodedPassword) {
        final byte[] digest = digest(rawPassword);
        final byte[] known = verified.getIfPresent(encodedPassword);
        boolean result = known != null && MessageDigest.isEqual(known, digest);
        if (!result) {
            result = delegate.matches(rawPassword, encodedPassword);
            remember(result, encodedPassword, digest);
        }
        return result;
    }

    @Override
    public boolean upgradeEncoding(final String encodedPassword) {
        return delegate.upgradeEncoding(encodedPassword);
    }

    private byte[] digest(final CharSequence rawPassword) {
        try {
            final Mac mac = Mac.getInstance(key.getAlgorithm());
            mac.init(key);
            return mac.doFinal(rawPassword.toString().getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private void remember(
            final boolean matched, final String encodedPassword, final byte[] digest) {
        if (matched) {
            verified.put(encodedPassword, digest);
        }
    }
}

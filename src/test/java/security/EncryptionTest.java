package security;

import static org.junit.jupiter.api.Assertions.*;

import java.security.GeneralSecurityException;
import javax.crypto.AEADBadTagException;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;
import security.Encryption;

class EncryptionTest {
    // Shared key and authentication context for encryption behavior tests.
    private final SecretKey k = Encryption.newConversationKey();
    private final Encryption enc = new Encryption(k);
    private final String aad = Encryption.messageAad(1, 2);

    @Test void roundTrip() throws Exception {
        assertEquals("hello", enc.decrypt(enc.encrypt("hello", aad), aad));
    }

    @Test void unicodeSurvives() throws Exception {
        String s = "🐦 café";
        assertEquals(s, enc.decrypt(enc.encrypt(s, aad), aad));
    }

    @Test void wrongKeyFails() throws Exception {
        String blob = enc.encrypt("x", aad);
        assertThrows(AEADBadTagException.class,
                () -> new Encryption(Encryption.newConversationKey()).decrypt(blob, aad));
    }

    @Test void wrongConversationFails() throws Exception {
        String blob = enc.encrypt("x", aad);
        assertThrows(AEADBadTagException.class, () -> enc.decrypt(blob, Encryption.messageAad(9, 2)));
    }

    @Test void wrongSenderFails() throws Exception {
        String blob = enc.encrypt("x", aad);
        assertThrows(AEADBadTagException.class, () -> enc.decrypt(blob, Encryption.messageAad(1, 9)));
    }

    @Test void tamperFails() throws Exception {
        byte[] b = java.util.Base64.getDecoder().decode(enc.encrypt("x", aad));
        b[b.length - 1] ^= 1;
        String bad = java.util.Base64.getEncoder().encodeToString(b);
        assertThrows(GeneralSecurityException.class, () -> enc.decrypt(bad, aad));
    }

    @Test void sameTextDifferentCiphertext() throws Exception {
        assertNotEquals(enc.encrypt("x", aad), enc.encrypt("x", aad));
    }

    @Test void keyWrapRoundTrip() throws Exception {
        SecretKey userKey = Encryption.deriveKey("correct horse".toCharArray(), Encryption.generateSalt());
        String wrapped = new Encryption(userKey).wrap(k, Encryption.keyAad(1, 2));
        SecretKey back = new Encryption(userKey).unwrap(wrapped, Encryption.keyAad(1, 2));
        assertArrayEquals(k.getEncoded(), back.getEncoded());
    }
}
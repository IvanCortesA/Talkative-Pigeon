package security;

import java.security.GeneralSecurityException;
import java.util.Arrays;

import javax.crypto.SecretKey;

public final class SessionKeys {
    
    // Encryption key derived from the signed-in user's password and database salt.
    private static Encryption master;

    private SessionKeys() {} 
    private static int userId = -1;
     //Call once after the password has been verified. Wipes the password array when done.

    public static void unlock(int userId, char[] password, byte[] salt) throws GeneralSecurityException {
        try {
            SecretKey key = Encryption.deriveKey(password, salt);
            master = new Encryption(key);
            SessionKeys.userId = userId;
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    public static boolean isUnlocked() {
        return master != null;
    }

    public static Encryption master() {
        if (master == null) {
            throw new IllegalStateException("Not logged in: keys are locked");
        }
        return master;
    }

    public static int userId() {
    if (master == null) {
        throw new IllegalStateException("Not logged in: keys are locked");
    }
    return userId;
}

    // Call on logout so the key doesn't stay in memory. 
    public static void lock() {
        master = null;
        userId = -1;
    }
}

package security;

import java.security.GeneralSecurityException;
import java.util.Arrays;

import database.StoreToDB;

public final class LoginService {

    private LoginService() {}

    /*
      Signs a user in. If the username does not exist yet, the account is created
      (first sign-in = registration). Returns the user_id, or -1 if sign-in failed.
      The password array is wiped before this method returns.
    */
    public static int signIn(String username, char[] password) {
        try {
            if (username == null || username.isBlank() || password.length == 0) return -1;

            StoreToDB.LoginRecord record = StoreToDB.findLogin(username);

            if (record == null) {                                    // new user: register
                int id = StoreToDB.createUser(username, PasswordHasher.hash(password), username);
                if (id < 0) return -1;
                record = StoreToDB.findLogin(username);
                if (record == null) return -1;
            } else if (!PasswordHasher.verify(password, record.passwordHash())) {
                return -1;                                           // wrong password
            }

            SessionKeys.unlock(record.userId(), password, record.salt()); // derive the encryption key
            return record.userId();

        } catch (GeneralSecurityException e) {
            System.out.println("signIn failed: " + e.getMessage());
            return -1;
        } finally {
            Arrays.fill(password, '\0');
        }
    }
}
package security;
//required imports for encryption

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

@SuppressWarnings ("unused")

public class Encryption {

    private static final int SALT_BYTES = 16; //a salt is random data mixed into the password before it becomes a key
    private static final int IV_BYTES = 12; //an IV is random data mixed into the encryption process to make the same plaintext encrypt differently each time
    private static final int TAG_BITS = 128; //the tag is a checksum that ensures the ciphertext has not been tampered with     
    private static final int KEY_BITS = 256;// the key is the secret used to encrypt and decrypt the data. AES-256, a 32-byte key.
    private static final int PBKDF2_ITERATIONS = 600_000; //the number of times the password is hashed(scrambled) to make it harder to brute-force. 
    private static final SecureRandom RANDOM = new SecureRandom();//Java's cryptographic random generator. More secure than java.util.Random.

    private final SecretKey key; //the secret key used for encryption and decryption

    public Encryption(SecretKey key) { // constructor that takes a SecretKey as an argument
        this.key = key;
    }

    /*

    class methods
    
    */
    public static byte[] generateSalt() { // method to generate a random salt
        byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);
        return salt;
    }

    // we will use the password and salt to generate a key using PBKDF2 with HMAC-SHA256 as the underlying hash function. 
    // The generated key will be used for AES encryption and decryption.
    public static SecretKey deriveKey(char[] password, byte[] salt) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(password, salt, PBKDF2_ITERATIONS, KEY_BITS); 
        //javax.crypto.spec.PBEKeySpec is a class that represents a password-based encryption key specification. 
        //It takes the password, salt, number of iterations, and desired key length as parameters.
        try {
            SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256"); //asks Java for the PBKDF2 algorithm, using SHA-256 internally
            byte[] keyBytes = factory.generateSecret(spec).getEncoded();
            return new SecretKeySpec(keyBytes, "AES");
        } finally {
            spec.clearPassword();
        }
    }

    // Random conversation key.
    public static SecretKey newConversationKey()
    {
        byte[] k = new byte[KEY_BITS / 8];
        RANDOM.nextBytes(k);
        return new SecretKeySpec(k, "AES");
    }

    // AAD binds a message to its conversation and the sender.
    public static String messageAad(long conversationId, long senderId)
    {
        return "msg|" + conversationId + "|" + senderId;
    }

    // AAD for wrapped keys: binds a wrapped key to one conversation and one user.
    public static String keyAad(long conversationId, long userId)
    {
        return "key|" + conversationId + "|" + userId;
    }


    /*
    encrypt method:
    1. create a random 12-byte IV.
    2. create a cipher from "AES/GCM/NoPadding": 
       algorithm, mode, padding. GCM turns AES into a stream-style cipher(no padding is needed).
    3. convert the string of the message into bytes first (The cyphertext)
       UTF-8 explicitly so emoji and accents survive on any computer.
    4. package the IV and cipher text in a ByteBuffer to allow us to store it in the database


    */
    public String encrypt(String plaintext, String conversationId) throws GeneralSecurityException {
        byte[] iv = new byte[IV_BYTES];
        RANDOM.nextBytes(iv);

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
        cipher.updateAAD(conversationId.getBytes(StandardCharsets.UTF_8));
        //"additional authenticated data."
        // This binds the message to its conversation

        byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

        ByteBuffer out = ByteBuffer.allocate(iv.length + ciphertext.length);
        out.put(iv).put(ciphertext);
        return Base64.getEncoder().encodeToString(out.array());
    }

    public String decrypt(String encoded, String aad) throws GeneralSecurityException 
    //the decrypt method takes the encoded ciphertext and the additional authenticated data (AAD) as input, and returns the decrypted plaintext. 
    // It first decodes the Base64-encoded string into a byte array, then extracts the IV and ciphertext from the byte array. 
    // It initializes a cipher in decryption mode with the same key and IV, and updates it with the AAD. 
    // Finally, it decrypts the ciphertext and returns the resulting plaintext as a string.
    {
        byte[] all = Base64.getDecoder().decode(encoded);
        if (all.length < IV_BYTES + TAG_BITS / 8) //check that the ciphertext is long enough to contain the IV and tag
        {
            throw new GeneralSecurityException("Ciphertext too short");
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, all, 0, IV_BYTES)); //initialize the cipher in decryption mode with the same key and IV
        cipher.updateAAD(aad.getBytes(StandardCharsets.UTF_8));
        byte[] pt = cipher.doFinal(all, IV_BYTES, all.length - IV_BYTES); //decrypt the ciphertext and return the resulting plaintext as a string
        return new String(pt, StandardCharsets.UTF_8); //convert the decrypted byte array back to a string using UTF-8 encoding
    }

    // Encrypt a conversation key under the key.
    public String wrap(SecretKey conversationKey, String aad) throws GeneralSecurityException {
        return encrypt(Base64.getEncoder().encodeToString(conversationKey.getEncoded()), aad);
    }

    public SecretKey unwrap(String wrapped, String aad) throws GeneralSecurityException {
        byte[] raw = Base64.getDecoder().decode(decrypt(wrapped, aad));
        return new SecretKeySpec(raw, "AES");
    }
}
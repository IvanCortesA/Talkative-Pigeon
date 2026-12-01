/*

    Author: Ivan Cortes
    Date: 11/14/2026
    Store: the retrieval and update functions for the Talkative Pigeon database.
    Database.java creates the tables; this class reads from them and writes to them.

    Every method opens its own connection with Database.connect() and closes it when it is done. 
    Values are passed with "?" placeholders 
    DROP TABLE Users  is stored as plain text and can never run as SQL.

    Methods return -1 (or an empty list) when something goes wrong, after printing the error.
*/

package database;

import java.security.GeneralSecurityException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import javax.crypto.SecretKey;

import security.Encryption;
import security.SessionKeys;

public class StoreToDB {

    /** One row of the conversation list: the name and the most recent message under it. */
    public record ConversationRow(int id, String name, String lastMessage) { }

    /** One message in a conversation. */
    public record MessageRow(int id, int senderId, String text, String sentAt) { }

    /** What login needs to know about a user. */
    public record LoginRecord(int userId, String passwordHash, byte[] salt) { }

    

    // ---------- SQL ----------

    private static final String SQL_INSERT_USER = """
        INSERT INTO Users(username, password_hash, display_name, kdf_salt) VALUES (?, ?, ?, ?)""";

    private static final String SQL_FIND_SALT = """
        SELECT kdf_salt FROM Users WHERE username = ?""";

    private static final String SQL_FIND_LOGIN = """
        SELECT user_id, password_hash, kdf_salt FROM Users WHERE username = ?""";

    private static final String SQL_FIND_USER = """
        SELECT user_id FROM Users WHERE username = ?""";

    private static final String SQL_INSERT_CONVERSATION = """
        INSERT INTO Conversations(conversation_name, conversation_type, wrapped_key) VALUES (?, ?, '')""";

    private static final String SQL_SET_WRAPPED_KEY = """
        UPDATE Conversations SET wrapped_key = ? WHERE conversation_id = ?""";

    private static final String SQL_FIND_WRAPPED_KEY = """
        SELECT wrapped_key FROM Conversations WHERE conversation_id = ?""";

    private static final String SQL_INSERT_MEMBER = """
        INSERT INTO ConversationMembers(conversation_id, user_id) VALUES (?, ?)""";

    private static final String SQL_INSERT_MESSAGE = """
        INSERT INTO Messages(conversation_id, sender_id, message_content) VALUES (?, ?, ?)""";

    // the conversation list for one user, with the newest message of each conversation
    private static final String SQL_CONVERSATIONS_FOR_USER = """
        SELECT c.conversation_id,
               c.conversation_name,
               (SELECT m.message_content FROM Messages m
                 WHERE m.conversation_id = c.conversation_id
                 ORDER BY m.sent_at DESC, m.message_id DESC LIMIT 1) AS last_message,
               (SELECT m.sender_id FROM Messages m
                 WHERE m.conversation_id = c.conversation_id
                 ORDER BY m.sent_at DESC, m.message_id DESC LIMIT 1) AS last_sender,
               c.wrapped_key
          FROM Conversations c
          JOIN ConversationMembers cm ON cm.conversation_id = c.conversation_id
         WHERE cm.user_id = ?
         ORDER BY c.conversation_id""";

    private static final String SQL_MESSAGES_IN_CONVERSATION = """
            SELECT message_id, sender_id, message_content, sent_at
              FROM Messages
             WHERE conversation_id = ?
             ORDER BY sent_at, message_id""";

    // ---------- Users ----------

 
    // Returns the login data for a username, or null if there is no such user.
    public static LoginRecord findLogin(String username) {
        try (Connection c = Database.connect()) {
            if (c == null) return null;
            try (PreparedStatement ps = c.prepareStatement(SQL_FIND_LOGIN)) {
                ps.setString(1, username);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return null;
                    return new LoginRecord(rs.getInt(1), rs.getString(2),
                            Base64.getDecoder().decode(rs.getString(3)));
                }
            }
        } catch (SQLException e) {
            System.out.println("findLogin failed: " + e.getMessage());
            return null;
        }
    }
       // Adds a user and returns the new user_id, or -1 if it failed (for example, the username is taken). 
    public static int createUser(String username, String passwordHash, String displayName) {
        String saltB64 = Base64.getEncoder().encodeToString(Encryption.generateSalt());
        try (Connection c = Database.connect()) {
            if (c == null) return -1;
            try (PreparedStatement ps = c.prepareStatement(SQL_INSERT_USER, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, username);
                ps.setString(2, passwordHash);
                ps.setString(3, displayName);
                ps.setString(4, saltB64);
                ps.executeUpdate();
                return firstKey(ps);
            }
        } catch (SQLException e) {
            System.out.println("createUser failed: " + e.getMessage());
            return -1;
        }
    }

    // Returns the user_id for a username, or -1 if there is no such user. 
    public static int findUserId(String username) {
        try (Connection c = Database.connect()) {
            if (c == null) return -1;
            try (PreparedStatement ps = c.prepareStatement(SQL_FIND_USER)) {
                ps.setString(1, username);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getInt(1) : -1;
                }
            }
        } catch (SQLException e) {
            System.out.println("findUserId failed: " + e.getMessage());
            return -1;
        }
    }
    // Returns the user's KDF salt as bytes, or null if the user doesn't exist.
        public static byte[] getSalt(String username) {
            try (Connection c = Database.connect()) {
                if (c == null) return null;
                try (PreparedStatement ps = c.prepareStatement(SQL_FIND_SALT)) {
                    ps.setString(1, username);
                    try (ResultSet rs = ps.executeQuery()) {
                        return rs.next() ? Base64.getDecoder().decode(rs.getString(1)) : null;
                    }
                }
            } catch (SQLException e) {
                System.out.println("getSalt failed: " + e.getMessage());
                return null;
            }
        }
    // ---------- Conversations ----------


    /*
    Creates a conversation and adds the given users as members. The FIRST member must be the
    signed-in user: they own the conversation key. Returns the new conversation_id, or -1.
    */
    public static int createConversation(String name, String type, int... memberIds) {
        if (memberIds.length == 0) return -1;
        try (Connection c = Database.connect()) {
            if (c == null) return -1;
            c.setAutoCommit(false);
            try {
                int conversationId;
                try (PreparedStatement ps = c.prepareStatement(SQL_INSERT_CONVERSATION, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, name);
                    ps.setString(2, type);
                    ps.executeUpdate();
                    conversationId = firstKey(ps);
                }

                // a fresh random key for this conversation, locked with the user's master key
                String wrapped = SessionKeys.master().wrap(Encryption.newConversationKey(),
                        Encryption.keyAad(conversationId, memberIds[0]));
                try (PreparedStatement ps = c.prepareStatement(SQL_SET_WRAPPED_KEY)) {
                    ps.setString(1, wrapped);
                    ps.setInt(2, conversationId);
                    ps.executeUpdate();
                }

                try (PreparedStatement ps = c.prepareStatement(SQL_INSERT_MEMBER)) {
                    for (int userId : memberIds) {
                        ps.setInt(1, conversationId);
                        ps.setInt(2, userId);
                        ps.executeUpdate();
                    }
                }
                c.commit();
                return conversationId;
            } catch (SQLException | GeneralSecurityException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException | GeneralSecurityException e) {
            System.out.println("createConversation failed: " + e.getMessage());
            return -1;
        }
    }

    // Retrieves the conversation list for one user, oldest conversation first. 
    public static List<ConversationRow> getConversations(int userId) {
        List<ConversationRow> rows = new ArrayList<>();
        try (Connection c = Database.connect()) {
            if (c == null) return rows;
            try (PreparedStatement ps = c.prepareStatement(SQL_CONVERSATIONS_FOR_USER)) {
                ps.setInt(1, userId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        int id = rs.getInt(1);
                        String last = rs.getString(3);
                        if (last != null) {
                            Encryption cipher = conversationCipher(rs.getString(5), id);
                            last = decryptOrPlaceholder(cipher, last, id, rs.getInt(4));
                        }
                        rows.add(new ConversationRow(id, rs.getString(2), last));
                    }
                }
            }
        } catch (SQLException | GeneralSecurityException e) {
            System.out.println("getConversations failed: " + e.getMessage());
        }
        return rows;
    }

    // ---------- Messages ----------

    // Saves a message and returns its message_id, or -1 if it failed. 
    public static int addMessage(int conversationId, int senderId, String text) {
        try (Connection c = Database.connect()) {
            if (c == null) return -1;
            String wrapped = wrappedKeyOf(c, conversationId);
            if (wrapped == null) return -1;

            String stored = conversationCipher(wrapped, conversationId)
                    .encrypt(text, Encryption.messageAad(conversationId, senderId));

            try (PreparedStatement ps = c.prepareStatement(SQL_INSERT_MESSAGE, Statement.RETURN_GENERATED_KEYS)) {
                ps.setInt(1, conversationId);
                ps.setInt(2, senderId);
                ps.setString(3, stored);               // ciphertext only
                ps.executeUpdate();
                return firstKey(ps);
            }
        } catch (SQLException | GeneralSecurityException e) {
            System.out.println("addMessage failed: " + e.getMessage());
            return -1;
        }
    }

    // Retrieves every message of a conversation, oldest first.
    public static List<MessageRow> getMessages(int conversationId) {
        List<MessageRow> rows = new ArrayList<>();
        try (Connection c = Database.connect()) {
            if (c == null) return rows;
            String wrapped = wrappedKeyOf(c, conversationId);
            if (wrapped == null) return rows;
            Encryption cipher = conversationCipher(wrapped, conversationId);

            try (PreparedStatement ps = c.prepareStatement(SQL_MESSAGES_IN_CONVERSATION)) {
                ps.setInt(1, conversationId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        int senderId = rs.getInt(2);
                        String text = decryptOrPlaceholder(cipher, rs.getString(3), conversationId, senderId);
                        rows.add(new MessageRow(rs.getInt(1), senderId, text, rs.getString(4)));
                    }
                }
            }
        } catch (SQLException | GeneralSecurityException e) {
            System.out.println("getMessages failed: " + e.getMessage());
        }
        return rows;
    }

    // ---------- Helper ----------

    // Reads the id that SQLite generated for the row that was just inserted. 
    private static int firstKey(PreparedStatement ps) throws SQLException {
        try (ResultSet keys = ps.getGeneratedKeys()) {
            return keys.next() ? keys.getInt(1) : -1;
        }
    }





    // Reads a conversation's wrapped key, or null if the conversation does not exist.
    private static String wrappedKeyOf(Connection c, int conversationId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SQL_FIND_WRAPPED_KEY)) {
            ps.setInt(1, conversationId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    // Unwraps a conversation key with the signed-in user's master key.
    private static Encryption conversationCipher(String wrappedKey, int conversationId) throws GeneralSecurityException {
        SecretKey key = SessionKeys.master().unwrap(wrappedKey,
                Encryption.keyAad(conversationId, SessionKeys.userId()));
        return new Encryption(key);
    }

    // Decrypts one stored message; a broken or tampered row shows a placeholder instead of crashing the screen.
    private static String decryptOrPlaceholder(Encryption cipher, String stored, int conversationId, int senderId) {
        if (stored == null) return null;
        try {
            return cipher.decrypt(stored, Encryption.messageAad(conversationId, senderId));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return "[message could not be decrypted]";
        }
    }

}
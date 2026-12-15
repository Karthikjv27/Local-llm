package com.localllm.locie.auth;

import java.io.BufferedReader;
import java.io.Console;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Offline recovery for a forgotten password: {@code java -jar locie.jar --reset-password}.
 *
 * <p>Runs without Spring and without a session. For a single local account there is no email to
 * prove ownership, so the proof is access to this machine and its database. The new password is
 * read from the terminal (or {@code LOCIE_NEW_PASSWORD}), hashed, and written with one UPDATE.
 */
public final class PasswordResetCli {

    public static final String FLAG = "--reset-password";
    static final String PASSWORD_ENV = "LOCIE_NEW_PASSWORD";
    private static final String LOCAL_PROPERTIES = "application-local.properties";
    private static final String DEFAULT_URL = "jdbc:postgresql://localhost:5432/locie";

    private record Account(UUID id, String username) {
    }

    private PasswordResetCli() {
    }

    public static boolean requested(String[] args) {
        for (String arg : args) {
            if (FLAG.equals(arg)) {
                return true;
            }
        }
        return false;
    }

    public static int run(String[] args) {
        Properties props = loadProperties();
        String url = setting(props, "spring.datasource.url", "DB_URL", DEFAULT_URL);
        String user = setting(props, "spring.datasource.username", "DB_USER", "");
        String password = setting(props, "spring.datasource.password", "DB_PASSWORD", "");
        try {
            // Load the driver by name: inside the executable jar the JDBC service file is nested.
            Class.forName("org.postgresql.Driver");
            try (Connection connection = DriverManager.getConnection(url, user, password)) {
                return reset(connection, System.getenv(PASSWORD_ENV), System.console(), System.in, System.out);
            }
        } catch (ClassNotFoundException | SQLException ex) {
            System.err.println("Could not reach the Locie database: " + ex.getMessage());
            return 1;
        }
    }

    static int reset(Connection connection, String presetPassword, Console console,
                     InputStream in, PrintStream out) throws SQLException {
        List<Account> accounts = accounts(connection);
        if (accounts.isEmpty()) {
            out.println("No account exists yet. Start Locie and create it on the first-run screen.");
            return 0;
        }
        if (accounts.size() > 1) {
            out.println("More than one account exists. The reset tool only handles a single local account.");
            return 1;
        }
        Account account = accounts.getFirst();

        String newPassword;
        try {
            newPassword = readNewPassword(presetPassword, console, in, out);
        } catch (IOException ex) {
            out.println("Could not read the new password.");
            return 1;
        }
        if (newPassword == null) {
            out.println("Password not changed.");
            return 1;
        }
        try {
            AuthService.validatePassword(newPassword);
        } catch (IllegalArgumentException ex) {
            out.println(ex.getMessage());
            return 1;
        }

        PasswordEncoder encoder = new BCryptPasswordEncoder();
        try (PreparedStatement update = connection.prepareStatement("UPDATE users SET password_hash = ? WHERE id = ?")) {
            update.setString(1, encoder.encode(newPassword));
            update.setObject(2, account.id());
            update.executeUpdate();
        }
        out.println("Password reset for account \"" + account.username() + "\". Sign in with the new password.");
        return 0;
    }

    /**
     * Reads the new password twice. {@code LOCIE_NEW_PASSWORD} wins when set (automation); a real
     * terminal hides the typing; anything else reads two lines from standard input.
     */
    static String readNewPassword(String presetPassword, Console console, InputStream in, PrintStream out)
            throws IOException {
        if (presetPassword != null && !presetPassword.isBlank()) {
            return presetPassword;
        }
        if (console != null && console.isTerminal()) {
            while (true) {
                char[] first = console.readPassword("New password (8 to 128 characters): ");
                if (first == null || first.length == 0) {
                    return null;
                }
                char[] second = console.readPassword("Repeat the new password: ");
                boolean same = second != null && Arrays.equals(first, second);
                String value = same ? new String(first) : null;
                Arrays.fill(first, '\0');
                if (second != null) {
                    Arrays.fill(second, '\0');
                }
                if (same) {
                    return value;
                }
                console.printf("The two passwords do not match. Try again.%n");
            }
        }
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        out.print("New password (8 to 128 characters): ");
        out.flush();
        String first = reader.readLine();
        if (first == null || first.isEmpty()) {
            return null;
        }
        out.print("Repeat the new password: ");
        out.flush();
        String second = reader.readLine();
        if (second == null || !first.equals(second)) {
            out.println("The two passwords do not match.");
            return null;
        }
        return first;
    }

    private static List<Account> accounts(Connection connection) throws SQLException {
        List<Account> accounts = new ArrayList<>();
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT id, username FROM users ORDER BY created_at");
             ResultSet rows = query.executeQuery()) {
            while (rows.next()) {
                accounts.add(new Account(rows.getObject("id", UUID.class), rows.getString("username")));
            }
        }
        return accounts;
    }

    private static Properties loadProperties() {
        Properties props = new Properties();
        try (InputStream stream = PasswordResetCli.class.getClassLoader().getResourceAsStream(LOCAL_PROPERTIES)) {
            if (stream != null) {
                props.load(stream);
            }
        } catch (IOException ignored) {
            // No local file: environment variables and defaults still work.
        }
        return props;
    }

    private static String setting(Properties props, String key, String env, String fallback) {
        String fromEnv = System.getenv(env);
        if (fromEnv != null && !fromEnv.isBlank()) {
            return fromEnv;
        }
        String value = props.getProperty(key);
        return value == null || value.isBlank() ? fallback : value;
    }
}

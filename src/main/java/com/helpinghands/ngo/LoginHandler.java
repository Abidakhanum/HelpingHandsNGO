package com.helpinghands.ngo;

import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class LoginHandler {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long SESSION_MILLIS = 30L * 60L * 1000L;
    private static final Map<String, Session> SESSIONS = new ConcurrentHashMap<>();
    private LoginHandler() {}

    public static void handle(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            Web.text(exchange, 405, "Invalid request method.");
            return;
        }
        Map<String, String> form;
        try { form = Web.readForm(exchange); }
        catch (IllegalArgumentException ex) { Web.text(exchange, 413, ex.getMessage()); return; }

        String email = Web.value(form, "email").toLowerCase();
        String password = form.getOrDefault("password", "");
        if (email.isEmpty() || password.isEmpty() || email.length() > 100 || password.length() > 128) {
            Web.text(exchange, 400, "Enter a valid email and password.");
            return;
        }

        String sql = "SELECT user_id, full_name, password, role FROM users WHERE email = ?";
        try (Connection con = DBConnection.getConnection()) {
            if (con == null) { Web.text(exchange, 500, "Database connection failed."); return; }
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setString(1, email);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next() || !PasswordUtil.verifyPassword(password, rs.getString("password"))) {
                        Web.text(exchange, 401, "Invalid email or password.");
                        return;
                    }
                    int userId = rs.getInt("user_id");
                    String name = rs.getString("full_name");
                    String role = rs.getString("role");
                    byte[] tokenBytes = new byte[32];
                    RANDOM.nextBytes(tokenBytes);
                    String token = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
                    byte[] csrfBytes = new byte[24];
                    RANDOM.nextBytes(csrfBytes);
                    String csrf = Base64.getUrlEncoder().withoutPadding().encodeToString(csrfBytes);
                    SESSIONS.put(token, new Session(userId, name, role, csrf,
                        System.currentTimeMillis() + SESSION_MILLIS));
                    exchange.getResponseHeaders().add("Set-Cookie",
                        "HHSESSION=" + token + "; Path=/; HttpOnly; SameSite=Lax; Max-Age=1800");
                    Web.redirect(exchange, "/dashboard");
                }
            }
        } catch (SQLException | GeneralSecurityException ex) {
            ex.printStackTrace();
            Web.text(exchange, 500, "Unable to process login. Check the database connection.");
        }
    }

    public static void logout(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            Web.text(exchange, 405, "Logout must use POST.");
            return;
        }
        Session session = getSession(exchange);
        Map<String, String> form;
        try { form = Web.readForm(exchange); }
        catch (IllegalArgumentException ex) { Web.text(exchange, 400, "Invalid request."); return; }
        if (session != null && !validCsrf(session, form.get("csrf"))) {
            Web.text(exchange, 403, "Security check failed. Refresh and try again.");
            return;
        }
        String token = cookieToken(exchange);
        if (token != null) SESSIONS.remove(token);
        exchange.getResponseHeaders().add("Set-Cookie",
            "HHSESSION=; Path=/; HttpOnly; SameSite=Lax; Max-Age=0");
        Web.redirect(exchange, "/");
    }

    public static Session getSession(HttpExchange exchange) {
        String token = cookieToken(exchange);
        if (token == null) return null;
        Session session = SESSIONS.get(token);
        if (session != null && System.currentTimeMillis() > session.expiresAt) {
            SESSIONS.remove(token);
            return null;
        }
        return session;
    }

    public static boolean validCsrf(Session session, String supplied) {
        if (session == null || supplied == null) return false;
        return java.security.MessageDigest.isEqual(
            session.csrfToken.getBytes(java.nio.charset.StandardCharsets.UTF_8),
            supplied.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static String cookieToken(HttpExchange exchange) {
        String cookie = exchange.getRequestHeaders().getFirst("Cookie");
        if (cookie == null) return null;
        for (String part : cookie.split(";")) {
            String trimmed = part.trim();
            if (trimmed.startsWith("HHSESSION=")) return trimmed.substring("HHSESSION=".length());
        }
        return null;
    }

    public static final class Session {
        public final int userId;
        public final String name;
        public final String role;
        public final String csrfToken;
        private final long expiresAt;
        Session(int userId, String name, String role, String csrfToken, long expiresAt) {
            this.userId = userId; this.name = name; this.role = role;
            this.csrfToken = csrfToken; this.expiresAt = expiresAt;
        }
    }
}

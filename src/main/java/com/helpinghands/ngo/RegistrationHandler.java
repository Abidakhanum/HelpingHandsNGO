package com.helpinghands.ngo;

import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Map;

public final class RegistrationHandler {
    private RegistrationHandler() {}

    public static void handle(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            Web.text(exchange, 405, "Invalid request method.");
            return;
        }
        Map<String, String> form;
        try { form = Web.readForm(exchange); }
        catch (IllegalArgumentException ex) { Web.text(exchange, 413, ex.getMessage()); return; }

        String name = Web.value(form, "full_name");
        String email = Web.value(form, "email").toLowerCase();
        String phone = Web.value(form, "phone");
        String password = form.getOrDefault("password", "");
        String confirm = form.getOrDefault("confirm_password", "");

        if (name.isEmpty() || email.isEmpty() || password.isEmpty()) {
            Web.text(exchange, 400, "Please fill all required fields."); return;
        }
        if (name.length() > 100 || email.length() > 100 || phone.length() > 15) {
            Web.text(exchange, 400, "One or more fields are too long."); return;
        }
        if (!email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            Web.text(exchange, 400, "Enter a valid email address."); return;
        }
        if (password.length() < 8 || password.length() > 128) {
            Web.text(exchange, 400, "Password must be between 8 and 128 characters."); return;
        }
        if (!password.equals(confirm)) {
            Web.text(exchange, 400, "Passwords do not match."); return;
        }

        try {
            String hash = PasswordUtil.hashPassword(password);
            String sql = "INSERT INTO users (full_name, email, password, phone) VALUES (?, ?, ?, ?)";
            try (Connection con = DBConnection.getConnection()) {
                if (con == null) { Web.text(exchange, 500, "Database connection failed."); return; }
                try (PreparedStatement ps = con.prepareStatement(sql)) {
                    ps.setString(1, name);
                    ps.setString(2, email);
                    ps.setString(3, hash);
                    if (phone.isEmpty()) ps.setNull(4, java.sql.Types.VARCHAR);
                    else ps.setString(4, phone);
                    ps.executeUpdate();
                }
            }
            Web.text(exchange, 201, "Registration successful! You can now log in.");
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1062) Web.text(exchange, 409, "This email is already registered.");
            else { ex.printStackTrace(); Web.text(exchange, 500, "Unable to save registration."); }
        } catch (GeneralSecurityException ex) {
            ex.printStackTrace(); Web.text(exchange, 500, "Password security error.");
        }
    }
}

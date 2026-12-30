package com.helpinghands.ngo;

import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;

public final class DonationHandler {
    private DonationHandler() {}

    public static void handle(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            Web.text(exchange, 405, "Donation submission must use POST."); return;
        }
        LoginHandler.Session session = LoginHandler.getSession(exchange);
        if (session == null) { Web.redirect(exchange, "/#login"); return; }
        Map<String, String> form;
        try { form = Web.readForm(exchange); }
        catch (IllegalArgumentException ex) { Web.text(exchange, 413, ex.getMessage()); return; }
        if (!LoginHandler.validCsrf(session, form.get("csrf"))) {
            Web.text(exchange, 403, "Security check failed. Refresh your dashboard and try again."); return;
        }
        int campaignId;
        BigDecimal amount;
        try {
            campaignId = Integer.parseInt(Web.value(form, "campaign_id"));
            amount = new BigDecimal(Web.value(form, "amount"));
        } catch (NumberFormatException ex) {
            Web.text(exchange, 400, "Choose a campaign and enter a valid amount."); return;
        }
        String method = Web.value(form, "payment_method");
        if (campaignId <= 0 || amount.compareTo(BigDecimal.ZERO) <= 0
                || amount.compareTo(new BigDecimal("10000000")) > 0
                || amount.scale() > 2) {
            Web.text(exchange, 400, "Enter a valid campaign and amount."); return;
        }
        if (!(method.equals("Cash") || method.equals("Bank transfer") || method.equals("Other - contact NGO"))) {
            Web.text(exchange, 400, "Choose a valid payment method."); return;
        }
        String check = "SELECT campaign_id FROM campaigns WHERE campaign_id=? AND status='ACTIVE'";
        String insert = "INSERT INTO donations (user_id, campaign_id, amount, payment_method, status) VALUES (?, ?, ?, ?, 'PENDING')";
        try (Connection con = DBConnection.getConnection()) {
            if (con == null) { Web.text(exchange, 500, "Database connection failed."); return; }
            try (PreparedStatement ps = con.prepareStatement(check)) {
                ps.setInt(1, campaignId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) { Web.text(exchange, 400, "That campaign is not currently active."); return; }
                }
            }
            try (PreparedStatement ps = con.prepareStatement(insert)) {
                ps.setInt(1, session.userId);
                ps.setInt(2, campaignId);
                ps.setBigDecimal(3, amount);
                ps.setString(4, method);
                ps.executeUpdate();
            }
            Web.text(exchange, 201, "Your donation pledge has been recorded as PENDING. An administrator must verify the contribution before it is marked SUCCESS.");
        } catch (SQLException ex) {
            ex.printStackTrace(); Web.text(exchange, 500, "Unable to record the donation pledge.");
        }
    }
}

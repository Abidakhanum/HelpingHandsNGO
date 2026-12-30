package com.helpinghands.ngo;

import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Locale;

public final class DashboardHandler {
    private DashboardHandler() {}

    public static void handle(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            Web.text(exchange, 405, "Method not allowed."); return;
        }
        LoginHandler.Session session = LoginHandler.getSession(exchange);
        if (session == null) { Web.redirect(exchange, "/#login"); return; }
        if ("ADMIN".equals(session.role)) { Web.redirect(exchange, "/admin"); return; }

        StringBuilder campaigns = new StringBuilder();
        StringBuilder history = new StringBuilder();
        try (Connection con = DBConnection.getConnection()) {
            String campaignSql = "SELECT campaign_id, campaign_name, description, target_amount, collected_amount "
                + "FROM campaigns WHERE status='ACTIVE' ORDER BY campaign_id DESC";
            try (PreparedStatement ps = con.prepareStatement(campaignSql); ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    BigDecimal target = rs.getBigDecimal("target_amount");
                    BigDecimal collected = rs.getBigDecimal("collected_amount");
                    campaigns.append("<option value='").append(rs.getInt("campaign_id")).append("'>")
                        .append(Web.escape(rs.getString("campaign_name"))).append(" — collected ₹")
                        .append(collected == null ? "0.00" : collected.toPlainString())
                        .append(target == null ? "" : " / target ₹" + target.toPlainString())
                        .append("</option>");
                }
            }
            String historySql = "SELECT d.donation_id, d.amount, d.donation_date, d.payment_method, d.status, c.campaign_name "
                + "FROM donations d LEFT JOIN campaigns c ON d.campaign_id=c.campaign_id "
                + "WHERE d.user_id=? ORDER BY d.donation_id DESC";
            try (PreparedStatement ps = con.prepareStatement(historySql)) {
                ps.setInt(1, session.userId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        history.append("<tr><td>").append(rs.getInt("donation_id"))
                            .append("</td><td>").append(Web.escape(rs.getString("campaign_name") == null ? "General" : rs.getString("campaign_name")))
                            .append("</td><td>₹").append(rs.getBigDecimal("amount").toPlainString())
                            .append("</td><td>").append(Web.escape(rs.getString("payment_method")))
                            .append("</td><td><span class='status'>").append(Web.escape(rs.getString("status")))
                            .append("</span></td><td>").append(Web.escape(String.valueOf(rs.getTimestamp("donation_date"))))
                            .append("</td></tr>");
                    }
                }
            }
        } catch (SQLException ex) {
            ex.printStackTrace(); Web.text(exchange, 500, "Unable to load donor dashboard."); return;
        }

        if (campaigns.length() == 0) campaigns.append("<option value=''>No active campaigns yet</option>");
        if (history.length() == 0) history.append("<tr><td colspan='6'>You have not made any donations yet.</td></tr>");

        String body = "<main class='container'><section class='page-heading'><p class='eyebrow'>DONOR AREA</p><h1>Welcome, "
            + Web.escape(session.name) + "</h1><p>Thank you for being part of Helping Hands Foundation.</p></section>"
            + "<section class='panel'><h2>Make a donation pledge</h2><p>Choose an active campaign and enter the amount you intend to contribute. This form records a pledge; it does not process an online payment.</p>"
            + "<form action='/donations/create' method='POST' class='form-grid'>" + Web.csrfField(session)
            + "<label>Campaign<select name='campaign_id' required>" + campaigns + "</select></label>"
            + "<label>Amount (₹)<input type='number' name='amount' min='1' max='10000000' step='0.01' required></label>"
            + "<label>Payment method<select name='payment_method' required><option value='Cash'>Cash</option><option value='Bank transfer'>Bank transfer</option><option value='Other - contact NGO'>Other - contact NGO</option></select></label>"
            + "<button class='button' type='submit'>Submit donation pledge</button></form><p class='muted'>Your pledge remains PENDING until an administrator verifies receipt.</p></section>"
            + "<section class='panel'><h2>Your donation history</h2><div class='table-wrap'><table><thead><tr><th>ID</th><th>Campaign</th><th>Amount</th><th>Method</th><th>Status</th><th>Date</th></tr></thead><tbody>"
            + history + "</tbody></table></div></section><div class='actions'><a class='button secondary' href='/campaigns'>Browse campaigns</a>"
            + "<form action='/logout' method='POST'>" + Web.csrfField(session) + "<button class='button danger' type='submit'>Logout</button></form></div></main>";
        Web.html(exchange, 200, Web.page("Donor Dashboard", body));
    }
}

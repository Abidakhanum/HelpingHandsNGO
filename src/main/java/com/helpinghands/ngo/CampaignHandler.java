package com.helpinghands.ngo;

import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

public final class CampaignHandler {
    private CampaignHandler() {}

    public static void handle(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            Web.text(exchange, 405, "Method not allowed."); return;
        }
        StringBuilder cards = new StringBuilder();
        String sql = "SELECT campaign_id, campaign_name, description, target_amount, collected_amount, end_date "
            + "FROM campaigns WHERE status='ACTIVE' ORDER BY campaign_id DESC";
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                BigDecimal target = rs.getBigDecimal("target_amount");
                BigDecimal collected = rs.getBigDecimal("collected_amount");
                cards.append("<article class='card'><p class='eyebrow'>ACTIVE CAMPAIGN</p><h2>")
                    .append(Web.escape(rs.getString("campaign_name"))).append("</h2><p>")
                    .append(Web.escape(rs.getString("description"))).append("</p><p><strong>Collected:</strong> ₹")
                    .append(collected == null ? "0.00" : collected.toPlainString())
                    .append(target == null ? "" : " <span class='muted'>of ₹" + target.toPlainString() + " target</span>")
                    .append("</p><p class='muted'>End date: ")
                    .append(Web.escape(String.valueOf(rs.getDate("end_date") == null ? "Not specified" : rs.getDate("end_date"))))
                    .append("</p><a class='button' href='/#login'>Login to donate</a></article>");
            }
        } catch (SQLException ex) {
            ex.printStackTrace(); Web.text(exchange, 500, "Unable to load campaigns."); return;
        }
        if (cards.length() == 0) cards.append("<div class='panel'><p>No active campaigns are available right now. Please check again later.</p></div>");
        String body = "<main class='container'><section class='page-heading'><p class='eyebrow'>MAKE A DIFFERENCE</p><h1>Our active campaigns</h1><p>Explore the causes currently supported by our foundation.</p></section><section class='card-grid'>"
            + cards + "</section><p><a class='button secondary' href='/'>Back to home</a></p></main>";
        Web.html(exchange, 200, Web.page("Campaigns", body));
    }
}

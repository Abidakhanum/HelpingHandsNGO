package com.helpinghands.ngo;

import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

public final class AdminHandler {
    private AdminHandler() {}

    public static void handle(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            Web.text(exchange, 405, "Admin dashboard uses GET."); return;
        }
        LoginHandler.Session session = LoginHandler.getSession(exchange);
        if (session == null) { Web.redirect(exchange, "/#login"); return; }
        if (!"ADMIN".equals(session.role)) { Web.text(exchange, 403, "Administrator access is required."); return; }

        StringBuilder campaigns = new StringBuilder();
        StringBuilder donations = new StringBuilder();
        StringBuilder resources = new StringBuilder();
        StringBuilder beneficiaries = new StringBuilder();
        StringBuilder resourceOptions = new StringBuilder();
        StringBuilder beneficiaryOptions = new StringBuilder();
        StringBuilder distributions = new StringBuilder();
        StringBuilder users = new StringBuilder();
        long donorCount = 0, campaignCount = 0, pendingCount = 0, resourceCount = 0;
        BigDecimal receivedTotal = BigDecimal.ZERO;

        try (Connection con = DBConnection.getConnection()) {
            donorCount = count(con, "SELECT COUNT(*) FROM users WHERE role='DONOR'");
            campaignCount = count(con, "SELECT COUNT(*) FROM campaigns");
            pendingCount = count(con, "SELECT COUNT(*) FROM donations WHERE status='PENDING'");
            resourceCount = count(con, "SELECT COUNT(*) FROM resources");
            try (PreparedStatement ps = con.prepareStatement("SELECT COALESCE(SUM(amount),0) FROM donations WHERE status='SUCCESS'");
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) receivedTotal = rs.getBigDecimal(1);
            }

            try (PreparedStatement ps = con.prepareStatement("SELECT campaign_id,campaign_name,target_amount,collected_amount,start_date,end_date,status FROM campaigns ORDER BY campaign_id DESC");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    campaigns.append("<tr><td>").append(rs.getInt("campaign_id")).append("</td><td>")
                        .append(Web.escape(rs.getString("campaign_name"))).append("</td><td>")
                        .append(money(rs.getBigDecimal("collected_amount"))).append("</td><td>")
                        .append(rs.getBigDecimal("target_amount") == null ? "—" : money(rs.getBigDecimal("target_amount")))
                        .append("</td><td>").append(Web.escape(String.valueOf(rs.getDate("start_date"))))
                        .append("</td><td>").append(Web.escape(String.valueOf(rs.getDate("end_date"))))
                        .append("</td><td><form class='inline-form' action='/admin/action' method='POST'>")
                        .append(Web.csrfField(session)).append("<input type='hidden' name='action' value='campaign_status'><input type='hidden' name='campaign_id' value='")
                        .append(rs.getInt("campaign_id")).append("'><select name='status'>");
                    for (String status : new String[]{"ACTIVE", "COMPLETED", "CANCELLED"}) {
                        campaigns.append("<option value='").append(status).append("'")
                            .append(status.equals(rs.getString("status")) ? " selected" : "").append(">").append(status).append("</option>");
                    }
                    campaigns.append("</select><button class='button small' type='submit'>Update</button></form></td></tr>");
                }
            }

            String donationSql = "SELECT d.donation_id,d.amount,d.donation_date,d.payment_method,d.status,u.full_name,u.email,c.campaign_name "
                + "FROM donations d JOIN users u ON d.user_id=u.user_id LEFT JOIN campaigns c ON d.campaign_id=c.campaign_id ORDER BY d.donation_id DESC LIMIT 100";
            try (PreparedStatement ps = con.prepareStatement(donationSql); ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    donations.append("<tr><td>").append(rs.getInt("donation_id")).append("</td><td>")
                        .append(Web.escape(rs.getString("full_name"))).append("<br><span class='muted'>").append(Web.escape(rs.getString("email"))).append("</span></td><td>")
                        .append(Web.escape(rs.getString("campaign_name") == null ? "General" : rs.getString("campaign_name"))).append("</td><td>")
                        .append(money(rs.getBigDecimal("amount"))).append("</td><td>").append(Web.escape(rs.getString("payment_method")))
                        .append("</td><td>").append(Web.escape(rs.getString("status"))).append("</td><td>");
                    if (!"SUCCESS".equals(rs.getString("status"))) {
                        donations.append("<form class='inline-form' action='/admin/action' method='POST'>").append(Web.csrfField(session))
                            .append("<input type='hidden' name='action' value='donation_status'><input type='hidden' name='donation_id' value='")
                            .append(rs.getInt("donation_id")).append("'><input type='hidden' name='status' value='SUCCESS'><button class='button small' type='submit'>Verify received</button></form>");
                    }
                    if (!"FAILED".equals(rs.getString("status"))) {
                        donations.append("<form class='inline-form' action='/admin/action' method='POST'>").append(Web.csrfField(session))
                            .append("<input type='hidden' name='action' value='donation_status'><input type='hidden' name='donation_id' value='")
                            .append(rs.getInt("donation_id")).append("'><input type='hidden' name='status' value='FAILED'><button class='button small danger' type='submit'>Mark failed</button></form>");
                    }
                    donations.append("</td></tr>");
                }
            }

            try (PreparedStatement ps = con.prepareStatement("SELECT resource_id,resource_name,category,quantity,unit,status FROM resources ORDER BY resource_id DESC");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int qty = rs.getInt("quantity");
                    resources.append("<tr><td>").append(rs.getInt("resource_id")).append("</td><td>")
                        .append(Web.escape(rs.getString("resource_name"))).append("</td><td>")
                        .append(Web.escape(rs.getString("category"))).append("</td><td>").append(qty).append(" ")
                        .append(Web.escape(rs.getString("unit"))).append("</td><td>").append(Web.escape(rs.getString("status"))).append("</td></tr>");
                    if (qty > 0 && "AVAILABLE".equals(rs.getString("status"))) {
                        resourceOptions.append("<option value='").append(rs.getInt("resource_id")).append("'>")
                            .append(Web.escape(rs.getString("resource_name"))).append(" (available: ").append(qty).append(" ")
                            .append(Web.escape(rs.getString("unit"))).append(")</option>");
                    }
                }
            }

            try (PreparedStatement ps = con.prepareStatement("SELECT beneficiary_id,full_name,phone,assistance_type,registration_date FROM beneficiaries ORDER BY beneficiary_id DESC");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    beneficiaries.append("<tr><td>").append(rs.getInt("beneficiary_id")).append("</td><td>")
                        .append(Web.escape(rs.getString("full_name"))).append("</td><td>")
                        .append(Web.escape(rs.getString("phone"))).append("</td><td>")
                        .append(Web.escape(rs.getString("assistance_type"))).append("</td><td>")
                        .append(Web.escape(String.valueOf(rs.getTimestamp("registration_date")))).append("</td></tr>");
                    beneficiaryOptions.append("<option value='").append(rs.getInt("beneficiary_id")).append("'>")
                        .append(Web.escape(rs.getString("full_name"))).append("</option>");
                }
            }

            String distSql = "SELECT d.distribution_id,r.resource_name,b.full_name,d.quantity,d.distribution_date,d.notes "
                + "FROM distributions d JOIN resources r ON d.resource_id=r.resource_id JOIN beneficiaries b ON d.beneficiary_id=b.beneficiary_id ORDER BY d.distribution_id DESC LIMIT 100";
            try (PreparedStatement ps = con.prepareStatement(distSql); ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    distributions.append("<tr><td>").append(rs.getInt("distribution_id")).append("</td><td>")
                        .append(Web.escape(rs.getString("resource_name"))).append("</td><td>")
                        .append(Web.escape(rs.getString("full_name"))).append("</td><td>").append(rs.getInt("quantity"))
                        .append("</td><td>").append(Web.escape(String.valueOf(rs.getDate("distribution_date"))))
                        .append("</td><td>").append(Web.escape(rs.getString("notes"))).append("</td></tr>");
                }
            }

            try (PreparedStatement ps = con.prepareStatement("SELECT user_id,full_name,email,phone,role,created_at FROM users ORDER BY user_id DESC LIMIT 100");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    users.append("<tr><td>").append(rs.getInt("user_id")).append("</td><td>")
                        .append(Web.escape(rs.getString("full_name"))).append("</td><td>")
                        .append(Web.escape(rs.getString("email"))).append("</td><td>")
                        .append(Web.escape(rs.getString("phone"))).append("</td><td>")
                        .append(Web.escape(rs.getString("role"))).append("</td><td>")
                        .append(Web.escape(String.valueOf(rs.getTimestamp("created_at")))).append("</td></tr>");
                }
            }
        } catch (SQLException ex) {
            ex.printStackTrace(); Web.text(exchange, 500, "Unable to load administrator dashboard. Check the database tables."); return;
        }

        if (campaigns.length() == 0) campaigns.append(emptyRow(7, "No campaigns have been created."));
        if (donations.length() == 0) donations.append(emptyRow(7, "No donation records yet."));
        if (resources.length() == 0) resources.append(emptyRow(5, "No resources have been added."));
        if (beneficiaries.length() == 0) beneficiaries.append(emptyRow(5, "No beneficiaries have been registered."));
        if (distributions.length() == 0) distributions.append(emptyRow(6, "No distributions recorded."));
        if (users.length() == 0) users.append(emptyRow(6, "No users found."));
        if (resourceOptions.length() == 0) resourceOptions.append("<option value=''>No available resources</option>");
        if (beneficiaryOptions.length() == 0) beneficiaryOptions.append("<option value=''>Add a beneficiary first</option>");

        String csrf = Web.csrfField(session);
        String body = "<main class='container'><section class='page-heading'><p class='eyebrow'>ADMINISTRATION</p><h1>Admin dashboard</h1><p>Signed in as " + Web.escape(session.name) + "</p></section>"
            + "<section class='stats-grid'><article class='stat'><span>Donors</span><strong>" + donorCount + "</strong></article><article class='stat'><span>Campaigns</span><strong>" + campaignCount + "</strong></article><article class='stat'><span>Pending donations</span><strong>" + pendingCount + "</strong></article><article class='stat'><span>Verified donations</span><strong>₹" + money(receivedTotal) + "</strong></article><article class='stat'><span>Resource records</span><strong>" + resourceCount + "</strong></article></section>"
            + "<section class='panel'><h2>Create a campaign</h2><form action='/admin/action' method='POST' class='form-grid'>" + csrf + "<input type='hidden' name='action' value='campaign_create'>"
            + "<label>Campaign name<input name='campaign_name' maxlength='150' required></label><label>Target amount (₹)<input type='number' name='target_amount' min='1' max='99999999' step='0.01'></label>"
            + "<label>Start date<input type='date' name='start_date'></label><label>End date<input type='date' name='end_date'></label><label class='full'>Description<textarea name='description' rows='3'></textarea></label><button class='button' type='submit'>Create campaign</button></form></section>"
            + sectionTable("Campaign management", "<table><thead><tr><th>ID</th><th>Name</th><th>Collected</th><th>Target</th><th>Start</th><th>End</th><th>Change status</th></tr></thead><tbody>" + campaigns + "</tbody></table>")
            + sectionTable("Donation verification", "<p class='muted'>Only mark a donation SUCCESS after the contribution has actually been received and verified. This project does not process online payments.</p><table><thead><tr><th>ID</th><th>Donor</th><th>Campaign</th><th>Amount</th><th>Method</th><th>Status</th><th>Action</th></tr></thead><tbody>" + donations + "</tbody></table>")
            + "<section class='panel'><h2>Add a resource</h2><form action='/admin/action' method='POST' class='form-grid'>" + csrf + "<input type='hidden' name='action' value='resource_create'>"
            + "<label>Resource name<input name='resource_name' maxlength='100' required></label><label>Category<input name='category' maxlength='50'></label><label>Quantity<input type='number' name='quantity' min='1' required></label><label>Unit<input name='unit' maxlength='30' placeholder='kg, packs, pieces'></label><label>Received date<input type='date' name='received_date'></label><label class='full'>Description<textarea name='description' rows='2'></textarea></label><button class='button' type='submit'>Add resource</button></form></section>"
            + sectionTable("Resource inventory", "<table><thead><tr><th>ID</th><th>Resource</th><th>Category</th><th>Quantity</th><th>Status</th></tr></thead><tbody>" + resources + "</tbody></table>")
            + "<section class='panel'><h2>Register a beneficiary</h2><form action='/admin/action' method='POST' class='form-grid'>" + csrf + "<input type='hidden' name='action' value='beneficiary_create'>"
            + "<label>Full name<input name='full_name' maxlength='100' required></label><label>Phone<input name='phone' maxlength='15'></label><label>Assistance type<input name='assistance_type' maxlength='100' placeholder='Food, education, clothing'></label><label class='full'>Address<textarea name='address' rows='2'></textarea></label><button class='button' type='submit'>Add beneficiary</button></form></section>"
            + sectionTable("Beneficiary records", "<table><thead><tr><th>ID</th><th>Name</th><th>Phone</th><th>Assistance</th><th>Registered</th></tr></thead><tbody>" + beneficiaries + "</tbody></table>")
            + "<section class='panel'><h2>Record a resource distribution</h2><form action='/admin/action' method='POST' class='form-grid'>" + csrf + "<input type='hidden' name='action' value='distribution_create'>"
            + "<label>Resource<select name='resource_id' required>" + resourceOptions + "</select></label><label>Beneficiary<select name='beneficiary_id' required>" + beneficiaryOptions + "</select></label><label>Quantity<input type='number' name='quantity' min='1' required></label><label>Distribution date<input type='date' name='distribution_date'></label><label class='full'>Notes<textarea name='notes' rows='2'></textarea></label><button class='button' type='submit'>Save distribution</button></form></section>"
            + sectionTable("Distribution history", "<table><thead><tr><th>ID</th><th>Resource</th><th>Beneficiary</th><th>Quantity</th><th>Date</th><th>Notes</th></tr></thead><tbody>" + distributions + "</tbody></table>")
            + sectionTable("Registered accounts", "<table><thead><tr><th>ID</th><th>Name</th><th>Email</th><th>Phone</th><th>Role</th><th>Created</th></tr></thead><tbody>" + users + "</tbody></table>")
            + "<div class='actions'><a class='button secondary' href='/'>Home</a><form action='/logout' method='POST'>" + csrf + "<button class='button danger' type='submit'>Logout</button></form></div></main>";
        Web.html(exchange, 200, Web.page("Admin Dashboard", body));
    }

    private static long count(Connection con, String sql) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getLong(1) : 0;
        }
    }
    private static String money(BigDecimal value) { return value == null ? "0.00" : value.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(); }
    private static String emptyRow(int columns, String message) { return "<tr><td colspan='" + columns + "'>" + Web.escape(message) + "</td></tr>"; }
    private static String sectionTable(String title, String table) { return "<section class='panel'><h2>" + title + "</h2><div class='table-wrap'>" + table + "</div></section>"; }
}


package com.helpinghands.ngo;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.util.concurrent.Executors;

public class Server {

    public static void main(String[] args) throws Exception {

        int port = Integer.parseInt(
            System.getenv().getOrDefault("PORT", "8080")
        );

        HttpServer server = HttpServer.create(
            new InetSocketAddress("0.0.0.0", port), 0
        );

        server.createContext("/", Server::handleRequest);
        server.setExecutor(Executors.newFixedThreadPool(10));
        server.start();

        System.out.println(
            "Helping Hands NGO Server Started on port " + port
        );
    }

    private static void handleRequest(HttpExchange exchange)
            throws IOException {

        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod();

        try {
            if ("/register".equals(path)) {
                RegistrationHandler.handle(exchange);
                return;
            }

            if ("/login".equals(path)) {
                LoginHandler.handle(exchange);
                return;
            }

            if ("/logout".equals(path)) {
                LoginHandler.logout(exchange);
                return;
            }

            if ("/dashboard".equals(path)) {
                DashboardHandler.handle(exchange);
                return;
            }

            if ("/campaigns".equals(path)) {
                CampaignHandler.handle(exchange);
                return;
            }

            if ("/donations/create".equals(path)) {
                DonationHandler.handle(exchange);
                return;
            }

            if ("/admin".equals(path)) {
                AdminHandler.handle(exchange);
                return;
            }

            if ("/admin/action".equals(path)) {
                AdminActionHandler.handle(exchange);
                return;
            }

            if (!"GET".equalsIgnoreCase(method)) {
                Web.text(exchange, 405, "Method not allowed.");
                return;
            }

            if (path.contains("..") || path.contains("\\")) {
                Web.text(exchange, 400, "Invalid path.");
                return;
            }

            if ("/".equals(path)) {
                path = "/index.html";
            }

            try (InputStream input =
                    Server.class.getResourceAsStream("/static" + path)) {

                if (input == null) {
                    Web.text(exchange, 404, "Page not found.");
                    return;
                }

                byte[] data = input.readAllBytes();
                String type = "application/octet-stream";

                if (path.endsWith(".html")) {
                    type = "text/html";
                } else if (path.endsWith(".css")) {
                    type = "text/css";
                } else if (path.endsWith(".js")) {
                    type = "application/javascript";
                }

                exchange.getResponseHeaders().set(
                    "Content-Type", type + "; charset=UTF-8"
                );

                exchange.getResponseHeaders().set(
                    "X-Content-Type-Options", "nosniff"
                );

                exchange.getResponseHeaders().set(
                    "Cache-Control", "no-store"
                );

                exchange.sendResponseHeaders(200, data.length);

                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(data);
                }
            }

        } catch (Exception ex) {
            ex.printStackTrace();

            if (exchange.getResponseCode() == -1) {
                Web.text(exchange, 500,
                    "The server could not complete this request.");
            }
        }
    }
}

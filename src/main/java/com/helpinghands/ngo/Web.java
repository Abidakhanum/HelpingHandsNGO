package com.helpinghands.ngo;

import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

final class Web {
    private Web() {}

    static Map<String, String> readForm(HttpExchange exchange) throws IOException {
        byte[] body;
        try (InputStream in = exchange.getRequestBody()) {
            body = in.readNBytes(20001);
        }
        if (body.length > 20000) {
            throw new IllegalArgumentException("Form submission is too large.");
        }
        Map<String, String> values = new HashMap<>();
        String raw = new String(body, StandardCharsets.UTF_8);
        if (raw.isEmpty()) return values;
        for (String pair : raw.split("&")) {
            String[] parts = pair.split("=", 2);
            String key = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
            String value = parts.length > 1
                ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "";
            values.put(key, value);
        }
        return values;
    }

    static String value(Map<String, String> form, String key) {
        return form.getOrDefault(key, "").trim();
    }

    static String escape(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;")
                    .replace("<", "&lt;")
                    .replace(">", "&gt;")
                    .replace("\"", "&quot;")
                    .replace("'", "&#39;");
    }

    static void html(HttpExchange exchange, int status, String content) throws IOException {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    static void text(HttpExchange exchange, int status, String message) throws IOException {
        html(exchange, status, page("Helping Hands Foundation", "<section class='narrow'><h1>" + escape(message) + "</h1><p><a class='button' href='/'>Return home</a></p></section>"));
    }

    static void redirect(HttpExchange exchange, String location) throws IOException {
        exchange.getResponseHeaders().set("Location", location);
        exchange.sendResponseHeaders(303, -1);
        exchange.close();
    }

    static String page(String title, String body) {
        return "<!DOCTYPE html><html lang='en'><head><meta charset='UTF-8'>"
            + "<meta name='viewport' content='width=device-width, initial-scale=1.0'>"
            + "<title>" + escape(title) + " | Helping Hands Foundation</title>"
            + "<link rel='stylesheet' href='/style.css'></head><body>"
            + "<header class='site-header'><a class='brand' href='/'>Helping Hands <span>Foundation</span></a>"
            + "<nav><a href='/'>Home</a><a href='/campaigns'>Campaigns</a><a href='/#register'>Register</a><a href='/#login'>Login</a></nav></header>"
            + body
            + "<footer class='site-footer'>© " + java.time.Year.now().getValue() + " Helping Hands Foundation</footer>"
            + "</body></html>";
    }

    static String csrfField(LoginHandler.Session session) {
        return "<input type='hidden' name='csrf' value='" + escape(session.csrfToken) + "'>";
    }
}

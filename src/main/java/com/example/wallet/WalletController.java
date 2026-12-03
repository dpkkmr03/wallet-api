package com.example.wallet;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

final class WalletController implements HttpHandler {
    private static final int MAX_BODY_BYTES = 4096;
    private static final Pattern ACCOUNT_PATH = Pattern.compile("/accounts/([^/]+)(?:/(deposits|withdrawals))?");
    private static final Map<String, String> UI_TYPES = Map.of(
            "/", "text/html; charset=utf-8",
            "/wallet.css", "text/css; charset=utf-8",
            "/wallet.js", "text/javascript; charset=utf-8");
    private final ObjectMapper json = new ObjectMapper();
    private final WalletService wallet;

    WalletController(WalletService wallet) {
        this.wallet = wallet;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            String path = exchange.getRequestURI().getPath();
            if (exchange.getRequestMethod().equals("GET") && UI_TYPES.containsKey(path)) {
                serveUi(exchange, path);
                return;
            }
            Response response;
            try {
                response = route(exchange);
            } catch (WalletException error) {
                response = new Response(error.status, Map.of("error", error.getMessage()));
            }
            byte[] body = json.writeValueAsBytes(response.body());
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(response.status(), body.length);
            exchange.getResponseBody().write(body);
        }
    }

    private void serveUi(HttpExchange exchange, String path) throws IOException {
        String file = path.equals("/") ? "/index.html" : path;
        try (var resource = getClass().getResourceAsStream("/web" + file)) {
            if (resource == null) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            byte[] body = resource.readAllBytes();
            exchange.getResponseHeaders().set("Content-Type", UI_TYPES.get(path));
            exchange.getResponseHeaders().set("Cache-Control", "no-cache");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        }
    }

    private Response route(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();
        if (method.equals("POST") && path.equals("/accounts")) {
            return new Response(201, wallet.create());
        }
        if (method.equals("POST") && path.equals("/transfers")) {
            JsonNode body = readBody(exchange);
            String sender = accountId(body, "fromAccountId");
            String recipient = accountId(body, "toAccountId");
            return new Response(200, wallet.transfer(sender, recipient, amount(body)));
        }

        Matcher accountPath = ACCOUNT_PATH.matcher(path);
        if (accountPath.matches()) {
            String id = accountPath.group(1);
            String action = accountPath.group(2);
            if (method.equals("GET") && action == null) {
                return new Response(200, wallet.balance(id));
            }
            if (method.equals("POST") && "deposits".equals(action)) {
                return new Response(200, wallet.deposit(id, amount(readBody(exchange))));
            }
            if (method.equals("POST") && "withdrawals".equals(action)) {
                return new Response(200, wallet.withdraw(id, amount(readBody(exchange))));
            }
        }
        throw new WalletException(404, "Route not found");
    }

    private JsonNode readBody(HttpExchange exchange) throws IOException {
        byte[] bytes = exchange.getRequestBody().readNBytes(MAX_BODY_BYTES + 1);
        if (bytes.length > MAX_BODY_BYTES) {
            throw new WalletException(413, "Request body exceeds 4096 bytes");
        }
        try {
            JsonNode body = json.readTree(bytes);
            if (body != null && body.isObject()) {
                return body;
            }
        } catch (JacksonException error) {
            throw new WalletException(400, "Expected a JSON object");
        }
        throw new WalletException(400, "Expected a JSON object");
    }

    private static long amount(JsonNode body) {
        JsonNode value = body.path("amountPaise");
        if (!value.isIntegralNumber() || !value.canConvertToLong()) {
            throw new WalletException(400, "amountPaise must be a positive safe integer");
        }
        return value.longValue();
    }

    private static String accountId(JsonNode body, String field) {
        JsonNode value = body.path(field);
        if (!value.isString() || value.asString().isBlank()) {
            throw new WalletException(400, field + " is required");
        }
        return value.asString();
    }

    private record Response(int status, Object body) {}
}

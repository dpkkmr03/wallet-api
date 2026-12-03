package com.example.wallet;

import com.sun.net.httpserver.HttpServer;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WalletApiTest {
    private final ObjectMapper json = new ObjectMapper();
    private HttpServer server;
    private HttpClient client;
    private String baseUrl;

    @BeforeEach
    void startServer() throws Exception {
        startServer(new WalletService());
    }

    private void startServer(WalletService wallet) throws Exception {
        server = WalletApplication.start(0, wallet);
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(5)).build();
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
        if (client != null) {
            client.close();
        }
    }

    @Test
    void transferDebitsSenderAndCreditsRecipient() throws Exception {
        String sender = createAccount();
        String recipient = createAccount();
        deposit(sender, 500);

        JsonNode result = transfer(sender, recipient, 175, 200);
        assertEquals(325, result.required("fromBalancePaise").longValue());
        assertEquals(175, result.required("toBalancePaise").longValue());
        assertEquals(325, balance(sender));
        assertEquals(175, balance(recipient));
    }

    @Test
    void overdraftIsRefusedWithoutChangingEitherBalance() throws Exception {
        String sender = createAccount();
        String recipient = createAccount();
        deposit(sender, 500);

        JsonNode result = transfer(sender, recipient, 501, 409);
        assertEquals("Insufficient funds", result.required("error").asString());
        assertEquals(500, balance(sender));
        assertEquals(0, balance(recipient));
    }

    @Test
    void depositsWithdrawalsAndTransfersSurviveRestart(@TempDir Path directory) throws Exception {
        Path file = directory.resolve("balances.json");
        stopServer();
        startServer(new WalletService(file));
        String sender = createAccount();
        String recipient = createAccount();
        deposit(sender, 500);
        transfer(sender, recipient, 175, 200);

        String withdrawal = "/accounts/" + recipient + "/withdrawals";
        JsonNode result = post(withdrawal, Map.of("amountPaise", 75), 200);
        assertEquals(100, result.required("balancePaise").longValue());
        JsonNode error = post(withdrawal, Map.of("amountPaise", 101), 409);
        assertEquals("Insufficient funds", error.required("error").asString());

        stopServer();
        startServer(new WalletService(file));
        assertEquals(325, balance(sender));
        assertEquals(100, balance(recipient));
    }

    private String createAccount() throws Exception {
        JsonNode account = post("/accounts", null, 201);
        assertEquals(0, account.required("balancePaise").longValue());
        return account.required("id").asString();
    }

    private void deposit(String id, int amount) throws Exception {
        JsonNode account = post("/accounts/" + id + "/deposits", Map.of("amountPaise", amount), 200);
        assertEquals(amount, account.required("balancePaise").longValue());
    }

    private JsonNode transfer(String sender, String recipient, int amount, int status) throws Exception {
        return post("/transfers", Map.of("fromAccountId", sender,
                "toAccountId", recipient, "amountPaise", amount), status);
    }

    private long balance(String id) throws Exception {
        return send(request("/accounts/" + id).GET().build(), 200).required("balancePaise").longValue();
    }

    private JsonNode post(String path, Map<String, ?> body, int status) throws Exception {
        HttpRequest.Builder request = request(path);
        if (body == null) {
            request.POST(HttpRequest.BodyPublishers.noBody());
        } else {
            request.header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        }
        return send(request.build(), status);
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(Duration.ofSeconds(5));
    }

    private JsonNode send(HttpRequest request, int status) throws Exception {
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(status, response.statusCode(), response::body);
        return json.readTree(response.body());
    }
}

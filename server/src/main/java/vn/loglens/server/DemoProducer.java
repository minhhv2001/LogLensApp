package vn.loglens.server;

import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

/**
 * Example integration: capture a real thrown Java exception and POST its stack trace.
 */
public final class DemoProducer {
    static void processPayment() {
        String payment = null;
        payment.length();
    }

    public static void main(String[] args) throws Exception {
        try {
            processPayment();
        } catch (Exception exception) {
            StringWriter stack = new StringWriter();
            exception.printStackTrace(new PrintWriter(stack));
            String json = LogLensServer.JSON.toJson(
                    Map.of("eventId", UUID.randomUUID().toString(), "project", "TOPUP", "codeAuthor", "Dev mẫu",
                            "sourceHost", "demo-producer",
                            "occurredAt", java.time.Instant.now().toString(), "service", "payment-demo-system",
                            "environment", "Test", "simulated", true, "log", stack.toString()));
            HttpRequest request = HttpRequest.newBuilder(
                            URI.create(LogLensServer.env("LOGLENS_URL", "http://127.0.0.1:8787") + "/api/events"))
                    .timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Bearer " + LogLensServer.env("LOGLENS_INGEST_KEY", "demo-ingest-key"))
                    .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(json)).build();
            HttpResponse<String> response = HttpClient.newHttpClient()
                    .send(request, HttpResponse.BodyHandlers.ofString());
            System.out.println(
                    "Captured " + exception.getClass().getSimpleName() + "; server HTTP " + response.statusCode() +
                            " " + response.body());
            if (response.statusCode() != 202 && response.statusCode() != 200) {
                throw new IllegalStateException("Server rejected log");
            }
        }
    }
}

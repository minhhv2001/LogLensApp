package vn.loglens.server;

import java.io.*;
import java.net.SocketTimeoutException;
import java.sql.SQLTransientConnectionException;

/**
 * Controlled exceptions, captured without affecting a running application.
 */
final class DemoExceptions {
    static String capture(String kind) {
        try {
            switch (kind) {
                case "null":
                    processPayment();
                    break;
                case "timeout":
                    fetchCatalog();
                    break;
                case "pool":
                    acquireConnection();
                    break;
                default:
                    throw new IllegalArgumentException("Unknown demo kind");
            }
        } catch (NullPointerException | SocketTimeoutException | SQLTransientConnectionException error) {
            StringWriter text = new StringWriter();
            error.printStackTrace(new PrintWriter(text));
            return text.toString();
        }
        throw new IllegalStateException("Demo must throw");
    }

    private static void processPayment() {
        String reference = null;
        reference.length();
    }

    private static void fetchCatalog() throws SocketTimeoutException {
        throw new SocketTimeoutException("Read timed out calling catalog API (demo)");
    }

    private static void acquireConnection() throws SQLTransientConnectionException {
        throw new SQLTransientConnectionException(
                "HikariPool-demo - Connection is not available, request timed out after 30000ms.");
    }
}

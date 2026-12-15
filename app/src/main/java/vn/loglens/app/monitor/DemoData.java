package vn.loglens.app.monitor;

import java.util.ArrayList;
import java.util.List;

public final class DemoData {
    public static final String[] SERVICES = {
            "payment-service", "auth-service", "order-service", "catalog-service", "notification-worker"
    };
    public static final String[] TEAMS = {"Dev Payment", "Dev Platform", "Dev Order", "Dev Catalog"};

    private DemoData() {
    }

    public static String sample() {
        return "2026-12-10 09:42:17 ERROR [payment-service] traceId=demo-7f2a\n"
                + "java.lang.NullPointerException: Cannot invoke getAmount() because payment is null\n"
                + "\tat vn.ptdv.payment.service.PaymentService.processPayment(PaymentService.java:128)\n"
                + "\tat vn.ptdv.payment.controller.PaymentController.create(PaymentController.java:54)\n"
                + "\tat java.base/java.lang.Thread.run(Thread.java:840)";
    }

    public static List<Incident> incidents() {
        List<Incident> result = new ArrayList<>();
        add(result, "LG-1048", SERVICES[0], "Production", TEAMS[0], "Mới", 148, 3, sample());
        add(result, "LG-1047", SERVICES[1], "Production", TEAMS[1], "Đang xử lý", 63, 12,
                "2026-12-10 09:35:00 ERROR [auth-service] Failed to acquire connection\n"
                        +
                        "java.sql.SQLTransientConnectionException: HikariPool-1 - Connection is not available, request timed out after 30000ms\n"
                        + "\tat com.zaxxer.hikari.pool.HikariPool.getConnection(HikariPool.java:181)\n"
                        + "\tat vn.ptdv.auth.repository.SessionRepository.findActive(SessionRepository.java:86)");
        add(result, "LG-1046", SERVICES[2], "Production", TEAMS[2], "Mới", 27, 28,
                "2026-12-10 09:20:00 ERROR [order-service] Create order failed\n"
                        + "org.springframework.dao.DataIntegrityViolationException: Could not execute statement\n"
                        + "\tat org.springframework.jdbc.core.JdbcTemplate.update(JdbcTemplate.java:990)\n"
                        +
                        "Caused by: java.sql.SQLIntegrityConstraintViolationException: Duplicate entry demo-order for key uk_order_request\n"
                        + "\tat vn.ptdv.order.repository.OrderRepository.insert(OrderRepository.java:203)");
        add(result, "LG-1045", SERVICES[3], "Test", TEAMS[3], "Mới", 18, 46,
                "2026-12-10 08:52:00 ERROR [catalog-service] Search request failed\n"
                        + "java.net.SocketTimeoutException: Read timed out\n"
                        + "\tat vn.ptdv.catalog.client.SearchClient.search(SearchClient.java:74)");
        add(result, "LG-1044", SERVICES[4], "Production", TEAMS[1], "Đang xử lý", 34, 80,
                "2026-12-10 08:18:00 ERROR [notification-worker] Cannot reach message gateway\n"
                        + "java.net.ConnectException: Connection refused\n"
                        + "\tat vn.ptdv.notification.client.GatewayClient.send(GatewayClient.java:112)");
        add(result, "LG-1043", SERVICES[3], "Test", TEAMS[3], "Đã xử lý", 12, 135,
                "2026-12-10 07:20:00 ERROR [catalog-service] Invalid filter\n"
                        + "java.lang.IllegalArgumentException: pageSize must be positive\n"
                        + "\tat vn.ptdv.catalog.service.SearchService.validate(SearchService.java:41)");
        add(result, "LG-1042", SERVICES[4], "Test", TEAMS[1], "Mới", 4, 190,
                "2026-12-10 06:25:00 ERROR [notification-worker] Batch delivery failed\n"
                        + "java.lang.OutOfMemoryError: Java heap space\n"
                        + "\tat vn.ptdv.notification.job.DeliveryJob.loadBatch(DeliveryJob.java:157)");
        add(result, "LG-1041", SERVICES[2], "Production", TEAMS[2], "Đã xử lý", 9, 260,
                "2026-12-10 05:10:00 ERROR [order-service] Inventory call timeout\n"
                        + "java.util.concurrent.TimeoutException: Inventory request exceeded 5000ms\n"
                        + "\tat vn.ptdv.order.client.InventoryClient.reserve(InventoryClient.java:98)");
        return result;
    }

    private static void add(List<Incident> list, String id, String service, String env, String owner,
            String status, int count, int minutesAgo, String raw) {
        Incident i = new Incident();
        i.id = id;
        i.service = service;
        i.environment = env;
        i.owner = owner;
        i.status = status;
        i.project = ProjectCatalog.PROJECTS[list.size() % ProjectCatalog.PROJECTS.length];
        i.codeAuthor = "Dev mẫu " + i.project;
        i.codeAuthorSource = "DEMO";
        i.sourceHost = "demo-test-01";
        i.source = "Dữ liệu mẫu";
        i.occurrences = count;
        i.lastSeen = System.currentTimeMillis() - minutesAgo * 60000L;
        i.firstSeen = i.lastSeen - 40 * 60000L;
        i.updatedAt = i.lastSeen;
        IncidentTracking.sampleTimes(i);
        i.analysis = LogAnalyzer.analyze(raw);
        list.add(i);
    }
}

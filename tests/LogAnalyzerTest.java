import vn.loglens.app.monitor.DemoData;
import vn.loglens.app.monitor.Incident;
import vn.loglens.app.monitor.LogAnalyzer;

/**
 * Run with JDK 17; exercises evidence extraction, grouping keys and redaction.
 */
public final class LogAnalyzerTest {
    private static int checks;

    private static void check(boolean ok, String description) {
        checks++;
        if (!ok) {
            throw new AssertionError(description);
        }
    }

    public static void main(String[] args) {
        LogAnalyzer.Analysis sample = LogAnalyzer.analyze(DemoData.sample());
        check(sample.recognized, "recognizes exception");
        check(sample.exception.equals("java.lang.NullPointerException"), "qualified exception name");
        check(sample.className.equals("vn.ptdv.payment.service.PaymentService"), "extracts class");
        check(sample.method.equals("processPayment") && sample.line == 128, "extracts method and line");
        check(sample.hasLocation(), "source evidence available");
        check(sample.steps.size() == 3 && sample.summary.contains("null"), "Vietnamese interpretation");
        LogAnalyzer.Analysis root = DemoData.incidents().get(2).analysis;
        check(root.exception.contains("SQLIntegrityConstraintViolationException"), "deepest cause selected");
        check(root.line == 203 && root.method.equals("insert"), "root cause frame not wrapper frame");
        LogAnalyzer.Analysis unknown = LogAnalyzer.analyze(
                "java.lang.RuntimeException: failure\n at vn.foo.App.run(Unknown Source)");
        check(!unknown.hasLocation() && unknown.line == -1, "never invent missing line");
        check(unknown.evidence.contains("thiếu"), "missing evidence disclosed");
        check(!LogAnalyzer.analyze("all services healthy").recognized, "plain text not classified");
        check(!LogAnalyzer.analyze("at vn.foo.ExceptionHandler.run(App.java:31)").recognized,
                "frame alone not an exception");
        LogAnalyzer.Analysis noFrame = LogAnalyzer.analyze("java.lang.NullPointerException: missing");
        check(noFrame.recognized && !noFrame.hasLocation(), "exception without stack allowed, no location");
        String frames = "java.lang.IllegalStateException: demo\n at org.springframework.core.Handler.run(Handler.java:21)\n at vn.foo.Job$Worker.<init>(Job.java:42)";
        LogAnalyzer.Analysis app = LogAnalyzer.analyze(frames);
        check(app.className.equals("vn.foo.Job$Worker") && app.method.equals("<init>"),
                "prefers app frame, inner class and constructor");
        check(app.line == 42, "application line");
        String secret = "password=demo-secret token=abc123 api_key=key123 email=dev@example.com\nAuthorization: Bearer xyz.secret\n{\"password\":\"json-secret\"}";
        String masked = LogAnalyzer.redact(secret);
        check(!masked.contains("demo-secret") && !masked.contains("abc123") && !masked.contains("key123"),
                "mask common credentials");
        check(!masked.contains("dev@example.com") && !masked.contains("xyz.secret") && !masked.contains("json-secret"),
                "mask email, bearer and JSON credential");
        check(LogAnalyzer.redact(masked).equals(masked), "redaction is idempotent across reloads");
        check(sample.fingerprint.equals(
                        LogAnalyzer.analyze(DemoData.sample().replace("payment is null", "other is null")).fingerprint),
                "same frame grouped despite message change");
        check(!sample.fingerprint.equals(LogAnalyzer.analyze(DemoData.sample().replace(":128", ":129")).fingerprint),
                "different lines are not merged");
        String twoEvents = "java.lang.IllegalArgumentException: first\n at vn.foo.One.run(One.java:1)\njava.lang.RuntimeException: second\nCaused by: java.lang.NullPointerException: second cause\n at vn.foo.Two.run(Two.java:2)";
        check(LogAnalyzer.analyze(twoEvents).line == 1, "does not attach a later independent event's cause");
        for (Incident i : DemoData.incidents()) {
            check(i.analysis.recognized && i.analysis.hasLocation(), "valid seeded sample " + i.id);
        }
        check(DemoData.incidents().get(1).critical(), "pool exhaustion triaged as critical");
        check(DemoData.incidents().get(6).critical(), "out of memory triaged as critical");
        System.out.println("PASS: " + checks + " LogLensApp parser assertions");
    }
}

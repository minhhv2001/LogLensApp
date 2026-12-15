package vn.loglens.app.monitor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Offline, deterministic analysis. This class does not call an AI model or a server.
 */
public final class LogAnalyzer {
    private static final Pattern EXCEPTION = Pattern.compile(
            "(?<![\\w$])((?:[\\w$]+\\.)*[\\w$]*(?:Exception|Error))(?::\\s*(.*))?");
    private static final Pattern FRAME = Pattern.compile(
            "^\\s*at\\s+(?:[\\w.]+/)?([\\w.$]+)\\.([\\w$<>]+)\\(([^():]+)(?::(\\d+))?\\)\\s*$");

    public static final class Analysis {
        public boolean recognized;
        public String exception = "Chưa xác định", message = "", className = "", method = "";
        public String file = "", severity = "Cao", summary = "", cause = "", fingerprint = "";
        public String log = "", evidence = "";
        public int line = -1;
        public final List<String> steps = new ArrayList<>();

        public boolean hasLocation() {
            return !className.isEmpty() && line > 0;
        }

        public String location() {
            if (className.isEmpty()) {
                return "Không có vị trí code trong log";
            }
            return className + "." + method + "(" + file + (line > 0 ? ":" + line : "") + ")";
        }
    }

    private LogAnalyzer() {
    }

    public static String redact(String value) {
        if (value == null) {
            return "";
        }
        String result = value.replaceAll("(?im)(authorization\\s*[:=]\\s*)[^\\r\\n]+", "$1[REDACTED]");
        result = result.replaceAll("(?i)\\bBearer\\s+[A-Za-z0-9._~+/=-]+", "Bearer [REDACTED]");
        result = result.replaceAll(
                "(?i)(\\b(?:password|passwd|pwd|token|api[_-]?key|secret)\\b[\"']?\\s*[:=]\\s*)(\"[^\"]*\"|'[^']*'|[^\\s,;}]+)",
                "$1[REDACTED]");
        return result.replaceAll("(?i)[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", "[EMAIL_REDACTED]");
    }

    public static Analysis analyze(String raw) {
        Analysis a = new Analysis();
        a.log = redact(raw == null ? "" : raw.trim());
        String[] lines = a.log.split("\\r?\\n");
        int causeStart = -1, eventEnd = lines.length;
        for (int i = 0; i < lines.length; i++) {
            String trimmed = lines[i].trim();
            if (trimmed.startsWith("at ") || trimmed.startsWith("Suppressed:")) {
                continue;
            }
            Matcher match = EXCEPTION.matcher(lines[i]);
            if (!match.find()) {
                continue;
            }
            if (a.recognized && !trimmed.startsWith("Caused by:")) {
                eventEnd = i;
                break;
            }
            if (!a.recognized || trimmed.startsWith("Caused by:")) {
                a.recognized = true;
                a.exception = match.group(1);
                a.message = match.group(2) == null ? "" : match.group(2).trim();
                causeStart = i;
            }
        }
        String[] fallback = null;
        for (int i = Math.max(0, causeStart + 1); i < eventEnd; i++) {
            Matcher frame = FRAME.matcher(lines[i]);
            if (!frame.matches()) {
                continue;
            }
            String[] parts = {frame.group(1), frame.group(2), frame.group(3), frame.group(4)};
            if (fallback == null || (fallback[3] == null && parts[3] != null)) {
                fallback = parts;
            }
            if (!framework(parts[0]) && parts[3] != null) {
                fallback = parts;
                break;
            }
        }
        if (fallback != null) {
            a.className = fallback[0];
            a.method = fallback[1];
            a.file = fallback[2];
            try {
                a.line = fallback[3] == null ? -1 : Integer.parseInt(fallback[3]);
            } catch (NumberFormatException ignored) {
                a.line = -1;
            }
        }
        if (!a.recognized) {
            a.severity = "Chưa rõ";
            a.summary = "Chưa tìm thấy exception Java trong nội dung này.";
            a.cause = "Chưa đủ bằng chứng để đề xuất nguyên nhân. Không suy đoán class, hàm hoặc dòng code.";
            a.steps.add("Bổ sung tên exception, thông báo lỗi và các dòng bắt đầu bằng “at”.");
            a.steps.add("Lấy thêm phần “Caused by” và log ngay trước thời điểm xảy ra lỗi.");
        } else {
            explain(a);
        }
        a.evidence = a.hasLocation()
                ? "Trích trực tiếp từ stack trace; đây là vị trí liên quan, chưa khẳng định là nơi gây lỗi gốc."
                : "Log thiếu tên file hoặc số dòng. Cần source đúng phiên bản / mapping để đối chiếu; không tự tạo số dòng.";
        String normalized = a.message.replaceAll("\\b\\d+\\b", "#");
        a.fingerprint = a.exception + "|" + (a.hasLocation() ? a.location() : normalized);
        return a;
    }

    private static boolean framework(String name) {
        return name.startsWith("java.") || name.startsWith("javax.") || name.startsWith("jdk.")
                || name.startsWith("sun.") || name.startsWith("android.") || name.startsWith("kotlin.")
                || name.startsWith("org.springframework.") || name.startsWith("org.apache.")
                || name.startsWith("com.zaxxer.") || name.startsWith("io.netty.");
    }

    private static void explain(Analysis a) {
        String type = a.exception.toLowerCase(Locale.ROOT);
        String context = (a.exception + " " + a.message).toLowerCase(Locale.ROOT);
        if (type.contains("outofmemory")) {
            a.severity = "Nghiêm trọng";
            a.summary = "Tiến trình không cấp phát được thêm bộ nhớ. Dịch vụ có nguy cơ dừng hoặc liên tục khởi động lại.";
            a.cause = "Có thể do giữ tham chiếu quá lâu, xử lý tập dữ liệu lớn hoặc giới hạn heap chưa phù hợp.";
            a.steps.add("Đối chiếu heap, GC, container memory limit và thời điểm bắt đầu tăng bộ nhớ.");
            a.steps.add("Thu thập heap dump theo quy trình vận hành; tìm đối tượng tăng bất thường.");
            a.steps.add("Kiểm tra batch size, cache không giới hạn và vòng đời tài nguyên trước khi tăng heap.");
        } else if (context.contains("hikaripool") || context.contains("connection is not available")) {
            a.severity = "Nghiêm trọng";
            a.summary = "Ứng dụng chờ quá hạn nhưng chưa lấy được kết nối database từ connection pool.";
            a.cause = "Có thể pool đã dùng hết, truy vấn hoặc transaction giữ kết nối quá lâu, hoặc database mất kết nối.";
            a.steps.add("Kiểm tra active / idle / pending connections và độ trễ của database.");
            a.steps.add("Tìm slow query, lock và transaction kéo dài; kiểm tra việc đóng connection.");
            a.steps.add("Đối chiếu lượng request và cấu hình pool; không tăng pool khi chưa biết giới hạn database.");
        } else if (type.contains("nullpointer")) {
            a.summary = "Một đoạn code đang truy cập đối tượng có giá trị null nên yêu cầu không được xử lý hoàn tất.";
            a.cause = "Có thể dữ liệu đầu vào thiếu, kết quả truy vấn rỗng hoặc đối tượng chưa được khởi tạo.";
            a.steps.add("Mở vị trí được trích trong stack trace và xác định đối tượng nào có thể null.");
            a.steps.add("Đối chiếu request, kết quả repository và các nhánh khởi tạo đối tượng.");
            a.steps.add("Bổ sung kiểm tra dữ liệu và test trường hợp thiếu / không tìm thấy dữ liệu.");
        } else if (context.contains("duplicate") || context.contains("unique constraint")) {
            a.severity = "Trung bình";
            a.summary = "Thao tác ghi dữ liệu bị từ chối do vi phạm ràng buộc duy nhất.";
            a.cause = "Có thể cùng một yêu cầu được gửi lại, khóa nghiệp vụ đã tồn tại hoặc có request đồng thời.";
            a.steps.add("Xác định unique key / constraint và bản ghi đã tồn tại từ log database.");
            a.steps.add("Kiểm tra idempotency key, retry và các thao tác ghi đồng thời.");
            a.steps.add("Xử lý trùng lặp có kiểm soát; không xóa dữ liệu production để bỏ qua lỗi.");
        } else if (type.contains("timeout")) {
            a.summary = "Lời gọi đến tài nguyên hoặc dịch vụ khác vượt quá thời gian chờ cho phép.";
            a.cause = "Có thể dịch vụ đích phản hồi chậm, mạng gián đoạn, truy vấn lâu hoặc timeout quá ngắn.";
            a.steps.add("Đối chiếu latency, trace ID và tình trạng dịch vụ đích trong cùng thời điểm.");
            a.steps.add("Kiểm tra DNS, kết nối mạng, pool và timeout cấu hình cho lời gọi này.");
            a.steps.add("Xem chính sách retry / backoff để tránh làm quá tải dịch vụ khi có sự cố.");
        } else if (type.contains("connectexception") || type.contains("unknownhost")) {
            a.summary = "Ứng dụng không thiết lập được kết nối tới dịch vụ phụ thuộc.";
            a.cause = "Có thể endpoint sai, dịch vụ đích chưa hoạt động, DNS hoặc chính sách mạng chặn kết nối.";
            a.steps.add("Xác nhận host, port, DNS và cấu hình endpoint của đúng môi trường.");
            a.steps.add("Kiểm tra health check dịch vụ đích và thay đổi triển khai gần thời điểm lỗi.");
            a.steps.add("Đối chiếu network policy / firewall và kiểm thử kết nối từ chính máy chạy dịch vụ.");
        } else if (type.contains("illegalargument") || type.contains("numberformat")) {
            a.severity = "Trung bình";
            a.summary = "Dữ liệu truyền vào không đáp ứng định dạng hoặc điều kiện mà chương trình yêu cầu.";
            a.cause = "Có thể trường dữ liệu thiếu, giá trị ngoài miền hợp lệ hoặc chuyển đổi kiểu dữ liệu thất bại.";
            a.steps.add("Xác định tham số trong thông báo lỗi và request tương ứng.");
            a.steps.add("Kiểm tra validation, kiểu dữ liệu và hợp đồng API giữa các hệ thống.");
            a.steps.add("Bổ sung test dữ liệu biên và trả lỗi có thể hiểu được cho phía gọi.");
        } else {
            a.summary = "Phát hiện " + a.exception + ". Cần đối chiếu thêm ngữ cảnh để xác định ảnh hưởng nghiệp vụ.";
            a.cause = "Chưa có quy tắc chuyên biệt cho exception này; nguyên nhân chưa được xác nhận.";
            a.steps.add("Đọc thông báo lỗi và phần “Caused by” sâu nhất.");
            a.steps.add("Đối chiếu vị trí stack trace với source code đúng phiên bản triển khai.");
            a.steps.add(
                    "Thu thập request / trace ID và kiểm tra thay đổi cấu hình, dữ liệu hoặc bản phát hành gần nhất.");
        }
    }
}

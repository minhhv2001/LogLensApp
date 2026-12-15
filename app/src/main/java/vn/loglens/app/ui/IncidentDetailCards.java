package vn.loglens.app.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import static vn.loglens.app.ui.MonitorUi.*;

import vn.loglens.app.R;
import vn.loglens.app.monitor.Incident;
import vn.loglens.app.monitor.LogAnalyzer;
import vn.loglens.app.monitor.ProjectCatalog;
import vn.loglens.app.monitor.ReminderNotifications;
import vn.loglens.app.monitor.SpikeNotifications;

/**
 * Read-only incident cards; navigation and mutations remain with the screen.
 */
final class IncidentDetailCards {
    private final Activity activity;

    IncidentDetailCards(Activity activity) {
        this.activity = activity;
    }

    void header(LinearLayout parent, Incident i) {
        LogAnalyzer.Analysis a = i.analysis;
        parent.addView(label(activity, i.id + " / " + i.source.toUpperCase(Locale.ROOT)));
        gap(parent, 9);
        parent.addView(text(activity, shortException(a.exception), 26, INK, true));
        gap(parent, 12);
        LinearLayout badges = row(activity);
        badges.addView(pill(activity, a.severity, severityColor(a.severity), severityFill(a.severity)));
        TextView env = pill(activity, i.environment, BRAND, SOFT);
        LinearLayout.LayoutParams ep = lp(activity, -2, -2);
        ep.leftMargin = dp(activity, 7);
        badges.addView(env, ep);
        parent.addView(badges);
        gap(parent, 10);
        parent.addView(StatusBadge.create(activity, i.status), lp(activity, -2, -2));
        gap(parent, 15);
    }

    void alerts(LinearLayout parent, Incident i, java.util.function.Consumer<String> previous) {
        recurrence(parent, i, previous);
        spikeSnapshot(parent, i);
        reminderSnapshot(parent, i);
    }

    void source(LinearLayout parent, Incident i) {
        LinearLayout service = card(activity);
        service.addView(text(activity, i.service, 17, INK, true));
        gap(service, 6);
        service.addView(pill(activity, "DỰ ÁN · " + ProjectCatalog.display(i), BRAND, SOFT));
        gap(service, 10);
        service.addView(text(activity, "Người code: " + ProjectCatalog.author(i), 14, INK, true));
        gap(service, 5);
        service.addView(muted(activity, "DEMO".equals(i.codeAuthorSource) ? "Tên minh họa trong dữ liệu mẫu / thử."
                : "GIT_MAPPED".equals(i.codeAuthorSource) ? "Người sửa gần nhất dòng code liên quan trong Git; email đã khớp tài khoản Dev."
                : "GIT_EMAIL".equals(i.codeAuthorSource) ? "Email người sửa gần nhất dòng code liên quan trong Git; chưa khớp duy nhất một tài khoản Dev."
                : "EMAIL_MAPPED".equals(i.codeAuthorSource) ? "Email do hệ thống nguồn cung cấp đã khớp tài khoản Dev."
                : "PRODUCER_EMAIL".equals(i.codeAuthorSource) ? "Email do hệ thống nguồn cung cấp; chưa khớp duy nhất một tài khoản Dev."
                : "PRODUCER".equals(i.codeAuthorSource) ? "Tên do hệ thống gửi log cung cấp; chưa đối chiếu Git."
                : "MANUAL".equals(i.codeAuthorSource) ? "Tên do người nhập log cung cấp; chưa đối chiếu Git."
                : "Chưa có metadata tác giả; không suy đoán người code từ exception."));
        gap(service, 9);
        service.addView(muted(activity, "Máy nguồn: " + (i.sourceHost.isEmpty() ? ProjectCatalog.UNKNOWN : i.sourceHost)
                + "\nPhiên bản: " + (i.release.isEmpty() ? ProjectCatalog.UNKNOWN : i.release)
                +
                "\nLog và thông tin nguồn là mẫu đầu tiên được giữ để đối chiếu; bộ đếm và thời gian gần nhất vẫn được cập nhật khi lỗi lặp."));
        gap(service, 12);
        service.addView(muted(activity, i.occurrences + " lượt ghi nhận"));
        if (i.occurrences > 1 && i.sampleOccurredAt > 0) {
            gap(service, 6);
            service.addView(muted(activity, "Thời gian mẫu log đang xem: " + date(i.sampleOccurredAt)));
        }
        gap(service, 14);
        service.addView(muted(activity, "Người tiếp nhận: " + (i.owner.isEmpty() ? "Chưa có" : i.owner)));
        addCard(parent, service);
    }

    void analysis(LinearLayout parent, Incident i) {
        LogAnalyzer.Analysis a = i.analysis;
        LinearLayout interpretation = card(activity);
        interpretation.addView(pill(activity, "✦  DIỄN GIẢI TIẾNG VIỆT", BRAND, SOFT));
        gap(interpretation, 13);
        if (!i.analysisStatus.isEmpty()) {
            String state = "SUCCEEDED".equals(i.analysisStatus) ? "Đã phân tích" : "DEAD".equals(
                    i.analysisStatus) ? "Phân tích thất bại"
                    : "PROCESSING".equals(i.analysisStatus) ? "Đang phân tích" : "RETRY_WAIT".equals(
                    i.analysisStatus) ? "Chờ phân tích lại" : "Chờ AI phân tích";
            interpretation.addView(pill(activity, state,
                    "SUCCEEDED".equals(i.analysisStatus) ? GREEN : "DEAD".equals(i.analysisStatus) ? RED : AMBER,
                    CANVAS));
            gap(interpretation, 10);
        }
        interpretation.addView(text(activity, a.summary, 15, INK, true));
        gap(interpretation, 12);
        if (!i.analysisProvider.isEmpty() || !i.analysisModel.isEmpty()) {
            interpretation.addView(text(activity,
                    "AI phân tích: " + i.analysisProvider + (i.analysisModel.isEmpty() ? "" : " · " + i.analysisModel),
                    12, BRAND, true));
            gap(interpretation, 6);
        }
        if (i.analyzedAt > 0) {
            interpretation.addView(muted(activity, "Phân tích lúc: " + date(i.analyzedAt)));
            gap(interpretation, 8);
        }
        interpretation.addView(muted(activity, i.diagnosisEngine + "\n" +
                (i.diagnosisNote.isEmpty() ? "Gợi ý cần được Dev xác minh" : i.diagnosisNote)));
        addCard(parent, interpretation);
        if (i.hasAnalysisResult()) {
            analysisCards(parent, a);
        } else {
            LinearLayout raw = card(activity);
            raw.addView(text(activity, "Chưa có phân tích AI", 17, INK, true));
            gap(raw, 8);
            raw.addView(muted(activity,
                    "Bạn vẫn có thể xem đầy đủ log, nhận xử lý và ghi chú. Vị trí code lấy từ stack trace: " +
                            a.location()));
            addCard(parent, raw);
        }
    }

    void log(LinearLayout parent, Incident i, boolean rawExpanded, Runnable toggle) {
        LogAnalyzer.Analysis a = i.analysis;
        LinearLayout log = card(activity);
        log.addView(text(activity, "Stack trace", 16, INK, true));
        gap(log, 7);
        log.addView(muted(activity, "Đã che một số mẫu token, mật khẩu và email. Kiểm tra lại trước khi chia sẻ."));
        gap(log, 10);
        String shown = a.log;
        if (!rawExpanded && shown.length() > 420) {
            shown = shown.substring(0, 420) + "\n…";
        }
        log.addView(code(shown));
        gap(log, 10);
        log.addView(button(activity, rawExpanded ? "Thu gọn log" : "Xem toàn bộ log", false, () -> {
            toggle.run();
        }));
        addCard(parent, log);
    }

    void timeline(LinearLayout parent, Incident i) {
        LinearLayout timeline = card(activity);
        timeline.addView(text(activity, "Dấu thời gian ghi nhận", 16, INK, true));
        gap(timeline, 12);
        timeline.addView(muted(activity, "Phát sinh tại nguồn (log nhận gần nhất): " +
                (i.lastOccurredAt > 0 ? date(i.lastOccurredAt) : "Nguồn chưa gửi timestamp")
                + "\nServer / máy nhận log gần nhất: " + date(i.lastReceivedAt > 0 ? i.lastReceivedAt : i.lastSeen)
                + "\nThời gian chẩn đoán: " +
                (i.analyzedAt > 0 || i.analysisDurationMs > 0 ? i.analysisDurationMs + " ms" : "Chưa ghi nhận")
                + "\nGhi nhận đầu: " + date(i.firstSeen) + "\nGhi nhận gần nhất: " + date(i.lastSeen)
                + "\nCập nhật gần nhất: " + date(i.updatedAt)));
        addCard(parent, timeline);
    }

    private void analysisCards(LinearLayout parent, LogAnalyzer.Analysis a) {
        LinearLayout location = card(activity);
        location.addView(label(activity, "VỊ TRÍ CODE LIÊN QUAN"));
        gap(location, 12);
        location.addView(code(a.location()));
        gap(location, 10);
        location.addView(muted(activity, a.evidence));
        if (!a.className.isEmpty()) {
            gap(location, 10);
            location.addView(button(activity, "Sao chép vị trí", false, () -> {
                ((ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(
                        ClipData.newPlainText("Code location", a.location()));
                toast("Đã sao chép vị trí code");
            }));
        }
        addCard(parent, location);
        LinearLayout cause = card(activity);
        cause.addView(text(activity, "Nguyên nhân cần kiểm tra", 16, INK, true));
        gap(cause, 10);
        cause.addView(text(activity, a.cause, 13, MUTED, false));
        gap(cause, 18);
        cause.addView(label(activity, "GỢI Ý CHO NHÓM DEV"));
        for (int n = 0; n < a.steps.size(); n++) {
            gap(cause, 12);
            LinearLayout r = row(activity);
            r.setGravity(Gravity.TOP);
            r.addView(pill(activity, Integer.toString(n + 1), BRAND, SOFT));
            TextView step = text(activity, a.steps.get(n), 13, INK, false);
            step.setPadding(dp(activity, 10), dp(activity, 2), 0, 0);
            r.addView(step, new LinearLayout.LayoutParams(0, -2, 1));
            cause.addView(r);
        }
        addCard(parent, cause);
    }

    private TextView code(String value) {
        TextView c = text(activity, value, 11, 0xFFE3EAFB, false);
        c.setTypeface(Typeface.MONOSPACE);
        pad(c, 13);
        round(c, 0xFF202B43, 11, false);
        c.setTextIsSelectable(true);
        return c;
    }

    private void recurrence(LinearLayout parent, Incident incident, java.util.function.Consumer<String> previous) {
        if (incident.previousIncidentId.isEmpty()) {
            return;
        }
        LinearLayout panel = card(activity);
        round(panel, 0xFFFFF7EA, 17, true);
        panel.addView(pill(activity, activity.getString(R.string.incident_recurrence_badge), AMBER, 0xFFFFE9C5),
                lp(activity, -2, -2));
        gap(panel, 10);
        panel.addView(text(activity,
                activity.getString(R.string.incident_recurrence_explanation, incident.previousIncidentId), 14, INK,
                true));
        gap(panel, 7);
        panel.addView(muted(activity, activity.getString(R.string.incident_recurrence_hint)));
        gap(panel, 12);
        panel.addView(
                button(activity, activity.getString(R.string.incident_recurrence_link, incident.previousIncidentId),
                        false, () -> previous.accept(incident.previousIncidentId)));
        addCard(parent, panel);
    }

    private void spikeSnapshot(LinearLayout parent, Incident incident) {
        if (incident.latestSpikeAt <= 0 || incident.latestSpikeCount < 2 || incident.spikeWindowSeconds < 1) {
            return;
        }
        LinearLayout panel = card(activity);
        round(panel, 0xFFFFF7EA, 17, true);
        panel.addView(pill(activity, activity.getString(R.string.spike_latest), AMBER, 0xFFFFE9C5),
                lp(activity, -2, -2));
        gap(panel, 10);
        panel.addView(text(activity,
                SpikeNotifications.summary(activity, incident.latestSpikeCount, incident.spikeWindowSeconds), 18, INK,
                true));
        gap(panel, 6);
        panel.addView(muted(activity, date(incident.latestSpikeAt)));
        addCard(parent, panel);
    }

    private void reminderSnapshot(LinearLayout parent, Incident incident) {
        if (incident.lastReminderAt <= 0 || incident.statusChangedAt <= 0 || !incident.open()) {
            return;
        }
        LinearLayout panel = card(activity);
        panel.addView(pill(activity, activity.getString(R.string.reminder_latest), BRAND, SOFT), lp(activity, -2, -2));
        gap(panel, 10);
        panel.addView(text(activity,
                ReminderNotifications.summary(activity, "Mới".equals(incident.status) ? "UNCLAIMED" : "IN_PROGRESS",
                        incident.statusChangedAt, incident.lastReminderAt, incident.owner), 14, INK, true));
        gap(panel, 6);
        panel.addView(muted(activity, date(incident.lastReminderAt)));
        addCard(parent, panel);
    }

    private void toast(String s) {
        UiToast.makeText(activity, s, Toast.LENGTH_LONG).show();
    }

    static String date(long value) {
        return new SimpleDateFormat("HH:mm · dd/MM/yyyy", Locale.getDefault()).format(new Date(value));
    }

    private String shortException(String full) {
        return full.substring(full.lastIndexOf('.') + 1);
    }
}

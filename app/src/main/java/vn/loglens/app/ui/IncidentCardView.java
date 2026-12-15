package vn.loglens.app.ui;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.drawable.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;

import java.util.*;

import static vn.loglens.app.ui.MonitorUi.*;

import vn.loglens.app.R;
import vn.loglens.app.monitor.*;

/**
 * Project, deployment environment and source-reported code author share the first line.
 */
final class IncidentCardView {
    private IncidentCardView() {
    }

    static void add(Activity activity, LinearLayout parent, Incident incident, Runnable open) {
        boolean read = IncidentReadState.read(activity, incident);
        LinearLayout card = card(activity);
        round(card, read ? WHITE : UNREAD, 17, true);
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(WHITE);
        mask.setCornerRadius(dp(activity, 17));
        card.setForeground(new RippleDrawable(ColorStateList.valueOf(0x245658E8), null, mask));
        LinearLayout identity = row(activity);
        TextView project = pill(activity, ProjectCatalog.display(incident), BRAND, SOFT);
        project.setSingleLine(true);
        project.setEllipsize(TextUtils.TruncateAt.END);
        project.setMaxWidth(dp(activity, 91));
        project.setTooltipText(ProjectCatalog.display(incident));
        project.setOnClickListener(view -> open.run());
        identity.addView(project);
        String environment = incident.environment == null ? "" : incident.environment.toUpperCase(Locale.ROOT);
        if (environment.equals("PRO") || environment.equals("PROD")) {
            environment = "PRODUCTION";
        }
        int envColor = environment.equals("PRODUCTION") ? RED : environment.equals("STAGING") ? AMBER : BRAND;
        TextView env = pill(activity, environment, envColor,
                environment.equals("PRODUCTION") ? 0xFFFFEEF2 : environment.equals("STAGING") ? 0xFFFFF4E5 : SOFT);
        LinearLayout.LayoutParams environmentParams = lp(activity, -2, -2);
        environmentParams.leftMargin = dp(activity, 5);
        identity.addView(env, environmentParams);
        LinearLayout author = row(activity);
        ImageView person = new ImageView(activity);
        person.setImageResource(R.drawable.ic_auth_user);
        person.setColorFilter(MUTED);
        author.addView(person, lp(activity, 14, 14));
        String authorName = ProjectCatalog.author(incident);
        TextView name = text(activity, authorName, 11, INK, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setPadding(dp(activity, 4), 0, 0, 0);
        author.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        author.setTooltipText(activity.getString(R.string.incidents_author, authorName));
        author.setOnClickListener(view -> open.run());
        author.setContentDescription(activity.getString(R.string.incidents_author, authorName));
        LinearLayout.LayoutParams authorParams = new LinearLayout.LayoutParams(0, -2, 1);
        authorParams.leftMargin = dp(activity, 8);
        identity.addView(author, authorParams);
        card.addView(identity);
        gap(card, 13);
        if (!incident.previousIncidentId.isEmpty()) {
            card.addView(pill(activity, activity.getString(R.string.incident_recurrence_badge), AMBER, 0xFFFFF4E5),
                    lp(activity, -2, -2));
            gap(card, 9);
        }
        String level = incident.hasAnalysisResult() ? incident.analysis.severity : "Chưa phân loại";
        int color = severityColor(level), fill = level.equals("Nghiêm trọng") ? 0xFFFFEEF2 : level.equals(
                "Cao") ? 0xFFFFF4E5 : level.equals("Thấp") ? 0xFFE8F7F1 : level.equals(
                "Chưa phân loại") ? CANVAS : SOFT;
        LinearLayout state = row(activity);
        state.addView(pill(activity,
                level.equals("Thấp") ? activity.getString(R.string.dashboard_level_low) : UiText.text(activity, level),
                color, fill));
        state.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1));
        state.addView(StatusBadge.create(activity, incident.status));
        card.addView(state);
        gap(card, 9);
        String exception = incident.analysis.exception == null ||
                incident.analysis.exception.isEmpty() ? "Exception" : incident.analysis.exception;
        String shortName = exception.substring(exception.lastIndexOf('.') + 1);
        TextView title = text(activity, shortName, 17, INK, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(title);
        gap(card, 6);
        if (incident.service != null && !incident.service.isEmpty() &&
                !incident.service.equalsIgnoreCase(incident.project)) {
            TextView function = text(activity, incident.service, 12, BRAND, true);
            function.setSingleLine(true);
            function.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(function);
            gap(card, 6);
        }
        TextView summary = muted(activity,
                incident.hasAnalysisResult() ? incident.analysis.summary : activity.getString(
                        R.string.incidents_pending_analysis));
        summary.setMaxLines(2);
        summary.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(summary);
        gap(card, 13);
        LinearLayout footer = row(activity);
        long time = ProjectCatalog.eventTime(incident);
        TextView latest = text(activity, relative(activity, time), 10, MUTED, false);
        latest.setTooltipText(
                time <= 0 ? "" : new java.text.SimpleDateFormat("HH:mm · dd/MM/yyyy", Locale.getDefault()).format(
                        new Date(time)));
        latest.setOnClickListener(view -> open.run());
        footer.addView(latest, new LinearLayout.LayoutParams(0, -2, 1));
        footer.addView(pill(activity, activity.getString(R.string.incidents_occurrences,
                        java.text.NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(incident.occurrences)),
                incident.occurrences > 1 ? BRAND : MUTED, incident.occurrences > 1 ? SOFT : CANVAS));
        TextView arrow = text(activity, "›", 21, MUTED, false);
        arrow.setPadding(dp(activity, 10), 0, 0, 0);
        footer.addView(arrow);
        card.addView(footer);
        card.setFocusable(true);
        card.setContentDescription(ProjectCatalog.display(incident) + ", " + environment + ", " +
                activity.getString(R.string.incidents_author, authorName) + ", " + shortName + ", " +
                UiText.text(activity, level) + ", " + UiText.text(activity, incident.status) + ", " +
                activity.getString(read ? R.string.incident_read : R.string.incident_unread));
        card.setOnClickListener(view -> open.run());
        addCard(parent, card);
    }

    private static String relative(Activity activity, long timestamp) {
        if (timestamp <= 0) {
            return UiText.text(activity, "Chưa ghi nhận");
        }
        long minutes = Math.max(0, (System.currentTimeMillis() - timestamp) / 60000);
        return minutes == 0 ? activity.getString(R.string.incidents_now) :
                minutes < 60 ? activity.getString(R.string.incidents_minutes, minutes) :
                        minutes < 1440 ? activity.getString(R.string.incidents_hours,
                                minutes / 60) : new java.text.SimpleDateFormat("dd/MM HH:mm",
                                Locale.getDefault()).format(new Date(timestamp));
    }
}

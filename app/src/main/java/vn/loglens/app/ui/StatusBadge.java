package vn.loglens.app.ui;

import android.content.Context;
import android.view.Gravity;
import android.widget.*;

import java.util.Locale;

import static vn.loglens.app.ui.MonitorUi.*;

import vn.loglens.app.R;

/**
 * Resolution status is a filled icon badge, distinct from the softer severity label.
 */
final class StatusBadge {
    private StatusBadge() {
    }

    static LinearLayout create(Context context, String value) {
        String raw = value == null ? "" : value.trim(), status = raw.toUpperCase(Locale.ROOT);
        int color, icon, label;
        switch (status) {
            case "1":
            case "NEW":
            case "MỚI":
            case "CHƯA XỬ LÝ":
                color = 0xFF2563EB;
                icon = R.drawable.ic_status_new;
                label = R.string.status_new;
                break;
            case "2":
            case "IN_PROGRESS":
            case "ĐANG XỬ LÝ":
                color = 0xFFB45309;
                icon = R.drawable.ic_status_progress;
                label = R.string.status_in_progress;
                break;
            case "3":
            case "RESOLVED":
            case "ĐÃ XỬ LÝ":
                color = 0xFF087F5B;
                icon = R.drawable.ic_status_done;
                label = R.string.status_resolved;
                break;
            default:
                color = 0xFF64748B;
                icon = R.drawable.ic_status_new;
                label = 0;
        }
        String caption =
                label == 0 ? UiText.text(context, raw.isEmpty() ? "Chưa xác định" : raw) : context.getString(label);
        LinearLayout badge = row(context);
        badge.setGravity(Gravity.CENTER);
        badge.setMinimumHeight(dp(context, 30));
        badge.setPadding(dp(context, 10), dp(context, 6), dp(context, 10), dp(context, 6));
        round(badge, color, 10, false);
        ImageView symbol = new ImageView(context);
        symbol.setImageResource(icon);
        symbol.setColorFilter(WHITE);
        symbol.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        badge.addView(symbol, lp(context, 14, 14));
        TextView title = text(context, caption, 11, WHITE, true);
        title.setGravity(Gravity.CENTER);
        title.setSingleLine(true);
        LinearLayout.LayoutParams params = lp(context, -2, -2);
        params.leftMargin = dp(context, 5);
        badge.addView(title, params);
        badge.setContentDescription(context.getString(R.string.status_description, caption));
        return badge;
    }
}

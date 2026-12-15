package vn.loglens.app.ui;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;

import static vn.loglens.app.ui.MonitorUi.*;

/**
 * Unread count wraps its text instead of clipping scaled fonts into a fixed-height box.
 */
final class UnreadBadge {
    private UnreadBadge() {
    }

    static TextView create(Context context, long count) {
        TextView badge = text(context, count > 99 ? "99+" : Long.toString(count), 10, WHITE, true);
        badge.setGravity(Gravity.CENTER);
        badge.setSingleLine(true);
        badge.setIncludeFontPadding(false);
        badge.setLineSpacing(0, 1);
        badge.setMinWidth(dp(context, 19));
        badge.setMinHeight(dp(context, 19));
        badge.setPadding(dp(context, 4), dp(context, 2), dp(context, 4), dp(context, 2));
        GradientDrawable background = new GradientDrawable();
        background.setColor(RED);
        background.setCornerRadius(dp(context, 100));
        background.setStroke(dp(context, 1), WHITE);
        badge.setBackground(background);
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        badge.setFocusable(false);
        badge.setClickable(false);
        return badge;
    }
}

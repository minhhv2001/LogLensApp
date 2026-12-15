package vn.loglens.app.ui;

import android.app.AlertDialog;
import android.content.*;

/**
 * Translates displayed choices while callbacks retain their original item indices and values.
 */
final class UiDialog extends AlertDialog.Builder {
    UiDialog(Context context) {
        super(context);
    }

    UiDialog(Context context, int theme) {
        super(context, theme);
    }

    @Override
    public AlertDialog create() {
        AlertDialog dialog = super.create();
        dialog.setOnShowListener(value -> {
            for (int which : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL}) {
                android.widget.Button button = dialog.getButton(which);
                if (button != null) {
                    MonitorUi.feedback(button, android.graphics.Color.TRANSPARENT, 10);
                }
            }
        });
        return dialog;
    }

    @Override
    public UiDialog setTitle(CharSequence title) {
        super.setTitle(UiText.text(getContext(), title));
        return this;
    }

    @Override
    public UiDialog setMessage(CharSequence message) {
        super.setMessage(UiText.text(getContext(), message));
        return this;
    }

    @Override
    public UiDialog setPositiveButton(CharSequence text, DialogInterface.OnClickListener listener) {
        super.setPositiveButton(UiText.text(getContext(), text), listener);
        return this;
    }

    @Override
    public UiDialog setNegativeButton(CharSequence text, DialogInterface.OnClickListener listener) {
        super.setNegativeButton(UiText.text(getContext(), text), listener);
        return this;
    }

    @Override
    public UiDialog setNeutralButton(CharSequence text, DialogInterface.OnClickListener listener) {
        super.setNeutralButton(UiText.text(getContext(), text), listener);
        return this;
    }

    @Override
    public UiDialog setItems(CharSequence[] items, DialogInterface.OnClickListener listener) {
        super.setItems(UiText.items(getContext(), items), listener);
        return this;
    }

    @Override
    public UiDialog setSingleChoiceItems(CharSequence[] items, int selected, DialogInterface.OnClickListener listener) {
        super.setSingleChoiceItems(UiText.items(getContext(), items), selected, listener);
        return this;
    }
}

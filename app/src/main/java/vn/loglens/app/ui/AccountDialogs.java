package vn.loglens.app.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Toast;
import org.json.JSONObject;

import static vn.loglens.app.ui.MonitorUi.*;

import vn.loglens.app.monitor.RememberedLogin;
import vn.loglens.app.monitor.ServerClient;
import vn.loglens.app.monitor.ServerConfig;

/**
 * Account forms only retain the returned session; passwords and OTP are never saved in preferences.
 */
final class AccountDialogs {
    private final Activity activity;
    private final Runnable changed;

    private interface Work {
        JSONObject run(ServerClient client) throws Exception;
    }

    AccountDialogs(Activity activity, Runnable changed) {
        this.activity = activity;
        this.changed = changed;
    }

    void show() {
        if (ServerConfig.hasSession(activity)) {
            profile();
        } else {
            login();
        }
    }

    private LinearLayout form() {
        LinearLayout form = column(activity);
        pad(form, 20);
        return form;
    }

    private EditText field(LinearLayout form, String hint, boolean secret) {
        EditText value = input(activity, hint, "", false);
        value.setSingleLine(true);
        value.setSaveEnabled(false);
        if (secret) {
            value.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        }
        form.addView(value, lp(activity, -1, 52));
        gap(form, 10);
        return value;
    }

    private EditText code(LinearLayout form) {
        EditText value = field(form, "Mã OTP 6 số", false);
        value.setInputType(InputType.TYPE_CLASS_NUMBER);
        value.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        return value;
    }

    private AlertDialog dialog(String title, LinearLayout form, String action) {
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(form);
        AlertDialog dialog = new UiDialog(activity).setTitle(title).setView(scroll).setNegativeButton("Đóng", null)
                .setPositiveButton(action, null).create();
        dialog.show();
        return dialog;
    }

    private void execute(AlertDialog dialog, Work work, boolean saveSession, boolean close, String success,
            Runnable after) {
        execute(dialog, work, saveSession, close, success, after, null);
    }

    private void execute(AlertDialog dialog, Work work, boolean saveSession, boolean close, String success,
            Runnable after, OtpSendButton sending) {
        if (!dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled() || (sending != null && !sending.canSend())) {
            return;
        }
        final ServerClient client;
        try {
            client = new ServerClient(activity);
        } catch (RuntimeException invalid) {
            UiToast.makeText(activity, "Cấu hình kết nối chưa hợp lệ.", Toast.LENGTH_LONG).show();
            return;
        }
        if (sending != null) {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        }
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
        dialog.setCancelable(false);
        if (sending != null) {
            sending.start();
        } else {
            UiBusy.show(dialog.getButton(AlertDialog.BUTTON_POSITIVE),
                    activity.getString(vn.loglens.app.R.string.action_processing));
        }
        new Thread(() -> {
            try {
                JSONObject response = work.run(client);
                if (sending != null) {
                    sending.sent();
                }
                activity.runOnUiThread(() -> {
                    if (activity.isDestroyed() || !dialog.isShowing()) {
                        return;
                    }
                    dialog.setCancelable(true);
                    UiBusy.hide(dialog.getButton(AlertDialog.BUTTON_POSITIVE));
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                    dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);
                    if (sending != null) {
                        sending.finish(null);
                    }
                    if (!client.isCurrent(activity)) {
                        UiToast.makeText(activity, "Cấu hình hoặc phiên đăng nhập đã thay đổi. Thực hiện lại thao tác.",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    try {
                        if (saveSession) {
                            ServerConfig.session(activity, response);
                        }
                        if (!success.isEmpty()) {
                            UiToast.makeText(activity, success, Toast.LENGTH_LONG).show();
                        }
                        if (close) {
                            dialog.dismiss();
                        }
                        if (after != null) {
                            after.run();
                        }
                        changed.run();
                    } catch (Exception invalid) {
                        UiToast.makeText(activity, "Server trả phiên đăng nhập thiếu dữ liệu.", Toast.LENGTH_LONG)
                                .show();
                    }
                });
            } catch (Exception failure) {
                activity.runOnUiThread(() -> {
                    if (activity.isDestroyed() || !dialog.isShowing()) {
                        return;
                    }
                    dialog.setCancelable(true);
                    UiBusy.hide(dialog.getButton(AlertDialog.BUTTON_POSITIVE));
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                    dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);
                    if (sending != null) {
                        sending.finish(failure);
                    }
                    UiToast.makeText(activity,
                            failure instanceof ServerClient.ApiException ? failure.getMessage() : "Chưa kết nối được server. Kiểm tra kết nối rồi thử lại.",
                            Toast.LENGTH_LONG).show();
                });
            }
        }, "loglens-account").start();
    }

    private void otpButton(LinearLayout form, AlertDialog dialog, String recipient, Work request, String success) {
        OtpSendButton sending = new OtpSendButton(activity, recipient);
        sending.setOnClickListener(view -> execute(dialog, request, false, false, success, null, sending));
        form.addView(sending, lp(activity, -1, -2));
        gap(form, 7);
        form.addView(muted(activity, activity.getString(vn.loglens.app.R.string.otp_timing_hint)));
    }

    private void login() {
        Intent next = new Intent(activity, LoginActivity.class).putExtra(LoginActivity.EXTRA_REAUTHENTICATE,
                ServerConfig.hasSession(activity));
        LoginActivity.copyNotification(activity.getIntent(), next);
        if (!ServerConfig.hasSession(activity)) {
            next.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        }
        activity.startActivity(next);
        if (!ServerConfig.hasSession(activity)) {
            activity.finish();
        }
    }

    private void profile() {
        JSONObject profile = ServerConfig.profile(activity);
        new UiDialog(activity).setTitle(profile.optString("name", "Tài khoản Dev"))
                .setItems(new String[]{"Đổi mật khẩu & xác thực email", "Xác thực email " +
                                (profile.optBoolean("emailVerified") ? "(đã xác thực)" : ""), "Đăng nhập lại", "Đăng xuất"},
                        (dialog, n) -> {
                            if (n == 0) {
                                changePassword();
                            } else if (n == 1) {
                                verifyEmail();
                            } else if (n == 2) {
                                login();
                            } else {
                                logout();
                            }
                        }).setNegativeButton("Đóng", null).show();
    }

    void changePassword() {
        LinearLayout form = form();
        form.addView(muted(activity,
                "Mã xác nhận gửi đến " + ServerConfig.profile(activity).optString("email", "email đã đăng ký") +
                        ". Mật khẩu mới: từ 10 ký tự, có chữ hoa, chữ thường và số."));
        gap(form, 10);
        EditText current = field(form, "Mật khẩu hiện tại", true), next = field(form, "Mật khẩu mới",
                true), confirm = field(form, "Nhập lại mật khẩu mới", true), code = code(form);
        AlertDialog dialog = dialog("Đổi mật khẩu", form, "Đổi mật khẩu");
        otpButton(form, dialog, ServerConfig.profile(activity).optString("email"),
                api -> api.auth("passwordCode", null), "Đã gửi mã OTP. Mã có hiệu lực 10 phút.");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String old = current.getText().toString(), password = next.getText().toString(), otp = code.getText()
                    .toString();
            if (!password.equals(confirm.getText().toString())) {
                confirm.setError("Mật khẩu nhập lại chưa khớp");
                return;
            }
            if (!otp.matches("[0-9]{6}")) {
                code.setError("Nhập mã OTP gồm 6 số từ email");
                return;
            }
            execute(dialog, api -> api.auth("passwordChange",
                            new JSONObject().put("currentPassword", old).put("newPassword", password).put("code", otp)), true,
                    true, "Đã đổi mật khẩu và xác thực email", () -> RememberedLogin.clear(activity));
        });
        dialog.setOnDismissListener(d -> {
            current.setText("");
            next.setText("");
            confirm.setText("");
            code.setText("");
        });
    }

    void verifyEmail() {
        LinearLayout form = form();
        form.addView(muted(activity, "Email: " + ServerConfig.profile(activity).optString("email")));
        gap(form, 10);
        EditText code = code(form);
        AlertDialog dialog = dialog("Xác thực email", form, "Xác thực");
        otpButton(form, dialog, ServerConfig.profile(activity).optString("email"), api -> api.auth("emailCode", null),
                "Đã gửi mã xác thực email");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String otp = code.getText().toString();
            if (!otp.matches("[0-9]{6}")) {
                code.setError("Nhập mã OTP 6 số");
                return;
            }
            execute(dialog, api -> api.auth("emailVerify", new JSONObject().put("code", otp)), true, true,
                    "Đã xác thực email", null);
        });
        dialog.setOnDismissListener(d -> code.setText(""));
    }

    void forgot() {
        LinearLayout form = form();
        form.addView(muted(activity, "Nhập email đã đăng ký với tài khoản Dev để nhận OTP đặt lại mật khẩu."));
        gap(form, 10);
        EditText email = field(form, "Email đã đăng ký", false);
        email.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        AlertDialog dialog = dialog("Quên mật khẩu", form, "Gửi mã OTP");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String address = email.getText().toString().trim();
            if (!android.util.Patterns.EMAIL_ADDRESS.matcher(address).matches()) {
                email.setError("Nhập email hợp lệ");
                return;
            }
            execute(dialog, api -> api.auth("passwordForgot", new JSONObject().put("email", address)), false, true,
                    "Nếu email hợp lệ, mã OTP sẽ được gửi. Kiểm tra cả thư rác.", () -> {
                        OtpSendButton.rememberSent(activity, address);
                        reset(address);
                    });
        });
    }

    private void reset(String email) {
        LinearLayout form = form();
        form.addView(muted(activity, "Email: " + email +
                ". OTP có hiệu lực 10 phút. Mật khẩu mới từ 10 ký tự, có chữ hoa, chữ thường và số."));
        gap(form, 10);
        EditText code = code(form), next = field(form, "Mật khẩu mới", true), confirm = field(form, "Nhập lại mật khẩu",
                true);
        AlertDialog dialog = dialog("Đặt lại mật khẩu", form, "Lưu mật khẩu mới");
        otpButton(form, dialog, email, api -> api.auth("passwordForgot", new JSONObject().put("email", email)),
                "Nếu email hợp lệ, mã OTP đã được gửi");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String password = next.getText().toString(), otp = code.getText().toString();
            if (!password.equals(confirm.getText().toString())) {
                confirm.setError("Mật khẩu nhập lại chưa khớp");
                return;
            }
            if (!otp.matches("[0-9]{6}")) {
                code.setError("Nhập mã OTP 6 số");
                return;
            }
            execute(dialog, api -> api.auth("passwordReset",
                            new JSONObject().put("email", email).put("code", otp).put("newPassword", password)), false, true,
                    "Đã đặt lại mật khẩu. Đăng nhập bằng mật khẩu mới.", () -> {
                        RememberedLogin.clear(activity);
                        ServerConfig.clearSession(activity);
                        login();
                    });
        });
        dialog.setOnDismissListener(d -> {
            code.setText("");
            next.setText("");
            confirm.setText("");
        });
    }

    void logout() {
        LinearLayout form = form();
        form.addView(muted(activity, "Đăng xuất sẽ thu hồi các phiên đăng nhập cũ của tài khoản."));
        AlertDialog dialog = dialog("Đăng xuất", form, "Đăng xuất");
        form.addView(button(activity, "Xóa phiên trên thiết bị này", false, () -> {
            ServerConfig.clearSession(activity);
            dialog.dismiss();
            changed.run();
        }));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(
                v -> execute(dialog, api -> api.auth("logout", null), false, true, "Đã đăng xuất",
                        () -> ServerConfig.clearSession(activity)));
    }
}

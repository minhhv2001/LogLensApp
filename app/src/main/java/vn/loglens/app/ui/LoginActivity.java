package vn.loglens.app.ui;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import org.json.JSONObject;
import vn.loglens.app.R;
import vn.loglens.app.monitor.*;

/**
 * Full-screen login with an explicit encrypted remember-password option; no password in instance state.
 */
public final class LoginActivity extends PreferenceActivity {
    static final String EXTRA_REAUTHENTICATE = "loglens.reauthenticate";
    private EditText username;
    private EditText password;
    private CheckBox remember;
    private TextView error;
    private Button submit;
    private View forgot;
    private View eye;
    private ProgressBar progress;
    private boolean busy;
    private boolean passwordVisible;
    private int requestVersion;
    private AccountDialogs accounts;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        if (ServerConfig.hasSession(this) && !getIntent().getBooleanExtra(EXTRA_REAUTHENTICATE, false)) {
            openMain();
            return;
        }
        setContentView(R.layout.activity_login);
        AuthUi.insets(this, findViewById(R.id.login_root));
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE |
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        username = findViewById(R.id.login_username);
        password = findViewById(R.id.login_password);
        remember = findViewById(R.id.login_remember);
        error = findViewById(R.id.login_error);
        submit = findViewById(R.id.login_submit);
        progress = findViewById(R.id.login_progress);
        forgot = findViewById(R.id.login_forgot);
        eye = findViewById(R.id.login_password_toggle);
        username.setSaveEnabled(false);
        password.setSaveEnabled(false);
        username.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(100)});
        password.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(256)});
        remember.setSaveEnabled(false);
        RememberedLogin.Credentials saved = RememberedLogin.load(this);
        String initialUser = state != null ? state.getString("username", saved == null ? "" : saved.username) :
                saved == null ? "" : saved.username;
        boolean rememberChoice = state != null ? state.getBoolean("remember", saved != null) : saved != null;
        username.setText(initialUser);
        remember.setChecked(rememberChoice);
        if (saved != null && rememberChoice && initialUser.equals(saved.username)) {
            password.setText(saved.password);
        }
        remember.setOnCheckedChangeListener((button, checked) -> {
            if (!checked && !RememberedLogin.clear(this)) {
                remember.setChecked(true);
                UiToast.makeText(this, R.string.auth_forget_failed, Toast.LENGTH_LONG).show();
            }
        });
        username.setOnFocusChangeListener(
                (v, focus) -> findViewById(R.id.login_username_container).setActivated(focus));
        password.setOnFocusChangeListener(
                (v, focus) -> findViewById(R.id.login_password_container).setActivated(focus));
        eye.setOnClickListener(v -> {
            passwordVisible = !passwordVisible;
            int cursor = password.getSelectionStart();
            password.setInputType(InputType.TYPE_CLASS_TEXT |
                    (passwordVisible ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD : InputType.TYPE_TEXT_VARIATION_PASSWORD));
            password.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL));
            if (cursor >= 0) {
                password.setSelection(Math.min(cursor, password.length()));
            }
            ((ImageButton) eye).setImageResource(passwordVisible ? R.drawable.ic_auth_eye_off : R.drawable.ic_auth_eye);
            eye.setContentDescription(
                    getString(passwordVisible ? R.string.auth_hide_password : R.string.auth_show_password));
        });
        accounts = new AccountDialogs(this, () -> {
        });
        forgot.setOnClickListener(v -> {
            hideKeyboard();
            accounts.forgot();
        });
        submit.setOnClickListener(v -> login());
        password.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_DONE) {
                login();
                return true;
            }
            return false;
        });
        username.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_NEXT) {
                password.requestFocus();
                return true;
            }
            return false;
        });
    }

    private void login() {
        if (busy) {
            return;
        }
        String user = username.getText().toString().trim(), secret = password.getText().toString();
        final boolean rememberChoice = remember.isChecked();
        error.setVisibility(View.GONE);
        if (user.isEmpty()) {
            username.setError(getString(R.string.auth_username_required));
            username.requestFocus();
            return;
        }
        if (secret.isEmpty()) {
            password.setError(getString(R.string.auth_password_required));
            password.requestFocus();
            return;
        }
        hideKeyboard();
        setBusy(true);
        final int version = ++requestVersion;
        final ServerClient api;
        try {
            api = new ServerClient(this);
        } catch (RuntimeException invalid) {
            showFailure(getString(R.string.auth_connection_failed));
            return;
        }
        new Thread(() -> {
            try {
                JSONObject response = api.auth("login", new JSONObject().put("username", user).put("password", secret));
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || version != requestVersion) {
                        return;
                    }
                    if (!api.isCurrent(this)) {
                        showFailure(getString(R.string.auth_session_changed));
                        return;
                    }
                    try {
                        ServerConfig.session(this, response);
                        if (!RememberedLogin.save(this, api.baseUrl(), user, secret, rememberChoice)) {
                            UiToast.makeText(this, R.string.auth_remember_failed, Toast.LENGTH_LONG).show();
                        }
                        password.setText("");
                        PushSupport.resume(this);
                        openMain();
                    } catch (Exception invalid) {
                        showFailure(getString(R.string.auth_session_invalid));
                    }
                });
            } catch (Exception failure) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || version != requestVersion) {
                        return;
                    }
                    String message = failure instanceof ServerClient.ApiException ? failure.getMessage() : getString(
                            R.string.auth_connection_failed);
                    showFailure(TextUtils.isEmpty(message) ? getString(R.string.auth_login_failed) : message);
                });
            }
        }, "loglens-login").start();
    }

    private void setBusy(boolean value) {
        busy = value;
        submit.setEnabled(!value);
        username.setEnabled(!value);
        password.setEnabled(!value);
        remember.setEnabled(!value);
        forgot.setEnabled(!value);
        eye.setEnabled(!value);
        progress.setVisibility(value ? View.VISIBLE : View.GONE);
        submit.setText(value ? R.string.auth_logging_in : R.string.auth_sign_in);
    }

    private void showFailure(String message) {
        setBusy(false);
        error.setText(UiText.text(this, message));
        error.setVisibility(View.VISIBLE);
        error.announceForAccessibility(message);
    }

    private void hideKeyboard() {
        View focus = getCurrentFocus();
        if (focus != null) {
            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(
                    focus.getWindowToken(), 0);
        }
    }

    private void openMain() {
        Intent next = new Intent(this, MainActivity.class).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        copyNotification(getIntent(), next);
        startActivity(next);
        finish();
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    static void copyNotification(Intent source, Intent destination) {
        if (source == null) {
            return;
        }
        for (String key : new String[]{IncidentNotifications.EXTRA_INCIDENT, IncidentNotifications.EXTRA_SERVER}) {
            String value = source.getStringExtra(key);
            if (value != null) {
                destination.putExtra(key, value);
            }
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        if (username != null) {
            out.putString("username", username.getText().toString());
        }
        if (remember != null) {
            out.putBoolean("remember", remember.isChecked());
        }
        super.onSaveInstanceState(out);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshAppearance();
    }

    @Override
    protected void onDestroy() {
        requestVersion++;
        if (password != null) {
            password.setText("");
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (!busy) {
            super.onBackPressed();
        }
    }
}

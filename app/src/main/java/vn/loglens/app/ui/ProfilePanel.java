package vn.loglens.app.ui;

import android.app.*;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.media.ExifInterface;
import android.net.Uri;
import android.text.InputFilter;
import android.text.InputType;
import android.view.*;
import android.widget.*;

import java.io.*;
import java.text.*;
import java.util.*;

import org.json.JSONObject;

import static vn.loglens.app.ui.MonitorUi.*;

import vn.loglens.app.R;
import vn.loglens.app.monitor.*;

/**
 * Personal profile uses the signed-in developer and server-side work counts.
 */
final class ProfilePanel {
    interface Actions {
        void password();

        void verifyEmail();

        void logout();

        void settings();
    }

    private interface Work {
        JSONObject run(ServerClient api) throws Exception;
    }

    private static final int PICK_AVATAR = 61;

    private static final class ImageProblem extends IOException {
        ImageProblem() {
            super("Không xử lý được ảnh. Chọn ảnh khác, tối đa 12 MB.");
        }
    }

    private final Activity activity;
    private final Runnable redraw;
    private final Actions actions;
    private JSONObject data;
    private String scope = "";
    private String error = "";
    private String loadingText = "";
    private String avatarKey = "";
    private Bitmap avatar;
    private boolean busy;
    private boolean requested;
    private boolean visible;
    private boolean closed;
    private int version;
    private long attemptedAt;

    ProfilePanel(Activity activity, Runnable redraw, Actions actions) {
        this.activity = activity;
        this.redraw = redraw;
        this.actions = actions;
    }

    void invalidate() {
        requested = false;
    }

    void pause() {
        visible = false;
    }

    void close() {
        closed = true;
        version++;
        avatar = null;
    }

    void render(LinearLayout parent) {
        visible = true;
        String current = ServerConfig.notificationScope(activity);
        if (!scope.equals(current)) {
            scope = current;
            data = null;
            avatar = null;
            avatarKey = "";
            requested = false;
            busy = false;
            error = "";
            version++;
        }
        if (!busy && (!requested || System.currentTimeMillis() - attemptedAt > 60000)) {
            load();
        }
        JSONObject profile = data == null ? ServerConfig.profile(activity) : data;
        hero(parent, profile);
        LinearLayout state = row(activity);
        TextView status = text(activity,
                busy ? loadingText : !error.isEmpty() ? "Chưa cập nhật được hồ sơ" : "Thông tin tài khoản của bạn", 12,
                !error.isEmpty() ? RED : MUTED, false);
        if (busy) {
            ProgressBar progress = new ProgressBar(activity);
            progress.setIndeterminateTintList(ColorStateList.valueOf(BRAND));
            LinearLayout.LayoutParams spinner = lp(activity, 19, 19);
            spinner.rightMargin = dp(activity, 8);
            state.addView(progress, spinner);
        }
        state.addView(status, new LinearLayout.LayoutParams(0, -2, 1));
        TextView refresh = button(activity, "Làm mới", false, () -> {
            requested = false;
            load();
            changed();
        });
        refresh.setTextSize(11);
        refresh.setEnabled(!busy);
        state.addView(refresh);
        parent.addView(state);
        gap(parent, 12);
        if (!error.isEmpty()) {
            TextView warning = text(activity, error, 13, RED, false);
            parent.addView(warning);
            gap(parent, 12);
        }
        LinearLayout information = card(activity);
        information.addView(label(activity, "THÔNG TIN CÁ NHÂN"));
        gap(information, 14);
        information(information, R.drawable.ic_auth_user, "Mã Dev", value(profile, "code"));
        information(information, R.drawable.ic_auth_user, "Tên đăng nhập", value(profile, "username"));
        information(information, R.drawable.ic_profile_mail, "Email", value(profile, "email"));
        information(information, R.drawable.ic_profile_phone, "Số điện thoại", value(profile, "phoneNumber"));
        information(information, R.drawable.ic_auth_user, "Vai trò", role(profile));
        information(information, R.drawable.ic_profile_calendar, "Tham gia từ", date(profile.optLong("createdAt", 0)));
        information(information, R.drawable.ic_profile_calendar, "Đăng nhập gần nhất",
                date(profile.optLong("lastLoginAt", 0)));
        addCard(parent, information);
        LinearLayout account = card(activity);
        account.addView(label(activity, "TÀI KHOẢN"));
        gap(account, 8);
        action(account, R.drawable.ic_auth_lock, "Đổi mật khẩu", "Xác nhận bằng mã OTP email", actions::password);
        boolean verified = profile.optBoolean("emailVerified", false);
        action(account, R.drawable.ic_profile_mail, "Xác thực email",
                verified ? "Email đã được xác thực" : "Xác nhận email nhận mã OTP",
                verified ? null : actions::verifyEmail);
        action(account, R.drawable.ic_profile_settings, "Cài đặt", "Thông báo, ngôn ngữ và cỡ chữ", actions::settings);
        addCard(parent, account);
        TextView logout = button(activity, "Đăng xuất", false, actions::logout);
        logout.setTextColor(RED);
        feedback(logout, 0xFFFFEEF2, 14);
        logout.setEnabled(!busy);
        parent.addView(logout);
        gap(parent, 10);
    }

    private void hero(LinearLayout parent, JSONObject profile) {
        LinearLayout hero = column(activity);
        pad(hero, 21);
        GradientDrawable gradient = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF735AE8, 0xFF5658E8, 0xFF4546C7});
        gradient.setCornerRadius(dp(activity, 24));
        hero.setBackground(gradient);
        LinearLayout top = row(activity);
        TextView heading = text(activity, "Cá nhân", 17, WHITE, true);
        top.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        TextView edit = text(activity, "Chỉnh sửa", 12, WHITE, true);
        edit.setGravity(Gravity.CENTER);
        edit.setMinHeight(dp(activity, 44));
        edit.setPadding(dp(activity, 13), 0, dp(activity, 13), 0);
        feedback(edit, 0x22FFFFFF, 12);
        edit.setOnClickListener(v -> edit());
        edit.setEnabled(!busy);
        top.addView(edit);
        hero.addView(top);
        gap(hero, 18);
        FrameLayout picture = new FrameLayout(activity);
        LinearLayout.LayoutParams pp = lp(activity, 112, 112);
        pp.gravity = Gravity.CENTER_HORIZONTAL;
        hero.addView(picture, pp);
        AvatarView photo = new AvatarView(value(profile, "name"), bitmap(value(profile, "avatarImage")));
        FrameLayout.LayoutParams photoParams = new FrameLayout.LayoutParams(dp(activity, 100), dp(activity, 100),
                Gravity.CENTER);
        picture.addView(photo, photoParams);
        ImageView camera = new ImageView(activity);
        camera.setImageResource(R.drawable.ic_profile_camera);
        camera.setColorFilter(BRAND);
        camera.setPadding(dp(activity, 7), dp(activity, 7), dp(activity, 7), dp(activity, 7));
        round(camera, WHITE, 20, false);
        picture.addView(camera,
                new FrameLayout.LayoutParams(dp(activity, 34), dp(activity, 34), Gravity.BOTTOM | Gravity.END));
        GradientDrawable touchMask = new GradientDrawable();
        touchMask.setColor(WHITE);
        touchMask.setCornerRadius(dp(activity, 56));
        picture.setForeground(
                new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x44FFFFFF), null, touchMask));
        picture.setContentDescription("Đổi ảnh đại diện");
        picture.setFocusable(true);
        picture.setOnClickListener(v -> chooseAvatar());
        gap(hero, 14);
        TextView name = text(activity, value(profile, "name").isEmpty() ? "Tài khoản Dev" : value(profile, "name"), 23,
                WHITE, true);
        name.setGravity(Gravity.CENTER);
        hero.addView(name);
        gap(hero, 6);
        TextView subtitle = text(activity, role(profile) + " · @" + value(profile, "username"), 12, 0xFFDCD9FF, false);
        subtitle.setGravity(Gravity.CENTER);
        hero.addView(subtitle);
        gap(hero, 23);
        LinearLayout metrics = row(activity);
        metric(metrics, profile, "resolvedCount", "Lỗi đã xử lý");
        View separator = new View(activity);
        separator.setBackgroundColor(0x44FFFFFF);
        metrics.addView(separator, lp(activity, 1, 38));
        metric(metrics, profile, "inProgressCount", "Đang xử lý");
        hero.addView(metrics);
        addCard(parent, hero);
    }

    private void metric(LinearLayout row, JSONObject profile, String key, String caption) {
        LinearLayout cell = column(activity);
        cell.setGravity(Gravity.CENTER);
        String count = data == null || !profile.has(key) ? "—" : NumberFormat.getIntegerInstance(new Locale("vi", "VN"))
                .format(profile.optLong(key));
        TextView number = text(activity, count, 27, WHITE, true);
        number.setGravity(Gravity.CENTER);
        cell.addView(number, new LinearLayout.LayoutParams(-1, -2));
        gap(cell, 4);
        TextView description = text(activity, caption, 12, 0xFFE2DFFF, false);
        description.setGravity(Gravity.CENTER);
        cell.addView(description, new LinearLayout.LayoutParams(-1, -2));
        row.addView(cell, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void information(LinearLayout parent, int icon, String label, String value) {
        LinearLayout row = row(activity);
        row.setPadding(0, dp(activity, 10), 0, dp(activity, 10));
        ImageView image = icon(icon, BRAND);
        round(image, SOFT, 12, false);
        row.addView(image, lp(activity, 38, 38));
        LinearLayout body = column(activity);
        body.setPadding(dp(activity, 12), 0, 0, 0);
        body.addView(text(activity, label, 11, MUTED, false));
        gap(body, 4);
        body.addView(
                text(activity, value.isEmpty() ? "Chưa cập nhật" : value, 14, value.isEmpty() ? MUTED : INK, true));
        row.addView(body, new LinearLayout.LayoutParams(0, -2, 1));
        parent.addView(row);
    }

    private void action(LinearLayout parent, int icon, String title, String subtitle, Runnable click) {
        LinearLayout row = row(activity);
        row.setPadding(0, dp(activity, 10), 0, dp(activity, 10));
        row.setMinimumHeight(dp(activity, 66));
        row.addView(icon(icon, BRAND), lp(activity, 28, 28));
        LinearLayout copy = column(activity);
        copy.setPadding(dp(activity, 12), 0, dp(activity, 8), 0);
        copy.addView(text(activity, title, 14, INK, true));
        gap(copy, 4);
        copy.addView(text(activity, subtitle, 11, MUTED, false));
        row.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(text(activity, click == null ? "✓" : "›", 23, click == null ? GREEN : MUTED, true));
        if (click != null) {
            feedback(row, WHITE, 12);
            row.setFocusable(true);
            row.setEnabled(!busy);
            row.setOnClickListener(v -> {
                if (!busy) {
                    click.run();
                }
            });
        }
        parent.addView(row);
    }

    private ImageView icon(int resource, int color) {
        ImageView image = new ImageView(activity);
        image.setImageResource(resource);
        image.setColorFilter(color);
        image.setPadding(dp(activity, 7), dp(activity, 7), dp(activity, 7), dp(activity, 7));
        return image;
    }

    private void load() {
        if (busy || closed || !ServerConfig.hasSession(activity)) {
            return;
        }
        requested = true;
        attemptedAt = System.currentTimeMillis();
        run(api -> api.developerProfile(), "Đang cập nhật hồ sơ…", null, null);
    }

    private void run(Work work, String loading, String success, AlertDialog dialog) {
        if (busy || closed) {
            return;
        }
        final ServerClient api;
        try {
            api = new ServerClient(activity);
        } catch (Exception invalid) {
            error = "Cấu hình kết nối chưa hợp lệ.";
            return;
        }
        busy = true;
        loadingText = loading;
        error = "";
        final int expected = ++version;
        if (dialog != null) {
            UiBusy.show(dialog.getButton(AlertDialog.BUTTON_POSITIVE), loading);
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
            dialog.setCancelable(false);
        }
        new Thread(() -> {
            JSONObject result = null;
            Exception failure = null;
            try {
                result = work.run(api);
                if (!ServerConfig.profile(activity).optString("id").equals(result.optString("id")) ||
                        result.getLong("resolvedCount") < 0 || result.getLong("inProgressCount") < 0) {
                    throw new IOException("Invalid personal profile");
                }
            } catch (Exception problem) {
                failure = problem;
            }
            final JSONObject response = result;
            final Exception problem = failure;
            activity.runOnUiThread(() -> {
                if (closed || activity.isDestroyed() || expected != version) {
                    return;
                }
                if (dialog != null && dialog.isShowing()) {
                    dialog.setCancelable(true);
                    UiBusy.hide(dialog.getButton(AlertDialog.BUTTON_POSITIVE));
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                    dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);
                }
                if (!api.isCurrent(activity)) {
                    busy = false;
                    requested = false;
                    changed();
                    return;
                }
                if (problem == null) {
                    try {
                        JSONObject rotated = response.optJSONObject("session");
                        response.remove("session");
                        data = response;
                        requested = true;
                        attemptedAt = System.currentTimeMillis();
                        if (rotated != null) {
                            ServerConfig.session(activity, rotated);
                        }
                        ServerConfig.updateProfile(activity, response);
                        data = response;
                        requested = true;
                        attemptedAt = System.currentTimeMillis();
                        if (dialog != null) {
                            dialog.dismiss();
                        }
                        if (success != null) {
                            UiToast.makeText(activity, success, Toast.LENGTH_SHORT).show();
                        }
                    } catch (Exception invalid) {
                        error = "Server trả hồ sơ chưa hợp lệ.";
                    }
                } else {
                    error = problem instanceof ServerClient.ApiException ||
                            problem instanceof ImageProblem ? problem.getMessage() : "Chưa cập nhật được hồ sơ. Kiểm tra kết nối rồi thử lại.";
                    if (dialog != null) {
                        UiToast.makeText(activity, error, Toast.LENGTH_LONG).show();
                    }
                }
                busy = false;
                changed();
            });
        }, "loglens-developer-profile").start();
    }

    private void changed() {
        if (visible && !closed && !activity.isDestroyed()) {
            redraw.run();
        }
    }

    private void edit() {
        if (busy) {
            return;
        }
        JSONObject profile = data == null ? ServerConfig.profile(activity) : data;
        LinearLayout form = column(activity);
        pad(form, 20);
        form.addView(text(activity, "Họ tên", 12, MUTED, true));
        gap(form, 6);
        EditText name = input(activity, "Họ tên Dev", value(profile, "name"), false);
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(500)});
        form.addView(name);
        gap(form, 14);
        form.addView(text(activity, "Số điện thoại", 12, MUTED, true));
        gap(form, 6);
        EditText phone = input(activity, "Nhập số điện thoại", value(profile, "phoneNumber"), false);
        phone.setInputType(InputType.TYPE_CLASS_PHONE);
        phone.setFilters(new InputFilter[]{new InputFilter.LengthFilter(50)});
        form.addView(phone);
        gap(form, 14);
        form.addView(text(activity, "Email", 12, MUTED, true));
        gap(form, 6);
        EditText email = input(activity, activity.getString(R.string.profile_email_hint), value(profile, "email"),
                false);
        email.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        email.setFilters(new InputFilter[]{new InputFilter.LengthFilter(255)});
        form.addView(email);
        gap(form, 10);
        form.addView(muted(activity, activity.getString(R.string.profile_email_edit_note)));
        ScrollView editor = new ScrollView(activity);
        editor.addView(form);
        AlertDialog dialog = new UiDialog(activity).setTitle("Chỉnh sửa hồ sơ").setView(editor)
                .setNegativeButton("Hủy", null).setPositiveButton("Lưu thay đổi", null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String display = name.getText().toString().trim(), number = phone.getText().toString().trim();
            if (display.isEmpty()) {
                name.setError("Nhập họ tên");
                return;
            }
            String normalized = number.replaceAll("[\\s().-]", "");
            if (!normalized.isEmpty() && !normalized.matches("\\+?[0-9]{7,15}")) {
                phone.setError("Nhập số điện thoại hợp lệ");
                return;
            }
            String address = email.getText().toString().trim();
            if (!android.util.Patterns.EMAIL_ADDRESS.matcher(address).matches()) {
                email.setError(activity.getString(R.string.profile_email_invalid));
                return;
            }
            run(api -> api.updateDeveloperProfile(display, number, address), "Đang lưu hồ sơ…", "Đã cập nhật hồ sơ",
                    dialog);
            changed();
        });
    }

    private void chooseAvatar() {
        if (busy) {
            return;
        }
        String image = value(data == null ? ServerConfig.profile(activity) : data, "avatarImage");
        String[] choices = image.isEmpty() ? new String[]{"Chọn ảnh từ thiết bị"} : new String[]{"Chọn ảnh từ thiết bị", "Xóa ảnh đại diện"};
        new UiDialog(activity).setTitle("Ảnh đại diện").setItems(choices, (d, index) -> {
            if (index == 1) {
                run(api -> api.updateDeveloperAvatar(""), "Đang xóa ảnh…", "Đã xóa ảnh đại diện", null);
                changed();
            } else {
                try {
                    activity.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*")
                            .addCategory(Intent.CATEGORY_OPENABLE), PICK_AVATAR);
                } catch (Exception unavailable) {
                    UiToast.makeText(activity, "Chưa mở được thư viện ảnh.", Toast.LENGTH_LONG).show();
                }
            }
        }).show();
    }

    boolean onActivityResult(int request, int result, Intent intent) {
        if (request != PICK_AVATAR) {
            return false;
        }
        if (result != Activity.RESULT_OK || intent == null || intent.getData() == null) {
            return true;
        }
        Uri uri = intent.getData();
        run(api -> {
            String image;
            try {
                image = readPhoto(uri);
            } catch (Exception invalid) {
                throw new ImageProblem();
            }
            return api.updateDeveloperAvatar(image);
        }, "Đang cập nhật ảnh…", "Đã cập nhật ảnh đại diện", null);
        changed();
        return true;
    }

    private String readPhoto(Uri uri) throws Exception {
        byte[] bytes;
        try (InputStream in = activity.getContentResolver()
                .openInputStream(uri); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            if (in == null) {
                throw new IOException("Image unavailable");
            }
            byte[] chunk = new byte[8192];
            int count;
            while ((count = in.read(chunk)) != -1) {
                if (out.size() + count > 12 * 1024 * 1024) {
                    throw new IOException("Image too large");
                }
                out.write(chunk, 0, count);
            }
            bytes = out.toByteArray();
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
        if (bounds.outWidth < 1 || bounds.outHeight < 1 || bounds.outWidth > 16384 || bounds.outHeight > 16384) {
            throw new IOException("Invalid image dimensions");
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / options.inSampleSize > 1280) {
            options.inSampleSize *= 2;
        }
        Set<Bitmap> temporary = Collections.newSetFromMap(new IdentityHashMap<Bitmap, Boolean>());
        try {
            Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
            if (bitmap == null) {
                throw new IOException("Invalid image");
            }
            temporary.add(bitmap);
            int orientation = ExifInterface.ORIENTATION_NORMAL;
            try {
                orientation = new ExifInterface(new ByteArrayInputStream(bytes)).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            } catch (IOException ignored) {
            }
            Matrix matrix = new Matrix();
            switch (orientation) {
                case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                    matrix.setScale(-1, 1);
                    break;
                case ExifInterface.ORIENTATION_ROTATE_180:
                    matrix.setRotate(180);
                    break;
                case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                    matrix.setScale(1, -1);
                    break;
                case ExifInterface.ORIENTATION_TRANSPOSE:
                    matrix.setRotate(90);
                    matrix.postScale(-1, 1);
                    break;
                case ExifInterface.ORIENTATION_ROTATE_90:
                    matrix.setRotate(90);
                    break;
                case ExifInterface.ORIENTATION_TRANSVERSE:
                    matrix.setRotate(270);
                    matrix.postScale(-1, 1);
                    break;
                case ExifInterface.ORIENTATION_ROTATE_270:
                    matrix.setRotate(270);
                    break;
                default:
                    break;
            }
            if (!matrix.isIdentity()) {
                bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
                temporary.add(bitmap);
            }
            int side = Math.min(bitmap.getWidth(), bitmap.getHeight());
            Bitmap square = Bitmap.createBitmap(bitmap, (bitmap.getWidth() - side) / 2, (bitmap.getHeight() - side) / 2,
                    side, side);
            temporary.add(square);
            Bitmap small = Bitmap.createScaledBitmap(square, Math.min(320, side), Math.min(320, side), true);
            temporary.add(small);
            Bitmap opaque = Bitmap.createBitmap(small.getWidth(), small.getHeight(), Bitmap.Config.ARGB_8888);
            temporary.add(opaque);
            Canvas canvas = new Canvas(opaque);
            canvas.drawColor(Color.WHITE);
            canvas.drawBitmap(small, 0, 0, null);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            for (int quality : new int[]{85, 70, 50}) {
                out.reset();
                opaque.compress(Bitmap.CompressFormat.JPEG, quality, out);
                if (out.size() <= 96 * 1024) {
                    return "data:image/jpeg;base64," +
                            android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP);
                }
            }
            throw new IOException("Compressed image too large");
        } finally {
            for (Bitmap bitmap : temporary) {
                bitmap.recycle();
            }
        }
    }

    private Bitmap bitmap(String encoded) {
        if (encoded.equals(avatarKey)) {
            return avatar;
        }
        avatarKey = encoded;
        avatar = null;
        if (encoded.startsWith("data:image/jpeg;base64,") && encoded.length() < 140000) {
            try {
                byte[] bytes = android.util.Base64.decode(encoded.substring(encoded.indexOf(',') + 1),
                        android.util.Base64.NO_WRAP);
                avatar = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            } catch (IllegalArgumentException ignored) {
            }
        }
        return avatar;
    }

    private String value(JSONObject profile, String key) {
        return profile == null || profile.isNull(key) ? "" : profile.optString(key, "").trim();
    }

    private String role(JSONObject profile) {
        return "ADMIN".equals(value(profile, "role")) ? "Quản trị viên" : "Lập trình viên";
    }

    private String date(long timestamp) {
        return timestamp <= 0 ? "" : new SimpleDateFormat("dd/MM/yyyy · HH:mm", Locale.getDefault()).format(
                new Date(timestamp));
    }

    private final class AvatarView extends View {
        private final Bitmap bitmap;
        private final String initials;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        AvatarView(String name, Bitmap bitmap) {
            super(activity);
            this.bitmap = bitmap;
            String[] words = name.trim().split("\\s+");
            String last = words.length == 0 ? "D" : words[words.length - 1];
            String first = words.length > 1 ? words[0] : "";
            initials = (first.isEmpty() ? "" : first.substring(0, 1)) + (last.isEmpty() ? "D" : last.substring(0, 1));
            setContentDescription("Ảnh đại diện " + name);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float center = getWidth() / 2f, radius = getWidth() / 2f - dp(activity, 3);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFEBE7FF);
            canvas.drawCircle(center, getHeight() / 2f, radius, paint);
            if (bitmap != null) {
                canvas.save();
                Path clip = new Path();
                clip.addCircle(center, getHeight() / 2f, radius, Path.Direction.CW);
                canvas.clipPath(clip);
                int side = Math.min(bitmap.getWidth(), bitmap.getHeight());
                Rect source = new Rect((bitmap.getWidth() - side) / 2, (bitmap.getHeight() - side) / 2,
                        (bitmap.getWidth() + side) / 2, (bitmap.getHeight() + side) / 2);
                canvas.drawBitmap(bitmap, source, new RectF(center - radius, getHeight() / 2f - radius, center + radius,
                        getHeight() / 2f + radius), paint);
                canvas.restore();
            } else {
                paint.setColor(BRAND);
                paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                paint.setTextSize(dp(activity, 31));
                paint.setTextAlign(Paint.Align.CENTER);
                Paint.FontMetrics metrics = paint.getFontMetrics();
                canvas.drawText(initials.toUpperCase(Locale.getDefault()), center,
                        getHeight() / 2f - (metrics.ascent + metrics.descent) / 2, paint);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(activity, 3));
            paint.setColor(WHITE);
            canvas.drawCircle(center, getHeight() / 2f, radius, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }
}

package vn.loglens.app.ui;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.*;
import android.view.Gravity;
import android.widget.*;

import java.util.*;
import java.util.concurrent.*;

import org.json.*;

import static vn.loglens.app.ui.MonitorUi.*;

import vn.loglens.app.R;
import vn.loglens.app.monitor.*;

/**
 * Image mutations render only their own section so a note being typed is never rebuilt.
 */
final class NoteImagesPanel {
    private static final int PICK_IMAGE = 62;
    private final Activity activity;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService operations = Executors.newSingleThreadExecutor();
    private final ExecutorService thumbnails = Executors.newFixedThreadPool(2);
    private final Map<String, Bitmap> previews = new HashMap<>();
    private final Set<String> fetching = new HashSet<>();
    private List<NoteImage> images = new ArrayList<>();
    private LinearLayout target;
    private ServerClient api;
    private String key = "";
    private String incidentId = "";
    private String pickerKey = "";
    private String error = "";
    private int generation;
    private int limit = 6;
    private long maxBytes = 5242880;
    private long loadedAt;
    private boolean closed;
    private boolean loaded;
    private boolean loading;
    private boolean mutating;
    private boolean preparing;
    private boolean editable;
    private EvidenceImage.Prepared selected;
    private Dialog viewer;

    NoteImagesPanel(Activity activity) {
        this.activity = activity;
    }

    void render(LinearLayout parent, Incident incident, boolean editable) {
        if (closed || incident.remoteId.isEmpty()) {
            return;
        }
        String next = ServerConfig.notificationScope(activity) + "|" + incident.remoteBaseUrl + "|" + incident.remoteId;
        if (!key.equals(next) || api == null || !api.isCurrent(activity)) {
            generation++;
            if (!mutating) {
                clearSelected();
            }
            selected = null;
            key = next;
            incidentId = incident.remoteId;
            api = new ServerClient(activity);
            images = new ArrayList<>();
            previews.clear();
            fetching.clear();
            error = "";
            loaded = loading = mutating = preparing = false;
            loadedAt = 0;
        }
        this.editable = editable;
        target = column(activity);
        gap(parent, 18);
        parent.addView(target, lp(activity, -1, -2));
        draw();
        if ((!loaded || System.currentTimeMillis() - loadedAt > 60000) && !busy()) {
            load();
        }
    }

    void pause() {
        target = null;
    }

    void close() {
        closed = true;
        target = null;
        if (viewer != null) {
            viewer.dismiss();
        }
        if (!mutating) {
            clearSelected();
        }
        operations.shutdownNow();
        thumbnails.shutdownNow();
        previews.clear();
    }

    private boolean current(int ticket, ServerClient client) {
        return !closed && !activity.isDestroyed() && ticket == generation && client.isCurrent(activity);
    }

    private boolean busy() {
        return loading || mutating || preparing;
    }

    private void load() {
        if (closed || loading || api == null) {
            return;
        }
        loading = true;
        error = "";
        draw();
        int ticket = generation;
        ServerClient client = api;
        String id = incidentId;
        operations.execute(() -> {
            try {
                JSONObject page = client.noteImages(id);
                main.post(() -> {
                    if (!current(ticket, client)) {
                        return;
                    }
                    loading = false;
                    try {
                        page(page);
                        loaded = true;
                    } catch (Exception invalid) {
                        error = activity.getString(R.string.note_images_load_failed);
                    }
                    draw();
                });
            } catch (Exception failure) {
                main.post(() -> {
                    if (!current(ticket, client)) {
                        return;
                    }
                    loading = false;
                    error = message(failure, R.string.note_images_load_failed);
                    draw();
                });
            }
        });
    }

    private void page(JSONObject page) throws Exception {
        JSONArray list = page.getJSONArray("images");
        if (list.length() > 20) {
            throw new JSONException("Too many images");
        }
        List<NoteImage> next = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (int n = 0; n < list.length(); n++) {
            NoteImage image = new NoteImage(list.getJSONObject(n));
            if (!ids.add(image.id)) {
                throw new JSONException("Duplicate image");
            }
            next.add(image);
        }
        images = next;
        loadedAt = System.currentTimeMillis();
        limit = Math.max(1, Math.min(20, page.optInt("limit", 6)));
        maxBytes = Math.max(65536, Math.min(10 * 1024 * 1024, page.optLong("maxBytes", 5242880)));
        previews.keySet().retainAll(ids);
    }

    private void choose() {
        if (!editable || busy() || !loaded) {
            return;
        }
        pickerKey = key;
        try {
            activity.startActivityForResult(
                    new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),
                    PICK_IMAGE);
        } catch (Exception unavailable) {
            error = activity.getString(R.string.note_images_pick_failed);
            draw();
        }
    }

    boolean onActivityResult(int request, int result, Intent data) {
        if (request != PICK_IMAGE) {
            return false;
        }
        if (result != Activity.RESULT_OK || data == null || data.getData() == null) {
            return true;
        }
        if (closed || !pickerKey.equals(key) || !editable || api == null || !api.isCurrent(activity)) {
            return true;
        }
        Uri uri = data.getData();
        clearSelected();
        preparing = true;
        error = "";
        draw();
        int ticket = generation;
        ServerClient client = api;
        long maximum = maxBytes;
        operations.execute(() -> {
            try {
                EvidenceImage.Prepared image = EvidenceImage.prepare(activity, uri, maximum);
                main.post(() -> {
                    if (!current(ticket, client)) {
                        image.file.delete();
                        return;
                    }
                    selected = image;
                    preparing = false;
                    draw();
                });
            } catch (Exception failure) {
                main.post(() -> {
                    if (!current(ticket, client)) {
                        return;
                    }
                    preparing = false;
                    error = activity.getString(R.string.note_images_prepare_failed);
                    draw();
                });
            }
        });
        return true;
    }

    private void upload() {
        if (!editable || busy() || selected == null) {
            return;
        }
        EvidenceImage.Prepared pending = selected;
        ServerClient client = api;
        String id = incidentId;
        int ticket = generation;
        mutating = true;
        error = "";
        draw();
        operations.execute(() -> {
            try {
                JSONObject page = client.uploadNoteImage(id, pending.id, pending.file);
                main.post(() -> {
                    if (!current(ticket, client)) {
                        return;
                    }
                    mutating = false;
                    try {
                        page(page);
                        clearSelected();
                        error = "";
                        UiToast.makeText(activity, R.string.note_images_uploaded, Toast.LENGTH_SHORT).show();
                    } catch (Exception invalid) {
                        error = activity.getString(R.string.note_images_upload_failed);
                    }
                    draw();
                });
            } catch (Exception failure) {
                main.post(() -> {
                    if (!current(ticket, client)) {
                        return;
                    }
                    mutating = false;
                    error = message(failure, R.string.note_images_upload_failed);
                    draw();
                });
            }
        });
    }

    private void remove(NoteImage image) {
        if (!editable || busy()) {
            return;
        }
        final String askedKey = key;
        new UiDialog(activity).setTitle(R.string.note_images_delete_title).setMessage(R.string.note_images_delete_hint)
                .setNegativeButton("Hủy", null).setPositiveButton(R.string.note_images_delete, (dialog, which) -> {
                    if (closed || busy() || !editable || api == null || !askedKey.equals(key)) {
                        return;
                    }
                    ServerClient client = api;
                    String id = incidentId;
                    int ticket = generation;
                    mutating = true;
                    error = "";
                    draw();
                    operations.execute(() -> {
                        try {
                            JSONObject page = client.removeNoteImage(id, image.id);
                            main.post(() -> {
                                if (!current(ticket, client)) {
                                    return;
                                }
                                mutating = false;
                                try {
                                    page(page);
                                    error = "";
                                } catch (Exception invalid) {
                                    error = activity.getString(R.string.note_images_load_failed);
                                }
                                draw();
                            });
                        } catch (Exception failure) {
                            main.post(() -> {
                                if (!current(ticket, client)) {
                                    return;
                                }
                                mutating = false;
                                error = message(failure, R.string.note_images_delete_failed);
                                draw();
                            });
                        }
                    });
                }).show();
    }

    private void open(NoteImage image) {
        if (closed || api == null || target == null) {
            return;
        }
        ServerClient client = api;
        int ticket = generation;
        String id = incidentId;
        if (viewer != null) {
            viewer.dismiss();
        }
        viewer = NoteImageViewer.show(activity, image.fileName,
                () -> EvidenceImage.decode(client.noteImageBytes(id, image.id, false), 2560), operations,
                () -> current(ticket, client));
    }

    private void selectedPreview() {
        if (selected == null || closed) {
            return;
        }
        EvidenceImage.Prepared image = selected;
        int ticket = generation;
        ServerClient client = api;
        if (viewer != null) {
            viewer.dismiss();
        }
        viewer = NoteImageViewer.show(activity, activity.getString(R.string.note_images_selected),
                () -> EvidenceImage.decode(java.nio.file.Files.readAllBytes(image.file.toPath()), 2560), operations,
                () -> current(ticket, client));
    }

    private void thumbnail(NoteImage image) {
        if (closed || api == null || previews.containsKey(image.id) || fetching.contains(image.id)) {
            return;
        }
        fetching.add(image.id);
        int ticket = generation;
        ServerClient client = api;
        String id = incidentId;
        thumbnails.execute(() -> {
            try {
                Bitmap bitmap = EvidenceImage.decode(client.noteImageBytes(id, image.id, true), 512);
                main.post(() -> {
                    if (!current(ticket, client)) {
                        return;
                    }
                    fetching.remove(image.id);
                    previews.put(image.id, bitmap);
                    draw();
                });
            } catch (Exception ignored) {
                main.post(() -> {
                    if (!current(ticket, client)) {
                        return;
                    }
                    fetching.remove(
                            image.id);/* Tap opens the full authenticated image, even if its thumbnail failed. */
                });
            }
        });
    }

    private void draw() {
        if (target == null || closed || activity.isDestroyed()) {
            return;
        }
        target.removeAllViews();
        LinearLayout heading = row(activity);
        ImageView icon = new ImageView(activity);
        icon.setImageResource(R.drawable.ic_note_image);
        icon.setColorFilter(BRAND);
        heading.addView(icon, lp(activity, 20, 20));
        TextView title = text(activity, activity.getString(R.string.note_images_title, images.size(), limit), 14, INK,
                true);
        title.setPadding(dp(activity, 7), 0, 0, 0);
        heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView refresh = small("↻", this::load);
        refresh.setContentDescription(activity.getString(R.string.note_images_refresh));
        refresh.setEnabled(!busy());
        heading.addView(refresh);
        target.addView(heading);
        gap(target, 6);
        target.addView(muted(activity, activity.getString(R.string.note_images_hint)));
        gap(target, 10);
        if (busy()) {
            LinearLayout state = row(activity);
            ProgressBar spinner = new ProgressBar(activity);
            spinner.setIndeterminateTintList(ColorStateList.valueOf(BRAND));
            state.addView(spinner, lp(activity, 18, 18));
            TextView caption = text(activity, activity.getString(
                            preparing ? R.string.note_images_preparing : mutating ? R.string.note_images_saving : R.string.note_images_loading),
                    12, BRAND, true);
            caption.setPadding(dp(activity, 9), 0, 0, 0);
            state.addView(caption);
            target.addView(state);
            gap(target, 12);
        }
        if (!error.isEmpty()) {
            target.addView(text(activity, error, 12, RED, false));
            gap(target, 7);
            TextView retry = small(activity.getString(R.string.note_images_retry), this::load);
            retry.setEnabled(!busy());
            target.addView(retry, lp(activity, -2, -2));
            gap(target, 8);
        }
        for (int n = 0; n < images.size(); n += 2) {
            LinearLayout pair = row(activity);
            for (int at = n; at < Math.min(n + 2, images.size()); at++) {
                LinearLayout tile = tile(images.get(at), at + 1);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
                if (at > n) {
                    params.leftMargin = dp(activity, 8);
                }
                pair.addView(tile, params);
            }
            if (n + 1 >= images.size()) {
                pair.addView(new android.view.View(activity), new LinearLayout.LayoutParams(0, 1, 1));
            }
            target.addView(pair);
            gap(target, 10);
        }
        if (loaded && images.isEmpty() && selected == null && !busy()) {
            target.addView(muted(activity, activity.getString(R.string.note_images_empty)));
            gap(target, 10);
        }
        if (selected != null) {
            LinearLayout pending = column(activity);
            pad(pending, 12);
            round(pending, SOFT, 12, false);
            pending.addView(text(activity, activity.getString(R.string.note_images_selected), 12, BRAND, true));
            gap(pending, 8);
            ImageView preview = new ImageView(activity);
            preview.setImageBitmap(selected.preview);
            preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
            preview.setEnabled(!busy());
            preview.setOnClickListener(v -> {
                if (!busy()) {
                    selectedPreview();
                }
            });
            preview.setContentDescription(activity.getString(R.string.note_images_selected));
            pending.addView(preview, lp(activity, -1, 155));
            gap(pending, 10);
            LinearLayout actions = row(activity);
            TextView upload = button(activity, activity.getString(R.string.note_images_upload), true, this::upload);
            upload.setEnabled(!busy() && editable);
            if (mutating) {
                UiBusy.show(upload, activity.getString(R.string.note_images_saving));
            }
            actions.addView(upload, new LinearLayout.LayoutParams(0, -2, 1));
            TextView cancel = small(activity.getString(R.string.note_images_discard), () -> {
                clearSelected();
                error = "";
                draw();
            });
            cancel.setEnabled(!busy());
            actions.addView(cancel);
            pending.addView(actions);
            target.addView(pending);
            gap(target, 10);
        } else if (editable) {
            TextView add = button(activity, activity.getString(R.string.note_images_add), false, this::choose);
            add.setEnabled(!busy() && loaded && images.size() < limit);
            add.setAlpha(add.isEnabled() ? 1f : .5f);
            target.addView(add, lp(activity, -1, -2));
        }
        if (!editable) {
            target.addView(muted(activity, activity.getString(R.string.note_images_read_only)));
            gap(target, 6);
        }
    }

    private LinearLayout tile(NoteImage image, int index) {
        LinearLayout tile = column(activity);
        pad(tile, 8);
        round(tile, CANVAS, 12, true);
        ImageView preview = new ImageView(activity);
        Bitmap bitmap = previews.get(image.id);
        if (bitmap != null) {
            preview.setImageBitmap(bitmap);
            preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        } else {
            preview.setImageResource(R.drawable.ic_note_image);
            preview.setColorFilter(MUTED);
            preview.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            thumbnail(image);
        }
        preview.setContentDescription(activity.getString(R.string.note_images_item, index));
        tile.addView(preview, lp(activity, -1, 112));
        gap(tile, 6);
        TextView title = text(activity, activity.getString(R.string.note_images_item, index), 12, INK, true);
        title.setTooltipText(image.fileName);
        tile.addView(title);
        if (!image.uploadedBy.isEmpty()) {
            gap(tile, 3);
            TextView author = text(activity, image.uploadedBy, 10, MUTED, false);
            author.setSingleLine(true);
            author.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tile.addView(author);
        }
        gap(tile, 3);
        tile.addView(text(activity,
                new java.text.SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(new Date(image.createdAt)),
                10, MUTED, false));
        if (editable) {
            TextView remove = small(activity.getString(R.string.note_images_delete), () -> remove(image));
            remove.setTextColor(RED);
            remove.setEnabled(!busy());
            tile.addView(remove, lp(activity, -2, -2));
        }
        tile.setEnabled(!mutating && !preparing);
        tile.setFocusable(true);
        tile.setOnClickListener(v -> open(image));
        return tile;
    }

    private TextView small(String label, Runnable click) {
        TextView action = text(activity, label, 12, BRAND, true);
        action.setGravity(Gravity.CENTER);
        action.setMinHeight(dp(activity, 44));
        action.setMinWidth(dp(activity, 44));
        action.setPadding(dp(activity, 8), 0, dp(activity, 8), 0);
        feedback(action, 0, 10);
        action.setFocusable(true);
        action.setOnClickListener(v -> click.run());
        return action;
    }

    private String message(Exception failure, int fallback) {
        return failure instanceof ServerClient.ApiException ? failure.getMessage() : activity.getString(fallback);
    }

    private void clearSelected() {
        if (selected != null) {
            selected.file.delete();
            selected = null;
        }
    }
}

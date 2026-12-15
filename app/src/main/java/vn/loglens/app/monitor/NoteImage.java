package vn.loglens.app.monitor;

import org.json.*;

public final class NoteImage {
    public final String id;
    public final String fileName;
    public final String mime;
    public final String uploadedBy;
    public final long bytes;
    public final long createdAt;

    public NoteImage(JSONObject row) throws JSONException {
        id = row.getString("id");
        fileName = row.getString("fileName");
        mime = row.getString("contentType");
        uploadedBy = row.optString("uploadedBy", "");
        bytes = row.getLong("bytes");
        createdAt = row.getLong("createdAt");
        try {
            if (!java.util.UUID.fromString(id).toString().equals(id) ||
                    !(mime.equals("image/jpeg") || mime.equals("image/png")) || bytes < 1 || bytes > 10 * 1024 * 1024) {
                throw new IllegalArgumentException();
            }
        } catch (RuntimeException invalid) {
            throw new JSONException("Ảnh trả về không hợp lệ");
        }
    }
}

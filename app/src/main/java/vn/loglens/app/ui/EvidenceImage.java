package vn.loglens.app.ui;

import android.content.Context;
import android.graphics.*;
import android.media.ExifInterface;
import android.net.Uri;

import java.io.*;
import java.util.*;

/**
 * Prepare one private JPEG upload without cropping evidence or retaining location/EXIF metadata.
 */
final class EvidenceImage {
    static final class Prepared {
        final File file;
        final String id;
        final Bitmap preview;

        Prepared(File file, String id, Bitmap preview) {
            this.file = file;
            this.id = id;
            this.preview = preview;
        }
    }

    static Prepared prepare(Context context, Uri uri, long serverMaximum) throws Exception {
        byte[] raw;
        try (InputStream input = context.getContentResolver()
                .openInputStream(uri); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            if (input == null) {
                throw new IOException();
            }
            byte[] buffer = new byte[8192];
            int n;
            while ((n = input.read(buffer)) != -1) {
                if (out.size() + n > 20 * 1024 * 1024) {
                    throw new IOException();
                }
                out.write(buffer, 0, n);
            }
            raw = out.toByteArray();
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(raw, 0, raw.length, bounds);
        if (bounds.outWidth < 1 || bounds.outHeight < 1 || bounds.outWidth > 32768 || bounds.outHeight > 32768) {
            throw new IOException();
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / options.inSampleSize > 2560) {
            options.inSampleSize *= 2;
        }
        Set<Bitmap> temporary = Collections.newSetFromMap(new IdentityHashMap<Bitmap, Boolean>());
        File output = null;
        try {
            Bitmap bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.length, options);
            if (bitmap == null) {
                throw new IOException();
            }
            temporary.add(bitmap);
            int orientation = ExifInterface.ORIENTATION_NORMAL;
            try {
                orientation = new ExifInterface(new ByteArrayInputStream(raw)).getAttributeInt(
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
            double scale = Math.min(1d, 2560d / Math.max(bitmap.getWidth(), bitmap.getHeight()));
            int width = Math.max(1, (int) Math.round(bitmap.getWidth() * scale)), height = Math.max(1,
                    (int) Math.round(bitmap.getHeight() * scale));
            Bitmap normalized = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            temporary.add(normalized);
            Canvas canvas = new Canvas(normalized);
            canvas.drawColor(Color.WHITE);
            canvas.drawBitmap(bitmap, null, new Rect(0, 0, width, height), new Paint(Paint.FILTER_BITMAP_FLAG));
            byte[] encoded = null;
            try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                for (int quality : new int[]{90, 80, 65, 50}) {
                    out.reset();
                    normalized.compress(Bitmap.CompressFormat.JPEG, quality, out);
                    if (out.size() <= Math.min(serverMaximum, 2500 * 1024)) {
                        encoded = out.toByteArray();
                        break;
                    }
                }
            }
            if (encoded == null) {
                throw new IOException();
            }
            File folder = new File(context.getCacheDir(), "note-images");
            if (!folder.isDirectory() && !folder.mkdirs()) {
                throw new IOException();
            }
            String id = UUID.randomUUID().toString();
            output = new File(folder, id + ".jpg");
            try (OutputStream out = new FileOutputStream(output)) {
                out.write(encoded);
            }
            double thumb = Math.min(1d, 384d / Math.max(width, height));
            Bitmap preview = Bitmap.createScaledBitmap(normalized, Math.max(1, (int) Math.round(width * thumb)),
                    Math.max(1, (int) Math.round(height * thumb)), true);
            temporary.remove(preview);
            return new Prepared(output, id, preview);
        } catch (Exception failure) {
            if (output != null) {
                output.delete();
            }
            throw failure;
        } finally {
            for (Bitmap bitmap : temporary) {
                bitmap.recycle();
            }
        }
    }

    static Bitmap decode(byte[] raw, int maximum) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(raw, 0, raw.length, bounds);
        if (bounds.outWidth < 1 || bounds.outHeight < 1 || bounds.outWidth > 8192 || bounds.outHeight > 8192 ||
                (long) bounds.outWidth * bounds.outHeight > 16000000L) {
            throw new IOException();
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / options.inSampleSize > maximum) {
            options.inSampleSize *= 2;
        }
        Bitmap bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.length, options);
        if (bitmap == null) {
            throw new IOException();
        }
        return bitmap;
    }
}

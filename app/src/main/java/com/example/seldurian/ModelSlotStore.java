package com.example.seldurian;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

final class ModelSlotStore {
    static final String SLOT_PACKAGE_TYPE = "package_type";
    static final String SLOT_ROOM_COUNT = "room_count";

    private final Context context;
    private final File dir;

    ModelSlotStore(Context context) {
        this.context = context.getApplicationContext();
        this.dir = new File(context.getExternalFilesDir(null), "yolo_models");
        this.dir.mkdirs();
    }

    File importModel(String slot, Uri uri) throws Exception {
        String name = displayName(uri);
        String ext = extension(name);
        File output = new File(dir, slot + "_model" + ext);
        try (InputStream in = context.getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(output, false)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
        }
        File marker = new File(dir, slot + "_model.name");
        try (FileOutputStream out = new FileOutputStream(marker, false)) {
            out.write(name.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        return output;
    }

    String currentName(String slot) {
        File marker = new File(dir, slot + "_model.name");
        if (marker.exists()) {
            try {
                byte[] data = java.nio.file.Files.readAllBytes(marker.toPath());
                return new String(data, java.nio.charset.StandardCharsets.UTF_8);
            } catch (Exception ignored) {
            }
        }
        File[] files = dir.listFiles((d, name) -> name.startsWith(slot + "_model.") && !name.endsWith(".name"));
        if (files != null && files.length > 0) {
            return files[0].getName();
        }
        return "未上传";
    }

    private String displayName(Uri uri) {
        String path = uri.getLastPathSegment();
        if (path == null || path.trim().isEmpty()) {
            return "model_" + System.currentTimeMillis();
        }
        int slash = Math.max(path.lastIndexOf('/'), path.lastIndexOf(':'));
        return slash >= 0 ? path.substring(slash + 1) : path;
    }

    private String extension(String name) {
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return ".model";
        }
        return name.substring(dot);
    }
}

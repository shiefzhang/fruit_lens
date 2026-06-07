package com.example.seldurian;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

final class DatasetStore {
    private static final int MAX_CAPTURE_SIDE = 1600;
    private static final int CAPTURE_JPEG_QUALITY = 82;

    private final Context context;
    private final File root;
    private final File samplesDir;
    private final File thumbsDir;
    private final File metadataFile;

    DatasetStore(Context context) {
        this.context = context.getApplicationContext();
        root = new File(context.getExternalFilesDir(null), "dataset");
        samplesDir = new File(root, "samples");
        thumbsDir = new File(root, "thumbs");
        metadataFile = new File(root, "metadata.jsonl");
        samplesDir.mkdirs();
        thumbsDir.mkdirs();
    }

    String newPhotoId() {
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(new Date());
        return "durian_" + stamp + "_" + UUID.randomUUID().toString().substring(0, 8);
    }

    File photoFileFor(String photoId) {
        return new File(samplesDir, photoId + ".jpg");
    }

    File photoFileFor(String photoId, int index) {
        return new File(samplesDir, photoId + "_" + index + ".jpg");
    }

    Uri photoUri(File file) {
        return FileProvider.getUriForFile(context, context.getPackageName() + ".fileprovider", file);
    }

    void compressCapturedPhoto(File photoFile) throws Exception {
        if (photoFile == null || !photoFile.exists()) {
            return;
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(photoFile.getAbsolutePath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return;
        }
        int maxSide = Math.max(bounds.outWidth, bounds.outHeight);
        int sampleSize = 1;
        while (maxSide / sampleSize > MAX_CAPTURE_SIDE * 2) {
            sampleSize *= 2;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sampleSize;
        Bitmap decoded = BitmapFactory.decodeFile(photoFile.getAbsolutePath(), options);
        if (decoded == null) {
            return;
        }
        Bitmap bitmap = decoded;
        try {
            int width = decoded.getWidth();
            int height = decoded.getHeight();
            int decodedMaxSide = Math.max(width, height);
            if (decodedMaxSide > MAX_CAPTURE_SIDE) {
                float scale = (float) MAX_CAPTURE_SIDE / decodedMaxSide;
                int targetWidth = Math.max(1, Math.round(width * scale));
                int targetHeight = Math.max(1, Math.round(height * scale));
                bitmap = Bitmap.createScaledBitmap(decoded, targetWidth, targetHeight, true);
            }
            File temp = new File(photoFile.getParentFile(), photoFile.getName() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(temp, false)) {
                bitmap.compress(Bitmap.CompressFormat.JPEG, CAPTURE_JPEG_QUALITY, out);
            }
            if (temp.length() > 0 && temp.length() < photoFile.length()) {
                if (!photoFile.delete() || !temp.renameTo(photoFile)) {
                    throw new IllegalStateException("无法写入压缩后的照片");
                }
            } else if (temp.exists()) {
                temp.delete();
            }
        } finally {
            if (bitmap != decoded) {
                bitmap.recycle();
            }
            decoded.recycle();
        }
    }

    void append(String photoId, File photoFile, DurianFeatures features, Prediction prediction, int feedbackRooms, String feedbackType) throws Exception {
        List<File> files = new ArrayList<>();
        files.add(photoFile);
        append(photoId, files, features, prediction, feedbackRooms, feedbackType);
    }

    void append(String photoId, List<File> photoFiles, DurianFeatures features, Prediction prediction, int feedbackRooms, String feedbackType) throws Exception {
        List<JSONObject> rows = readRows();
        List<JSONObject> kept = new ArrayList<>();
        int carriedRooms = feedbackRooms;
        String carriedType = feedbackType;
        for (JSONObject row : rows) {
            if (!photoId.equals(row.optString("photo_id"))) {
                kept.add(row);
            } else if (feedbackRooms <= 0) {
                carriedRooms = row.optInt("feedback_rooms", row.optInt("user_rooms", 0));
                carriedType = row.optString("feedback_type", row.optString("user_label", ""));
            }
        }
        rows = kept;
        rows.add(toJson(photoId, photoFiles, features, prediction, carriedRooms, carriedType));
        writeRows(rows);
    }

    void updateFeedback(String photoId, int rooms, String type) throws Exception {
        List<JSONObject> rows = readRows();
        for (JSONObject row : rows) {
            if (photoId.equals(row.optString("photo_id"))) {
                row.put("feedback_rooms", rooms);
                row.put("feedback_type", type);
                row.put("user_rooms", rooms);
                row.put("user_label", type);
            }
        }
        writeRows(rows);
    }

    void deletePhotoFile(File photo) {
        if (photo == null) {
            return;
        }
        if (photo.exists()) {
            photo.delete();
        }
        File thumb = thumbnailFileFor(photo);
        if (thumb.exists()) {
            thumb.delete();
        }
    }

    Uri exportZip() throws Exception {
        return exportZip(new HashSet<>());
    }

    Uri exportSelected(Set<String> selectedIds) throws Exception {
        return exportZip(selectedIds);
    }

    File exportSelectedFile(Set<String> selectedIds) throws Exception {
        return exportZipFile(selectedIds);
    }

    void deleteSelected(Set<String> selectedIds) throws Exception {
        if (selectedIds.isEmpty()) {
            return;
        }
        List<JSONObject> kept = new ArrayList<>();
        for (JSONObject row : readRows()) {
            String photoId = row.optString("photo_id");
            if (selectedIds.contains(photoId)) {
                for (String fileName : fileNames(row)) {
                    File photo = new File(samplesDir, fileName);
                    if (photo.exists()) {
                        photo.delete();
                    }
                    File thumb = new File(thumbsDir, fileName);
                    if (thumb.exists()) {
                        thumb.delete();
                    }
                }
                for (String fileName : thumbnailNames(row)) {
                    File thumb = new File(thumbsDir, fileName);
                    if (thumb.exists()) {
                        thumb.delete();
                    }
                }
            } else {
                kept.add(row);
            }
        }
        writeRows(kept);
    }

    private Uri exportZip(Set<String> selectedIds) throws Exception {
        File zip = exportZipFile(selectedIds);
        return FileProvider.getUriForFile(context, context.getPackageName() + ".fileprovider", zip);
    }

    private File exportZipFile(Set<String> selectedIds) throws Exception {
        root.mkdirs();
        File zip = new File(context.getExternalFilesDir(null), exportFilename(selectedIds.isEmpty()));
        Set<String> included = new HashSet<>();
        try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(zip))) {
            List<JSONObject> exportRows = new ArrayList<>();
            for (JSONObject row : readRows()) {
                String photoId = row.optString("photo_id");
                if (!selectedIds.isEmpty() && !selectedIds.contains(photoId)) {
                    continue;
                }
                List<String> fileNames = fileNames(row);
                boolean hasPhoto = false;
                JSONObject copy = new JSONObject(row.toString());
                addUploadInfo(copy);
                exportRows.add(copy);
                for (String fileName : fileNames) {
                    File photo = new File(samplesDir, fileName);
                    if (photo.exists()) {
                        hasPhoto = true;
                        included.add(fileName);
                        add(out, photo, "samples/" + fileName);
                    }
                }
                if (!hasPhoto) {
                    exportRows.remove(exportRows.size() - 1);
                }
            }
            File[] photos = selectedIds.isEmpty() ? samplesDir.listFiles((dir, name) -> name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png")) : null;
            if (photos != null) {
                for (File photo : photos) {
                    if (!included.contains(photo.getName())) {
                        add(out, photo, "samples/" + photo.getName());
                    }
                }
            }
            addText(out, "metadata.jsonl", rowsToText(exportRows));
            addText(out, "README.txt", "SelDurian dataset: samples/ contains durian photos, metadata.jsonl contains predictions and feedback labels.\n");
        }
        return zip;
    }

    private String exportFilename(boolean allSamples) {
        String safeCollectorId = currentParticipantId()
                .replaceAll("[^A-Za-z0-9_-]+", "_")
                .replaceAll("^_+|_+$", "");
        if (safeCollectorId.isEmpty()) {
            safeCollectorId = "durian_collector";
        }
        String stamp = new SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(new Date());
        return safeCollectorId + "_" + (allSamples ? "durian_all_" : "durian_selected_") + stamp + ".zip";
    }

    private String currentParticipantId() {
        return context.getSharedPreferences("collector", Context.MODE_PRIVATE)
                .getString("participant_id", "durian_collector");
    }

    private String currentParticipantName() {
        return context.getSharedPreferences("collector", Context.MODE_PRIVATE)
                .getString("participant_name", "");
    }

    List<DurianRecord> listRecords() throws Exception {
        List<DurianRecord> records = new ArrayList<>();
        Set<String> knownFiles = new HashSet<>();
        for (JSONObject row : readRows()) {
            List<File> photos = photosFor(row);
            if (photos.isEmpty()) {
                continue;
            }
            for (File photo : photos) {
                knownFiles.add(photo.getName());
            }
            records.add(fromJson(row, photos));
        }
        File[] photos = samplesDir.listFiles((dir, name) -> name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png"));
        if (photos != null) {
            for (File photo : photos) {
                if (knownFiles.contains(photo.getName())) {
                    continue;
                }
                String photoId = photo.getName().replaceFirst("\\.[^.]+$", "");
                List<File> files = new ArrayList<>();
                files.add(photo);
                List<File> thumbs = new ArrayList<>();
                thumbs.add(thumbnailFileFor(photo));
                records.add(new DurianRecord(photoId, photo, files, thumbs, photo.lastModified(), new Prediction(0, "", 0, ""), 0, "", "-", ""));
            }
        }
        records.sort((a, b) -> Long.compare(b.createdAt, a.createdAt));
        return records;
    }

    int count() {
        try {
            return readRows().size();
        } catch (Exception e) {
            return 0;
        }
    }

    private DurianRecord fromJson(JSONObject row, List<File> photos) {
        File firstPhoto = photos.get(0);
        Prediction prediction = new Prediction(
                row.optInt("model_rooms", 0),
                row.optString("model_label", ""),
                row.optDouble("model_confidence", 0),
                row.optString("model_source", "")
        );
        return new DurianRecord(
                row.optString("photo_id", firstPhoto.getName().replaceFirst("\\.[^.]+$", "")),
                firstPhoto,
                photos,
                thumbnailsFor(row, photos),
                row.optLong("created_at", firstPhoto.lastModified()),
                prediction,
                row.optInt("feedback_rooms", row.optInt("user_rooms", 0)),
                row.optString("feedback_type", row.optString("user_label", "")),
                analysisSummary(row),
                row.optString("feature_summary", "")
        );
    }

    private String analysisSummary(JSONObject row) {
        String maturity = row.optString("research_maturity", "");
        String quality = row.optString("research_quality", "");
        int score = row.optInt("research_quality_score", -1);
        if (maturity.isEmpty() && quality.isEmpty()) {
            return "-";
        }
        return maturity + " / " + quality + (score >= 0 ? " " + score : "");
    }

    private JSONObject toJson(String photoId, List<File> photoFiles, DurianFeatures features, Prediction prediction, int feedbackRooms, String feedbackType) throws Exception {
        JSONObject object = new JSONObject();
        object.put("photo_id", photoId);
        object.put("file", "samples/" + photoFiles.get(0).getName());
        JSONArray files = new JSONArray();
        JSONArray thumbs = new JSONArray();
        for (File photoFile : photoFiles) {
            files.put("samples/" + photoFile.getName());
            File thumb = ensureThumbnail(photoFile);
            thumbs.put("thumbs/" + thumb.getName());
        }
        object.put("files", files);
        object.put("thumbnails", thumbs);
        object.put("photo_count", photoFiles.size());
        object.put("created_at", System.currentTimeMillis());
        object.put("created_at_text", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date()));
        addUploadInfo(object);
        object.put("model_rooms", prediction.rooms);
        object.put("model_label", prediction.packageType);
        object.put("model_label_text", DurianClassifier.typeText(prediction.packageType));
        object.put("model_confidence", prediction.confidence);
        object.put("model_source", prediction.source);
        object.put("feedback_rooms", feedbackRooms);
        object.put("feedback_type", feedbackType);
        object.put("user_rooms", feedbackRooms);
        object.put("user_label", feedbackType);
        object.put("user_label_text", DurianClassifier.typeText(feedbackType));
        JSONObject research = ResearchAssessment.fromFeatures(features).toJson();
        object.put("research_maturity", research.optString("research_maturity"));
        object.put("research_variety_hint", research.optString("research_variety_hint"));
        object.put("research_quality", research.optString("research_quality"));
        object.put("research_quality_score", research.optInt("research_quality_score"));
        object.put("research_note", research.optString("research_note"));
        object.put("feature_summary", features.summary());
        double[] values = features.toArray();
        for (int i = 0; i < DurianFeatures.NAMES.length; i++) {
            object.put(DurianFeatures.NAMES[i], values[i]);
        }
        return object;
    }

    private File ensureThumbnail(File photoFile) throws Exception {
        File output = thumbnailFileFor(photoFile);
        if (output.exists() && output.lastModified() >= photoFile.lastModified()) {
            return output;
        }
        thumbsDir.mkdirs();
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(photoFile.getAbsolutePath(), bounds);
        int sampleSize = 1;
        int maxSide = Math.max(bounds.outWidth, bounds.outHeight);
        while (maxSide / sampleSize > 360) {
            sampleSize *= 2;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sampleSize;
        Bitmap bitmap = BitmapFactory.decodeFile(photoFile.getAbsolutePath(), options);
        if (bitmap == null) {
            return photoFile;
        }
        try (FileOutputStream out = new FileOutputStream(output, false)) {
            bitmap.compress(Bitmap.CompressFormat.JPEG, 78, out);
        } finally {
            bitmap.recycle();
        }
        return output;
    }

    private File thumbnailFileFor(File photoFile) {
        return new File(thumbsDir, photoFile.getName());
    }

    private List<File> thumbnailsFor(JSONObject row, List<File> photos) {
        List<File> thumbs = new ArrayList<>();
        JSONArray array = row.optJSONArray("thumbnails");
        if (array != null) {
            for (int i = 0; i < array.length(); i++) {
                String value = array.optString(i, "");
                if (!value.isEmpty()) {
                    File thumb = new File(thumbsDir, new File(value).getName());
                    thumbs.add(thumb.exists() ? thumb : photos.get(Math.min(i, photos.size() - 1)));
                }
            }
        }
        if (thumbs.isEmpty()) {
            for (File photo : photos) {
                thumbs.add(thumbnailFileFor(photo).exists() ? thumbnailFileFor(photo) : photo);
            }
        }
        return thumbs;
    }

    private List<File> photosFor(JSONObject row) {
        List<File> files = new ArrayList<>();
        for (String fileName : fileNames(row)) {
            File photo = new File(samplesDir, fileName);
            if (photo.exists()) {
                files.add(photo);
            }
        }
        return files;
    }

    private List<String> fileNames(JSONObject row) {
        List<String> names = new ArrayList<>();
        JSONArray array = row.optJSONArray("files");
        if (array != null) {
            for (int i = 0; i < array.length(); i++) {
                String value = array.optString(i, "");
                if (!value.isEmpty()) {
                    names.add(new File(value).getName());
                }
            }
        }
        if (names.isEmpty()) {
            String value = row.optString("file", "");
            if (!value.isEmpty()) {
                names.add(new File(value).getName());
            }
        }
        return names;
    }

    private List<String> thumbnailNames(JSONObject row) {
        List<String> names = new ArrayList<>();
        JSONArray array = row.optJSONArray("thumbnails");
        if (array != null) {
            for (int i = 0; i < array.length(); i++) {
                String value = array.optString(i, "");
                if (!value.isEmpty()) {
                    names.add(new File(value).getName());
                }
            }
        }
        return names;
    }

    private void addUploadInfo(JSONObject object) throws Exception {
        object.put("sample_type", "durian_classification");
        object.put("participant_id", currentParticipantId());
        object.put("participant_name", currentParticipantName());
        object.put("phone_manufacturer", Build.MANUFACTURER);
        object.put("phone_model", Build.MODEL);
        object.put("phone_device", Build.DEVICE);
        object.put("phone_label", Build.MANUFACTURER + " " + Build.MODEL);
    }

    private List<JSONObject> readRows() throws Exception {
        List<JSONObject> rows = new ArrayList<>();
        if (!metadataFile.exists()) {
            return rows;
        }
        String text = readUtf8(metadataFile);
        for (String line : text.split("\\R")) {
            if (!line.trim().isEmpty()) {
                rows.add(new JSONObject(line));
            }
        }
        return rows;
    }

    private void writeRows(List<JSONObject> rows) throws Exception {
        root.mkdirs();
        try (FileOutputStream out = new FileOutputStream(metadataFile, false)) {
            out.write(rowsToText(rows).getBytes(StandardCharsets.UTF_8));
        }
    }

    private static String rowsToText(List<JSONObject> rows) {
        StringBuilder builder = new StringBuilder();
        for (JSONObject row : rows) {
            builder.append(row).append('\n');
        }
        return builder.toString();
    }

    private static String readUtf8(File file) throws Exception {
        try (FileInputStream in = new FileInputStream(file);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static void add(ZipOutputStream out, File file, String name) throws Exception {
        out.putNextEntry(new ZipEntry(name));
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
        }
        out.closeEntry();
    }

    private static void addText(ZipOutputStream out, String name, String text) throws Exception {
        out.putNextEntry(new ZipEntry(name));
        out.write(text.getBytes(StandardCharsets.UTF_8));
        out.closeEntry();
    }
}

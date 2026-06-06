package com.example.seldurian;

import android.content.Context;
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
    private final Context context;
    private final File root;
    private final File samplesDir;
    private final File metadataFile;

    DatasetStore(Context context) {
        this.context = context.getApplicationContext();
        root = new File(context.getExternalFilesDir(null), "dataset");
        samplesDir = new File(root, "samples");
        metadataFile = new File(root, "metadata.jsonl");
        samplesDir.mkdirs();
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
                records.add(new DurianRecord(photoId, photo, files, photo.lastModified(), new Prediction(0, "", 0, ""), 0, "", "-"));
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
                row.optLong("created_at", firstPhoto.lastModified()),
                prediction,
                row.optInt("feedback_rooms", row.optInt("user_rooms", 0)),
                row.optString("feedback_type", row.optString("user_label", "")),
                analysisSummary(row)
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
        for (File photoFile : photoFiles) {
            files.put("samples/" + photoFile.getName());
        }
        object.put("files", files);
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
        double[] values = features.toArray();
        for (int i = 0; i < DurianFeatures.NAMES.length; i++) {
            object.put(DurianFeatures.NAMES[i], values[i]);
        }
        return object;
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

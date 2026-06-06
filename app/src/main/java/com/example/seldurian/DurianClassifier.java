package com.example.seldurian;

import android.content.Context;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class DurianClassifier {
    private static final String[] DEFAULT_LABELS = {"dry", "wet", "unripe", "dead"};
    private final Context context;
    private Model model;

    DurianClassifier(Context context) {
        this.context = context.getApplicationContext();
        this.model = loadBestModel();
    }

    Prediction predict(DurianFeatures features) {
        if (model != null) {
            return model.predict(features);
        }
        return classicPredict(features);
    }

    Prediction predictClassic(DurianFeatures features) {
        return classicPredict(features);
    }

    Prediction predictBundledOrClassic(DurianFeatures features) {
        Model bundledModel = loadBundledModel();
        if (bundledModel != null) {
            return bundledModel.predict(features);
        }
        return classicPredict(features);
    }

    Prediction predictUploadedModel(DurianFeatures features) {
        Model uploadedModel = loadNewestImportedModel();
        if (uploadedModel == null) {
            return new Prediction(0, "", 0, "未上传可用模型");
        }
        model = uploadedModel;
        return uploadedModel.predict(features);
    }

    boolean hasImportedModel() {
        return loadNewestImportedModel() != null;
    }

    String currentModelName() {
        return model == null ? "经典规则" : model.name;
    }

    void importModel(Uri uri) throws Exception {
        File dir = modelsDir();
        dir.mkdirs();
        File outFile = new File(dir, "durian_model_" + System.currentTimeMillis() + ".json");
        try (InputStream in = context.getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(outFile)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
        }
        model = parseModel(readUtf8(outFile), outFile.getName());
    }

    private Model loadBestModel() {
        Model imported = loadNewestImportedModel();
        if (imported != null) {
            return imported;
        }
        Model bundled = loadBundledModel();
        if (bundled != null) {
            return bundled;
        }
        return null;
    }

    private Model loadBundledModel() {
        try (InputStream in = context.getAssets().open("model.json")) {
            return parseModel(readAll(in), "内置线性模型");
        } catch (Exception ignored) {
            return null;
        }
    }

    private Model loadNewestImportedModel() {
        File[] files = modelsDir().listFiles((dir, name) -> name.endsWith(".json"));
        if (files != null && files.length > 0) {
            File newest = files[0];
            for (File file : files) {
                if (file.lastModified() > newest.lastModified()) {
                    newest = file;
                }
            }
            try {
                return parseModel(readUtf8(newest), newest.getName());
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private File modelsDir() {
        return new File(context.getExternalFilesDir(null), "models");
    }

    private static Prediction classicPredict(DurianFeatures f) {
        double roomScore = 4.0
                + Math.max(0.0, f.ridgeStrength - 0.55) * 1.8
                + Math.max(0.0, f.roundness - 0.72) * 0.8
                - Math.max(0.0, f.brownRatio - 0.18) * 1.2;
        int rooms = clamp((int) Math.round(roomScore), 3, 8);
        String type;
        double confidence;
        if (f.greenRatio > 0.46 || f.brightness < 0.24) {
            type = "unripe";
            confidence = 0.62 + Math.min(0.28, f.greenRatio * 0.3);
        } else if (f.brownRatio > 0.32 || f.contrast < 0.13) {
            type = "dead";
            confidence = 0.58 + Math.min(0.3, f.brownRatio * 0.4);
        } else if (f.yellowRatio > 0.36 && f.edgeDensity > 0.09) {
            type = "dry";
            confidence = 0.68;
        } else {
            type = "wet";
            confidence = 0.61;
        }
        return new Prediction(rooms, type, Math.min(0.96, confidence), "经典规则");
    }

    private static Model parseModel(String text, String name) throws Exception {
        JSONObject json = new JSONObject(text);
        JSONArray labelsJson = json.optJSONArray("labels");
        List<String> labels = new ArrayList<>();
        if (labelsJson == null) {
            for (String label : DEFAULT_LABELS) {
                labels.add(label);
            }
        } else {
            for (int i = 0; i < labelsJson.length(); i++) {
                labels.add(labelsJson.getString(i));
            }
        }
        return new Model(
                name,
                labels,
                json.optDouble("room_bias", 4.0),
                toVector(json.optJSONArray("room_weights"), DurianFeatures.NAMES.length),
                toVector(json.optJSONArray("class_bias"), labels.size()),
                toMatrix(json.optJSONArray("class_weights"), labels.size(), DurianFeatures.NAMES.length)
        );
    }

    private static double[] toVector(JSONArray array, int length) throws Exception {
        double[] values = new double[length];
        if (array == null) {
            return values;
        }
        for (int i = 0; i < Math.min(length, array.length()); i++) {
            values[i] = array.getDouble(i);
        }
        return values;
    }

    private static double[][] toMatrix(JSONArray array, int rows, int cols) throws Exception {
        double[][] values = new double[rows][cols];
        if (array == null) {
            return values;
        }
        for (int r = 0; r < Math.min(rows, array.length()); r++) {
            JSONArray row = array.getJSONArray(r);
            for (int c = 0; c < Math.min(cols, row.length()); c++) {
                values[r][c] = row.getDouble(c);
            }
        }
        return values;
    }

    static String typeText(String type) {
        switch (type) {
            case "dry":
                return "干包";
            case "wet":
                return "湿包";
            case "unripe":
                return "生包";
            case "dead":
                return "死包";
            case "unknown":
                return "不确定";
            default:
                return type;
        }
    }

    static String typeCode(String text) {
        if ("干包".equals(text)) return "dry";
        if ("湿包".equals(text)) return "wet";
        if ("生包".equals(text)) return "unripe";
        if ("死包".equals(text)) return "dead";
        if ("不确定".equals(text)) return "unknown";
        return text == null ? "" : text;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String readUtf8(File file) throws Exception {
        try (InputStream in = new java.io.FileInputStream(file)) {
            return readAll(in);
        }
    }

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) != -1) {
            out.write(buffer, 0, read);
        }
        return out.toString(StandardCharsets.UTF_8.name());
    }

    private static final class Model {
        final String name;
        final List<String> labels;
        final double roomBias;
        final double[] roomWeights;
        final double[] classBias;
        final double[][] classWeights;

        Model(String name, List<String> labels, double roomBias, double[] roomWeights, double[] classBias, double[][] classWeights) {
            this.name = name;
            this.labels = labels;
            this.roomBias = roomBias;
            this.roomWeights = roomWeights;
            this.classBias = classBias;
            this.classWeights = classWeights;
        }

        Prediction predict(DurianFeatures features) {
            double[] x = features.toArray();
            double roomScore = roomBias;
            for (int i = 0; i < Math.min(x.length, roomWeights.length); i++) {
                roomScore += roomWeights[i] * x[i];
            }
            double[] logits = new double[labels.size()];
            for (int r = 0; r < labels.size(); r++) {
                logits[r] = classBias[r];
                for (int c = 0; c < Math.min(x.length, classWeights[r].length); c++) {
                    logits[r] += classWeights[r][c] * x[c];
                }
            }
            double[] probs = softmax(logits);
            int best = 0;
            for (int i = 1; i < probs.length; i++) {
                if (probs[i] > probs[best]) {
                    best = i;
                }
            }
            return new Prediction(clamp((int) Math.round(roomScore), 3, 8), labels.get(best), probs[best], "模型 " + name);
        }

        private static double[] softmax(double[] logits) {
            double max = -Double.MAX_VALUE;
            for (double logit : logits) {
                max = Math.max(max, logit);
            }
            double sum = 0;
            double[] probs = new double[logits.length];
            for (int i = 0; i < logits.length; i++) {
                probs[i] = Math.exp(logits[i] - max);
                sum += probs[i];
            }
            for (int i = 0; i < probs.length; i++) {
                probs[i] /= Math.max(1e-9, sum);
            }
            return probs;
        }
    }
}

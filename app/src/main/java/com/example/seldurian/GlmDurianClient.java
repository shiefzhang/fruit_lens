package com.example.seldurian;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

final class GlmDurianClient {
    private static final String MODEL = "glm-4v-flash";
    private static final String ENDPOINT = "https://open.bigmodel.cn/api/paas/v4/chat/completions";

    Prediction judge(String apiKey, List<File> photos) throws Exception {
        if (apiKey == null || apiKey.trim().isEmpty()) {
            throw new IllegalArgumentException("请先配置智谱 API Key");
        }
        if (photos == null || photos.isEmpty()) {
            throw new IllegalArgumentException("请先拍照");
        }

        JSONObject request = buildRequest(photos);
        HttpURLConnection connection = (HttpURLConnection) new URL(ENDPOINT).openConnection();
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(60000);
        connection.setRequestMethod("POST");
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        connection.setRequestProperty("Authorization", "Bearer " + apiKey.trim());
        try (OutputStream out = connection.getOutputStream()) {
            out.write(request.toString().getBytes(StandardCharsets.UTF_8));
        }

        int code = connection.getResponseCode();
        InputStream stream = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
        String body = readAll(stream);
        if (code < 200 || code >= 300) {
            throw new IllegalStateException("智谱请求失败：" + code + " " + body);
        }
        return parsePrediction(body);
    }

    private JSONObject buildRequest(List<File> photos) throws Exception {
        JSONArray content = new JSONArray();
        content.put(new JSONObject()
                .put("type", "text")
                .put("text", prompt()));
        for (File photo : photos) {
            content.put(new JSONObject()
                    .put("type", "image_url")
                    .put("image_url", new JSONObject()
                            .put("url", "data:image/jpeg;base64," + encodeJpeg(photo))));
        }
        JSONArray messages = new JSONArray()
                .put(new JSONObject()
                        .put("role", "user")
                        .put("content", content));
        return new JSONObject()
                .put("model", MODEL)
                .put("messages", messages)
                .put("temperature", 0.2);
    }

    private String prompt() {
        return "你是榴莲外观评估助手。请根据同一颗榴莲的一张或多张照片判断房数和包型。"
                + "如果有多张照片，请先分别观察每张照片的房数、包型倾向、可见依据和不确定点，再综合所有照片的一致性给出最终判断。"
                + "只输出 JSON，不要输出 Markdown。顶层 JSON 字段必须是："
                + "rooms 数字，范围 3 到 8；"
                + "package_type 字符串，只能是 dry、wet、unripe、dead、unknown；"
                + "confidence 数字，范围 0 到 1；"
                + "reason 必须是中文自然语言字符串，不要把 JSON、数组或对象放进 reason；先简述逐张照片的观察，再说明综合结论，依据包括果形、棱线、鼓包、刺纹分布、成熟度。"
                + "可以额外包含 per_image 数组，数组元素包含 image_index、rooms、package_type、confidence、evidence，用于记录逐张照片判断。"
                + "如果混入了非榴莲照片、无关照片或不是同一颗榴莲的照片，请在逐张观察里指出并降低 confidence，最终结论只综合可信的榴莲照片。"
                + "如果照片不足以判断，package_type 用 unknown，confidence 降低，但仍尽量估计 rooms。"
                + "包型含义：dry=干包，wet=湿包，unripe=生包，dead=死包。";
    }

    private String encodeJpeg(File file) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        int sampleSize = 1;
        int maxSide = Math.max(bounds.outWidth, bounds.outHeight);
        while (maxSide / sampleSize > 1280) {
            sampleSize *= 2;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sampleSize;
        Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        if (bitmap == null) {
            throw new IllegalArgumentException("无法读取照片：" + file.getName());
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.JPEG, 78, out);
            return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
        } finally {
            bitmap.recycle();
        }
    }

    private Prediction parsePrediction(String responseBody) throws Exception {
        JSONObject response = new JSONObject(responseBody);
        JSONArray choices = response.optJSONArray("choices");
        if (choices == null || choices.length() == 0) {
            throw new IllegalStateException("智谱没有返回候选结果");
        }
        String text = choices.getJSONObject(0)
                .getJSONObject("message")
                .optString("content", "");
        JSONObject json = new JSONObject(cleanJson(text));
        JSONObject predictionJson = predictionObject(json);
        int rooms = clamp(predictionJson.optInt("rooms", 0), 3, 8);
        String type = normalizeType(predictionJson.optString("package_type", "unknown"));
        double confidence = Math.max(0.05, Math.min(0.99, predictionJson.optDouble("confidence", 0.5)));
        JSONArray perImage = predictionJson.optJSONArray("per_image");
        if (perImage == null && predictionJson != json) {
            perImage = json.optJSONArray("per_image");
        }
        String reason = reasonText(predictionJson.opt("reason"), perImage);
        if (reason.isEmpty() && predictionJson != json) {
            reason = reasonText(json.opt("reason"), perImage);
        }
        String source = "智谱 " + MODEL + (reason.isEmpty() ? "" : "：" + reason);
        return new Prediction(rooms, type, confidence, source);
    }

    private JSONObject predictionObject(JSONObject json) {
        if (json.has("rooms") || json.has("package_type")) {
            return json;
        }
        String[] keys = {"final", "summary", "result", "prediction"};
        for (String key : keys) {
            JSONObject nested = json.optJSONObject(key);
            if (nested != null && (nested.has("rooms") || nested.has("package_type"))) {
                return nested;
            }
        }
        return json;
    }

    private String reasonText(Object reasonValue, JSONArray perImage) {
        String reason = jsonValueToText(reasonValue).trim();
        String perImageText = perImageSummary(perImage);
        if (reason.isEmpty()) {
            return perImageText;
        }
        if (!perImageText.isEmpty() && !reason.contains("第1张") && !reason.contains("逐张")) {
            return perImageText + " 综合：" + reason;
        }
        return reason;
    }

    private String jsonValueToText(Object value) {
        if (value == null || value == JSONObject.NULL) {
            return "";
        }
        if (value instanceof JSONObject) {
            JSONObject object = (JSONObject) value;
            String evidence = firstText(object, "summary", "reason", "evidence", "observation", "conclusion");
            if (!evidence.isEmpty()) {
                return evidence;
            }
            return compactJsonObject(object);
        }
        if (value instanceof JSONArray) {
            return perImageSummary((JSONArray) value);
        }
        String text = String.valueOf(value).trim();
        if ((text.startsWith("{") && text.endsWith("}")) || (text.startsWith("[") && text.endsWith("]"))) {
            try {
                if (text.startsWith("{")) {
                    return jsonValueToText(new JSONObject(text));
                }
                return jsonValueToText(new JSONArray(text));
            } catch (Exception ignored) {
                return text;
            }
        }
        return text;
    }

    private String perImageSummary(JSONArray array) {
        if (array == null || array.length() == 0) {
            return "";
        }
        StringBuilder builder = new StringBuilder("逐张：");
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) {
                continue;
            }
            if (builder.length() > "逐张：".length()) {
                builder.append("；");
            }
            int imageIndex = item.optInt("image_index", i + 1);
            builder.append("第").append(imageIndex).append("张");
            String rooms = item.has("rooms") ? String.valueOf(item.optInt("rooms")) + "房" : "";
            String type = normalizeType(item.optString("package_type", ""));
            if (!rooms.isEmpty() || !"unknown".equals(type)) {
                builder.append("倾向");
                if (!rooms.isEmpty()) {
                    builder.append(rooms);
                }
                if (!"unknown".equals(type)) {
                    builder.append(DurianClassifier.typeText(type));
                }
            }
            String evidence = firstText(item, "evidence", "reason", "observation", "note");
            if (!evidence.isEmpty()) {
                builder.append("，").append(evidence);
            }
        }
        return builder.length() == "逐张：".length() ? "" : builder.append("。").toString();
    }

    private String firstText(JSONObject object, String... keys) {
        for (String key : keys) {
            String value = object.optString(key, "").trim();
            if (!value.isEmpty() && !"null".equalsIgnoreCase(value)) {
                return value;
            }
        }
        return "";
    }

    private String compactJsonObject(JSONObject object) {
        StringBuilder builder = new StringBuilder();
        int imageIndex = object.optInt("image_index", -1);
        if (imageIndex > 0) {
            builder.append("第").append(imageIndex).append("张");
        }
        if (object.has("rooms")) {
            if (builder.length() > 0) {
                builder.append("，");
            }
            builder.append(object.optInt("rooms")).append("房");
        }
        String type = normalizeType(object.optString("package_type", ""));
        if (!"unknown".equals(type)) {
            if (builder.length() > 0) {
                builder.append("，");
            }
            builder.append(DurianClassifier.typeText(type));
        }
        return builder.toString();
    }

    private String cleanJson(String text) {
        String value = text == null ? "" : text.trim();
        if (value.startsWith("```")) {
            value = value.replaceFirst("^```(?:json)?", "").replaceFirst("```$", "").trim();
        }
        int start = value.indexOf('{');
        int end = value.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return value.substring(start, end + 1);
        }
        return value;
    }

    private String normalizeType(String type) {
        String value = type == null ? "unknown" : type.trim().toLowerCase(Locale.US);
        if ("dry".equals(value) || "wet".equals(value) || "unripe".equals(value) || "dead".equals(value)) {
            return value;
        }
        return "unknown";
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private String readAll(InputStream in) throws Exception {
        if (in == null) {
            return "";
        }
        try (InputStream input = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }
}

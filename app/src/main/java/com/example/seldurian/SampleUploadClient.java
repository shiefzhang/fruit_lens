package com.example.seldurian;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

final class SampleUploadClient {
    private static final int TIMEOUT_MS = 120_000;

    interface ProgressListener {
        void onProgress(long uploadedBytes, long totalBytes);
    }

    private SampleUploadClient() {
    }

    static void upload(File zip, ProgressListener progressListener) throws Exception {
        String endpoint = uploadEndpoint();
        String token = uploadToken();

        HttpURLConnection connection = (HttpURLConnection) new URL(endpoint).openConnection();
        connection.setConnectTimeout(TIMEOUT_MS);
        connection.setReadTimeout(TIMEOUT_MS);
        connection.setRequestMethod("POST");
        connection.setDoOutput(true);
        connection.setFixedLengthStreamingMode(zip.length());
        connection.setRequestProperty("Authorization", "Bearer " + token);
        connection.setRequestProperty("Content-Type", "application/zip");
        connection.setRequestProperty("X-Filename", zip.getName());
        connection.setRequestProperty("User-Agent", "SelDurian-Android/" + BuildConfig.VERSION_NAME);

        try {
            try (InputStream input = new BufferedInputStream(new FileInputStream(zip));
                 OutputStream output = new BufferedOutputStream(connection.getOutputStream())) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                long uploadedBytes = 0;
                while ((read = input.read(buffer)) != -1) {
                    output.write(buffer, 0, read);
                    uploadedBytes += read;
                    progressListener.onProgress(uploadedBytes, zip.length());
                }
            }
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) {
                throw new IllegalStateException("服务器拒绝上传(" + status + "): " + responseText(connection.getErrorStream()));
            }
        } finally {
            connection.disconnect();
        }
    }

    private static String uploadEndpoint() {
        String endpoint = BuildConfig.SAMPLE_UPLOAD_URL.trim();
        if (!endpoint.startsWith("https://")) {
            throw new IllegalStateException("上传服务尚未配置");
        }
        return endpoint;
    }

    private static String uploadToken() {
        String token = BuildConfig.SAMPLE_UPLOAD_TOKEN.trim();
        if (token.length() < 32) {
            throw new IllegalStateException("上传服务 token 尚未配置");
        }
        return token;
    }

    private static String responseText(InputStream input) throws Exception {
        if (input == null) {
            return "无详细信息";
        }
        try (InputStream source = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[1024];
            int read;
            while (output.size() < 4096 && (read = source.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            return output.toString(StandardCharsets.UTF_8.name()).trim();
        }
    }
}

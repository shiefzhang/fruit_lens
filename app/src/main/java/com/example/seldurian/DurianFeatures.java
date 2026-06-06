package com.example.seldurian;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.File;
import java.util.List;
import java.util.Locale;

final class DurianFeatures {
    static final String[] NAMES = {
            "yellow_ratio",
            "green_ratio",
            "brown_ratio",
            "brightness",
            "contrast",
            "edge_density",
            "ridge_strength",
            "roundness",
            "elongation"
    };

    final double yellowRatio;
    final double greenRatio;
    final double brownRatio;
    final double brightness;
    final double contrast;
    final double edgeDensity;
    final double ridgeStrength;
    final double roundness;
    final double elongation;

    DurianFeatures(double yellowRatio, double greenRatio, double brownRatio, double brightness,
                   double contrast, double edgeDensity, double ridgeStrength, double roundness, double elongation) {
        this.yellowRatio = yellowRatio;
        this.greenRatio = greenRatio;
        this.brownRatio = brownRatio;
        this.brightness = brightness;
        this.contrast = contrast;
        this.edgeDensity = edgeDensity;
        this.ridgeStrength = ridgeStrength;
        this.roundness = roundness;
        this.elongation = elongation;
    }

    static DurianFeatures fromFile(File file) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        int sample = 1;
        int max = Math.max(bounds.outWidth, bounds.outHeight);
        while (max / sample > 640) {
            sample *= 2;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        Bitmap decoded = BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        if (decoded == null) {
            return new DurianFeatures(0, 0, 0, 0, 0, 0, 0, 0, 0);
        }
        Bitmap bitmap = Bitmap.createScaledBitmap(decoded, 160, 160, true);
        if (bitmap != decoded) {
            decoded.recycle();
        }

        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        double yellow = 0;
        double green = 0;
        double brown = 0;
        double sum = 0;
        double sumSq = 0;
        double edge = 0;
        double maskCount = 0;
        int[] columnMask = new int[width];

        double[] gray = new double[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int color = bitmap.getPixel(x, y);
                int r = (color >> 16) & 0xff;
                int g = (color >> 8) & 0xff;
                int b = color & 0xff;
                float[] hsv = new float[3];
                android.graphics.Color.RGBToHSV(r, g, b, hsv);
                double value = hsv[2];
                double saturation = hsv[1];
                double hue = hsv[0];
                double lum = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0;
                gray[y * width + x] = lum;
                sum += lum;
                sumSq += lum * lum;
                boolean likelyDurian = saturation > 0.12 && value > 0.12 && hue >= 15 && hue <= 145;
                if (likelyDurian) {
                    maskCount += 1.0;
                    columnMask[x] += 1;
                    if (hue >= 35 && hue <= 68 && saturation > 0.2) {
                        yellow += 1.0;
                    } else if (hue > 68 && hue <= 145 && saturation > 0.18) {
                        green += 1.0;
                    } else if (hue >= 15 && hue < 35) {
                        brown += 1.0;
                    }
                }
            }
        }

        for (int y = 1; y < height - 1; y++) {
            for (int x = 1; x < width - 1; x++) {
                double gx = gray[y * width + x + 1] - gray[y * width + x - 1];
                double gy = gray[(y + 1) * width + x] - gray[(y - 1) * width + x];
                if (Math.hypot(gx, gy) > 0.16) {
                    edge += 1.0;
                }
            }
        }

        int activeCols = 0;
        int activeRows = 0;
        int transitions = 0;
        boolean previous = false;
        for (int value : columnMask) {
            boolean current = value > height * 0.18;
            if (current) {
                activeCols += 1;
            }
            if (current != previous) {
                transitions += 1;
            }
            previous = current;
        }
        for (int y = 0; y < height; y++) {
            int rowMask = 0;
            for (int x = 0; x < width; x++) {
                int color = bitmap.getPixel(x, y);
                int r = (color >> 16) & 0xff;
                int g = (color >> 8) & 0xff;
                int b = color & 0xff;
                float[] hsv = new float[3];
                android.graphics.Color.RGBToHSV(r, g, b, hsv);
                if (hsv[1] > 0.12 && hsv[2] > 0.12 && hsv[0] >= 15 && hsv[0] <= 145) {
                    rowMask += 1;
                }
            }
            if (rowMask > width * 0.18) {
                activeRows += 1;
            }
        }
        double pixels = width * height;
        double mean = sum / pixels;
        double variance = Math.max(0, sumSq / pixels - mean * mean);
        double safeMask = Math.max(1, maskCount);
        double roundness = activeCols / (double) width;
        double elongation = activeRows <= 0 ? 0 : activeCols / (double) activeRows;
        double ridgeStrength = Math.min(1.0, transitions / 18.0 + edge / pixels * 0.6);
        bitmap.recycle();
        return new DurianFeatures(
                yellow / safeMask,
                green / safeMask,
                brown / safeMask,
                mean,
                Math.sqrt(variance),
                edge / pixels,
                ridgeStrength,
                roundness,
                elongation
        );
    }

    static DurianFeatures average(List<DurianFeatures> features) {
        if (features == null || features.isEmpty()) {
            return new DurianFeatures(0, 0, 0, 0, 0, 0, 0, 0, 0);
        }
        double[] sums = new double[NAMES.length];
        for (DurianFeatures feature : features) {
            double[] values = feature.toArray();
            for (int i = 0; i < sums.length; i++) {
                sums[i] += values[i];
            }
        }
        double count = features.size();
        return new DurianFeatures(
                sums[0] / count,
                sums[1] / count,
                sums[2] / count,
                sums[3] / count,
                sums[4] / count,
                sums[5] / count,
                sums[6] / count,
                sums[7] / count,
                sums[8] / count
        );
    }

    double[] toArray() {
        return new double[]{yellowRatio, greenRatio, brownRatio, brightness, contrast, edgeDensity, ridgeStrength, roundness, elongation};
    }

    String summary() {
        return String.format(Locale.US,
                "黄 %.0f%%  绿 %.0f%%  褐 %.0f%%\n亮度 %.2f  对比 %.2f  边缘 %.2f\n棱线 %.2f  轮廓 %.2f  长宽 %.2f",
                yellowRatio * 100, greenRatio * 100, brownRatio * 100,
                brightness, contrast, edgeDensity, ridgeStrength, roundness, elongation);
    }
}

package com.example.seldurian;

final class Prediction {
    final int rooms;
    final String packageType;
    final double confidence;
    final String source;

    Prediction(int rooms, String packageType, double confidence, String source) {
        this.rooms = rooms;
        this.packageType = packageType;
        this.confidence = confidence;
        this.source = source;
    }
}

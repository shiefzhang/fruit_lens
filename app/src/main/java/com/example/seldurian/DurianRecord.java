package com.example.seldurian;

import java.io.File;
import java.util.List;

final class DurianRecord {
    final String photoId;
    final File photoFile;
    final List<File> photoFiles;
    final long createdAt;
    final Prediction prediction;
    final int feedbackRooms;
    final String feedbackType;
    final String analysisSummary;

    DurianRecord(String photoId, File photoFile, List<File> photoFiles, long createdAt, Prediction prediction, int feedbackRooms, String feedbackType, String analysisSummary) {
        this.photoId = photoId;
        this.photoFile = photoFile;
        this.photoFiles = photoFiles;
        this.createdAt = createdAt;
        this.prediction = prediction;
        this.feedbackRooms = feedbackRooms;
        this.feedbackType = feedbackType;
        this.analysisSummary = analysisSummary;
    }
}

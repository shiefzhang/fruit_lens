package com.example.seldurian;

import java.io.File;
import java.util.List;

final class DurianRecord {
    final String photoId;
    final File photoFile;
    final List<File> photoFiles;
    final List<File> thumbnailFiles;
    final long createdAt;
    final Prediction prediction;
    final int feedbackRooms;
    final String feedbackType;
    final String analysisSummary;
    final String featureSummary;

    DurianRecord(String photoId, File photoFile, List<File> photoFiles, long createdAt, Prediction prediction, int feedbackRooms, String feedbackType, String analysisSummary) {
        this(photoId, photoFile, photoFiles, photoFiles, createdAt, prediction, feedbackRooms, feedbackType, analysisSummary, "");
    }

    DurianRecord(String photoId, File photoFile, List<File> photoFiles, List<File> thumbnailFiles, long createdAt, Prediction prediction, int feedbackRooms, String feedbackType, String analysisSummary, String featureSummary) {
        this.photoId = photoId;
        this.photoFile = photoFile;
        this.photoFiles = photoFiles;
        this.thumbnailFiles = thumbnailFiles;
        this.createdAt = createdAt;
        this.prediction = prediction;
        this.feedbackRooms = feedbackRooms;
        this.feedbackType = feedbackType;
        this.analysisSummary = analysisSummary;
        this.featureSummary = featureSummary;
    }
}

package com.example.seldurian;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.InputType;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class MainActivity extends Activity {
    private static final int REQ_CAMERA = 10;
    private static final int REQ_CAPTURE = 20;
    private static final int REQ_IMPORT_MODEL = 30;
    private static final int REQ_IMPORT_PACKAGE_MODEL = 31;
    private static final int REQ_IMPORT_ROOM_MODEL = 32;
    private static final int MAX_PHOTOS = 4;
    private static final int AI_MODE_CURRENT = 0;
    private static final int AI_MODE_UPLOADED_MODEL = 1;
    private static final int AI_MODE_FREE_LLM = 2;
    private static final String PREFS_AI = "ai_judgement";
    private static final String PREF_AI_MODE = "mode";
    private static final String PREF_GLM_API_KEY = "glm_api_key";
    private static final String[] AI_MODE_NAMES = {"当前判断逻辑", "上传模型判断", "免费大模型判断"};
    private static final int GREEN = 0xFF216B3A;
    private static final int GREEN_DARK = 0xFF12351F;
    private static final int GREEN_SOFT = 0xFFE9F5E6;
    private static final int GOLD = 0xFFC98A18;
    private static final int GOLD_SOFT = 0xFFFFF5D8;
    private static final int BLUE = 0xFF286AAE;
    private static final int BLUE_SOFT = 0xFFEAF3FF;
    private static final int BACKGROUND = 0xFFF7F4EA;
    private static final int SURFACE = 0xFFFFFFFF;
    private static final int SURFACE_ALT = 0xFFFBFAF4;
    private static final int BORDER = 0xFFE3DED0;
    private static final int TEXT = 0xFF213127;
    private static final int MUTED = 0xFF667064;
    private static final int TYPE_UNRIPE = 0xFF20A83A;
    private static final int TYPE_DRY = 0xFFFFC400;
    private static final int TYPE_WET = 0xFFFF8C00;
    private static final int TYPE_DEAD = 0xFF5F6368;
    private static final String[] TYPE_CODES = {"dry", "wet", "unripe", "dead"};
    private static final String[] TYPE_TEXTS = {"干包", "湿包", "生包", "死包"};

    private DatasetStore store;
    private DurianClassifier classifier;
    private ModelSlotStore modelSlotStore;
    private GlmDurianClient glmClient;
    private Button pickTabButton;
    private Button listTabButton;
    private LinearLayout pickPage;
    private LinearLayout listPage;
    private TextView statusText;
    private TextView resultText;
    private TextView featureText;
    private TextView researchText;
    private TextView modelText;
    private TextView yoloModelText;
    private TextView aiModeHelpText;
    private TextView listSummaryText;
    private LinearLayout previewGrid;
    private LinearLayout recordList;
    private Button uploadSelectedButton;
    private Button deleteSelectedButton;
    private CheckBox selectAllCheckBox;
    private Spinner roomSpinner;
    private Spinner aiModeSpinner;
    private Button runFreeModelButton;
    private final List<RadioButton> typeButtons = new ArrayList<>();
    private boolean updatingFeedbackControls;

    private final List<DurianRecord> records = new ArrayList<>();
    private final Set<String> selectedSampleIds = new HashSet<>();
    private final List<File> currentPhotoFiles = new ArrayList<>();
    private final List<CheckBox> recordCheckBoxes = new ArrayList<>();
    private final Map<String, Bitmap> thumbnailCache = new HashMap<>();
    private final Map<String, String> featureSummaryCache = new HashMap<>();
    private String currentSampleId;
    private String pendingSampleId;
    private boolean pendingCaptureFromDetail;
    private File pendingPhotoFile;
    private int pendingPhotoIndex;
    private DurianFeatures currentFeatures;
    private Prediction currentPrediction;
    private int selectedAiMode = AI_MODE_CURRENT;
    private AlertDialog currentRecordDetailDialog;
    private String currentRecordDetailSampleId;
    private boolean listDirty = true;
    private boolean uploadingSelectedSamples;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new DatasetStore(this);
        classifier = new DurianClassifier(this);
        modelSlotStore = new ModelSlotStore(this);
        glmClient = new GlmDurianClient();
        selectedAiMode = getSharedPreferences(PREFS_AI, MODE_PRIVATE).getInt(PREF_AI_MODE, AI_MODE_CURRENT);
        setContentView(buildUi());
        showTab(true);
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(24));
        root.setBackgroundColor(BACKGROUND);
        scroll.addView(root);

        root.addView(heroView());

        LinearLayout tabs = row();
        pickTabButton = compactButton("拍照挑榴莲");
        listTabButton = compactButton("列表");
        pickTabButton.setOnClickListener(v -> showTab(true));
        listTabButton.setOnClickListener(v -> showTab(false));
        tabs.addView(pickTabButton, new LinearLayout.LayoutParams(0, dp(44), 1));
        tabs.addView(listTabButton, new LinearLayout.LayoutParams(0, dp(44), 1));
        root.addView(tabs);

        statusText = panelText();
        statusText.setGravity(Gravity.CENTER);
        statusText.setTypeface(Typeface.DEFAULT_BOLD);
        statusText.setTextColor(GREEN_DARK);
        statusText.setBackground(rounded(GREEN_SOFT, 0xFFCFE5CF, dp(10)));
        root.addView(statusText);

        pickPage = new LinearLayout(this);
        pickPage.setOrientation(LinearLayout.VERTICAL);
        buildPickPage(pickPage);
        root.addView(pickPage);

        listPage = new LinearLayout(this);
        listPage.setOrientation(LinearLayout.VERTICAL);
        buildListPage(listPage);
        root.addView(listPage);

        return scroll;
    }

    private View heroView() {
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(18), dp(18), dp(18), dp(16));
        hero.setBackground(rounded(0xFFFFFBEE, 0xFFE5C978, dp(18)));
        hero.setElevation(dp(2));

        TextView brand = text("镜择佳榴", 30, GREEN_DARK, true);
        brand.setGravity(Gravity.CENTER);
        TextView subtitle = text("榴莲拍照判断与样本闭环", 16, GREEN, true);
        subtitle.setGravity(Gravity.CENTER);
        TextView hint = text("拍 1-4 张照片，统一触发 AI 判断，再记录切开反馈。", 13, MUTED, false);
        hint.setGravity(Gravity.CENTER);

        hero.addView(brand, fullWrapParams());
        hero.addView(subtitle, fullWrapParams());
        hero.addView(hint, fullWrapParams());
        LinearLayout.LayoutParams params = fullWrapParams();
        params.setMargins(0, 0, 0, dp(10));
        hero.setLayoutParams(params);
        return hero;
    }

    private void buildPickPage(LinearLayout root) {
        LinearLayout actions = row();
        Button newSample = primaryButton("新榴莲");
        newSample.setOnClickListener(v -> clearCurrentSample());
        Button capture = primaryButton("拍照");
        capture.setOnClickListener(v -> startCapture());
        actions.addView(newSample, new LinearLayout.LayoutParams(0, dp(48), 1));
        actions.addView(capture, new LinearLayout.LayoutParams(0, dp(48), 1));
        root.addView(actions);

        previewGrid = new LinearLayout(this);
        previewGrid.setOrientation(LinearLayout.VERTICAL);
        previewGrid.setPadding(0, 0, 0, dp(8));
        root.addView(previewGrid);

        resultText = panelText();
        resultText.setText(predictionText(null));
        resultText.setGravity(Gravity.CENTER);
        resultText.setTextSize(22);
        resultText.setTypeface(Typeface.DEFAULT_BOLD);
        resultText.setTextColor(TEXT);
        resultText.setBackground(rounded(0xFFEAF8EC, 0xFFBFDDBF, dp(14)));
        root.addView(resultText);

        LinearLayout aiModePanel = panel();
        aiModeSpinner = new Spinner(this);
        ArrayAdapter<String> aiModeAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, AI_MODE_NAMES);
        aiModeSpinner.setAdapter(aiModeAdapter);
        aiModeSpinner.setSelection(Math.max(0, Math.min(AI_MODE_NAMES.length - 1, selectedAiMode)));
        aiModeSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (selectedAiMode == position) {
                    updateAiModeHelp();
                    return;
                }
                selectedAiMode = position;
                getSharedPreferences(PREFS_AI, MODE_PRIVATE).edit().putInt(PREF_AI_MODE, selectedAiMode).apply();
                updateAiModeHelp();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        aiModePanel.addView(aiModeHeader(aiModeSpinner, 15));
        aiModeHelpText = text("", 13, 0xFF445047, false);
        aiModeHelpText.setPadding(0, dp(8), 0, dp(8));
        aiModePanel.addView(aiModeHelpText);
        LinearLayout freeModelRow = row();
        Button freeModelConfig = secondaryButton("配置智谱 Key");
        freeModelConfig.setOnClickListener(v -> showGlmKeyDialog());
        runFreeModelButton = secondaryButton("开始AI判断");
        runFreeModelButton.setOnClickListener(v -> startCurrentAiJudgment(true));
        freeModelRow.addView(freeModelConfig, new LinearLayout.LayoutParams(0, dp(48), 1));
        freeModelRow.addView(runFreeModelButton, new LinearLayout.LayoutParams(0, dp(48), 1));
        aiModePanel.addView(freeModelRow);
        root.addView(aiModePanel);

        LinearLayout feedbackPanel = panel();
        LinearLayout feedbackRow = row();
        feedbackRow.addView(text("房数", 14, 0xFF223128, true), new LinearLayout.LayoutParams(dp(56), ViewGroup.LayoutParams.WRAP_CONTENT));
        roomSpinner = new Spinner(this);
        ArrayAdapter<String> roomAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"未反馈", "3 房", "4 房", "5 房", "6 房", "7 房", "8 房"});
        roomSpinner.setAdapter(roomAdapter);
        roomSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                autoSaveFeedback();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        feedbackRow.addView(roomSpinner, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        feedbackPanel.addView(feedbackRow);
        feedbackPanel.addView(typeRadioRow(typeButtons, ""));
        root.addView(feedbackPanel);

        featureText = panelText();
        featureText.setTextSize(13);
        featureText.setText("图像特征\n拍照后显示平均图像特征。");
        featureText.setBackground(rounded(BLUE_SOFT, 0xFFC6DDF4, dp(12)));
        root.addView(featureText);

        researchText = panelText();
        researchText.setTextSize(14);
        researchText.setText("研究规则\n拍照后显示现成研究规则：成熟度、品种外观倾向、外观质量。");
        researchText.setBackground(rounded(GOLD_SOFT, 0xFFE7D69C, dp(12)));
        root.addView(researchText);

        TextView packageInfoText = panelText();
        packageInfoText.setTextSize(13);
        packageInfoText.setText(packageTypeGuideText());
        packageInfoText.setBackground(rounded(0xFFFFFBEE, 0xFFE7D69C, dp(12)));
        root.addView(packageInfoText);

        LinearLayout modelPanel = panel();
        modelText = text("", 14, 0xFF223128, false);
        modelPanel.addView(modelText);
        Button importModel = secondaryButton("上传训练好的模型 JSON");
        importModel.setOnClickListener(v -> pickModel());
        modelPanel.addView(importModel);
        yoloModelText = text("", 14, 0xFF223128, false);
        modelPanel.addView(yoloModelText);
        LinearLayout yoloRow = row();
        Button importPackageModel = secondaryButton("上传包型分类模型");
        importPackageModel.setOnClickListener(v -> pickYoloModel(REQ_IMPORT_PACKAGE_MODEL));
        Button importRoomModel = secondaryButton("上传房数模型");
        importRoomModel.setOnClickListener(v -> pickYoloModel(REQ_IMPORT_ROOM_MODEL));
        yoloRow.addView(importPackageModel, new LinearLayout.LayoutParams(0, dp(48), 1));
        yoloRow.addView(importRoomModel, new LinearLayout.LayoutParams(0, dp(48), 1));
        modelPanel.addView(yoloRow);
        root.addView(modelPanel);

        updatePreviewGrid();
        updateAiModeHelp();
        updateModelText();
    }

    private void buildListPage(LinearLayout root) {
        LinearLayout actions = row();
        uploadSelectedButton = compactButton("上传所选");
        uploadSelectedButton.setTextColor(BLUE);
        uploadSelectedButton.setBackground(rounded(SURFACE, BLUE, dp(12)));
        uploadSelectedButton.setOnClickListener(v -> confirmUploadSelectedSamples());
        deleteSelectedButton = compactButton("删除所选");
        deleteSelectedButton.setTextColor(0xFFB33A3A);
        deleteSelectedButton.setBackground(rounded(SURFACE, 0xFFB33A3A, dp(12)));
        deleteSelectedButton.setOnClickListener(v -> confirmDeleteSelected());
        actions.addView(uploadSelectedButton, new LinearLayout.LayoutParams(0, dp(46), 1));
        actions.addView(deleteSelectedButton, new LinearLayout.LayoutParams(0, dp(46), 1));
        root.addView(actions);

        recordList = new LinearLayout(this);
        recordList.setOrientation(LinearLayout.VERTICAL);
        root.addView(recordList, fullWrapParams());
    }

    private void showTab(boolean pickTab) {
        statusText.setVisibility(pickTab ? View.VISIBLE : View.GONE);
        pickPage.setVisibility(pickTab ? View.VISIBLE : View.GONE);
        listPage.setVisibility(pickTab ? View.GONE : View.VISIBLE);
        styleTab(pickTabButton, pickTab, GREEN);
        styleTab(listTabButton, !pickTab, BLUE);
        if (pickTab) {
            refreshStatus("给同一个榴莲最多拍 4 张照片，建议拍正面、侧面、果柄和底部。");
        } else {
            if (listDirty) {
                refreshList();
            } else {
                updateListSelectionStatus();
            }
        }
    }

    private void startCapture() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
            return;
        }
        if (currentPhotoFiles.size() >= MAX_PHOTOS) {
            toast("当前榴莲已经拍满 4 张照片");
            return;
        }
        try {
            if (currentSampleId == null) {
                currentSampleId = store.newPhotoId();
            }
            pendingSampleId = currentSampleId;
            pendingPhotoIndex = nextPhotoIndex(pendingSampleId);
            pendingPhotoFile = store.photoFileFor(pendingSampleId, pendingPhotoIndex);
            Uri uri = store.photoUri(pendingPhotoFile);
            Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            intent.putExtra(MediaStore.EXTRA_OUTPUT, uri);
            intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(intent, REQ_CAPTURE);
        } catch (Exception e) {
            toast("无法启动相机：" + e.getMessage());
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_CAMERA && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startCapture();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_CAPTURE && resultCode == RESULT_OK && pendingPhotoFile != null && pendingPhotoFile.exists()) {
            handleCapturedPhoto();
        } else if (requestCode == REQ_CAPTURE) {
            pendingCaptureFromDetail = false;
        } else if (requestCode == REQ_IMPORT_MODEL && resultCode == RESULT_OK && data != null && data.getData() != null) {
            importModel(data.getData());
        } else if (requestCode == REQ_IMPORT_PACKAGE_MODEL && resultCode == RESULT_OK && data != null && data.getData() != null) {
            importYoloModel(ModelSlotStore.SLOT_PACKAGE_TYPE, data.getData(), "包型分类模型");
        } else if (requestCode == REQ_IMPORT_ROOM_MODEL && resultCode == RESULT_OK && data != null && data.getData() != null) {
            importYoloModel(ModelSlotStore.SLOT_ROOM_COUNT, data.getData(), "房数模型");
        }
    }

    private void handleCapturedPhoto() {
        try {
            if (!pendingSampleId.equals(currentSampleId)) {
                currentSampleId = pendingSampleId;
            }
            store.compressCapturedPhoto(pendingPhotoFile);
            currentPhotoFiles.add(pendingPhotoFile);
            saveCurrentSampleWithoutJudgment();
            updatePreviewGrid();
            markListDirty();
            if (pendingCaptureFromDetail) {
                String sampleId = currentSampleId;
                pendingCaptureFromDetail = false;
                reopenDetailAfterCapture(sampleId);
            }
        } catch (Exception e) {
            pendingCaptureFromDetail = false;
            toast("分析失败：" + e.getMessage());
        }
    }

    private void reopenDetailAfterCapture(String sampleId) {
        try {
            records.clear();
            records.addAll(store.listRecords());
            for (DurianRecord record : records) {
                if (record.photoId.equals(sampleId)) {
                    showRecordDetail(record);
                    return;
                }
            }
            if (sampleId != null && currentPrediction != null && !currentPhotoFiles.isEmpty()) {
                showRecordDetail(new DurianRecord(sampleId, currentPhotoFiles.get(0), new ArrayList<>(currentPhotoFiles),
                        System.currentTimeMillis(), currentPrediction, 0, "", ""));
            }
        } catch (Exception e) {
            toast("刷新样本详情失败：" + e.getMessage());
        }
    }

    private void saveCurrentSampleWithoutJudgment() throws Exception {
        if (currentPhotoFiles.isEmpty()) {
            return;
        }
        List<DurianFeatures> allFeatures = new ArrayList<>();
        for (File file : currentPhotoFiles) {
            allFeatures.add(DurianFeatures.fromFile(file));
        }
        currentFeatures = DurianFeatures.average(allFeatures);
        currentPrediction = new Prediction(0, "", 0, "等待AI判断");
        resultText.setText("已保存照片\n点击“开始AI判断”后再输出房数和包型。");
        resultText.setTextColor(TEXT);
        featureText.setText("图像特征\n" + currentFeatures.summary());
        researchText.setText("研究规则\n" + ResearchAssessment.fromFeatures(currentFeatures).summary());
        store.append(currentSampleId, new ArrayList<>(currentPhotoFiles), currentFeatures, currentPrediction, 0, "");
    }

    private Prediction predictBySelectedAiMode(DurianFeatures features) {
        switch (selectedAiMode) {
            case AI_MODE_UPLOADED_MODEL:
                Prediction uploaded = classifier.predictUploadedModel(features);
                if (uploaded.rooms <= 0) {
                    return new Prediction(0, "", 0, "上传模型判断：请先上传模型 JSON");
                }
                return uploaded;
            case AI_MODE_FREE_LLM:
                return new Prediction(0, "", 0, "智谱 GLM-4V-Flash：等待接口返回");
            case AI_MODE_CURRENT:
            default:
                return classifier.predictBundledOrClassic(features);
        }
    }

    private String pendingPredictionText(Prediction prediction) {
        String source = prediction == null ? "" : prediction.source;
        if (selectedAiMode == AI_MODE_UPLOADED_MODEL) {
            return "上传模型判断尚未启用\n请先在下方上传训练好的模型 JSON；已上传 YOLO/ONNX/TFLite 模型后，还需要接入对应推理代码才能自动判断。";
        }
        if (selectedAiMode == AI_MODE_FREE_LLM) {
            return "免费大模型判断待完成\n已准备好照片。配置智谱 API Key 后，App 会把照片发送到 GLM-4V-Flash 判断房数和包型。";
        }
        return source.isEmpty() ? "未分析" : source;
    }

    private int nextPhotoIndex(String sampleId) {
        for (int i = 1; i <= MAX_PHOTOS; i++) {
            File file = store.photoFileFor(sampleId, i);
            if (!file.exists() || !currentPhotoFiles.contains(file)) {
                return i;
            }
        }
        return currentPhotoFiles.size() + 1;
    }

    private void clearCurrentSample() {
        currentSampleId = null;
        currentPhotoFiles.clear();
        currentFeatures = null;
        currentPrediction = null;
        resultText.setText(predictionText(null));
        resultText.setTextColor(TEXT);
        if (roomSpinner != null) {
            roomSpinner.setSelection(0);
        }
        setSelectedType(typeButtons, "");
        featureText.setText("图像特征\n拍照后显示平均图像特征。");
        researchText.setText("研究规则\n拍照后显示现成研究规则：成熟度、品种外观倾向、外观质量。");
        updatePreviewGrid();
        refreshStatus("新榴莲样本已准备好。");
    }

    private void applyPredictionToControls(Prediction prediction) {
        if (prediction == null || prediction.rooms <= 0) {
            return;
        }
        updatingFeedbackControls = true;
        roomSpinner.setSelection(0);
        updatingFeedbackControls = false;
    }

    private void saveFeedback() {
        if (currentSampleId == null || currentPhotoFiles.isEmpty()) {
            toast("请先拍照或从列表选择一条数据");
            return;
        }
        int rooms = selectedFeedbackRooms(roomSpinner);
        String type = selectedTypeCode(typeButtons);
        if (rooms <= 0 || type.isEmpty()) {
            toast("请选择房数和包型");
            return;
        }
        saveFeedbackFor(currentSampleId, rooms, type);
    }

    private void autoSaveFeedback() {
        if (updatingFeedbackControls || currentSampleId == null || currentPhotoFiles.isEmpty()) {
            return;
        }
        String type = selectedTypeCode(typeButtons);
        if (type.isEmpty()) {
            return;
        }
        int rooms = selectedFeedbackRooms(roomSpinner);
        if (rooms <= 0) {
            return;
        }
        saveFeedbackFor(currentSampleId, rooms, type, false);
    }

    private void saveFeedbackFor(String sampleId, int rooms, String type) {
        saveFeedbackFor(sampleId, rooms, type, true);
    }

    private void saveFeedbackFor(String sampleId, int rooms, String type, boolean showToast) {
        try {
            store.updateFeedback(sampleId, rooms, type);
            markListDirty();
            if (sampleId.equals(currentSampleId)) {
                updatingFeedbackControls = true;
                roomSpinner.setSelection(roomPosition(rooms));
                setSelectedType(typeButtons, type);
                updatingFeedbackControls = false;
            }
            if (showToast) {
                toast("已保存反馈");
            }
        } catch (Exception e) {
            toast("保存失败：" + e.getMessage());
        }
    }

    private void refreshList() {
        try {
            records.clear();
            records.addAll(store.listRecords());
            Set<String> visibleIds = new HashSet<>();
            for (DurianRecord record : records) {
                visibleIds.add(record.photoId);
            }
            selectedSampleIds.retainAll(visibleIds);
            updateListSelectionStatus();
            if (recordList != null) {
                recordCheckBoxes.clear();
                recordList.removeAllViews();
                recordList.addView(listHeader());
                for (DurianRecord record : records) {
                    recordList.addView(recordRow(record));
                }
                updateListSelectionStatus();
            }
            listDirty = false;
            updateModelText();
        } catch (Exception e) {
            toast("刷新记录失败：" + e.getMessage());
        }
    }

    private void markListDirty() {
        listDirty = true;
        if (listPage != null && listPage.getVisibility() == View.VISIBLE) {
            refreshList();
        }
    }

    private void loadRecordToPickPage(DurianRecord record) {
        currentSampleId = record.photoId;
        currentPhotoFiles.clear();
        currentPhotoFiles.addAll(record.photoFiles);
        currentPrediction = record.prediction;
        List<DurianFeatures> features = new ArrayList<>();
        for (File file : currentPhotoFiles) {
            features.add(DurianFeatures.fromFile(file));
        }
        currentFeatures = DurianFeatures.average(features);
        setPredictionResult(record.prediction);
        featureText.setText("图像特征\n" + currentFeatures.summary());
        researchText.setText("研究规则\n" + ResearchAssessment.fromFeatures(currentFeatures).summary());
        updatingFeedbackControls = true;
        if (record.feedbackRooms > 0) {
            roomSpinner.setSelection(roomPosition(record.feedbackRooms));
        } else {
            applyPredictionToControls(record.prediction);
        }
        String feedbackType = record.feedbackType.isEmpty() ? record.prediction.packageType : record.feedbackType;
        setSelectedType(typeButtons, record.feedbackType.isEmpty() ? "" : feedbackType);
        updatingFeedbackControls = false;
        updatePreviewGrid();
        showTab(true);
    }

    private View listHeader() {
        LinearLayout row = row();
        row.setPadding(0, dp(8), 0, dp(4));
        selectAllCheckBox = new CheckBox(this);
        boolean allSelected = !records.isEmpty() && selectedSampleIds.size() == records.size();
        selectAllCheckBox.setChecked(allSelected);
        selectAllCheckBox.setOnClickListener(v -> {
            selectedSampleIds.clear();
            if (selectAllCheckBox.isChecked()) {
                for (DurianRecord record : records) {
                    selectedSampleIds.add(record.photoId);
                }
            }
            for (CheckBox checkBox : recordCheckBoxes) {
                checkBox.setChecked(selectAllCheckBox.isChecked());
            }
            updateListSelectionStatus();
        });
        row.addView(selectAllCheckBox, new LinearLayout.LayoutParams(dp(44), dp(44)));
        row.addView(text("采样时间", 12, BLUE, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        row.addView(text("AI判断", 12, BLUE, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f));
        row.addView(text("真实反馈", 12, BLUE, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f));
        row.addView(text("分析数据", 12, BLUE, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.1f));
        return row;
    }

    private View recordRow(DurianRecord record) {
        LinearLayout panel = panel();
        panel.setPadding(dp(10), dp(10), dp(10), dp(10));

        LinearLayout first = row();
        CheckBox checkBox = new CheckBox(this);
        checkBox.setChecked(selectedSampleIds.contains(record.photoId));
        checkBox.setOnClickListener(v -> {
            if (checkBox.isChecked()) {
                selectedSampleIds.add(record.photoId);
            } else {
                selectedSampleIds.remove(record.photoId);
            }
            updateListSelectionStatus();
        });
        recordCheckBoxes.add(checkBox);
        first.addView(checkBox, new LinearLayout.LayoutParams(dp(44), dp(44)));
        first.addView(text(shortTime(record.createdAt), 13, TEXT, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        first.addView(listModelText(record), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f));
        first.addView(listFeedbackText(record), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f));
        panel.addView(first);

        LinearLayout second = row();
        second.setGravity(Gravity.TOP);
        second.addView(thumbnailGrid(record), new LinearLayout.LayoutParams(dp(148), dp(148)));
        TextView detail = text(listDetailText(record), 12, 0xFF445047, false);
        detail.setPadding(dp(10), 0, 0, 0);
        second.addView(detail, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        panel.addView(second);

        return panel;
    }

    private View thumbnailGrid(DurianRecord record) {
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(0, 0, 0, 0);
        grid.setOnClickListener(v -> showRecordDetail(record));
        for (int rowIndex = 0; rowIndex < 2; rowIndex++) {
            LinearLayout line = row();
            line.setPadding(0, 0, 0, 0);
            for (int col = 0; col < 2; col++) {
                int index = rowIndex * 2 + col;
                ImageView image = new ImageView(this);
                image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                image.setBackground(rounded(0xFFECE8DC, BORDER, dp(8)));
                if (index < record.thumbnailFiles.size()) {
                    File photo = record.thumbnailFiles.get(index);
                    image.setImageBitmap(decodePreview(photo));
                }
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(70), 1);
                params.setMargins(dp(2), dp(2), dp(2), dp(2));
                line.addView(image, params);
            }
            grid.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        }
        return grid;
    }

    private void showRecordDetail(DurianRecord record) {
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(8), dp(8), dp(8), 0);
        content.setBackgroundColor(BACKGROUND);
        scroll.addView(content);

        final AlertDialog[] dialogHolder = new AlertDialog[1];
        content.addView(detailThumbnailGrid(record, dialogHolder), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(260)));

        LinearLayout feedbackPanel = panel();
        LinearLayout feedbackRow = row();
        feedbackRow.addView(text("房数", 14, TEXT, true), new LinearLayout.LayoutParams(dp(56), ViewGroup.LayoutParams.WRAP_CONTENT));
        Spinner detailRooms = new Spinner(this);
        ArrayAdapter<String> roomAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"未反馈", "3 房", "4 房", "5 房", "6 房", "7 房", "8 房"});
        detailRooms.setAdapter(roomAdapter);
        detailRooms.setSelection(record.feedbackRooms > 0 ? roomPosition(record.feedbackRooms) : 0);
        feedbackRow.addView(detailRooms, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        feedbackPanel.addView(feedbackRow);
        List<RadioButton> detailTypeButtons = new ArrayList<>();
        feedbackPanel.addView(typeRadioRow(detailTypeButtons, record.feedbackType, false));
        content.addView(feedbackPanel);

        TextView modelDetail = detailBlock("AI 判断", sampleDetailPredictionText(record), 0xFFEAF3FF);
        content.addView(modelDetail);
        LinearLayout aiActionPanel = panel();
        Spinner detailAiMode = new Spinner(this);
        ArrayAdapter<String> aiModeAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, AI_MODE_NAMES);
        detailAiMode.setAdapter(aiModeAdapter);
        detailAiMode.setSelection(Math.max(0, Math.min(AI_MODE_NAMES.length - 1, selectedAiMode)));
        aiActionPanel.addView(aiModeHeader(detailAiMode, 14));
        TextView detailAiHint = text(detailAiModeHelp(detailAiMode.getSelectedItemPosition()), 12, MUTED, false);
        detailAiMode.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                detailAiHint.setText(detailAiModeHelp(position));
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        aiActionPanel.addView(detailAiHint);
        LinearLayout aiButtons = row();
        Button rerunAi = secondaryButton("开始AI判断");
        aiButtons.addView(rerunAi, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        aiActionPanel.addView(aiButtons);
        content.addView(aiActionPanel);

        DurianFeatures features = featuresFor(record);
        TextView featureDetail = panelText();
        featureDetail.setTextSize(13);
        featureDetail.setBackground(rounded(BLUE_SOFT, 0xFFC6DDF4, dp(12)));
        featureDetail.setText("图像特征\n" + features.summary());
        content.addView(featureDetail);
        TextView researchDetail = panelText();
        researchDetail.setTextSize(14);
        researchDetail.setBackground(rounded(GOLD_SOFT, 0xFFE7D69C, dp(12)));
        researchDetail.setText("研究规则\n" + ResearchAssessment.fromFeatures(features).summary());
        content.addView(researchDetail);

        rerunAi.setOnClickListener(v -> rejudgeRecordFromDetail(record, detailAiMode.getSelectedItemPosition(), modelDetail));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("榴莲样本详情")
                .setView(scroll)
                .setNegativeButton("关闭", null)
                .setPositiveButton("保存反馈", (saveDialog, which) -> {
                    int rooms = selectedFeedbackRooms(detailRooms);
                    String type = selectedTypeCode(detailTypeButtons);
                    if (rooms <= 0 || type.isEmpty()) {
                        toast("请选择房数和包型");
                        return;
                    }
                    saveFeedbackFor(record.photoId, rooms, type);
                })
                .create();
        dialogHolder[0] = dialog;
        currentRecordDetailDialog = dialog;
        currentRecordDetailSampleId = record.photoId;
        dialog.setOnDismissListener(d -> {
            if (currentRecordDetailDialog == dialog) {
                currentRecordDetailDialog = null;
                currentRecordDetailSampleId = null;
            }
        });
        dialog.show();
    }

    private void rejudgeRecordFromDetail(DurianRecord record, int mode, TextView modelDetail) {
        try {
            DurianRecord latest = latestRecord(record.photoId);
            if (latest == null || latest.photoFiles.isEmpty()) {
                modelDetail.setText("AI 判断\n该样本照片已删除，无法判断。");
                return;
            }
            selectAiMode(mode);
            currentSampleId = latest.photoId;
            currentPhotoFiles.clear();
            currentPhotoFiles.addAll(existingFiles(latest.photoFiles));
            currentFeatures = featuresFor(latest);
            if (selectedAiMode == AI_MODE_FREE_LLM) {
                startFreeModelAnalysisFromDetail(latest.photoId, new ArrayList<>(currentPhotoFiles), currentFeatures, modelDetail);
                return;
            }
            currentPrediction = predictBySelectedAiMode(currentFeatures);
            if (currentPrediction.rooms > 0) {
                applyPredictionToControls(currentPrediction);
                setPredictionResult(currentPrediction);
                modelDetail.setText(sampleDetailPredictionText(currentPrediction, System.currentTimeMillis()));
            } else {
                resultText.setText(pendingPredictionText(currentPrediction));
                resultText.setTextColor(TEXT);
                modelDetail.setText("AI 判断\n" + pendingPredictionText(currentPrediction));
            }
            store.append(latest.photoId, new ArrayList<>(currentPhotoFiles), currentFeatures, currentPrediction, 0, "");
            markListDirty();
            updateModelText();
            toast("AI判断已完成");
        } catch (Exception e) {
            toast("AI判断失败：" + e.getMessage());
        }
    }

    private DurianRecord latestRecord(String sampleId) throws Exception {
        for (DurianRecord record : store.listRecords()) {
            if (record.photoId.equals(sampleId)) {
                return record;
            }
        }
        return null;
    }

    private List<File> existingFiles(List<File> source) {
        List<File> result = new ArrayList<>();
        for (File file : source) {
            if (file != null && file.exists()) {
                result.add(file);
            }
        }
        return result;
    }

    private String detailAiModeHelp(int mode) {
        switch (mode) {
            case AI_MODE_UPLOADED_MODEL:
                return classifier.hasImportedModel()
                        ? "点击“开始AI判断”，使用已上传的模型 JSON 判断当前样本。"
                        : "请先上传模型 JSON；YOLO/ONNX/TFLite 槽位目前只保存文件，自动推理还需接入运行代码。";
            case AI_MODE_FREE_LLM:
                return hasGlmApiKey()
                        ? "点击“开始AI判断”，调用智谱 GLM-4V-Flash 判断当前样本。"
                        : "请先配置智谱 API Key，再点击“开始AI判断”调用 GLM-4V-Flash。";
            case AI_MODE_CURRENT:
            default:
                return "点击“开始AI判断”，使用当前 App 内置逻辑离线估计。";
        }
    }

    private void startFreeModelAnalysisFromDetail(String sampleId, List<File> photos, DurianFeatures features, TextView modelDetail) {
        List<File> requestPhotos = existingFiles(photos);
        if (requestPhotos.isEmpty()) {
            modelDetail.setText("AI 判断\n该样本没有可用照片，无法调用大模型。");
            return;
        }
        String apiKey = glmApiKey();
        if (apiKey.isEmpty()) {
            modelDetail.setText("AI 判断\n免费大模型判断尚未配置\n请先配置智谱 API Key。");
            showGlmKeyDialog();
            return;
        }
        modelDetail.setText("AI 判断\n正在调用智谱 GLM-4V-Flash 判断房数和包型...");
        resultText.setText("正在调用智谱 GLM-4V-Flash 判断房数和包型...\n照片会发送到智谱开放平台接口。");
        resultText.setTextColor(TEXT);
        new Thread(() -> {
            try {
                Prediction prediction = glmClient.judge(apiKey, requestPhotos);
                runOnUiThread(() -> applyFreeModelPredictionFromDetail(sampleId, requestPhotos, features, prediction, modelDetail));
            } catch (Exception e) {
                runOnUiThread(() -> modelDetail.setText("AI 判断\n智谱判断失败\n" + e.getMessage()));
            }
        }).start();
    }

    private void applyFreeModelPredictionFromDetail(String sampleId, List<File> photos, DurianFeatures features, Prediction prediction, TextView modelDetail) {
        currentPrediction = prediction;
        if (currentSampleId == null || currentSampleId.equals(sampleId)) {
            currentSampleId = sampleId;
            currentPhotoFiles.clear();
            currentPhotoFiles.addAll(photos);
            currentFeatures = features;
            applyPredictionToControls(prediction);
            setPredictionResult(prediction);
            updatePreviewGrid();
        }
        modelDetail.setText(sampleDetailPredictionText(prediction, System.currentTimeMillis()));
        try {
            store.append(sampleId, photos, features, prediction, 0, "");
            markListDirty();
        } catch (Exception e) {
            toast("保存智谱结果失败：" + e.getMessage());
        }
        updateModelText();
        toast("智谱判断已完成");
    }

    private void selectAiMode(int mode) {
        selectedAiMode = Math.max(0, Math.min(AI_MODE_NAMES.length - 1, mode));
        getSharedPreferences(PREFS_AI, MODE_PRIVATE).edit().putInt(PREF_AI_MODE, selectedAiMode).apply();
        if (aiModeSpinner != null && aiModeSpinner.getSelectedItemPosition() != selectedAiMode) {
            aiModeSpinner.setSelection(selectedAiMode);
        }
        updateAiModeHelp();
    }

    private View detailThumbnailGrid(DurianRecord record, AlertDialog[] dialogHolder) {
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        for (int rowIndex = 0; rowIndex < 2; rowIndex++) {
            LinearLayout line = row();
            line.setPadding(0, 0, 0, 0);
            for (int col = 0; col < 2; col++) {
                int index = rowIndex * 2 + col;
                ImageView image = new ImageView(this);
                image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                image.setBackground(rounded(0xFFECE8DC, BORDER, dp(8)));
                if (index < record.photoFiles.size()) {
                    File photo = record.photoFiles.get(index);
                    image.setImageBitmap(decodePreview(photo));
                    image.setOnClickListener(v -> showRecordPhotoDetail(record, photo, index));
                } else {
                    image.setScaleType(ImageView.ScaleType.CENTER);
                    image.setImageResource(com.example.seldurian.R.drawable.ic_camera_gray);
                    image.setOnClickListener(v -> startCaptureFromDetail(record, dialogHolder));
                }
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(124), 1);
                params.setMargins(dp(2), dp(2), dp(2), dp(2));
                line.addView(image, params);
            }
            grid.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        }
        return grid;
    }

    private void startCaptureFromDetail(DurianRecord record, AlertDialog[] dialogHolder) {
        if (record.photoFiles.size() >= MAX_PHOTOS) {
            toast("当前榴莲已经拍满 4 张照片");
            return;
        }
        if (dialogHolder != null && dialogHolder.length > 0 && dialogHolder[0] != null) {
            dialogHolder[0].dismiss();
        }
        prepareRecordForCapture(record);
        pendingCaptureFromDetail = true;
        startCapture();
    }

    private void prepareRecordForCapture(DurianRecord record) {
        currentSampleId = record.photoId;
        currentPhotoFiles.clear();
        currentPhotoFiles.addAll(record.photoFiles);
        currentPrediction = record.prediction;
        currentFeatures = featuresFor(record);
    }

    private void showRecordPhotoDetail(DurianRecord record, File photo, int index) {
        currentSampleId = record.photoId;
        currentPhotoFiles.clear();
        currentPhotoFiles.addAll(record.photoFiles);
        currentPrediction = record.prediction;
        currentFeatures = featuresFor(record);
        showCurrentPhotoDetail(photo, index);
    }

    private Bitmap decodeLargePreview(File file) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 2;
        return BitmapFactory.decodeFile(file.getAbsolutePath(), options);
    }

    private String modelSummary(DurianRecord record) {
        return record.prediction.rooms > 0
                ? record.prediction.rooms + "房 " + DurianClassifier.typeText(record.prediction.packageType)
                : "未分析";
    }

    private String feedbackSummary(DurianRecord record) {
        return record.feedbackRooms > 0
                ? record.feedbackRooms + "房 " + DurianClassifier.typeText(record.feedbackType)
                : "未反馈";
    }

    private SpannableString packageTypeGuideText() {
        String text = "包型说明\n"
                + "干包：成熟果肉，水分少；外皮脆爽不粘手，入口香甜，口感清爽，通常不粘核。\n"
                + "湿包：成熟果肉，水分足；外皮略粘手，质地软糯，甜润浓郁。\n"
                + "生包：成熟度不足；开壳后果肉偏淡白，回熟困难，口感偏硬且甜度不足。\n"
                + "死包：果肉失去正常后熟能力，基本放不熟，通常不建议继续等待。";
        SpannableString span = new SpannableString(text);
        int titleStart = text.indexOf("包型说明");
        if (titleStart >= 0) {
            span.setSpan(new StyleSpan(Typeface.BOLD), titleStart, titleStart + "包型说明".length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            span.setSpan(new ForegroundColorSpan(GREEN), titleStart, titleStart + "包型说明".length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        stylePackageGuideLabel(span, text, "干包", "dry");
        stylePackageGuideLabel(span, text, "湿包", "wet");
        stylePackageGuideLabel(span, text, "生包", "unripe");
        stylePackageGuideLabel(span, text, "死包", "dead");
        return span;
    }

    private void stylePackageGuideLabel(SpannableString span, String text, String label, String typeCode) {
        int start = text.indexOf(label + "：");
        if (start < 0) {
            return;
        }
        span.setSpan(new StyleSpan(Typeface.BOLD), start, start + label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        span.setSpan(new ForegroundColorSpan(typeColor(typeCode)), start, start + label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private TextView listModelText(DurianRecord record) {
        TextView view = text("", 13, BLUE, false);
        view.setText(listResultSpan("AI", record.prediction.rooms, record.prediction.packageType, BLUE, "未分析"));
        return view;
    }

    private TextView listFeedbackText(DurianRecord record) {
        TextView view = text("", 13, GREEN, false);
        view.setText(listResultSpan("反馈", record.feedbackRooms, record.feedbackType, GREEN, "未反馈"));
        return view;
    }

    private SpannableString listResultSpan(String label, int rooms, String typeCode, int labelColor, String emptyText) {
        String typeText = typeCode == null || typeCode.isEmpty() ? "" : DurianClassifier.typeText(typeCode);
        String value = rooms > 0 ? rooms + "房" + (typeText.isEmpty() ? "" : " " + typeText) : emptyText;
        String text = label + "\n" + value;
        SpannableString span = new SpannableString(text);
        span.setSpan(new RelativeSizeSpan(0.78f), 0, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        span.setSpan(new ForegroundColorSpan(labelColor), 0, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        span.setSpan(new StyleSpan(Typeface.BOLD), 0, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int valueStart = text.indexOf(value);
        if (valueStart >= 0) {
            span.setSpan(new StyleSpan(Typeface.BOLD), valueStart, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (rooms > 0) {
                String roomText = rooms + "房";
                span.setSpan(new ForegroundColorSpan(roomColor(rooms)), valueStart, valueStart + roomText.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                if (!typeText.isEmpty()) {
                    int typeStart = text.indexOf(typeText, valueStart);
                    if (typeStart >= 0) {
                        span.setSpan(new ForegroundColorSpan(typeColor(typeCode)), typeStart, typeStart + typeText.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                }
            } else {
                span.setSpan(new ForegroundColorSpan(0xFF8A938C), valueStart, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return span;
    }

    private String detailSummary(DurianRecord record) {
        return "置信度：" + (record.prediction.confidence > 0 ? String.format(Locale.US, "%.0f%%", record.prediction.confidence * 100) : "-");
    }

    private String listDetailText(DurianRecord record) {
        if (isLargeModelPrediction(record.prediction)) {
            return detailSummary(record)
                    + "\n模型来源：" + record.prediction.source
                    + "\n判断时间：" + shortTime(record.createdAt);
        }
        return detailSummary(record)
                + "\n研究规则：" + listAnalysisSummary(record)
                + "\n图像特征：\n" + listFeatureSummary(record);
    }

    private boolean isLargeModelPrediction(Prediction prediction) {
        if (prediction == null || prediction.source == null) {
            return false;
        }
        String source = prediction.source;
        return source.startsWith("智谱") || source.contains("GLM-4V") || source.contains("glm-4v");
    }

    private TextView detailBlock(String title, CharSequence body, int backgroundColor) {
        TextView view = panelText();
        view.setTextSize(14);
        view.setBackground(rounded(backgroundColor, backgroundColor == BLUE_SOFT ? 0xFFC6DDF4 : BORDER, dp(12)));
        view.setText(body);
        return view;
    }

    private SpannableString sampleDetailFeedbackText(DurianRecord record) {
        String room = record.feedbackRooms > 0 ? record.feedbackRooms + " 房" : "未反馈";
        String type = record.feedbackType.isEmpty() ? "未反馈" : DurianClassifier.typeText(record.feedbackType);
        String text = "反馈\n房数：" + room + "\n包型：" + type;
        SpannableString span = new SpannableString(text);
        styleDetailTitle(span, text, "反馈");
        int roomStart = text.indexOf(room);
        if (roomStart >= 0) {
            span.setSpan(new StyleSpan(Typeface.BOLD), roomStart, roomStart + room.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            span.setSpan(new ForegroundColorSpan(record.feedbackRooms > 0 ? roomColor(record.feedbackRooms) : 0xFF667064), roomStart, roomStart + room.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        int typeStart = text.indexOf(type, text.indexOf("包型："));
        if (typeStart >= 0) {
            span.setSpan(new StyleSpan(Typeface.BOLD), typeStart, typeStart + type.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            span.setSpan(new ForegroundColorSpan(record.feedbackType.isEmpty() ? 0xFF667064 : typeColor(record.feedbackType)), typeStart, typeStart + type.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return span;
    }

    private SpannableString sampleDetailPredictionText(DurianRecord record) {
        return sampleDetailPredictionText(record.prediction, record.createdAt);
    }

    private SpannableString sampleDetailPredictionText(Prediction prediction, long time) {
        String room = prediction.rooms > 0 ? prediction.rooms + " 房" : "未分析";
        String type = prediction.packageType == null || prediction.packageType.isEmpty()
                ? "未分析"
                : DurianClassifier.typeText(prediction.packageType);
        String confidence = prediction.confidence > 0 ? String.format(Locale.US, "%.0f%%", prediction.confidence * 100) : "-";
        String text = "AI 判断\n房数：" + room
                + "\n包型：" + type
                + "\n置信度：" + confidence
                + "\n模型来源：" + prediction.source
                + "\n时间：" + fullTime(time);
        SpannableString span = new SpannableString(text);
        styleDetailTitle(span, text, "AI 判断");
        int roomStart = text.indexOf(room);
        if (roomStart >= 0) {
            span.setSpan(new StyleSpan(Typeface.BOLD), roomStart, roomStart + room.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            span.setSpan(new ForegroundColorSpan(prediction.rooms > 0 ? roomColor(prediction.rooms) : 0xFF667064), roomStart, roomStart + room.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        int typeStart = text.indexOf(type, text.indexOf("包型："));
        if (typeStart >= 0) {
            span.setSpan(new StyleSpan(Typeface.BOLD), typeStart, typeStart + type.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            span.setSpan(new ForegroundColorSpan(prediction.packageType == null || prediction.packageType.isEmpty() ? 0xFF667064 : typeColor(prediction.packageType)), typeStart, typeStart + type.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        int sourceStart = text.indexOf("模型来源：");
        if (sourceStart >= 0) {
            span.setSpan(new RelativeSizeSpan(0.86f), sourceStart, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            span.setSpan(new ForegroundColorSpan(0xFF667064), sourceStart, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return span;
    }

    private void styleDetailTitle(SpannableString span, String text, String title) {
        int start = text.indexOf(title);
        if (start >= 0) {
            span.setSpan(new StyleSpan(Typeface.BOLD), start, start + title.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            span.setSpan(new RelativeSizeSpan(1.12f), start, start + title.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            span.setSpan(new ForegroundColorSpan(GREEN), start, start + title.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    private String listAnalysisSummary(DurianRecord record) {
        return record.analysisSummary == null || record.analysisSummary.isEmpty() ? "-" : record.analysisSummary;
    }

    private String listFeatureSummary(DurianRecord record) {
        if (record.featureSummary != null && !record.featureSummary.isEmpty()) {
            return record.featureSummary;
        }
        return "已保存样本，点田字格查看详情";
    }

    private String featureCacheKey(DurianRecord record) {
        StringBuilder builder = new StringBuilder(record.photoId).append('#').append(record.photoFiles.size());
        for (File file : record.photoFiles) {
            builder.append('#').append(file.getName()).append(':').append(file.lastModified()).append(':').append(file.length());
        }
        return builder.toString();
    }

    private DurianFeatures featuresFor(DurianRecord record) {
        List<DurianFeatures> features = new ArrayList<>();
        for (File file : record.photoFiles) {
            features.add(DurianFeatures.fromFile(file));
        }
        return DurianFeatures.average(features);
    }

    private void updateListSelectionStatus() {
        if (listSummaryText != null) {
            listSummaryText.setText("");
        }
        if (uploadSelectedButton != null) {
            uploadSelectedButton.setText("上传所选 (" + selectedSampleIds.size() + ")");
            uploadSelectedButton.setEnabled(!uploadingSelectedSamples && !selectedSampleIds.isEmpty());
        }
        if (deleteSelectedButton != null) {
            deleteSelectedButton.setText("删除所选 (" + selectedSampleIds.size() + ")");
            deleteSelectedButton.setEnabled(!uploadingSelectedSamples && !selectedSampleIds.isEmpty());
        }
        if (selectAllCheckBox != null) {
            selectAllCheckBox.setChecked(!records.isEmpty() && selectedSampleIds.size() == records.size());
        }
    }

    private String shortTime(long time) {
        return new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(new Date(time));
    }

    private String fullTime(long time) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date(time));
    }

    private void exportDataset() {
        try {
            Uri uri = store.exportZip();
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("application/zip");
            share.putExtra(Intent.EXTRA_STREAM, uri);
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share, "下载或分享榴莲数据集"));
        } catch (Exception e) {
            toast("导出失败：" + e.getMessage());
        }
    }

    private void confirmUploadSelectedSamples() {
        if (selectedSampleIds.isEmpty()) {
            toast("请先选择要上传的样本");
            return;
        }
        List<DurianRecord> uploadRecords = selectedRecords();
        List<DurianRecord> feedbackRecords = withFeedback(uploadRecords);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(4), dp(4), dp(4), 0);
        content.addView(text("将上传选中的 " + uploadRecords.size() + " 条榴莲样本到训练样本采集服务器。未填写反馈的数据不会被自动删除。", 15, 0xFF223128, false));

        CheckBox deleteFeedbackCheckBox = new CheckBox(this);
        deleteFeedbackCheckBox.setText("上传后删除选中数据中有反馈的数据（" + feedbackRecords.size() + " 条）");
        deleteFeedbackCheckBox.setChecked(true);
        content.addView(deleteFeedbackCheckBox);

        new AlertDialog.Builder(this)
                .setTitle("上传所选榴莲样本")
                .setView(content)
                .setNegativeButton("取消", null)
                .setPositiveButton("上传", (dialog, which) -> uploadSelectedSamples(new HashSet<>(selectedSampleIds), feedbackRecords, deleteFeedbackCheckBox.isChecked()))
                .show();
    }

    private void uploadSelectedSamples(Set<String> uploadIds, List<DurianRecord> feedbackRecords, boolean deleteFeedbackAfterUpload) {
        uploadingSelectedSamples = true;
        updateListSelectionStatus();

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(4), dp(4), dp(4), 0);
        TextView message = text("正在整理所选榴莲样本...", 15, 0xFF223128, false);
        content.addView(message);
        ProgressBar progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setIndeterminate(true);
        progressBar.setMax(100);
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        progressParams.topMargin = dp(12);
        content.addView(progressBar, progressParams);

        AlertDialog progressDialog = new AlertDialog.Builder(this)
                .setTitle("上传所选榴莲样本")
                .setView(content)
                .setPositiveButton("关闭", null)
                .setCancelable(false)
                .create();
        progressDialog.setOnShowListener(dialog -> progressDialog.getButton(AlertDialog.BUTTON_POSITIVE).setVisibility(View.GONE));
        progressDialog.show();

        new Thread(() -> {
            try {
                File zip = store.exportSelectedFile(uploadIds);
                runOnUiThread(() -> message.setText("正在上传：0%"));
                SampleUploadClient.upload(zip, (uploadedBytes, totalBytes) -> {
                    int percent = totalBytes == 0 ? 100 : (int) (uploadedBytes * 100 / totalBytes);
                    runOnUiThread(() -> {
                        progressBar.setIndeterminate(false);
                        progressBar.setProgress(percent);
                        message.setText("正在上传：" + percent + "%");
                    });
                });

                String cleanupError = null;
                int deletedFeedbackCount = 0;
                Set<String> feedbackIds = idsOf(feedbackRecords);
                if (deleteFeedbackAfterUpload && !feedbackIds.isEmpty()) {
                    try {
                        store.deleteSelected(feedbackIds);
                        thumbnailCache.clear();
                        featureSummaryCache.clear();
                        deletedFeedbackCount = feedbackIds.size();
                    } catch (Exception e) {
                        cleanupError = e.getMessage();
                    }
                }

                int finalDeletedFeedbackCount = deletedFeedbackCount;
                String finalCleanupError = cleanupError;
                runOnUiThread(() -> {
                    String result;
                    if (finalCleanupError != null) {
                        result = "已上传 " + uploadIds.size() + " 条榴莲样本，但删除有反馈数据失败：" + finalCleanupError;
                    } else if (finalDeletedFeedbackCount > 0) {
                        selectedSampleIds.removeAll(feedbackIds);
                        result = "已上传 " + uploadIds.size() + " 条榴莲样本，并删除 " + finalDeletedFeedbackCount + " 条有反馈的数据。";
                    } else {
                        result = "已上传 " + uploadIds.size() + " 条榴莲样本，本地数据已保留。";
                    }
                    uploadingSelectedSamples = false;
                    progressBar.setIndeterminate(false);
                    progressBar.setProgress(100);
                    progressDialog.setTitle("上传完成");
                    message.setText(result);
                    progressDialog.getButton(AlertDialog.BUTTON_POSITIVE).setVisibility(View.VISIBLE);
                    progressDialog.setCancelable(true);
                    toast(result);
                    if (finalDeletedFeedbackCount > 0) {
                        refreshList();
                    } else {
                        updateListSelectionStatus();
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    String result = "上传失败：" + e.getMessage();
                    uploadingSelectedSamples = false;
                    progressBar.setIndeterminate(false);
                    progressDialog.setTitle("上传失败");
                    message.setText(result);
                    progressDialog.getButton(AlertDialog.BUTTON_POSITIVE).setVisibility(View.VISIBLE);
                    progressDialog.setCancelable(true);
                    toast(result);
                    updateListSelectionStatus();
                });
            }
        }, "durian-sample-upload").start();
    }

    private List<DurianRecord> selectedRecords() {
        List<DurianRecord> selected = new ArrayList<>();
        for (DurianRecord record : records) {
            if (selectedSampleIds.contains(record.photoId)) {
                selected.add(record);
            }
        }
        return selected;
    }

    private List<DurianRecord> withFeedback(List<DurianRecord> source) {
        List<DurianRecord> result = new ArrayList<>();
        for (DurianRecord record : source) {
            if (record.feedbackRooms > 0 && record.feedbackType != null && !record.feedbackType.isEmpty()) {
                result.add(record);
            }
        }
        return result;
    }

    private Set<String> idsOf(List<DurianRecord> source) {
        Set<String> ids = new HashSet<>();
        for (DurianRecord record : source) {
            ids.add(record.photoId);
        }
        return ids;
    }

    private void confirmDeleteSelected() {
        if (selectedSampleIds.isEmpty()) {
            toast("请先选择要删除的样本");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("删除所选样本")
                .setMessage("确定删除所选 " + selectedSampleIds.size() + " 条榴莲样本？照片和元数据都会删除。")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (dialog, which) -> deleteSelected())
                .show();
    }

    private void deleteSelected() {
        try {
            store.deleteSelected(new HashSet<>(selectedSampleIds));
            thumbnailCache.clear();
            featureSummaryCache.clear();
            selectedSampleIds.clear();
            refreshList();
            toast("已删除所选样本");
        } catch (Exception e) {
            toast("删除失败：" + e.getMessage());
        }
    }

    private void pickModel() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        startActivityForResult(intent, REQ_IMPORT_MODEL);
    }

    private void pickYoloModel(int requestCode) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, requestCode);
    }

    private void importModel(Uri uri) {
        try {
            classifier.importModel(uri);
            updateModelText();
            toast("模型已导入并启用");
        } catch (Exception e) {
            toast("模型导入失败：" + e.getMessage());
        }
    }

    private void importYoloModel(String slot, Uri uri, String title) {
        try {
            modelSlotStore.importModel(slot, uri);
            updateModelText();
            toast(title + "已上传。后续接入 YOLO11 导出的 TFLite/ONNX/NCNN 推理后即可启用。");
        } catch (Exception e) {
            toast(title + "上传失败：" + e.getMessage());
        }
    }

    private void updatePreviewGrid() {
        previewGrid.removeAllViews();
        for (int row = 0; row < 2; row++) {
            LinearLayout line = row();
            for (int col = 0; col < 2; col++) {
                int index = row * 2 + col;
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(132), 1);
                params.setMargins(dp(3), dp(3), dp(3), dp(3));
                line.addView(photoSlot(index), params);
            }
            previewGrid.addView(line);
        }
        updateAiModeHelp();
    }

    private View photoSlot(int index) {
        LinearLayout slot = new LinearLayout(this);
        slot.setOrientation(LinearLayout.VERTICAL);
        slot.setGravity(Gravity.CENTER);
        slot.setPadding(dp(6), dp(6), dp(6), dp(6));
        slot.setBackground(rounded(SURFACE_ALT, BORDER, dp(12)));
        slot.setElevation(dp(1));

        if (index >= currentPhotoFiles.size()) {
            ImageView camera = new ImageView(this);
            camera.setImageResource(com.example.seldurian.R.drawable.ic_camera_gray);
            camera.setScaleType(ImageView.ScaleType.CENTER);
            slot.addView(camera, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            TextView label = text("照片 " + (index + 1), 12, MUTED, true);
            label.setGravity(Gravity.CENTER);
            slot.addView(label, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            slot.setOnClickListener(v -> startCapture());
            return slot;
        }

        File photo = currentPhotoFiles.get(index);
        ImageView image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setImageBitmap(decodePreview(photo));
        slot.addView(image, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        image.setOnClickListener(v -> showCurrentPhotoDetail(photo, index));
        image.setOnLongClickListener(v -> {
            confirmDeleteCurrentPhoto(photo);
            return true;
        });
        return slot;
    }

    private void showCurrentPhotoDetail(File photo, int index) {
        ZoomImageView image = new ZoomImageView(this);
        image.setAdjustViewBounds(false);
        image.setBackgroundColor(0xFF111111);
        image.setImageBitmap(decodeLargePreview(photo));
        image.setPadding(0, 0, 0, 0);
        image.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(430)));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("照片详细内容")
                .setView(image)
                .setNegativeButton("关闭", null)
                .setPositiveButton("删除照片", (d, which) -> deleteCurrentPhoto(photo))
                .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(0xFFD32F2F);
    }

    private void confirmDeleteCurrentPhoto(File photo) {
        new AlertDialog.Builder(this)
                .setTitle("删除照片")
                .setMessage("确定删除这张照片？该样本会重新计算分析结果。")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (dialog, which) -> deleteCurrentPhoto(photo))
                .show();
    }

    private void deleteCurrentPhoto(File photo) {
        try {
            String sampleIdBeforeDelete = currentSampleId;
            boolean detailWasOpen = currentRecordDetailDialog != null
                    && currentRecordDetailDialog.isShowing()
                    && sampleIdBeforeDelete != null
                    && sampleIdBeforeDelete.equals(currentRecordDetailSampleId);
            currentPhotoFiles.remove(photo);
            removePreviewCache(photo);
            store.deletePhotoFile(photo);
            thumbnailCache.clear();
            featureSummaryCache.clear();
            if (currentSampleId != null && currentPhotoFiles.isEmpty()) {
                Set<String> ids = new HashSet<>();
                ids.add(currentSampleId);
                store.deleteSelected(ids);
                clearCurrentSample();
            } else if (currentSampleId != null) {
                saveCurrentSampleWithoutJudgment();
            }
            updatePreviewGrid();
            markListDirty();
            if (detailWasOpen) {
                refreshOpenRecordDetail(sampleIdBeforeDelete);
            }
            toast("已删除照片");
        } catch (Exception e) {
            toast("删除照片失败：" + e.getMessage());
        }
    }

    private void removePreviewCache(File file) {
        if (file == null) {
            return;
        }
        String prefix = file.getAbsolutePath() + "#";
        List<String> removeKeys = new ArrayList<>();
        for (String key : thumbnailCache.keySet()) {
            if (key.startsWith(prefix)) {
                removeKeys.add(key);
            }
        }
        for (String key : removeKeys) {
            thumbnailCache.remove(key);
        }
    }

    private void refreshOpenRecordDetail(String sampleId) {
        if (currentRecordDetailDialog != null && currentRecordDetailDialog.isShowing()) {
            currentRecordDetailDialog.dismiss();
        }
        try {
            DurianRecord latest = latestRecord(sampleId);
            if (latest != null) {
                showRecordDetail(latest);
            }
        } catch (Exception e) {
            toast("刷新样本详情失败：" + e.getMessage());
        }
    }

    private Bitmap decodePreview(File file) {
        String key = file.getAbsolutePath() + "#" + file.lastModified();
        Bitmap cached = thumbnailCache.get(key);
        if (cached != null) {
            return cached;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 4;
        Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        if (bitmap != null) {
            thumbnailCache.put(key, bitmap);
        }
        return bitmap;
    }

    private String formatPrediction(Prediction prediction) {
        if (prediction == null || prediction.rooms <= 0) {
            return "未分析";
        }
        return String.format(Locale.getDefault(), "判断：%d 房，%s，置信度 %.0f%%\n来源：%s",
                prediction.rooms,
                DurianClassifier.typeText(prediction.packageType),
                prediction.confidence * 100,
                prediction.source);
    }

    private void setPredictionResult(Prediction prediction) {
        resultText.setText(predictionText(prediction));
        resultText.setTextColor(TEXT);
    }

    private SpannableString predictionText(Prediction prediction) {
        if (prediction == null || prediction.rooms <= 0) {
            return new SpannableString("未分析");
        }
        String room = prediction.rooms + " 房";
        String type = DurianClassifier.typeText(prediction.packageType);
        String confidence = String.format(Locale.getDefault(), "%.0f%%", prediction.confidence * 100);
        String text = "推测结果：" + room + "，" + type + "\n置信度：" + confidence + "\n来源：" + prediction.source;
        SpannableString span = new SpannableString(text);
        int resultLabelStart = text.indexOf("推测结果：");
        int confidenceLabelStart = text.indexOf("置信度：");
        int roomStart = text.indexOf(room);
        int typeStart = text.indexOf(type);
        int sourceStart = text.indexOf("来源：");
        if (resultLabelStart >= 0) {
            span.setSpan(new RelativeSizeSpan(0.72f), resultLabelStart, resultLabelStart + "推测结果：".length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            span.setSpan(new ForegroundColorSpan(0xFF667064), resultLabelStart, resultLabelStart + "推测结果：".length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (confidenceLabelStart >= 0) {
            span.setSpan(new RelativeSizeSpan(0.72f), confidenceLabelStart, confidenceLabelStart + "置信度：".length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            span.setSpan(new ForegroundColorSpan(0xFF667064), confidenceLabelStart, confidenceLabelStart + "置信度：".length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (roomStart >= 0) {
            span.setSpan(new StyleSpan(Typeface.BOLD), roomStart, roomStart + room.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            span.setSpan(new ForegroundColorSpan(roomColor(prediction.rooms)), roomStart, roomStart + room.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (typeStart >= 0) {
            span.setSpan(new StyleSpan(Typeface.BOLD), typeStart, typeStart + type.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            span.setSpan(new ForegroundColorSpan(typeColor(prediction.packageType)), typeStart, typeStart + type.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (sourceStart >= 0) {
            span.setSpan(new RelativeSizeSpan(0.68f), sourceStart, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            span.setSpan(new ForegroundColorSpan(0xFF667064), sourceStart, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return span;
    }

    private void updateModelText() {
        if (modelText != null) {
            modelText.setText("当前模型：" + classifier.currentModelName() + "    本机样本：" + store.count());
        }
        if (yoloModelText != null) {
            yoloModelText.setText("包型分类模型：" + modelSlotStore.currentName(ModelSlotStore.SLOT_PACKAGE_TYPE)
                    + "\n房数模型：" + modelSlotStore.currentName(ModelSlotStore.SLOT_ROOM_COUNT));
        }
        updateAiModeHelp();
    }

    private void updateAiModeHelp() {
        if (aiModeHelpText == null) {
            return;
        }
        String text;
        switch (selectedAiMode) {
            case AI_MODE_UPLOADED_MODEL:
                text = classifier.hasImportedModel()
                        ? "使用已上传的模型 JSON 判断房数和包型。"
                        : "等待上传模型 JSON。下方 YOLO/ONNX/TFLite 槽位会先保存文件，自动推理还需要后续接入模型运行代码。";
                break;
            case AI_MODE_FREE_LLM:
                text = hasGlmApiKey()
                        ? "使用智谱 GLM-4V-Flash 判断。点击“开始AI判断”后会把照片发送到智谱接口。"
                        : "请先配置智谱 API Key。注册智谱开放平台后创建 Key，App 会用它把照片发给 GLM-4V-Flash 判断。";
                break;
            case AI_MODE_CURRENT:
            default:
                text = "使用当前 App 内置判断逻辑：图像特征 + 内置模型/规则，适合离线快速估计。";
                break;
        }
        aiModeHelpText.setText(text);
        if (runFreeModelButton != null) {
            boolean enabled = !currentPhotoFiles.isEmpty();
            runFreeModelButton.setEnabled(enabled);
            runFreeModelButton.setTextColor(enabled ? GREEN : 0xFF8A9189);
        }
    }

    private boolean hasGlmApiKey() {
        return !glmApiKey().isEmpty();
    }

    private String glmApiKey() {
        return getSharedPreferences(PREFS_AI, MODE_PRIVATE).getString(PREF_GLM_API_KEY, "").trim();
    }

    private void showGlmKeyDialog() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(2), dp(2), dp(2), 0);
        content.addView(glmGuideHero());
        content.addView(glmGuideStep("1", "注册/登录智谱开放平台", "点击“打开注册页面”，使用手机号注册或登录 open.bigmodel.cn。"));
        content.addView(glmGuideStep("2", "创建 API Key", "进入控制台后找到“API Keys / API 密钥”，新建一个 Key，并复制完整内容。"));
        content.addView(glmGuideStep("3", "粘贴到下方保存", "保存后选择“免费大模型判断”，点击“开始AI判断”会调用 GLM-4V-Flash 返回房数和包型。"));
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        input.setHint("在这里粘贴智谱 API Key");
        input.setText(glmApiKey());
        input.setSelectAllOnFocus(true);
        input.setTextColor(TEXT);
        input.setHintTextColor(0xFF8A9189);
        input.setTextSize(14);
        input.setPadding(dp(12), 0, dp(12), 0);
        input.setBackground(rounded(SURFACE, 0xFFC8DDCA, dp(10)));
        LinearLayout.LayoutParams inputParams = fullWrapParams();
        inputParams.setMargins(0, dp(10), 0, dp(8));
        content.addView(input, inputParams);
        content.addView(glmGuideNote());
        new AlertDialog.Builder(this)
                .setTitle("配置智谱 GLM-4V-Flash")
                .setView(content)
                .setNegativeButton("取消", null)
                .setNeutralButton("打开注册页面", (dialog, which) -> openUrl("https://www.bigmodel.cn/invite?icode=jh%2FYRDISbzHFHr4LKFV91wZ3c5owLmCCcMQXWcJRS8E%3D"))
                .setPositiveButton("保存", (dialog, which) -> {
                    String value = input.getText().toString().trim();
                    getSharedPreferences(PREFS_AI, MODE_PRIVATE).edit().putString(PREF_GLM_API_KEY, value).apply();
                    updateAiModeHelp();
                    toast(value.isEmpty() ? "已清空智谱 API Key" : "智谱 API Key 已保存");
                })
                .show();
    }

    private View glmGuideHero() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(12), dp(14), dp(12));
        box.setBackground(rounded(0xFFEAF3FF, 0xFFBFD8F6, dp(8)));
        TextView title = text("智谱 GLM-4V-Flash 图片判断", 16, BLUE, true);
        title.setPadding(0, 0, 0, dp(4));
        TextView body = text("配置一次 API Key 后，App 会把当前拍摄的榴莲照片发送到智谱接口，并自动解析房数、包型、置信度和判断依据。", 13, 0xFF445047, false);
        box.addView(title);
        box.addView(body);
        LinearLayout.LayoutParams params = fullWrapParams();
        params.setMargins(0, 0, 0, dp(8));
        box.setLayoutParams(params);
        return box;
    }

    private View glmGuideStep(String number, String title, String body) {
        LinearLayout row = row();
        row.setGravity(Gravity.TOP);
        row.setPadding(dp(12), dp(9), dp(12), dp(9));
        row.setBackground(rounded(0xFFFFFFFF, 0xFFE1E8DE, dp(8)));
        TextView badge = text(number, 14, 0xFFFFFFFF, true);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(rounded(GREEN, GREEN, dp(16)));
        row.addView(badge, new LinearLayout.LayoutParams(dp(28), dp(28)));
        LinearLayout copy = new LinearLayout(this);
        copy.setOrientation(LinearLayout.VERTICAL);
        copy.setPadding(dp(10), 0, 0, 0);
        TextView titleView = text(title, 14, 0xFF223128, true);
        titleView.setPadding(0, 0, 0, dp(2));
        TextView bodyView = text(body, 12, 0xFF667064, false);
        copy.addView(titleView);
        copy.addView(bodyView);
        row.addView(copy, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout.LayoutParams params = fullWrapParams();
        params.setMargins(0, dp(4), 0, dp(4));
        row.setLayoutParams(params);
        return row;
    }

    private View glmGuideNote() {
        TextView note = text("安全提示：API Key 只保存在本机设置里。照片会发送到智谱开放平台接口；免费额度、计费和可用模型以智谱当前控制台显示为准。", 12, 0xFF6B5A18, false);
        note.setPadding(dp(12), dp(9), dp(12), dp(9));
        note.setBackground(rounded(0xFFFFF7DB, 0xFFE7D59A, dp(8)));
        return note;
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            toast("无法打开链接：" + e.getMessage());
        }
    }

    private void startCurrentAiJudgment(boolean showMissingKeyDialog) {
        if (currentPhotoFiles.isEmpty()) {
            toast("请先拍照");
            return;
        }
        try {
            if (currentFeatures == null) {
                List<DurianFeatures> allFeatures = new ArrayList<>();
                for (File file : currentPhotoFiles) {
                    allFeatures.add(DurianFeatures.fromFile(file));
                }
                currentFeatures = DurianFeatures.average(allFeatures);
            }
            if (selectedAiMode == AI_MODE_FREE_LLM) {
                startFreeModelAnalysis(showMissingKeyDialog);
                return;
            }
            currentPrediction = predictBySelectedAiMode(currentFeatures);
            if (currentPrediction.rooms > 0) {
                applyPredictionToControls(currentPrediction);
                setPredictionResult(currentPrediction);
            } else {
                resultText.setText(pendingPredictionText(currentPrediction));
                resultText.setTextColor(TEXT);
            }
            featureText.setText("图像特征\n" + currentFeatures.summary());
            researchText.setText("研究规则\n" + ResearchAssessment.fromFeatures(currentFeatures).summary());
            store.append(currentSampleId, new ArrayList<>(currentPhotoFiles), currentFeatures, currentPrediction, 0, "");
            markListDirty();
            toast("AI判断已完成");
        } catch (Exception e) {
            toast("AI判断失败：" + e.getMessage());
        }
    }

    private void startFreeModelAnalysis(boolean showMissingKeyDialog) {
        if (currentPhotoFiles.isEmpty()) {
            toast("请先拍照");
            return;
        }
        String apiKey = glmApiKey();
        if (apiKey.isEmpty()) {
            resultText.setText("免费大模型判断尚未配置\n请先点“配置智谱 Key”，注册智谱开放平台并保存 API Key。");
            if (showMissingKeyDialog) {
                showGlmKeyDialog();
            }
            return;
        }
        resultText.setText("正在调用智谱 GLM-4V-Flash 判断房数和包型...\n照片会发送到智谱开放平台接口。");
        resultText.setTextColor(TEXT);
        if (runFreeModelButton != null) {
            runFreeModelButton.setEnabled(false);
        }
        List<File> photos = new ArrayList<>(currentPhotoFiles);
        String sampleId = currentSampleId;
        DurianFeatures features = currentFeatures;
        new Thread(() -> {
            try {
                Prediction prediction = glmClient.judge(apiKey, photos);
                runOnUiThread(() -> applyFreeModelPrediction(sampleId, photos, features, prediction));
            } catch (Exception e) {
                runOnUiThread(() -> {
                    resultText.setText("智谱判断失败\n" + e.getMessage());
                    if (runFreeModelButton != null) {
                        runFreeModelButton.setEnabled(true);
                    }
                    updateAiModeHelp();
                });
            }
        }).start();
    }

    private void applyFreeModelPrediction(String sampleId, List<File> photos, DurianFeatures features, Prediction prediction) {
        if (sampleId == null || currentSampleId == null || !currentSampleId.equals(sampleId)) {
            toast("智谱已返回，但当前样本已切换");
            updateAiModeHelp();
            return;
        }
        currentPrediction = prediction;
        applyPredictionToControls(prediction);
        setPredictionResult(prediction);
        try {
            store.append(sampleId, photos, features, prediction, 0, "");
            markListDirty();
        } catch (Exception e) {
            toast("保存智谱结果失败：" + e.getMessage());
        }
        if (runFreeModelButton != null) {
            runFreeModelButton.setEnabled(true);
        }
        updateAiModeHelp();
    }

    private void refreshStatus(String value) {
        statusText.setText(value);
    }

    private void styleTab(Button button, boolean selected, int color) {
        button.setTextColor(selected ? 0xFFFFFFFF : color);
        button.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        button.setBackground(rounded(selected ? color : SURFACE, selected ? color : 0xFFD4E5D8, dp(12)));
        button.setElevation(selected ? dp(2) : 0);
    }

    private LinearLayout typeRadioGrid(List<RadioButton> buttons, String selectedCode) {
        buttons.clear();
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        for (int rowIndex = 0; rowIndex < 2; rowIndex++) {
            LinearLayout line = row();
            for (int col = 0; col < 2; col++) {
                int index = rowIndex * 2 + col;
                RadioButton button = new RadioButton(this);
                button.setText(TYPE_TEXTS[index]);
                button.setTag(TYPE_CODES[index]);
                button.setTextColor(typeColor(TYPE_CODES[index]));
                button.setTypeface(Typeface.DEFAULT_BOLD);
                button.setBackground(rounded(SURFACE, 0xFFE7E0CF, dp(10)));
                button.setPadding(dp(8), 0, dp(8), 0);
                button.setOnClickListener(v -> setSelectedType(buttons, String.valueOf(v.getTag())));
                buttons.add(button);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(44), 1);
                params.setMargins(dp(3), dp(3), dp(3), dp(3));
                line.addView(button, params);
            }
            grid.addView(line);
        }
        setSelectedType(buttons, selectedCode == null ? "" : selectedCode);
        return grid;
    }

    private LinearLayout typeRadioRow(List<RadioButton> buttons, String selectedCode) {
        return typeRadioRow(buttons, selectedCode, true);
    }

    private LinearLayout typeRadioRow(List<RadioButton> buttons, String selectedCode, boolean autoSave) {
        buttons.clear();
        LinearLayout line = row();
        line.setPadding(0, 0, 0, 0);
        for (int index = 0; index < TYPE_CODES.length; index++) {
            RadioButton button = new RadioButton(this);
            button.setText(TYPE_TEXTS[index]);
            button.setTag(TYPE_CODES[index]);
            button.setTextColor(typeColor(TYPE_CODES[index]));
            button.setTypeface(Typeface.DEFAULT_BOLD);
            button.setBackground(rounded(SURFACE, 0xFFE7E0CF, dp(10)));
            button.setPadding(dp(4), 0, dp(4), 0);
            button.setOnClickListener(v -> {
                setSelectedType(buttons, String.valueOf(v.getTag()));
                if (autoSave) {
                    autoSaveFeedback();
                }
            });
            buttons.add(button);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(42), 1);
            params.setMargins(dp(1), 0, dp(1), 0);
            line.addView(button, params);
        }
        setSelectedType(buttons, selectedCode == null ? "" : selectedCode);
        return line;
    }

    private void setSelectedType(List<RadioButton> buttons, String code) {
        String normalized = code == null ? "" : code;
        for (RadioButton button : buttons) {
            boolean checked = normalized.equals(String.valueOf(button.getTag()));
            button.setChecked(checked);
            button.setTypeface(Typeface.DEFAULT_BOLD);
            String typeCode = String.valueOf(button.getTag());
            int color = typeColor(typeCode);
            button.setTextColor(color);
            button.setBackground(rounded(checked ? 0xFFFFF8E6 : SURFACE, checked ? color : 0xFFE7E0CF, dp(10)));
        }
    }

    private String selectedTypeCode(List<RadioButton> buttons) {
        for (RadioButton button : buttons) {
            if (button.isChecked()) {
                return String.valueOf(button.getTag());
            }
        }
        return "";
    }

    private int typeColor(String code) {
        switch (code) {
            case "unripe":
                return TYPE_UNRIPE;
            case "dry":
                return TYPE_DRY;
            case "wet":
                return TYPE_WET;
            case "dead":
                return TYPE_DEAD;
            default:
                return 0xFF667064;
        }
    }

    private int roomColor(int rooms) {
        switch (rooms) {
            case 3:
                return 0xFFE57373;
            case 4:
                return 0xFFEF5350;
            case 5:
                return 0xFFF44336;
            case 6:
                return 0xFFD32F2F;
            case 7:
                return 0xFFB71C1C;
            default:
                return 0xFF8E0000;
        }
    }

    private int roomPosition(int rooms) {
        if (rooms < 3) {
            return 0;
        }
        return Math.max(1, Math.min(6, rooms - 2));
    }

    private int selectedFeedbackRooms(Spinner spinner) {
        int position = spinner.getSelectedItemPosition();
        return position <= 0 ? 0 : position + 2;
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(4), 0, dp(4));
        return row;
    }

    private LinearLayout aiModeHeader(Spinner spinner, int labelSp) {
        LinearLayout header = row();
        header.setPadding(0, dp(2), 0, dp(2));

        TextView label = text("AI 判断方式", labelSp, GREEN, true);
        label.setGravity(Gravity.CENTER);
        label.setBackground(rounded(GREEN_SOFT, 0xFFC9DFCA, dp(10)));
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(dp(102), dp(42));
        labelParams.setMargins(0, 0, dp(8), 0);
        header.addView(label, labelParams);

        LinearLayout spinnerBox = new LinearLayout(this);
        spinnerBox.setOrientation(LinearLayout.VERTICAL);
        spinnerBox.setPadding(dp(8), 0, dp(4), 0);
        spinnerBox.setBackground(rounded(SURFACE, 0xFFC8DDCA, dp(10)));
        spinnerBox.addView(spinner, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        header.addView(spinnerBox, new LinearLayout.LayoutParams(0, dp(42), 1));
        return header;
    }

    private LinearLayout panel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(14), dp(12), dp(14), dp(12));
        panel.setBackground(rounded(SURFACE, BORDER, dp(14)));
        panel.setElevation(dp(1));
        LinearLayout.LayoutParams params = fullWrapParams();
        params.setMargins(0, dp(8), 0, dp(8));
        panel.setLayoutParams(params);
        return panel;
    }

    private TextView panelText() {
        TextView view = text("", 15, TEXT, false);
        view.setPadding(dp(14), dp(12), dp(14), dp(12));
        view.setBackground(rounded(SURFACE, BORDER, dp(14)));
        view.setLineSpacing(dp(1), 1.0f);
        LinearLayout.LayoutParams params = fullWrapParams();
        params.setMargins(0, dp(8), 0, dp(8));
        view.setLayoutParams(params);
        return view;
    }

    private Button primaryButton(String value) {
        Button button = compactButton(value);
        button.setTextColor(0xFFFFFFFF);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setBackground(rounded(GREEN, GREEN, dp(12)));
        button.setElevation(dp(2));
        return button;
    }

    private Button secondaryButton(String value) {
        Button button = compactButton(value);
        button.setTextColor(GREEN);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setBackground(rounded(SURFACE, 0xFFC8DDCA, dp(12)));
        return button;
    }

    private Button compactButton(String value) {
        Button button = new Button(this);
        button.setText(value);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setPadding(dp(8), 0, dp(8), 0);
        button.setBackground(rounded(SURFACE, 0xFFD4E5D8, dp(12)));
        return button;
    }

    private TextView text(String value, int sp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setPadding(0, dp(5), 0, dp(5));
        if (bold) {
            view.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return view;
    }

    private LinearLayout.LayoutParams fullWrapParams() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable rounded(int fill, int stroke, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setStroke(dp(1), stroke);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}

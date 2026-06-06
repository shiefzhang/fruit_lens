# 镜择佳榴 / FruitLens

FruitLens 是一个原生 Android 榴莲挑选与样本闭环应用。应用支持给同一颗榴莲拍摄最多 4 张照片，估计房数，判断干包、湿包、生包或死包，并在切开后记录真实反馈，用于后续训练和优化模型。

## 版本更新：1.1.0

- 品牌更新：中文名改为“镜择佳榴”，英文名改为 `FruitLens`。
- 新增智能扫描榴莲 App 图标。
- 新增 AI 判断方式切换：
  - 当前判断逻辑：使用内置图像特征、内置模型和经典规则离线估计。
  - 上传模型判断：使用用户上传的 JSON 模型重新判断样本。
  - 免费大模型判断：调用智谱 `GLM-4V-Flash` 图片大模型判断房数和包型。
- 支持配置智谱 API Key，并使用邀请链接打开注册页面。
- 拍照页和样本详情页都支持切换 AI 判断方式。
- 样本详情页支持重新判断、点击空照片格继续拍照，并在拍照后回到样本详情。
- 列表页针对大模型判断结果显示置信度、模型来源和短格式判断时间。
- 优化样本详情 UI：反馈直接体现在房数/包型选项上，空照片格显示相机图标。

## 功能概览

- **拍照采样**：同一颗榴莲最多保存 4 张照片，建议拍正面、背面、侧面和底部。
- **AI 判断**：支持内置逻辑、上传模型和智谱 `GLM-4V-Flash` 三种判断方式。
- **反馈闭环**：切开后记录真实房数和包型，形成训练数据。
- **样本列表**：查看历史样本、照片、AI 判断、真实反馈和分析摘要。
- **样本详情**：查看大图、修改反馈、重新 AI 判断、继续补拍照片。
- **数据导出**：导出照片和 `metadata.jsonl`，用于训练新的 `durian_model.json`。
- **模型上传**：支持上传 JSON 线性模型；预留包型分类模型和房数模型槽位。

## 智谱大模型配置

在 App 中选择“免费大模型判断”前，需要先配置智谱 API Key：

1. 点击“配置智谱 Key”。
2. 点击“打开注册页面”，使用内置邀请链接注册/登录智谱开放平台。
3. 在智谱控制台创建 API Key。
4. 将 API Key 粘贴到 App 中保存。
5. 拍照或在样本详情页点击“重新判断”，App 会把照片发送给智谱 `GLM-4V-Flash` 并解析返回结果。

照片会发送到智谱开放平台接口；免费额度、计费和模型可用性以智谱控制台当前显示为准。

## 数据与训练

导出的 ZIP 包包含：

- `samples/*.jpg`：样本照片。
- `metadata.jsonl`：样本元数据、AI 判断、真实反馈和图像特征。

训练 JSON 模型：

```bash
python training/train_model.py durian_dataset.zip -o durian_model.json
```

如果环境安装了 TensorFlow，也可以做迁移学习实验：

```bash
python training/train_model.py durian_dataset.zip --method transfer --keras-output durian_transfer_model.keras -o durian_model.json
```

当前 Android 端可直接导入 JSON 线性模型。迁移学习模型用于离线验证和后续蒸馏，适合在积累更多切开反馈照片后加入闭环。

## 构建

```powershell
$env:JAVA_HOME='D:\android-studio\jbr'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
.\gradlew.bat assembleDebug
```

Debug APK 输出：

```text
app/build/outputs/apk/debug/SelDurian-debug-1.1.0.apk
```

更完整的图文说明见 `README.html`。

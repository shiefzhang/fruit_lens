#!/usr/bin/env python3
"""Train SelDurian feedback models from exported app datasets.

Default output is a small JSON linear model that the Android app can import.
Use --method transfer when TensorFlow is installed to fine tune a MobileNetV2
image model and still emit a JSON model for the current app feedback loop.
"""

from __future__ import annotations

import argparse
import json
import math
import os
import random
import tempfile
import zipfile
from pathlib import Path

FEATURE_NAMES = [
    "yellow_ratio",
    "green_ratio",
    "brown_ratio",
    "brightness",
    "contrast",
    "edge_density",
    "ridge_strength",
    "roundness",
    "elongation",
]
LABELS = ["dry", "wet", "unripe", "dead"]


def main() -> None:
    parser = argparse.ArgumentParser(description="Train a durian room/type model from SelDurian exported ZIP data.")
    parser.add_argument("dataset", help="durian_dataset.zip or an extracted dataset directory")
    parser.add_argument("-o", "--output", default="durian_model.json", help="Android-importable JSON model path")
    parser.add_argument("--method", choices=["linear", "transfer"], default="linear")
    parser.add_argument("--epochs", type=int, default=350)
    parser.add_argument("--learning-rate", type=float, default=0.08)
    parser.add_argument("--seed", type=int, default=7)
    parser.add_argument("--keras-output", default="durian_transfer_model.keras", help="Transfer-learning model output path")
    args = parser.parse_args()

    random.seed(args.seed)
    with materialize_dataset(Path(args.dataset)) as root:
        rows = load_rows(root)
        samples = [row_to_sample(root, row) for row in rows]
        samples = [sample for sample in samples if sample is not None]

    if len(samples) < 4:
        raise SystemExit("Need at least 4 feedback-labeled samples. Export more cut-open feedback before training.")

    random.shuffle(samples)
    split = max(1, int(len(samples) * 0.8))
    train = samples[:split]
    valid = samples[split:] or samples[:]

    model = train_linear(train, args.epochs, args.learning_rate)
    metrics = evaluate(model, valid)
    write_json_model(Path(args.output), model, metrics, len(samples))
    print(f"Wrote Android JSON model: {args.output}")
    print(f"Validation type accuracy: {metrics['type_accuracy']:.3f}; room MAE: {metrics['room_mae']:.3f}")

    if args.method == "transfer":
        train_transfer(Path(args.dataset), Path(args.keras_output), args.epochs)


class materialize_dataset:
    def __init__(self, source: Path):
        self.source = source
        self.tmp = None

    def __enter__(self) -> Path:
        if self.source.is_dir():
            return self.source
        self.tmp = tempfile.TemporaryDirectory()
        with zipfile.ZipFile(self.source) as archive:
            archive.extractall(self.tmp.name)
        return Path(self.tmp.name)

    def __exit__(self, exc_type, exc, tb) -> None:
        if self.tmp:
            self.tmp.cleanup()


def load_rows(root: Path) -> list[dict]:
    metadata = root / "metadata.jsonl"
    if not metadata.exists():
        raise SystemExit(f"Missing metadata.jsonl in {root}")
    rows = []
    for line in metadata.read_text(encoding="utf-8").splitlines():
        if line.strip():
            rows.append(json.loads(line))
    return rows


def row_to_sample(root: Path, row: dict) -> dict | None:
    label = row.get("feedback_type") or row.get("user_label")
    rooms = int(row.get("feedback_rooms") or row.get("user_rooms") or 0)
    if label not in LABELS or rooms < 3:
        return None
    features = [row.get(name) for name in FEATURE_NAMES]
    if any(value is None for value in features):
        photo = row_files(root, row)[0] if row_files(root, row) else root / row.get("file", "")
        if not photo.exists():
            return None
        features = extract_features(photo)
    return {"x": [float(v) for v in features], "label": label, "rooms": min(8, max(3, rooms))}


def extract_features(photo: Path) -> list[float]:
    try:
        from PIL import Image
    except ImportError as exc:
        raise SystemExit("Pillow is required when metadata lacks image features: pip install pillow") from exc

    img = Image.open(photo).convert("RGB").resize((160, 160))
    pixels = list(img.getdata())
    yellow = green = brown = mask = edge = 0
    grays = []
    col = [0] * 160
    row = [0] * 160
    for y in range(160):
        for x in range(160):
            r, g, b = pixels[y * 160 + x]
            mx, mn = max(r, g, b), min(r, g, b)
            sat = 0 if mx == 0 else (mx - mn) / mx
            hue = rgb_hue(r, g, b)
            lum = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
            grays.append(lum)
            if sat > 0.12 and mx > 31 and 15 <= hue <= 145:
                mask += 1
                col[x] += 1
                row[y] += 1
                if 35 <= hue <= 68 and sat > 0.2:
                    yellow += 1
                elif 68 < hue <= 145 and sat > 0.18:
                    green += 1
                elif 15 <= hue < 35:
                    brown += 1
    for y in range(1, 159):
        for x in range(1, 159):
            gx = grays[y * 160 + x + 1] - grays[y * 160 + x - 1]
            gy = grays[(y + 1) * 160 + x] - grays[(y - 1) * 160 + x]
            edge += math.hypot(gx, gy) > 0.16
    active = [v > 28 for v in col]
    active_rows = [v > 28 for v in row]
    transitions = sum(active[i] != active[i - 1] for i in range(1, len(active)))
    mean = sum(grays) / len(grays)
    contrast = math.sqrt(sum((v - mean) ** 2 for v in grays) / len(grays))
    safe = max(1, mask)
    return [
        yellow / safe,
        green / safe,
        brown / safe,
        mean,
        contrast,
        edge / (160 * 160),
        min(1.0, transitions / 18.0 + edge / (160 * 160) * 0.6),
        sum(active) / 160,
        sum(active) / max(1, sum(active_rows)),
    ]


def row_files(root: Path, row: dict) -> list[Path]:
    values = row.get("files") or []
    if not values and row.get("file"):
        values = [row["file"]]
    return [root / value for value in values]


def rgb_hue(r: int, g: int, b: int) -> float:
    r, g, b = r / 255.0, g / 255.0, b / 255.0
    mx, mn = max(r, g, b), min(r, g, b)
    if mx == mn:
        return 0.0
    if mx == r:
        hue = (60 * ((g - b) / (mx - mn)) + 360) % 360
    elif mx == g:
        hue = 60 * ((b - r) / (mx - mn)) + 120
    else:
        hue = 60 * ((r - g) / (mx - mn)) + 240
    return hue


def train_linear(samples: list[dict], epochs: int, lr: float) -> dict:
    n_features = len(FEATURE_NAMES)
    n_labels = len(LABELS)
    class_w = [[0.0] * n_features for _ in range(n_labels)]
    class_b = [0.0] * n_labels
    room_w = [0.0] * n_features
    room_b = sum(s["rooms"] for s in samples) / len(samples)

    for _ in range(epochs):
        random.shuffle(samples)
        for sample in samples:
            x = sample["x"]
            y = LABELS.index(sample["label"])
            logits = [class_b[i] + dot(class_w[i], x) for i in range(n_labels)]
            probs = softmax(logits)
            for i in range(n_labels):
                error = probs[i] - (1.0 if i == y else 0.0)
                class_b[i] -= lr * error
                for j in range(n_features):
                    class_w[i][j] -= lr * error * x[j]

            pred_room = room_b + dot(room_w, x)
            room_error = pred_room - sample["rooms"]
            room_b -= lr * 0.15 * room_error
            for j in range(n_features):
                room_w[j] -= lr * 0.15 * room_error * x[j]

    return {
        "labels": LABELS,
        "class_bias": class_b,
        "class_weights": class_w,
        "room_bias": room_b,
        "room_weights": room_w,
    }


def evaluate(model: dict, samples: list[dict]) -> dict:
    correct = 0
    room_abs = 0.0
    for sample in samples:
        pred_label, pred_room = predict(model, sample["x"])
        correct += pred_label == sample["label"]
        room_abs += abs(pred_room - sample["rooms"])
    return {
        "type_accuracy": correct / max(1, len(samples)),
        "room_mae": room_abs / max(1, len(samples)),
        "validation_samples": len(samples),
    }


def predict(model: dict, x: list[float]) -> tuple[str, float]:
    logits = [b + dot(w, x) for b, w in zip(model["class_bias"], model["class_weights"])]
    best = max(range(len(logits)), key=logits.__getitem__)
    room = model["room_bias"] + dot(model["room_weights"], x)
    return LABELS[best], max(3, min(8, round(room)))


def write_json_model(path: Path, model: dict, metrics: dict, sample_count: int) -> None:
    payload = {
        "schema": "sel-durian-linear-v1",
        "feature_names": FEATURE_NAMES,
        "labels": model["labels"],
        "room_bias": model["room_bias"],
        "room_weights": model["room_weights"],
        "class_bias": model["class_bias"],
        "class_weights": model["class_weights"],
        "metrics": metrics,
        "training_samples": sample_count,
    }
    path.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")


def train_transfer(dataset: Path, output: Path, epochs: int) -> None:
    try:
        import tensorflow as tf
    except ImportError as exc:
        raise SystemExit("TensorFlow is required for --method transfer: pip install tensorflow") from exc

    with materialize_dataset(dataset) as root:
        rows = load_rows(root)
        image_paths, labels = [], []
        for row in rows:
            label = row.get("feedback_type") or row.get("user_label")
            if label in LABELS:
                for path in row_files(root, row):
                    if path.exists():
                        image_paths.append(str(path))
                        labels.append(LABELS.index(label))
        if len(image_paths) < 12:
            raise SystemExit("Transfer learning needs at least 12 labeled photos.")

        ds = tf.data.Dataset.from_tensor_slices((image_paths, labels))
        ds = ds.shuffle(len(image_paths)).map(load_tf_image).batch(8).prefetch(tf.data.AUTOTUNE)
        base = tf.keras.applications.MobileNetV2(input_shape=(224, 224, 3), include_top=False, weights="imagenet")
        base.trainable = False
        inputs = tf.keras.Input(shape=(224, 224, 3))
        x = tf.keras.applications.mobilenet_v2.preprocess_input(inputs)
        x = base(x, training=False)
        x = tf.keras.layers.GlobalAveragePooling2D()(x)
        x = tf.keras.layers.Dropout(0.2)(x)
        outputs = tf.keras.layers.Dense(len(LABELS), activation="softmax")(x)
        model = tf.keras.Model(inputs, outputs)
        model.compile(optimizer="adam", loss="sparse_categorical_crossentropy", metrics=["accuracy"])
        model.fit(ds, epochs=max(1, min(epochs, 20)))
        model.save(output)
        print(f"Wrote transfer-learning model: {output}")


def load_tf_image(path, label):
    import tensorflow as tf

    img = tf.io.read_file(path)
    img = tf.io.decode_image(img, channels=3, expand_animations=False)
    img = tf.image.resize(img, (224, 224))
    return img, label


def dot(a: list[float], b: list[float]) -> float:
    return sum(x * y for x, y in zip(a, b))


def softmax(values: list[float]) -> list[float]:
    mx = max(values)
    exps = [math.exp(v - mx) for v in values]
    total = sum(exps)
    return [v / total for v in exps]


if __name__ == "__main__":
    main()

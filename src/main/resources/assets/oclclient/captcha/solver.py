# -*- coding: utf-8 -*-
"""
Локальный HTTP-решатель капчи FunTime (Flask + Ultralytics YOLO).
API: POST /solve (multipart, поле file = картинка) -> {"result": "12345"}
Модель best.pt должна лежать в рабочей директории (рядом со скриптом).
"""
import argparse
import logging
import os
import threading
import uuid

from flask import Flask, jsonify, request
from PIL import Image
from ultralytics import YOLO

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
logger = logging.getLogger("ocl-captcha")
logging.getLogger("ultralytics").setLevel(logging.ERROR)
logging.getLogger("werkzeug").setLevel(logging.WARNING)

BASE_DIR = os.path.dirname(os.path.abspath(__file__))
MODEL_PATH = os.path.join(BASE_DIR, "best.pt")
TEMP_DIR = os.path.join(BASE_DIR, "temp_captcha")
os.makedirs(TEMP_DIR, exist_ok=True)

model = None
model_lock = threading.Lock()
app = Flask(__name__)
app.config["MAX_CONTENT_LENGTH"] = 16 * 1024 * 1024

THRESHOLDS = [0.8, 0.7, 0.6, 0.5, 0.4, 0.3, 0.25]


def load_model():
    global model
    if model is not None:
        return model
    if not os.path.exists(MODEL_PATH):
        raise RuntimeError("best.pt not found: %s" % MODEL_PATH)
    model = YOLO(MODEL_PATH, task="detect")
    logger.info("Model loaded: %s", MODEL_PATH)
    return model


def _boxes_from_results(results):
    boxes = []
    for result in results:
        if result.boxes is None:
            continue
        for row in result.boxes.data.tolist():
            # x1, y1, x2, y2, confidence, class_id
            if len(row) >= 6:
                boxes.append(row)
    return boxes


def _decode(boxes, names):
    order = sorted(boxes, key=lambda b: (float(b[0]) + float(b[2])) / 2.0)
    out = []
    for box in order:
        cls = int(box[5])
        out.append(str(names.get(cls, cls)))
    return "".join(out)


def process_captcha(image_path):
    """Несколько порогов confidence; берём первый, где найдено >= 5 цифр."""
    m = load_model()
    names = m.names if isinstance(m.names, dict) else {i: str(i) for i in range(len(m.names))}
    last_boxes = []
    with model_lock:
        for conf in THRESHOLDS:
            results = m.predict(
                source=image_path,
                imgsz=640,
                conf=conf,
                iou=0.4,
                verbose=False,
            )
            boxes = _boxes_from_results(results)
            last_boxes = boxes
            if len(boxes) >= 5:
                top = sorted(boxes, key=lambda b: float(b[4]), reverse=True)[:5]
                text = _decode(top, names)
                logger.info("Solved (conf=%.2f): %s", conf, text)
                return text
    if last_boxes:
        text = _decode(last_boxes, names)
        logger.info("Partially solved (%d boxes): %s", len(last_boxes), text)
        return text
    logger.warning("No digits recognized")
    return ""


@app.route("/health", methods=["GET"])
def health():
    return jsonify({"ok": True, "model": os.path.exists(MODEL_PATH)})


@app.route("/solve", methods=["POST"])
def solve():
    temp_path = None
    try:
        if "file" not in request.files:
            return jsonify({"error": "missing file field"}), 400
        f = request.files["file"]
        if not f or not f.filename:
            return jsonify({"error": "empty file"}), 400

        ext = os.path.splitext(f.filename)[1].lower()
        if ext not in (".png", ".jpg", ".jpeg", ".bmp", ".webp"):
            ext = ".png"
        temp_path = os.path.join(TEMP_DIR, "%s%s" % (uuid.uuid4().hex, ext))
        f.save(temp_path)

        if os.path.getsize(temp_path) == 0:
            return jsonify({"error": "empty image"}), 400
        try:
            with Image.open(temp_path) as img:
                img.verify()
        except Exception as e:
            logger.warning("Bad image: %s", e)
            return jsonify({"error": "invalid image"}), 400

        text = process_captcha(temp_path)
        return jsonify({"result": text})
    except Exception as e:
        logger.exception("Solve failed")
        return jsonify({"error": str(e)}), 500
    finally:
        if temp_path and os.path.exists(temp_path):
            try:
                os.remove(temp_path)
            except OSError:
                pass


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=5000)
    args = parser.parse_args()

    load_model()
    print("OCL_CAPTCHA_READY http://%s:%d" % (args.host, args.port), flush=True)
    app.run(host=args.host, port=args.port, debug=False, use_reloader=False, threaded=True)


if __name__ == "__main__":
    main()

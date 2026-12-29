"""Prepare local-only player assets. No video or pose data is sent off device."""
import argparse
import hashlib
from pathlib import Path
import shutil
import struct
import tempfile
import time
import urllib.request
import zipfile
import numpy as np

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "app/src/main/assets/generated"
MODELS = {
    "full": "5134a3aad27a58b93da0088d431f366da362b44e3ccfbe3462b3827a839011b1",
    "lite": "59929e1d1ee95287735ddd833b19cf4ac46d29bc7afddbbf6753c459690d574a",
}


def digest(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()


def model(name, local):
    target = OUT / f"{name}.task"
    if target.exists() and digest(target) == MODELS[name]:
        return target
    source = local / target.name
    if source.exists():
        shutil.copyfile(source, target)
    else:
        url = ("https://storage.googleapis.com/mediapipe-models/pose_landmarker/"
               f"pose_landmarker_{name}/float16/1/pose_landmarker_{name}.task")
        urllib.request.urlretrieve(url, target)
    if digest(target) != MODELS[name] or not zipfile.is_zipfile(target):
        raise ValueError(f"Model integrity check failed: {name}")
    return target


def extract(source, full, output):
    import cv2
    import mediapipe as mp
    vision = mp.tasks.vision
    opts = vision.PoseLandmarkerOptions(
        base_options=mp.tasks.BaseOptions(model_asset_path=str(full), delegate=mp.tasks.BaseOptions.Delegate.CPU),
        running_mode=vision.RunningMode.VIDEO, num_poses=1,
        min_pose_detection_confidence=0.5, min_pose_presence_confidence=0.5,
        min_tracking_confidence=0.5, output_segmentation_masks=False)
    cap = cv2.VideoCapture(str(source))
    fps = cap.get(cv2.CAP_PROP_FPS)
    w,h = 1280,720
    if not cap.isOpened() or abs(fps-25) > .01 or abs(
            cap.get(cv2.CAP_PROP_FRAME_WIDTH)/cap.get(cv2.CAP_PROP_FRAME_HEIGHT)-w/h) > .01:
        raise ValueError("Expected a 16:9 25fps video. Re-author course boundaries for new media.")
    total = int(cap.get(cv2.CAP_PROP_FRAME_COUNT))
    if not 18190 <= total <= 18220:
        raise ValueError("The current markers require the 12:08 master. Re-author timings before using another recording.")
    start = time.monotonic()
    num = valid = 0
    with vision.PoseLandmarker.create_from_options(opts) as detect, output.open("wb") as f:
        f.write(struct.pack("<4s4I", b"BDJ1", w,h,25,total))
        while True:
            ok, frame = cap.read()
            if not ok:
                break
            rgb = cv2.cvtColor(cv2.resize(frame, (w,h), interpolation=cv2.INTER_LINEAR),
                               cv2.COLOR_BGR2RGB)
            image = mp.Image(image_format=mp.ImageFormat.SRGB, data=rgb)
            result = detect.detect_for_video(image, num*40)
            if result.pose_landmarks:
                data = np.asarray([(p.x,p.y,p.visibility,p.presence)
                                   for p in result.pose_landmarks[0]], dtype="<f4")
                valid += 1
            else:
                data = np.zeros((33,4), dtype="<f4")
            f.write(data.tobytes())
            num += 1
            if num % 500 == 0:
                print(f"{num}/{total} valid={valid} elapsed={time.monotonic()-start:.1f}s", flush=True)
    cap.release()
    if num != total or num < 18190 or valid / num < .95:
        raise ValueError(f"Unexpected frame coverage: {valid}/{num} expected={total}")
    print(f"Finished: {valid}/{num} detections, XY + visibility + presence only")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--source", type=Path, default=ROOT/"martial/baduanjin_standard.mp4")
    parser.add_argument("--models", type=Path, default=ROOT/".work")
    args = parser.parse_args()
    OUT.mkdir(exist_ok=True, parents=True)
    if not args.source.is_file():
        parser.error(f"Missing locally licensed video: {args.source}")
    full = model("full", args.models)
    model("lite", args.models)
    from recover import repair
    from features import export
    from posters import posters
    reference = ROOT/"app/reference"
    video = ROOT/"app/src/main/res/raw/master.mp4"
    video.parent.mkdir(parents=True, exist_ok=True)
    reference.mkdir(parents=True, exist_ok=True)
    # Publish new files only after the lengthy extraction and checks succeed.
    # The raw keypoints are useful for regression tests, not runtime playback.
    with tempfile.TemporaryDirectory(dir=reference) as tmp:
        folder=Path(tmp)
        poses=folder/"pose.bin"
        extract(args.source, full, poses)
        repair(args.source, full, poses)
        export(poses)
        posters(folder, args.source)
        shutil.copyfile(args.source, folder/"master.mp4")
        poses.replace(reference/"pose.bin")
        (folder/"master.mp4").replace(video)
        for data in folder.iterdir():
            data.replace(OUT/data.name)

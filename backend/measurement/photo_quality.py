from functools import lru_cache
import logging
import math
import os
from pathlib import Path
from threading import Lock
from typing import Literal

from fastapi import HTTPException
import numpy as np
from PIL import Image
from pydantic import BaseModel, Field


View = Literal["front", "side"]
MODEL_PATH = Path(__file__).with_name("models") / "pose_landmarker_full.task"
MAX_ANALYSIS_EDGE = 1280
MIN_VISIBILITY = 0.45
FRAME_MARGIN = 0.012
MIN_BODY_HEIGHT = 0.45
MAX_FRONT_ANGLE = 30
MIN_SIDE_ANGLE = 60
MAX_TORSO_LEAN = 20
MIN_KNEE_ANGLE_COSINE = math.cos(math.radians(150))

logger = logging.getLogger(__name__)
landmarker_lock = Lock()


class Feedback(BaseModel):
    code: str
    message: str


class PhotoQualityResult(BaseModel):
    view: View
    passed: bool
    issues: list[Feedback]
    warnings: list[Feedback] = Field(default_factory=list)


@lru_cache(maxsize=1)
def load_landmarker(model_path: Path):
    import mediapipe as mp

    # Use model bytes so a project path containing Chinese characters also works on Windows.
    options = mp.tasks.vision.PoseLandmarkerOptions(
        base_options=mp.tasks.BaseOptions(model_asset_buffer=model_path.read_bytes()),
        running_mode=mp.tasks.vision.RunningMode.IMAGE,
        num_poses=2,
        output_segmentation_masks=True,
    )
    return mp.tasks.vision.PoseLandmarker.create_from_options(options)


def detect_pose(rgb: np.ndarray):
    try:
        import mediapipe as mp

        path = Path(os.environ.get("POSE_LANDMARKER_MODEL") or MODEL_PATH)
        image = mp.Image(image_format=mp.ImageFormat.SRGB, data=rgb)
        with landmarker_lock:
            return load_landmarker(path).detect(image)
    except (ImportError, OSError, RuntimeError, ValueError):
        logger.exception("Local pose detection is unavailable")
        raise HTTPException(503, detail="photo_quality_unavailable") from None


def visible(landmark) -> bool:
    return (
        (landmark.visibility or 0) >= MIN_VISIBILITY
        and (landmark.presence or 0) >= MIN_VISIBILITY
        and 0 < landmark.x < 1
        and 0 < landmark.y < 1
    )


def check_photo_quality(image: Image.Image, view: View) -> PhotoQualityResult:
    result, _ = assess_photo(image, view)
    return result


def assess_photo(image: Image.Image, view: View) -> tuple[PhotoQualityResult, np.ndarray | None]:
    return assess_pose(*pose_input(image), view)


def check_photo_views(image: Image.Image) -> tuple[PhotoQualityResult, PhotoQualityResult]:
    inputs = pose_input(image)
    front, _ = assess_pose(*inputs, "front")
    side, _ = assess_pose(*inputs, "side")
    return front, side


def pose_input(image: Image.Image):
    photo = image.convert("RGB")
    photo.thumbnail((MAX_ANALYSIS_EDGE, MAX_ANALYSIS_EDGE))
    rgb = np.asarray(photo)
    return photo, rgb, detect_pose(rgb)


def assess_pose(photo: Image.Image, rgb: np.ndarray, result, view: View) -> tuple[PhotoQualityResult, np.ndarray | None]:
    if not result.pose_landmarks:
        return PhotoQualityResult(view=view, passed=False, issues=[
            Feedback(code="no_person", message="未识别到人体，请在光线充足处拍摄全身照。")
        ]), None
    if len(result.pose_landmarks) > 1:
        return PhotoQualityResult(view=view, passed=False, issues=[
            Feedback(code="multiple_people", message="画面里检测到多人，请只保留被测量的人。")
        ]), None

    points = result.pose_landmarks[0]
    head = any(visible(points[index]) for index in (0, 7, 8))
    visible_sides = []
    for side, foot in (((11, 23, 25, 27), (29, 31)), ((12, 24, 26, 28), (30, 32))):
        if all(visible(points[index]) for index in side) and any(visible(points[index]) for index in foot):
            visible_sides.append(side)
    body_visible = head and len(visible_sides) >= (2 if view == "front" else 1)

    masks = result.segmentation_masks or []
    mask = masks[0].numpy_view().squeeze() > 0.5 if masks else None
    if mask is None or mask.shape != rgb.shape[:2]:
        raise HTTPException(503, detail="photo_quality_unavailable")
    rows, cols = np.nonzero(mask)
    if not body_visible or rows.size == 0 or not result.pose_world_landmarks:
        return PhotoQualityResult(view=view, passed=False, issues=[
            Feedback(code="body_incomplete", message="头部、躯干或脚部看不清，请拍摄无遮挡的全身照。")
        ]), None

    height, width = mask.shape
    top, bottom = np.quantile(rows / height, (0.002, 0.998))
    left, right = np.quantile(cols / width, (0.002, 0.998))
    issues = []
    if min(top, left, 1 - bottom, 1 - right) < FRAME_MARGIN:
        issues.append(Feedback(code="body_at_edge", message="人体靠近画面边缘，请后退并在四周留出空隙。"))
    elif bottom - top < MIN_BODY_HEIGHT:
        issues.append(Feedback(code="body_too_small", message="人体在画面中太小，请靠近一些并保持全身入镜。"))

    world = np.array([(point.x, point.y, point.z) for point in result.pose_world_landmarks[0]])
    torso = (world[12] - world[11] + world[24] - world[23])[[0, 2]]
    angle = math.degrees(math.atan2(abs(torso[1]), abs(torso[0])))
    wrong_view = angle > MAX_FRONT_ANGLE if view == "front" else angle < MIN_SIDE_ANGLE
    face_hidden = view == "front" and not all(visible(points[index]) for index in (0, 2, 5))
    if not np.isfinite(torso).all() or np.linalg.norm(torso) < 0.01 or wrong_view or face_hidden:
        message = "请身体正对镜头后重拍。" if view == "front" else "请身体转到正侧面后重拍。"
        issues.append(Feedback(code="wrong_view", message=message))

    torso_dx = sum(points[shoulder].x - points[hip].x for shoulder, hip, _, _ in visible_sides) * width
    torso_dy = sum(points[hip].y - points[shoulder].y for shoulder, hip, _, _ in visible_sides) * height
    leaning = math.degrees(math.atan2(abs(torso_dx), torso_dy)) > MAX_TORSO_LEAN
    bent_knee = False
    for _, hip, knee, ankle in visible_sides:
        thigh = world[hip] - world[knee]
        shin = world[ankle] - world[knee]
        length_product = np.linalg.norm(thigh) * np.linalg.norm(shin)
        if length_product > 0 and np.dot(thigh, shin) / length_product > MIN_KNEE_ANGLE_COSINE:
            bent_knee = True
    if leaning or bent_knee:
        issues.append(Feedback(code="not_standing_upright", message="请站直、双腿自然伸直，并扶正手机后重拍。"))

    warnings = []
    luminance = np.asarray(photo.convert("L"))[mask]
    if np.percentile(luminance, 80) < 55:
        warnings.append(Feedback(code="low_light", message="人体区域较暗，建议在光线充足的位置拍摄。"))

    if view == "side" and visible(points[0]):
        ears = [points[index].x for index in (7, 8) if visible(points[index])]
        if ears and points[0].x > max(ears) + 0.005:
            # Match the side-view direction of the CALVIS orthographic training renders.
            mask = np.fliplr(mask)
    return PhotoQualityResult(view=view, passed=not issues, issues=issues, warnings=warnings), mask

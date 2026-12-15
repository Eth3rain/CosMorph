import base64
import hashlib
import io
import logging
import os
from dataclasses import dataclass
from typing import Annotated, Literal

from fastapi import Depends, FastAPI, File, Form, Header, HTTPException, Request, Response, UploadFile
from PIL import Image, ImageOps
from pydantic import BaseModel
from starlette.concurrency import run_in_threadpool
from tencentcloud.common import credential
from tencentcloud.common.exception.tencent_cloud_sdk_exception import (
    TencentCloudSDKException,
)
from tencentcloud.common.profile.client_profile import ClientProfile
from tencentcloud.common.profile.http_profile import HttpProfile
from tencentcloud.ims.v20201229 import ims_client, models

from accounts import CurrentAccount, router as account_router
from body_measurements import measure_body_mesh
from humanet import MODEL_VERSION, BodyType, ModelUnavailable, reconstruct_body
from measurement_history import MeasurementResult, SavedMeasurement, find_replay, router as history_router, store_measurement
from photo_quality import PhotoQualityResult, View, assess_photo, check_photo_quality, check_photo_views


MAX_IMAGE_BYTES = 6 * 1024 * 1024
MAX_IMAGE_PIXELS = 24_000_000
MAX_REVIEW_PHOTOS = 6
IMAGE_FORMATS = ("JPEG", "PNG", "WEBP")
IMAGE_MEDIA_TYPES = ("image/jpeg", "image/png", "image/webp", "application/octet-stream")
ModerationDecision = Literal["pass", "review", "block"]
DECISIONS: dict[str, ModerationDecision] = {"Pass": "pass", "Review": "review", "Block": "block"}

logger = logging.getLogger(__name__)
app = FastAPI(title="知形制衣照片检查与量体")
app.include_router(account_router)
app.include_router(history_router)


class ModerationResult(BaseModel):
    decision: ModerationDecision
    allowed: bool
    label: str | None
    request_id: str | None


class PhotoVerdict(BaseModel):
    index: int
    accepted: bool
    reason: str | None = None
    view: View | None = None


class PhotoReview(BaseModel):
    results: list[PhotoVerdict]


def decode_image(photo: bytes | bytearray) -> Image.Image:
    try:
        with Image.open(io.BytesIO(photo), formats=IMAGE_FORMATS) as image:
            width, height = image.size
            if (
                min(width, height) <= 50
                or max(width, height) >= 10_000
                or max(width, height) >= 90 * min(width, height)
                or width * height > MAX_IMAGE_PIXELS
            ):
                raise HTTPException(422, detail="invalid_image_dimensions")
            if getattr(image, "is_animated", False):
                raise HTTPException(415, detail="animated_image_unsupported")
            return ImageOps.exif_transpose(image)
    except (OSError, ValueError, SyntaxError, Image.DecompressionBombError) as error:
        raise HTTPException(422, detail="invalid_image") from error


def moderate_with_tencent(photo: bytearray) -> ModerationResult:
    secret_id = os.environ.get("TENCENTCLOUD_SECRET_ID")
    secret_key = os.environ.get("TENCENTCLOUD_SECRET_KEY")
    if not secret_id or not secret_key:
        raise HTTPException(503, detail="moderation_unconfigured")

    decode_image(photo).close()
    profile = ClientProfile(httpProfile=HttpProfile(reqTimeout=8))
    cloud_credentials = credential.Credential(secret_id, secret_key)
    region = os.environ.get("TENCENTCLOUD_IMS_REGION") or "ap-guangzhou"
    request = models.ImageModerationRequest()
    request.FileContent = base64.b64encode(photo).decode("ascii")
    request.Type = "IMAGE"
    request.BizType = os.environ.get("TENCENTCLOUD_IMS_BIZ_TYPE") or None

    try:
        client = ims_client.ImsClient(cloud_credentials, region, profile)
        response = client.ImageModeration(request)
    except TencentCloudSDKException as error:
        logger.warning(
            "Tencent IMS failed (code=%s, request_id=%s)", error.get_code(), error.get_request_id()
        )
        raise HTTPException(503, detail="moderation_unavailable") from error

    decision = DECISIONS.get(response.Suggestion)
    if decision is None:
        logger.warning("Unexpected Tencent IMS response (request_id=%s)", response.RequestId)
        raise HTTPException(503, detail="moderation_unavailable")

    return ModerationResult(
        decision=decision,
        allowed=decision == "pass",
        label=response.Label,
        request_id=response.RequestId,
    )


async def read_photo(request: Request) -> bytearray:
    media_type = request.headers.get("content-type", "").partition(";")[0].strip().lower()
    if media_type and media_type not in IMAGE_MEDIA_TYPES:
        raise HTTPException(415, detail="send_image_bytes")

    photo = bytearray()
    async for chunk in request.stream():
        if len(photo) + len(chunk) > MAX_IMAGE_BYTES:
            raise HTTPException(413, detail="image_too_large")
        photo.extend(chunk)
    if not photo:
        raise HTTPException(422, detail="empty_image")
    return photo


@app.post("/photo-moderation", response_model=ModerationResult)
async def moderate_photo(request: Request) -> ModerationResult:
    photo = await read_photo(request)
    return await run_in_threadpool(moderate_with_tencent, photo)


@app.post("/photo-quality", response_model=PhotoQualityResult)
async def photo_quality(request: Request, view: View) -> PhotoQualityResult:
    photo = await read_photo(request)
    return await run_in_threadpool(check_decoded_photo, photo, view)


def check_decoded_photo(photo: bytearray, view: View) -> PhotoQualityResult:
    with decode_image(photo) as image:
        return check_photo_quality(image, view)


@app.post("/v1/photos/review", response_model=PhotoReview, max_body_size=MAX_REVIEW_PHOTOS * MAX_IMAGE_BYTES + 65536)
async def review_photos(photos: Annotated[list[UploadFile], File()]) -> PhotoReview:
    if not 1 <= len(photos) <= MAX_REVIEW_PHOTOS:
        raise HTTPException(422, detail="invalid_photo_count")

    results = []
    for index, upload in enumerate(photos):
        photo = await upload.read(MAX_IMAGE_BYTES + 1)
        if len(photo) > MAX_IMAGE_BYTES:
            results.append(PhotoVerdict(index=index, accepted=False, reason="照片超过 6 MB，请压缩后重试。"))
            continue
        results.append(await run_in_threadpool(review_photo, index, photo))

    views = {item.view for item in results if item.accepted}
    if all(item.accepted for item in results) and views != {"front", "side"}:
        missing = "正面" if "front" not in views else "侧面"
        results[-1] = results[-1].model_copy(update={
            "accepted": False,
            "reason": f"还缺一张{missing}全身照，请补拍后再点下一步。",
        })
    return PhotoReview(results=results)


def review_photo(index: int, photo: bytes) -> PhotoVerdict:
    try:
        with decode_image(photo) as image:
            front, side = check_photo_views(image)
    except HTTPException as error:
        if error.status_code not in (415, 422):
            raise
        return PhotoVerdict(index=index, accepted=False, reason="无法使用这张图片，请选择清晰的全身照片。")

    for result in (front, side):
        if result.passed:
            return PhotoVerdict(index=index, accepted=True, view=result.view)
    if all(any(issue.code == "wrong_view" for issue in result.issues) for result in (front, side)):
        reason = "请拍摄正面或正侧面的全身照。"
    else:
        closest = min((front, side), key=lambda result: len(result.issues))
        reason = " ".join(issue.message for issue in closest.issues)
    return PhotoVerdict(index=index, accepted=False, reason=reason)


@dataclass(frozen=True)
class MeasurementUpload:
    front: bytes
    side: bytes
    height_cm: float
    weight_kg: float
    body_type: BodyType

    def fingerprint(self) -> bytes:
        parameters = f"{self.height_cm.hex()}:{self.weight_kg.hex()}:{self.body_type}".encode("ascii")
        return hashlib.sha256(
            hashlib.sha256(self.front).digest() + hashlib.sha256(self.side).digest() + parameters
        ).digest()

    def measure(self) -> MeasurementResult:
        return measure_photos(self.front, self.side, self.height_cm, self.weight_kg, self.body_type)


async def read_measurement_upload(
    front: Annotated[UploadFile, File()],
    side: Annotated[UploadFile, File()],
    height_cm: Annotated[float, Form(gt=0, le=300)],
    weight_kg: Annotated[float, Form(gt=0, le=500)],
    body_type: Annotated[BodyType, Form()],
) -> MeasurementUpload:
    photos = {}
    for view, photo in (("front", front), ("side", side)):
        data = await photo.read(MAX_IMAGE_BYTES + 1)
        if len(data) > MAX_IMAGE_BYTES:
            raise HTTPException(413, detail={"code": "image_too_large", "view": view})
        if not data:
            raise HTTPException(422, detail={"code": "empty_image", "view": view})
        photos[view] = data

    return MeasurementUpload(photos["front"], photos["side"], height_cm, weight_kg, body_type)


@app.post("/measurements", max_body_size=2 * MAX_IMAGE_BYTES + 65536)
async def create_measurement(upload: Annotated[MeasurementUpload, Depends(read_measurement_upload)]) -> MeasurementResult:
    return await run_in_threadpool(upload.measure)


@app.post("/v1/measurements", max_body_size=2 * MAX_IMAGE_BYTES + 65536)
async def create_saved_measurement(
    account: CurrentAccount,
    response: Response,
    upload: Annotated[MeasurementUpload, Depends(read_measurement_upload)],
    request_id: Annotated[str | None, Header(alias="Idempotency-Key", pattern=r"^[!-~]{1,64}$")] = None,
) -> SavedMeasurement:
    response.headers["Cache-Control"] = "no-store"
    input_hash = upload.fingerprint() if request_id is not None else None
    if request_id is not None and input_hash is not None:
        replay = await run_in_threadpool(find_replay, account, request_id, input_hash)
        if replay is not None:
            return replay
    result = await run_in_threadpool(upload.measure)
    return await run_in_threadpool(store_measurement, account, result, request_id, input_hash)


def measure_photos(
    front: bytes, side: bytes, height_cm: float, weight_kg: float, body_type: BodyType
) -> MeasurementResult:
    with decode_image(front) as image:
        front_quality, front_mask = assess_photo(image, "front")
    with decode_image(side) as image:
        side_quality, side_mask = assess_photo(image, "side")

    if not front_quality.passed or not side_quality.passed or front_mask is None or side_mask is None:
        raise HTTPException(422, detail={
            "code": "photo_quality_failed",
            "front": front_quality.model_dump(),
            "side": side_quality.model_dump(),
        })

    try:
        vertices, faces = reconstruct_body(front_mask, side_mask, height_cm, weight_kg, body_type)
        dimensions, mesh = measure_body_mesh(vertices, faces, height_cm)
    except ModelUnavailable as error:
        logger.exception("Humanet model is unavailable")
        raise HTTPException(503, detail="measurement_model_unavailable") from error
    except ValueError as error:
        logger.info("Unable to measure body mesh: %s", error)
        raise HTTPException(422, detail="measurement_geometry_invalid") from error

    return MeasurementResult(
        model_version=MODEL_VERSION,
        height_cm=height_cm,
        weight_kg=weight_kg,
        measurements_cm=dimensions,
        mesh_glb_base64=base64.b64encode(mesh).decode("ascii"),
    )

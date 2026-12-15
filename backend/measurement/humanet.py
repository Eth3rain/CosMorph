import os
from functools import lru_cache
from pathlib import Path
from typing import Literal

import numpy as np
from PIL import Image


BodyType = Literal["male", "female"]
MODEL_VERSION = "humanet-calvis-mesh-v1"
WEIGHTS_DIR = Path(__file__).with_name("models") / "humanet"
IMAGE_SIZE = 512
SILHOUETTE_MAX_SPAN = 420


class ModelUnavailable(Exception):
    pass


def silhouette_input(mask: np.ndarray) -> np.ndarray:
    rows, cols = np.nonzero(mask)
    if not rows.size:
        raise ValueError("The silhouette contains no foreground.")
    crop = Image.fromarray(mask[rows.min():rows.max() + 1, cols.min():cols.max() + 1])
    scale = SILHOUETTE_MAX_SPAN / max(crop.size)
    width, height = (max(1, round(dimension * scale)) for dimension in crop.size)
    crop = crop.resize((width, height), Image.Resampling.NEAREST)

    silhouette = np.zeros((IMAGE_SIZE, IMAGE_SIZE), dtype=np.float32)
    top, left = (IMAGE_SIZE - height) // 2, (IMAGE_SIZE - width) // 2
    silhouette[top:top + height, left:left + width] = np.asarray(crop, dtype=np.float32)
    return silhouette


@lru_cache(maxsize=2)
def load_humanet(weights_dir: Path, body_type: BodyType):
    from joblib.numpy_pickle import NumpyUnpickler
    import torch
    from torch import nn

    # The author saved a serialized Human wrapper and two fitted KernelRidge objects.
    # Read their data fields without loading the original training code.
    class WeightFields:
        pass

    class WeightReader(NumpyUnpickler):
        def find_class(self, module, name):
            if (module, name) in {
                ("__main__", "Human"),
                ("measurement_evaluator", "Human"),
                ("sklearn.kernel_ridge", "KernelRidge"),
            }:
                return WeightFields
            if (module, name) in {
                ("numpy", "ndarray"),
                ("numpy", "dtype"),
                ("numpy.core.multiarray", "scalar"),
                ("numpy._core.multiarray", "scalar"),
                ("joblib.numpy_pickle", "NumpyArrayWrapper"),
            }:
                return super().find_class(module, name)
            raise ValueError(f"Unexpected type in configured Humanet weights: {module}.{name}")

    class SilhouetteEncoder(nn.Module):
        def __init__(self):
            super().__init__()
            self.conv1 = nn.Sequential(nn.Conv2d(1, 32, 3, padding=1), nn.BatchNorm2d(32), nn.ReLU())
            self.conv2 = nn.Sequential(nn.Conv2d(32, 32, 3, padding=1), nn.BatchNorm2d(32), nn.ReLU())
            self.pool = nn.MaxPool2d(2)
            self.fc = nn.Sequential(nn.Linear(32 * 16 * 16, 256))

        def forward(self, image):
            features = self.pool(self.conv1(image))
            for _ in range(4):
                features = self.pool(self.conv2(features))
            return self.fc(torch.flatten(features, start_dim=1))

    checkpoint = weights_dir / f"feature_extractor_{body_type}_50.pth"
    regression = weights_dir / f"calvis_{body_type}_krr.pkl"
    encoder = SilhouetteEncoder()
    encoder.load_state_dict(torch.load(checkpoint, map_location="cpu", weights_only=True))
    encoder.eval()
    encoder.requires_grad_(False)

    with regression.open("rb") as file:
        body = WeightReader(str(regression), file, ensure_native_byte_order=True).load()

    ridge = body.shape_model
    if (
        ridge.kernel != "polynomial"
        or ridge.X_fit_.ndim != 2
        or ridge.X_fit_.shape[1] != 514
        or ridge.dual_coef_.shape != (ridge.X_fit_.shape[0], 10)
        or body.template.shape != (6890, 3)
        or body.shape_dirs.shape != (6890, 3, 10)
        or body.faces.shape != (13776, 3)
    ):
        raise ValueError("The configured checkpoint does not match the Humanet CALVIS mesh model.")
    return encoder, body


def reconstruct_body(
    front: np.ndarray,
    side: np.ndarray,
    height_cm: float,
    weight_kg: float,
    body_type: BodyType,
) -> tuple[np.ndarray, np.ndarray]:
    from pickle import UnpicklingError

    weights_dir = Path(os.environ.get("HUMANET_WEIGHTS_DIR") or WEIGHTS_DIR)
    try:
        import torch

        encoder, body = load_humanet(weights_dir, body_type)
    except (AttributeError, ImportError, OSError, RuntimeError, UnpicklingError, ValueError) as error:
        raise ModelUnavailable("Unable to load the configured Humanet model.") from error

    inputs = np.stack((silhouette_input(front), silhouette_input(side)))[:, None]
    with torch.inference_mode():
        features = encoder(torch.from_numpy(inputs)).numpy().reshape(-1)

    # CALVIS uses front embedding, right-side embedding, height in meters and weight in kilograms.
    sample = np.concatenate((features, [height_cm / 100, weight_kg]))
    ridge = body.shape_model
    gamma = ridge.gamma if ridge.gamma is not None else 1 / sample.size
    kernel = (gamma * (ridge.X_fit_ @ sample) + ridge.coef0) ** ridge.degree
    shape = kernel @ ridge.dual_coef_
    vertices = body.template + body.shape_dirs @ shape
    return vertices, body.faces

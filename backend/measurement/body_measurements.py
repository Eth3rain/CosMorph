import numpy as np
import trimesh


# SMPL 6890-vertex anatomical landmark indices. Measurement reference:
# https://github.com/DavidBoja/SMPL-Anthropometry/blob/master/landmark_definitions.py
NECK = 3050
LEFT_SHOULDER, RIGHT_SHOULDER = 3011, 6470
CHEST_LEFT, CHEST_RIGHT = 3042, 6489
WAIST_FRONT, WAIST_BACK = 3501, 3022
HIP_LEVEL = 3145
RIGHT_BICEP, RIGHT_WRIST = 4855, 5559
LEFT_THIGH = 947
UP = np.array([0., 1., 0.])


def circumference(mesh: trimesh.Trimesh, landmark: np.ndarray, normal: np.ndarray) -> float:
    # The plane can cross several body parts. Measure the closed loop nearest the landmark.
    direction = normal / np.linalg.norm(normal)
    for offset in (0.0001, -0.0001, 0.001, -0.001):
        section = mesh.section(plane_origin=landmark + offset * direction, plane_normal=direction)
        if section is None:
            continue
        loops = [loop for loop in section.discrete if len(loop) > 3]
        if loops:
            loop = min(loops, key=lambda path: float(np.min(np.linalg.norm(path - landmark, axis=1))))
            return float(np.linalg.norm(np.diff(loop, axis=0), axis=1).sum())
    raise ValueError("A closed body section could not be measured.")


def measure_body_mesh(vertices: np.ndarray, faces: np.ndarray, height_cm: float) -> tuple[dict[str, float], bytes]:
    if vertices.shape != (6890, 3) or not np.isfinite(vertices).all():
        raise ValueError("Invalid SMPL body vertices.")
    extent = float(np.ptp(vertices[:, 1]))
    if extent <= 0:
        raise ValueError("The SMPL body has no vertical extent.")
    body = vertices * (height_cm / (100 * extent))
    body[:, 1] -= body[:, 1].min()
    mesh = trimesh.Trimesh(vertices=body, faces=faces, process=False)

    chest = body[CHEST_LEFT].copy()
    chest[1] = body[[CHEST_LEFT, CHEST_RIGHT], 1].mean()
    waist = body[WAIST_FRONT].copy()
    waist[1] = body[[WAIST_FRONT, WAIST_BACK], 1].mean()
    arm = body[RIGHT_WRIST] - body[RIGHT_SHOULDER]
    measurements_m = {
        "neck_circumference": circumference(mesh, body[NECK], UP),
        "shoulder_width": np.linalg.norm(body[LEFT_SHOULDER] - body[RIGHT_SHOULDER]),
        "chest_circumference": circumference(mesh, chest, UP),
        "waist_circumference": circumference(mesh, waist, UP),
        "hip_circumference": circumference(mesh, body[HIP_LEVEL], UP),
        "upper_arm_circumference": circumference(mesh, body[RIGHT_BICEP], arm),
        "arm_length": np.linalg.norm(arm),
        "thigh_circumference": circumference(mesh, body[LEFT_THIGH], UP),
        "leg_length": waist[1],
    }
    if not all(np.isfinite(value) and value > 0 for value in measurements_m.values()):
        raise ValueError("One or more mesh measurements are invalid.")
    measurements_cm = {key: round(float(value) * 100, 2) for key, value in measurements_m.items()}
    return measurements_cm, trimesh.Scene(mesh).export(file_type="glb")

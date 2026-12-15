import base64
from typing import Annotated, Literal

from fastapi import APIRouter, HTTPException, Path, Query, Response
from pydantic import BaseModel
from pymysql.err import IntegrityError

from accounts import CurrentAccount
from database import database


router = APIRouter(prefix="/v1/measurements", tags=["量体记录"])


class MeasurementResult(BaseModel):
    model_version: str
    height_cm: float
    weight_kg: float
    measurements_cm: dict[str, float]
    mesh_format: Literal["glb"] = "glb"
    mesh_glb_base64: str


class MeasurementSummary(BaseModel):
    id: str
    height_cm: float
    weight_kg: float | None
    model_version: str
    created_at: int


class SavedMeasurement(MeasurementSummary):
    measurements_cm: dict[str, float]
    mesh_format: Literal["glb"] | None
    mesh_glb_base64: str | None


SUMMARY_FIELDS = "s.id, s.height_cm, s.weight_kg, s.model_version, UNIX_TIMESTAMP(s.created_at) * 1000 AS created_at"


@router.get("")
def list_history(
    account: CurrentAccount,
    response: Response,
    limit: Annotated[int, Query(ge=1, le=100)] = 20,
    offset: Annotated[int, Query(ge=0)] = 0,
) -> list[MeasurementSummary]:
    response.headers["Cache-Control"] = "no-store"
    with database() as connection, connection.cursor() as cursor:
        cursor.execute(
            f"SELECT {SUMMARY_FIELDS} FROM measurement_sessions s "
            "WHERE s.user_id = %s AND s.status = 'succeeded' "
            "ORDER BY s.created_at DESC, s.id DESC LIMIT %s OFFSET %s",
            (account, limit, offset),
        )
        return [measurement_summary(row) for row in cursor.fetchall()]


@router.get("/{measurement_id}")
def get_measurement(
    account: CurrentAccount,
    response: Response,
    measurement_id: Annotated[int, Path(ge=1, le=2**64 - 1)],
) -> SavedMeasurement:
    response.headers["Cache-Control"] = "no-store"
    with database() as connection, connection.cursor() as cursor:
        cursor.execute(
            f"SELECT {SUMMARY_FIELDS}, m.glb FROM measurement_sessions s "
            "LEFT JOIN measurement_meshes m ON m.session_id = s.id "
            "WHERE s.user_id = %s AND s.status = 'succeeded' AND s.id = %s",
            (account, measurement_id),
        )
        row = cursor.fetchone()
        if row is None:
            raise HTTPException(404, detail="找不到量体记录")
        return measurement_detail(cursor, row)


def find_replay(account: str, request_id: str, input_hash: bytes) -> SavedMeasurement | None:
    with database() as connection, connection.cursor() as cursor:
        cursor.execute(
            f"SELECT {SUMMARY_FIELDS}, m.glb, m.input_hash FROM measurement_sessions s "
            "LEFT JOIN measurement_meshes m ON m.session_id = s.id "
            "WHERE s.user_id = %s AND s.request_id = %s",
            (account, request_id),
        )
        row = cursor.fetchone()
        if row is None:
            return None
        if row["input_hash"] != input_hash:
            raise HTTPException(409, detail="这个请求编号已用于另一份量体提交")
        return measurement_detail(cursor, row)


def store_measurement(
    account: str, result: MeasurementResult, request_id: str | None, input_hash: bytes | None,
) -> SavedMeasurement:
    with database() as connection, connection.cursor() as cursor:
        try:
            cursor.execute(
                "INSERT INTO measurement_sessions (user_id, request_id, height_cm, weight_kg, status, model_version) "
                "VALUES (%s, %s, %s, %s, 'succeeded', %s)",
                (account, request_id, result.height_cm, result.weight_kg, result.model_version),
            )
        except IntegrityError as error:
            if error.args[0] != 1062 or request_id is None or input_hash is None:
                raise
            # Another successful request committed while this request was measuring the photos.
            connection.rollback()
            replay = find_replay(account, request_id, input_hash)
            if replay is None:
                raise
            return replay

        session_id = cursor.lastrowid
        cursor.executemany(
            "INSERT INTO measurement_values (session_id, metric_code, value_cm) VALUES (%s, %s, %s)",
            [(session_id, code, value) for code, value in result.measurements_cm.items()],
        )
        mesh = base64.b64decode(result.mesh_glb_base64)
        cursor.execute(
            "INSERT INTO measurement_meshes (session_id, glb, input_hash) VALUES (%s, %s, %s)",
            (session_id, mesh, input_hash),
        )
        cursor.execute(f"SELECT {SUMMARY_FIELDS} FROM measurement_sessions s WHERE s.id = %s", (session_id,))
        row = cursor.fetchone()
        row["glb"] = mesh
        return measurement_detail(cursor, row)


def measurement_summary(row: dict) -> MeasurementSummary:
    return MeasurementSummary(
        id=str(row["id"]), height_cm=row["height_cm"], weight_kg=row["weight_kg"],
        model_version=row["model_version"], created_at=int(row["created_at"]),
    )


def measurement_detail(cursor, row: dict) -> SavedMeasurement:
    cursor.execute(
        "SELECT metric_code, value_cm FROM measurement_values WHERE session_id = %s ORDER BY metric_code",
        (row["id"],),
    )
    mesh = row["glb"]
    return SavedMeasurement(
        **measurement_summary(row).model_dump(),
        measurements_cm={item["metric_code"]: item["value_cm"] for item in cursor.fetchall()},
        mesh_format="glb" if mesh is not None else None,
        mesh_glb_base64=base64.b64encode(mesh).decode("ascii") if mesh is not None else None,
    )

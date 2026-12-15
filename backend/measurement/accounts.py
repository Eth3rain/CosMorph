import hashlib
import re
import secrets
from typing import Annotated
from uuid import uuid4

from argon2 import PasswordHasher
from argon2.exceptions import VerifyMismatchError
from fastapi import APIRouter, Depends, HTTPException, Request, Response
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from fastapi.routing import APIRoute
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from pydantic import BaseModel, EmailStr, Field, SecretStr
from pymysql.err import IntegrityError

from database import database


password_hasher = PasswordHasher(memory_cost=19456, time_cost=2, parallelism=1)
dummy_hash = password_hasher.hash(secrets.token_urlsafe(32))
bearer = HTTPBearer(auto_error=False)
TOKEN_PATTERN = re.compile(r"[A-Za-z0-9_-]{43}")


class AccountRoute(APIRoute):
    def get_route_handler(self):
        handler = super().get_route_handler()

        async def handle(request: Request) -> Response:
            try:
                response = await handler(request)
            except RequestValidationError:
                response = JSONResponse({"error": "请检查邮箱、昵称和密码格式"}, status_code=422)
            except HTTPException as error:
                response = JSONResponse({"error": error.detail}, status_code=error.status_code, headers=error.headers)
            response.headers["Cache-Control"] = "no-store"
            return response

        return handle


router = APIRouter(prefix="/v1/account", tags=["账户"], route_class=AccountRoute)


class Credentials(BaseModel):
    email: Annotated[EmailStr, Field(max_length=254)]
    password: Annotated[SecretStr, Field(min_length=8, max_length=128)]


class Registration(Credentials):
    nickname: Annotated[str, Field(min_length=1, max_length=16)]


class CloudSession(BaseModel):
    accountId: str
    nickname: str
    email: str
    token: str
    createdAt: int


def session_token_hash(credentials: Annotated[HTTPAuthorizationCredentials | None, Depends(bearer)]) -> bytes:
    if credentials is None or not TOKEN_PATTERN.fullmatch(credentials.credentials):
        raise HTTPException(401, detail="请先登录", headers={"WWW-Authenticate": "Bearer"})
    return hashlib.sha256(credentials.credentials.encode("ascii")).digest()


TokenHash = Annotated[bytes, Depends(session_token_hash)]


def require_account(token_hash: TokenHash) -> str:
    with database() as connection, connection.cursor() as cursor:
        cursor.execute(
            "SELECT account_id FROM account_sessions WHERE token_hash = %s AND expires_at > UTC_TIMESTAMP(3)",
            (token_hash,),
        )
        session = cursor.fetchone()
    if session is None:
        raise HTTPException(401, detail="登录已过期，请重新登录", headers={"WWW-Authenticate": "Bearer"})
    return session["account_id"]


CurrentAccount = Annotated[str, Depends(require_account)]


def issue_session(cursor, account: dict) -> CloudSession:
    token = secrets.token_urlsafe(32)
    token_hash = hashlib.sha256(token.encode("ascii")).digest()
    cursor.execute(
        "INSERT INTO account_sessions (token_hash, account_id, expires_at) "
        "VALUES (%s, %s, UTC_TIMESTAMP(3) + INTERVAL 7 DAY)",
        (token_hash, account["id"]),
    )
    return CloudSession(
        accountId=account["id"], nickname=account["nickname"], email=account["email"],
        token=token, createdAt=int(account["created_ms"]),
    )


ACCOUNT_FIELDS = "id, nickname, email, UNIX_TIMESTAMP(created_at) * 1000 AS created_ms"


@router.post("/register", status_code=201, max_body_size=16 * 1024)
def register(payload: Registration) -> CloudSession:
    nickname = payload.nickname.strip()
    if not nickname:
        raise HTTPException(422, detail="请填写昵称")
    account_id = str(uuid4())
    email = payload.email.lower()
    password_hash = password_hasher.hash(payload.password.get_secret_value())
    with database() as connection, connection.cursor() as cursor:
        try:
            cursor.execute(
                "INSERT INTO accounts (id, nickname, email, password_hash) VALUES (%s, %s, %s, %s)",
                (account_id, nickname, email, password_hash),
            )
        except IntegrityError as error:
            if error.args[0] != 1062:
                raise
            raise HTTPException(409, detail="这个邮箱已经注册过了") from None
        cursor.execute(f"SELECT {ACCOUNT_FIELDS} FROM accounts WHERE id = %s", (account_id,))
        return issue_session(cursor, cursor.fetchone())


@router.post("/login", max_body_size=16 * 1024)
def login(payload: Credentials) -> CloudSession:
    with database() as connection, connection.cursor() as cursor:
        cursor.execute(
            f"SELECT {ACCOUNT_FIELDS}, password_hash FROM accounts WHERE email = %s",
            (payload.email.lower(),),
        )
        account = cursor.fetchone()
    password = payload.password.get_secret_value()
    stored_hash = account["password_hash"] if account else dummy_hash
    try:
        password_hasher.verify(stored_hash, password)
    except VerifyMismatchError:
        raise HTTPException(401, detail="邮箱或密码不对") from None
    if account is None:
        raise HTTPException(401, detail="邮箱或密码不对")

    with database() as connection, connection.cursor() as cursor:
        if password_hasher.check_needs_rehash(stored_hash):
            cursor.execute(
                "UPDATE accounts SET password_hash = %s WHERE id = %s AND password_hash = %s",
                (password_hasher.hash(password), account["id"], stored_hash),
            )
        return issue_session(cursor, account)


@router.post("/logout", status_code=204)
def logout(token_hash: TokenHash) -> Response:
    with database() as connection, connection.cursor() as cursor:
        cursor.execute("DELETE FROM account_sessions WHERE token_hash = %s", (token_hash,))
    return Response(status_code=204)

import logging
import os
from configparser import Error as ConfigError
from contextlib import contextmanager
from pathlib import Path

import pymysql
from fastapi import HTTPException
from pymysql.cursors import DictCursor


logger = logging.getLogger(__name__)


@contextmanager
def database():
    defaults = os.environ.get("ZHIXING_DB_DEFAULTS_FILE")
    if defaults:
        options = {"read_default_file": defaults, "read_default_group": "client"}
    else:
        user = os.environ.get("ZHIXING_DB_USER")
        password = os.environ.get("ZHIXING_DB_PASSWORD")
        if not user or password is None:
            raise HTTPException(503, detail="数据库尚未配置")
        options = {"user": user, "password": password}

    try:
        if defaults and not Path(defaults).is_file():
            raise HTTPException(503, detail="数据库配置文件不可用")
        connection = pymysql.connect(
            **options,
            host=os.environ.get("ZHIXING_DB_HOST"),
            port=int(os.environ.get("ZHIXING_DB_PORT", "0")),
            database=os.environ.get("ZHIXING_DB_NAME", "zhixing_measurement"),
            charset="utf8mb4",
            binary_prefix=True,
            connect_timeout=5,
            read_timeout=10,
            write_timeout=10,
            cursorclass=DictCursor,
        )
        with connection:
            yield connection
            connection.commit()
    except (ConfigError, OSError, ValueError, pymysql.MySQLError) as exc:
        logger.warning("MySQL operation failed (%s)", type(exc).__name__)
        raise HTTPException(503, detail="数据库暂不可用，请稍后重试") from None

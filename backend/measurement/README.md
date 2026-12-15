# 安卓量体联调

本目录提供照片质检、Humanet 三维量体、云端账户和量体记录接口。

## 启动服务

使用 Python 3.12。在本目录运行以下 PowerShell 命令。

```powershell
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
.\.venv\Scripts\python.exe -m uvicorn app:app --host 127.0.0.1 --port 8010
```

- 将 [MediaPipe Pose Landmarker Full](https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_full/float16/1/pose_landmarker_full.task) 放到 `models/pose_landmarker_full.task`，也可以设置 `POSE_LANDMARKER_MODEL` 指向已有文件。
- 按 [Humanet 作者说明](https://github.com/kundanthota/humanet#quick-demo) 获取权重。将 `weights/` 内四个文件放到 `models/humanet/`，或将 `HUMANET_WEIGHTS_DIR` 指向已有权重目录。团队部署时依照 [SMPL 使用条款](https://smpl.is.tue.mpg.de/modellicense.html) 配置资产。
- 同机可以打开 [Swagger](http://127.0.0.1:8010/docs)。若用 Android 模拟器单独测试照片检查，在调试包的「设置 → 量体服务地址」填 `http://10.0.2.2:8010`，后端类型选「大模型对话」。完整流程联调时在该设置填团队业务后端的 HTTPS 地址，由业务后端访问此服务。

## 照片检查

`POST /v1/photos/review` 接收 1–6 个同名 multipart 字段 `photos`，每个至多 6 MiB。响应每一项用 `index` 对应原始上传顺序，并提供 `accepted`、可选 `reason` 和可选 `view`（`front` 或 `side`）。至少一张合格的正面照和一张合格的侧面照才会放行。接入量体时，调用端按 `index` 找回原图，再按 `view` 选出一张正面照和一张侧面照。

这个接口执行姿势、角度和全身入镜等量体质检。腾讯云内容审核走独立的 `POST /photo-moderation`，请求体为单张原图字节。正式启用内容审核时由业务后端在提交推理前调用，此时需要在服务端配置 `TENCENTCLOUD_SECRET_ID` 和 `TENCENTCLOUD_SECRET_KEY`。

## Agent 量体接口

Agent 服务端将通过质检的正面照和侧面照分别作为 `front`、`side`，加上已确认的 `height_cm`、`weight_kg` 和 `body_type=male|female`，使用 multipart 提交 `POST /measurements`。接口复查这两张照片，并返回尺寸、版本和同一份人体网格。`422` 且 `detail.code` 为 `photo_quality_failed` 时，按 `detail.front.issues`、`detail.side.issues` 提示重拍；`503` 时提示量体服务未就绪。照片由业务后端交给量体服务，云端决策模型接收所需的结构化结果。

安卓的量体入口通过 `POST /v1/chat/completions` 接收 SSE。业务后端或 Agent 在用户确认资料并说「开始量体」后调用 `/measurements`，再将真实数值放进前端现有协议的 `flow` 数据块。映射规则如下。

| Humanet 响应 | 前端 `measurements.values` |
| --- | --- |
| `height_cm`、`weight_kg` | `HEIGHT`、`WEIGHT` |
| `neck_circumference`、`shoulder_width` | `NECK`、`SHOULDER` |
| `chest_circumference`、`waist_circumference`、`hip_circumference` | `CHEST`、`WAIST`、`HIP` |
| `upper_arm_circumference`、`arm_length` | `UPPER_ARM`、`ARM_LENGTH` |
| `thigh_circumference`、`leg_length` | `THIGH`、`LEG_LENGTH` |

`leg_length` 当前以侧腰到脚底的垂直距离为准。服装袖长由制版流程按款式确定。`mesh_glb_base64` 解码后是可直接保存的 GLB。当前 Android 量体卡用尺寸渲染示意人体，接真实网格时需要为量体记录新增网格引用，并在 `BodyScene` 中加载它。保留原始量体值和网格的对应关系，用户改动的尺寸另存。

## 云端账户和量体存档

使用有建库权限的账号在 MySQL 8.0.16 或更新实例上执行 [schema.mysql.sql](schema.mysql.sql)。脚本可重复运行，现有量体表中的数据会保留。服务运行账号只需要在 `zhixing_measurement` 库上执行 `SELECT`、`INSERT`、`UPDATE`、`DELETE`。在启动 Uvicorn 的同一个 PowerShell 中配置连接。已有 MySQL 客户端配置文件时，可以用 `ZHIXING_DB_DEFAULTS_FILE` 指向包含 `[client]` 的文件。

```powershell
$env:ZHIXING_DB_HOST = '127.0.0.1'
$env:ZHIXING_DB_PORT = '3307'
$env:ZHIXING_DB_USER = 'zhixing_app'
$databasePassword = Read-Host 'MySQL password' -AsSecureString
$env:ZHIXING_DB_PASSWORD = [System.Net.NetworkCredential]::new('', $databasePassword).Password
Remove-Variable databasePassword
```

| 安卓账户接口 | 请求 | 成功响应 |
| --- | --- | --- |
| `POST /v1/account/register` | `nickname`、`email`、`password` | `201`，账号和会话信息 |
| `POST /v1/account/login` | `email`、`password` | `200`，账号和会话信息 |
| `POST /v1/account/logout` | `Authorization: Bearer <token>` | `204`，凭据失效 |

会话响应包含 `accountId`、`nickname`、`email`、`token` 和毫秒时间戳 `createdAt`。令牌的有效期是七天。安卓继续使用现有注册和登录页面，设置里的量体服务地址填写服务根地址，路径由客户端追加。公开部署时通过 HTTPS 提供账户接口，并在入口对注册和登录限速。

| 云端量体接口 | 用途 |
| --- | --- |
| `POST /v1/measurements` | 提交与 `/measurements` 相同的表单，量体成功后保存记录、九项尺寸和 GLB，返回含 `id` 的详情。 |
| `GET /v1/measurements?limit=20&offset=0` | 返回当前账号的量体记录摘要，按创建时间倒序。 |
| `GET /v1/measurements/{id}` | 返回该账号的一条记录及对应的尺寸和 GLB。 |

三个云端量体接口都要求 `Authorization: Bearer <token>`，由会话确定记录归属。提交时可传 `Idempotency-Key`，用同一个编号重试同一份资料会得到同一条记录。`POST /measurements` 可用于无需登录的模型联调。MySQL 保存尺寸和人体网格，上传的原图用于当前请求。Android 的「我的记录」目前读本机数据，接入以上云端历史接口后才能在其他设备查看同一账号的结果。

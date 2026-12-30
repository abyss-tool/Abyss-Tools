import base64
import hashlib
import json
import os
import sys
import time
import urllib.error
import urllib.request

from .constants import API, CHUNK_SIZE, TOKEN, RELEASE_REPO
from .notes_model import die  # github_io 与 notes_model 共用的 fail-closed 出口（纯转发）

def api(
    method: str,
    path: str,
    token: str,
    body: dict | None = None,
    raw: bytes | None = None,
    accept: str = "application/vnd.github+json",
    base: str = API,
    not_found_ok: bool = False,
) -> dict:
    url = path if path.startswith("http") else f"{base}{path}"
    data = raw if raw is not None else (json.dumps(body).encode() if body is not None else None)
    req = urllib.request.Request(url, method=method, data=data)
    req.add_header("Authorization", f"Bearer {token}")
    req.add_header("Accept", accept)
    req.add_header("X-GitHub-Api-Version", "2022-11-28")
    if data is not None and body is not None:
        req.add_header("Content-Type", "application/json")
    elif data is not None and raw is not None:
        req.add_header("Content-Type", "application/octet-stream")
    for attempt in range(4):
        try:
            with urllib.request.urlopen(req, timeout=60) as resp:
                payload = resp.read()
                if resp.status in (201, 202, 204) and not payload:
                    return {}
                return json.loads(payload.decode()) if payload else {}
        except urllib.error.HTTPError as e:
            detail = e.read().decode(errors="replace")
            if e.code == 404 and not_found_ok:
                return {}
            if e.code in (409, 422) and attempt < 3:
                time.sleep(1.5 * (attempt + 1))
                continue
            die(f"GitHub API {method} {url} → HTTP {e.code}\n{detail[:600]}")
        except urllib.error.URLError as e:
            if attempt < 3:
                time.sleep(2 * (attempt + 1))
                continue
            die(f"GitHub API {method} {url} → 网络错误 {e.reason}")
    return {}


def get_contents(token: str, path: str, not_found_ok: bool = False) -> dict:
    """读取发布仓文件：{content(base64), sha}；404 可选兑底（首次发布）。"""
    return api(
        "GET",
        f"/repos/{RELEASE_REPO}/contents/{path}?ref=main",
        token,
        not_found_ok=not_found_ok,
    )


def put_contents(token: str, path: str, text: str, sha: str | None, message: str) -> None:
    import base64

    body = {
        "message": message,
        "content": base64.b64encode(text.encode()).decode(),
        "branch": "main",
    }
    if sha:
        body["sha"] = sha
    api("PUT", f"/repos/{RELEASE_REPO}/contents/{path}", token, body)
    print(f"[publish] ✓ 发布仓已更新 {path}")


def sha256_of(path: str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 16), b""):
            h.update(chunk)
    return h.hexdigest()




def chunk_digests(path: str, chunk_size: int = CHUNK_SIZE) -> list[str]:
    """按 chunk_size 切片逐段 SHA-256（分片摘要进已验签清单，FR-009）。"""
    digests: list[str] = []
    with open(path, "rb") as f:
        while True:
            blob = f.read(chunk_size)
            if not blob:
                break
            digests.append(hashlib.sha256(blob).hexdigest())
    return digests


def asset_sha256_from_digest(digest: str | None) -> str | None:
    """GitHub 资产 digest（"sha256:xxx"）→ 纯十六进制（无摘要 → None）。"""
    if not digest:
        return None
    return digest.removeprefix("sha256:").lower() or None


def download_asset_bytes(asset_api_url: str, token: str) -> bytes:
    """按资产 API 地址回读原始字节（GitHub 会 302 到对象存储，urlopen 自动跟随）。"""
    req = urllib.request.Request(asset_api_url)
    req.add_header("Authorization", f"Bearer {token}")
    req.add_header("Accept", "application/octet-stream")
    with urllib.request.urlopen(req, timeout=120) as resp:
        return resp.read()


def verify_uploaded_asset(repo: str, release_id: int, asset_name: str, expected_sha: str) -> str:
    """回读资产真实 digest 并与预期比对（fail-closed）。

    v0.7.0 加固：发布仓 / 主仓各自上传后立即回读 —— 任何环节（传输截断 /
    上传期间源文件被改 / GitHub 入档异常）导致资产字节 ≠ 预期，就地报错
    拒绝继续（通道清单不会指向一个校验必失败的资产）。

    digest 字段缺失时不再「跳过比对」：回读资产字节自算摘要，回读失败或
    不一致一律拒绝 —— 两种路径都必须真的校验过。返回资产真实摘要。
    """
    assets = api("GET", f"/repos/{repo}/releases/{release_id}/assets", TOKEN)
    asset = next((a for a in assets if a["name"] == asset_name), None)
    if asset is None:
        die(f"资产回读失败（{repo} / {asset_name} 不在资产列表）")
    actual = asset_sha256_from_digest(asset.get("digest"))
    if actual is None:
        # digest 缺失（旧版 API / GHES）不能「跳过比对」—— 那正是截断上传
        # 静默通过的 fail-open 口子。改为回读资产字节自算 SHA-256；
        # 回读失败同样拒绝（无法校验 ⇒ 不可发布）。
        print(f"[publish] ⚠ {repo} 资产无 digest 字段 —— 回读字节自算 SHA-256 校验")
        try:
            payload = download_asset_bytes(asset["url"], TOKEN)
        except Exception as e:  # noqa: BLE001
            die(
                f"资产字节回读失败（{repo} / {asset_name}）：{e}\n"
                f" —— 无法完成校验，拒绝发布（fail-closed）"
            )
        actual = hashlib.sha256(payload).hexdigest()
    if actual != expected_sha:
        die(
            f"资产摘要与构建产物不一致（{repo} / {asset_name}）：\n"
            f"  资产真实: {actual}\n  预期:    {expected_sha}\n"
            f" —— 拒绝发布（fail-closed，防通道指向校验必失败的资产）"
        )
    print(f"[publish] ✓ 资产摘要回读一致（{repo}）")
    return actual


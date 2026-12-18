import asyncio
import hmac
import json
import os
import re
import tempfile
import time
import uuid

import httpx
from fastapi import FastAPI, Header, HTTPException, Request

app = FastAPI(title="Viral Intelligence OS Backend", version="0.3.0")

GEMINI_BASE = "https://generativelanguage.googleapis.com/v1beta"
GEMINI_UPLOAD = "https://generativelanguage.googleapis.com/upload/v1beta/files"
MAX_BYTES = 100 * 1024 * 1024
MODEL_RE = re.compile(r"^[A-Za-z0-9._-]{1,80}$")

JOBS = {}
TASKS = set()
SEM = asyncio.Semaphore(2)

PROMPT = """You analyze a short social-media video. Describe ONLY what is actually visible or audible in this video.
Do not guess views, likes, shares, followers, audience demographics or any performance metric.
If something cannot be determined from the video, use null for that field and list it under "limits".
Return ONE JSON object with exactly these keys:
{
  "language": string|null,
  "topic": string|null,
  "niche": string|null,
  "hook": {"first_3_seconds": string, "technique": string|null, "strength_0_to_10": number|null, "reason": string},
  "scenes": [{"start_sec": number, "end_sec": number, "description": string}],
  "editing_patterns": [string],
  "transitions": [string],
  "text_overlays": [string],
  "storytelling": string|null,
  "visual_quality": string|null,
  "transcript": string|null,
  "voice": string|null,
  "music": string|null,
  "audio_changes": [string],
  "emotion": string|null,
  "humor": string|null,
  "educational_value": string|null,
  "cta": string|null,
  "limits": [string]
}"""


def _auth(authorization):
    expected = os.environ.get("APP_TOKEN", "")
    if not expected:
        raise HTTPException(503, "Server has no APP_TOKEN configured")
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(401, "Missing bearer token")
    given = authorization[7:].encode()
    if not hmac.compare_digest(given, expected.encode()):
        raise HTTPException(401, "Invalid token")


def _key():
    k = os.environ.get("GEMINI_API_KEY", "")
    if not k:
        raise HTTPException(503, "Server has no GEMINI_API_KEY configured")
    return k


def _check_model(model):
    if not MODEL_RE.match(model):
        raise HTTPException(400, "Invalid model name")


def _gemini_error(r):
    try:
        return r.json()["error"]["message"]
    except Exception:
        return r.text[:200]


def _set(job_id, **kw):
    job = JOBS.get(job_id)
    if job is not None:
        job.update(kw)


def _purge():
    cutoff = time.time() - 3600
    for k in [k for k, v in JOBS.items() if v.get("created", 0) < cutoff]:
        JOBS.pop(k, None)


@app.get("/health")
async def health():
    return {
        "status": "ok",
        "auth_configured": bool(os.environ.get("APP_TOKEN")),
        "gemini_key_configured": bool(os.environ.get("GEMINI_API_KEY")),
        "max_video_mb": MAX_BYTES // (1024 * 1024),
    }


@app.get("/gemini/check")
async def gemini_check(model: str = "gemini-2.5-flash", authorization: str = Header(default=None)):
    _auth(authorization)
    _check_model(model)
    key = _key()
    try:
        async with httpx.AsyncClient(timeout=20.0) as client:
            r = await client.get(f"{GEMINI_BASE}/models/{model}", headers={"x-goog-api-key": key})
    except httpx.HTTPError as e:
        raise HTTPException(502, f"Network error talking to Gemini: {e.__class__.__name__}")
    if r.status_code != 200:
        raise HTTPException(502, f"Gemini HTTP {r.status_code}: {_gemini_error(r)}")
    return {"ok": True, "message": f"Gemini key works and model {model} exists."}


async def _upload_to_gemini(path, size, mime):
    key = _key()
    try:
        async with httpx.AsyncClient(timeout=httpx.Timeout(900.0, connect=30.0)) as client:
            start = await client.post(
                GEMINI_UPLOAD,
                headers={
                    "x-goog-api-key": key,
                    "X-Goog-Upload-Protocol": "resumable",
                    "X-Goog-Upload-Command": "start",
                    "X-Goog-Upload-Header-Content-Length": str(size),
                    "X-Goog-Upload-Header-Content-Type": mime,
                },
                json={"file": {"display_name": "upload"}},
            )
            if start.status_code != 200:
                raise HTTPException(502, f"Gemini upload start HTTP {start.status_code}: {_gemini_error(start)}")
            upload_url = start.headers.get("x-goog-upload-url")
            if not upload_url:
                raise HTTPException(502, "Gemini did not return an upload URL")

            async def chunks():
                with open(path, "rb") as f:
                    while True:
                        b = f.read(1024 * 1024)
                        if not b:
                            break
                        yield b

            up = await client.post(
                upload_url,
                headers={
                    "Content-Length": str(size),
                    "X-Goog-Upload-Offset": "0",
                    "X-Goog-Upload-Command": "upload, finalize",
                },
                content=chunks(),
            )
            if up.status_code != 200:
                raise HTTPException(502, f"Gemini upload HTTP {up.status_code}: {_gemini_error(up)}")
            info = up.json().get("file", {})
            if not info.get("name") or not info.get("uri"):
                raise HTTPException(502, "Gemini upload returned no file reference")
            return info["name"], info["uri"]
    except httpx.HTTPError as e:
        raise HTTPException(502, f"Network error uploading to Gemini: {e.__class__.__name__}")


async def _wait_active(name):
    key = _key()
    async with httpx.AsyncClient(timeout=30.0) as client:
        for _ in range(240):
            try:
                r = await client.get(f"{GEMINI_BASE}/{name}", headers={"x-goog-api-key": key})
            except httpx.HTTPError:
                await asyncio.sleep(3)
                continue
            if r.status_code == 200:
                state = r.json().get("state", "")
                if state == "ACTIVE":
                    return
                if state == "FAILED":
                    raise HTTPException(502, "Gemini could not process this video file")
            await asyncio.sleep(3)
    raise HTTPException(504, "Gemini took too long to process the video")


async def _delete_file(name):
    try:
        async with httpx.AsyncClient(timeout=20.0) as client:
            await client.delete(f"{GEMINI_BASE}/{name}", headers={"x-goog-api-key": _key()})
    except Exception:
        pass


async def _generate(model, parts):
    url = f"{GEMINI_BASE}/models/{model}:generateContent"
    payload = {
        "contents": [{"parts": parts}],
        "generationConfig": {"responseMimeType": "application/json", "temperature": 0.2},
    }
    headers = {"x-goog-api-key": _key(), "Content-Type": "application/json"}
    last = "unknown error"
    async with httpx.AsyncClient(timeout=httpx.Timeout(600.0, connect=20.0)) as client:
        for attempt in range(3):
            try:
                r = await client.post(url, json=payload, headers=headers)
            except httpx.HTTPError as e:
                last = f"Network error talking to Gemini: {e.__class__.__name__}"
                await asyncio.sleep(2 * (attempt + 1))
                continue
            if r.status_code == 200:
                return r.json()
            last = f"Gemini HTTP {r.status_code}: {_gemini_error(r)}"
            if r.status_code in (429, 500, 503, 504) and attempt < 2:
                await asyncio.sleep(3 * (attempt + 1))
                continue
            break
    raise HTTPException(502, last)


def _parse(data):
    try:
        text = data["candidates"][0]["content"]["parts"][0]["text"]
    except (KeyError, IndexError, TypeError):
        info = json.dumps(data.get("promptFeedback", {}))[:200]
        raise HTTPException(502, f"Gemini returned no content (maybe blocked). {info}")
    text = text.strip()
    if text.startswith("```"):
        text = re.sub(r"^```(?:json)?\s*|\s*```$", "", text)
    try:
        result = json.loads(text)
    except ValueError:
        raise HTTPException(502, "Gemini did not return valid JSON")
    if not isinstance(result, dict):
        raise HTTPException(502, "Gemini returned an unexpected JSON shape")
    u = data.get("usageMetadata", {})
    usage = {
        "input_tokens": u.get("promptTokenCount", 0),
        "output_tokens": u.get("candidatesTokenCount", 0),
    }
    return result, usage


async def _run_job(job_id, path, size, model, mime):
    file_name = None
    try:
        async with SEM:
            _set(job_id, status="uploading")
            file_name, file_uri = await _upload_to_gemini(path, size, mime)
            _set(job_id, status="processing")
            await _wait_active(file_name)
            _set(job_id, status="analyzing")
            parts = [
                {"file_data": {"mime_type": mime, "file_uri": file_uri}},
                {"text": PROMPT},
            ]
            data = await _generate(model, parts)
            result, usage = _parse(data)
            _set(job_id, status="done", model=model, result=result, usage=usage)
    except HTTPException as e:
        _set(job_id, status="failed", error=str(e.detail))
    except Exception as e:
        _set(job_id, status="failed", error=f"Internal error: {e.__class__.__name__}")
    finally:
        try:
            os.remove(path)
        except OSError:
            pass
        if file_name:
            await _delete_file(file_name)


@app.post("/analyze")
async def analyze(
    request: Request,
    model: str = "gemini-2.5-flash",
    mime: str = "video/mp4",
    authorization: str = Header(default=None),
):
    _auth(authorization)
    _check_model(model)
    _key()
    if not mime.startswith("video/"):
        raise HTTPException(400, "mime must be a video/* type")
    declared = request.headers.get("content-length")
    if declared and declared.isdigit() and int(declared) > MAX_BYTES:
        raise HTTPException(413, "Video is larger than 100 MB")

    _purge()
    fd, path = tempfile.mkstemp(suffix=".vid")
    os.close(fd)
    total = 0
    try:
        with open(path, "wb") as f:
            async for chunk in request.stream():
                total += len(chunk)
                if total > MAX_BYTES:
                    raise HTTPException(413, "Video is larger than 100 MB")
                f.write(chunk)
    except HTTPException:
        os.remove(path)
        raise
    except Exception:
        os.remove(path)
        raise HTTPException(400, "Upload was interrupted")
    if total == 0:
        os.remove(path)
        raise HTTPException(400, "Empty body")

    job_id = uuid.uuid4().hex
    JOBS[job_id] = {"status": "queued", "created": time.time()}
    task = asyncio.create_task(_run_job(job_id, path, total, model, mime))
    TASKS.add(task)
    task.add_done_callback(TASKS.discard)
    return {"job_id": job_id}


@app.get("/jobs/{job_id}")
async def job_status(job_id: str, authorization: str = Header(default=None)):
    _auth(authorization)
    job = JOBS.get(job_id)
    if job is None:
        raise HTTPException(404, "Job not found (the server may have restarted)")
    return {k: v for k, v in job.items() if k != "created"}

import asyncio
import hmac
import json
import os
import re
import base64

import httpx
from fastapi import FastAPI, Header, HTTPException, Request

app = FastAPI(title="Viral Intelligence OS Backend", version="0.2.0")

GEMINI_BASE = "https://generativelanguage.googleapis.com/v1beta"
MAX_BYTES = 14 * 1024 * 1024
MODEL_RE = re.compile(r"^[A-Za-z0-9._-]{1,80}$")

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


@app.get("/health")
async def health():
    return {
        "status": "ok",
        "auth_configured": bool(os.environ.get("APP_TOKEN")),
        "gemini_key_configured": bool(os.environ.get("GEMINI_API_KEY")),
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


async def _generate(model, parts):
    url = f"{GEMINI_BASE}/models/{model}:generateContent"
    payload = {
        "contents": [{"parts": parts}],
        "generationConfig": {"responseMimeType": "application/json", "temperature": 0.2},
    }
    headers = {"x-goog-api-key": _key(), "Content-Type": "application/json"}
    last = "unknown error"
    async with httpx.AsyncClient(timeout=httpx.Timeout(240.0, connect=20.0)) as client:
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


@app.post("/analyze")
async def analyze(
    request: Request,
    model: str = "gemini-2.5-flash",
    mime: str = "video/mp4",
    authorization: str = Header(default=None),
):
    _auth(authorization)
    _check_model(model)
    if not mime.startswith("video/"):
        raise HTTPException(400, "mime must be a video/* type")
    declared = request.headers.get("content-length")
    if declared and declared.isdigit() and int(declared) > MAX_BYTES:
        raise HTTPException(413, "Video is larger than 14 MB")
    body = await request.body()
    if not body:
        raise HTTPException(400, "Empty body")
    if len(body) > MAX_BYTES:
        raise HTTPException(413, "Video is larger than 14 MB")

    parts = [
        {"inline_data": {"mime_type": mime, "data": base64.b64encode(body).decode()}},
        {"text": PROMPT},
    ]
    data = await _generate(model, parts)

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

    usage = data.get("usageMetadata", {})
    return {
        "model": model,
        "result": result,
        "usage": {
            "input_tokens": usage.get("promptTokenCount", 0),
            "output_tokens": usage.get("candidatesTokenCount", 0),
        },
    }

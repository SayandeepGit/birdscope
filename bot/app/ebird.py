"""Optional, read-only eBird service. Run independently or mount on the bot."""

import asyncio
import os
import time
from collections import OrderedDict, deque
from urllib.parse import urlsplit

import httpx
from fastapi import FastAPI, HTTPException, Query, Request, Response

URL = "https://api.ebird.org/v2/data/obs/geo/recent"
FIELDS = ("speciesCode", "comName", "sciName", "locName", "obsDt")


def create_ebird_app(key: str, site: str, transport=None) -> FastAPI:
    app = FastAPI(docs_url=None, redoc_url=None, openapi_url=None)
    parsed = urlsplit(site)
    origin = f"{parsed.scheme}://{parsed.netloc}"
    cache = OrderedDict()
    attempts = deque()
    lock = asyncio.Lock()

    @app.get("/recent")
    async def recent(request: Request, response: Response,
                     lat: float = Query(ge=-90, le=90),
                     lng: float = Query(ge=-180, le=180),
                     radius: int = Query(ge=1, le=50)):
        if not key or not parsed.hostname:
            raise HTTPException(503, "eBird service not configured")
        if request.headers.get("origin") != origin:
            raise HTTPException(403, "Unrecognized site")
        response.headers["Access-Control-Allow-Origin"] = origin
        response.headers["Cache-Control"] = "no-store"
        lookup = (round(lat, 2), round(lng, 2), radius)
        async with lock:
            now = time.monotonic()
            while cache and next(iter(cache.values()))[0] <= now:
                cache.popitem(last=False)
            if lookup in cache:
                return cache[lookup][1]
            while attempts and attempts[0] <= now - 60:
                attempts.popleft()
            if len(attempts) >= 20:
                raise HTTPException(429, "Please retry in a minute")
            attempts.append(now)
            params = dict(lat=lookup[0], lng=lookup[1], dist=radius, back=14,
                          cat="species", includeProvisional="false", sort="date")
            try:
                async with httpx.AsyncClient(timeout=8, transport=transport) as client:
                    result = await client.get(URL, params=params, headers={"X-eBirdApiToken": key})
                    result.raise_for_status()
                    data = result.json()
                if not isinstance(data, list):
                    raise ValueError("Unexpected response")
            except (httpx.HTTPError, ValueError):
                raise HTTPException(502, "Recent eBird reports unavailable") from None
            rows = [{field: row.get(field) or "" for field in FIELDS}
                    for row in data if isinstance(row, dict) and row.get("speciesCode")]
            cache[lookup] = (now + 600, rows)
            if len(cache) > 128:
                cache.popitem(last=False)
            return rows

    return app


app = create_ebird_app(os.getenv("EBIRD_API_KEY", "").strip(),
                       os.getenv("BIRDSCOPE_BASE_URL", "https://sayandeepgit.github.io/birdscope"))

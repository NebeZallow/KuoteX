"""KuoteX's private MTProto RPCs. Only the local Node API authenticates users."""
from __future__ import annotations

import asyncio
import http.client
import json
import re
import struct

from . import tl
from .crypto import ServerSession

REQUEST = 0x4B580001
RESPONSE = 0x4B580002
PING_DELAY_DISCONNECT = 0xF3427B8C
MAX_REQUEST = 2 * 1024 * 1024
MAX_RESPONSE = 2 * 1024 * 1024
MAX_WIRE_RESPONSE = 4 * 1024 * 1024
ID = r"[a-zA-Z0-9_-]{1,128}"
GET_PHOTOS = re.compile(
    rf"/v1/photos/(?:privacy/status|chat/{ID}"
    rf"|albums/{ID}/(?:avatars|publications)(?:\?limit=(?:[1-9]|[12][0-9]|30))?"
    rf"|stories/(?:feed|archive|pinned\?(?:owner={ID}&type=(?:profile|channel)"
    rf"|type=(?:profile|channel)&owner={ID})))"
)
PUT_PHOTOS = re.compile(rf"/v1/photos/(?:privacy|chat/{ID}/editors|messages|stories)")
TOKEN = re.compile(r"[A-Za-z0-9._-]{1,8192}")


def _error(status: int, name: str) -> tuple[int, str]:
    return status, json.dumps({"error": name}, separators=(",", ":"))


def _strict_object(pairs: list[tuple]) -> dict:
    obj = dict(pairs)
    if len(obj) != len(pairs):
        raise ValueError("duplicate fields")
    return obj


def _reject_constant(_value: str):
    raise ValueError("invalid JSON number")


def _request(data: bytes) -> tuple[str, str, str, bytes]:
    if not 8 <= len(data) <= MAX_REQUEST or len(data) % 4:
        raise ValueError("bad length")
    tag, size = struct.unpack_from("<II", data)
    if tag != REQUEST or size > len(data) - 8 or data[8 + size:] != bytes(-size % 4):
        raise ValueError("bad frame")
    obj = json.loads(data[8:8 + size].decode("utf-8"), object_pairs_hook=_strict_object,
                     parse_constant=_reject_constant)
    if not isinstance(obj, dict) or obj.keys() != {"method", "path", "token", "body"}:
        raise ValueError("bad fields")
    if not all(isinstance(v, str) for v in obj.values()):
        raise ValueError("strings required")
    method, path, token = obj["method"], obj["path"], obj["token"]
    body = obj["body"].encode("utf-8")
    health = method == "GET" and path == "/healthz"
    if len(path) > 384:
        raise ValueError("bad path")
    if health or (method == "GET" and GET_PHOTOS.fullmatch(path)):
        limit = 0
    elif method == "PUT" and PUT_PHOTOS.fullmatch(path):
        limit = (96 if path == "/v1/photos/messages" else 1400) * 1024
    elif method == "POST" and path in ("/ai/rewrite", "/ai/translate"):
        limit = 128 * 1024
    else:
        raise ValueError("unsupported operation")
    if not (health and not token) and not TOKEN.fullmatch(token):
        raise PermissionError("invalid token")
    if len(body) > limit:
        raise OverflowError("too large")
    if limit and not isinstance(json.loads(obj["body"], parse_constant=_reject_constant), dict):
        raise ValueError("JSON object required")
    return method, path, token, body


def _forward(port: int, method: str, path: str, token: str, body: bytes) -> tuple[int, str]:
    # No ambient proxies, redirects, caller-provided host, cookies or extra headers.
    headers = {"Accept": "application/json", "Connection": "close"}
    if token:
        headers["Authorization"] = "Bearer " + token
    if body:
        headers["Content-Type"] = "application/json; charset=utf-8"
    conn = http.client.HTTPConnection("127.0.0.1", port, timeout=45)
    try:
        conn.request(method, path, body=body or None, headers=headers)
        with conn.getresponse() as res:
            if 300 <= res.status < 400:
                return _error(502, "UNEXPECTED_REDIRECT")
            data = res.read(MAX_RESPONSE + 1)
            if len(data) > MAX_RESPONSE:
                return _error(502, "RESPONSE_TOO_LARGE")
            return res.status, data.decode("utf-8")
    except TimeoutError:
        return _error(504, "UPSTREAM_TIMEOUT")
    except (OSError, http.client.HTTPException, UnicodeError):
        return _error(502, "UPSTREAM_FAILED")
    finally:
        conn.close()


def _result(msg_id: int, status: int, body: str) -> bytes:
    payload = json.dumps({"status": status, "body": body}, ensure_ascii=False,
                         separators=(",", ":")).encode("utf-8")
    if len(payload) > MAX_WIRE_RESPONSE:
        return _result(msg_id, *_error(502, "RESPONSE_TOO_LARGE"))
    return (struct.pack("<iqII", tl.RPC_RESULT, msg_id, RESPONSE, len(payload))
            + payload + bytes(-len(payload) % 4))


class RailwayRPC:
    def __init__(self, http_port: int):
        if not 1 <= http_port <= 65535:
            raise ValueError("Invalid KUOTEX_HTTP_PORT")
        self.http_port = http_port

    async def __call__(self, session: ServerSession, msg_id: int, data: bytes) -> bytes | None:
        tag = int.from_bytes(data[:4], "little")
        if tag == tl.MSGS_ACK:
            return None
        if ((tag == tl.PING and len(data) == 12)
                or (tag == PING_DELAY_DISCONNECT and len(data) == 16)):
            return struct.pack("<iq", tl.PONG, msg_id) + data[4:12]
        try:
            request = _request(data)
        except PermissionError:
            return _result(msg_id, *_error(401, "UNAUTHORIZED"))
        except OverflowError:
            return _result(msg_id, *_error(413, "REQUEST_TOO_LARGE"))
        except (ValueError, RecursionError):
            return _result(msg_id, *_error(400, "BAD_REQUEST"))
        status, body = await asyncio.to_thread(_forward, self.http_port, *request)
        return _result(msg_id, status, body)

"""The real loopback bridge against a stub Node HTTP endpoint, with no Firebase calls."""
import asyncio
import hashlib
import hmac
import json
import os
import struct
import time

import pytest

from mtproto_transport import crypto, railway_bridge as bridge, railway_rpc as rpc, tl
from mtproto_transport.obfuscation import frame
from mtproto_transport.tests.test_gateway import GatewayClient


def request(method="GET", path="/healthz", token="", body=""):
    blob = json.dumps(dict(method=method, path=path, token=token, body=body),
                      ensure_ascii=False).encode()
    return struct.pack("<II", rpc.REQUEST, len(blob)) + blob + bytes(-len(blob) % 4)


def result(msg_id, packet):
    code, ref, response, size = struct.unpack_from("<iqII", packet)
    assert (code, ref, response) == (tl.RPC_RESULT, msg_id, rpc.RESPONSE)
    assert packet[20 + size:] == bytes(-size % 4)
    return json.loads(packet[20:20 + size])


def hello(secret, age=0):
    data = bytearray(os.urandom(517))
    data[:11] = bytes.fromhex("1603010200010001fc0303")
    data[11:44] = bytes(32) + b"\x20"
    data[11:43] = hmac.new(secret, data, hashlib.sha256).digest()
    stamp = struct.pack("<I", int(time.time()) - age)
    for i, value in enumerate(stamp):
        data[39 + i] ^= value
    return bytes(data)


def record(data):
    return struct.pack(">BBBH", 0x17, 3, 3, len(data)) + data


async def read_record(reader, kind):
    header = await reader.readexactly(5)
    assert header[:3] == bytes([kind, 3, 3])
    length = int.from_bytes(header[3:], "big")
    assert 1 <= length <= 16384
    return header + await reader.readexactly(length)


class KTClient(GatewayClient):
    async def connect(self, port):
        reader, self.writer = await asyncio.open_connection("127.0.0.1", port)
        secret = os.urandom(32)
        client = hello(secret)
        self.writer.write(secret + client)
        server = await read_record(reader, 0x16)
        assert server[5] == 2 and server[9:11] == b"\x03\x03"
        assert server[43:76] == client[43:76]
        ccs = await read_record(reader, 0x14)
        assert ccs == bytes.fromhex("140303000101")
        pad = await read_record(reader, 0x17)
        assert len(pad) == 69
        signed = client[11:43] + server[:11] + bytes(32) + server[43:] + ccs + pad
        assert server[11:43] == hmac.new(secret, signed, hashlib.sha256).digest()
        self.writer.write(ccs + record(self.header[:7]) + record(self.header[7:]))
        self.reader = bridge.RecordReader(reader)

    async def _send_raw(self, payload):
        wire = self.enc(frame(payload))
        self.writer.write(record(wire[:1]))
        for offset in range(1, len(wire), 1024):
            self.writer.write(record(wire[offset:offset + 1024]))
        await self.writer.drain()


@pytest.mark.asyncio
async def test_kt1_gateway_to_loopback_http_and_back():
    seen = []
    text = json.dumps({"text": "ответ" * 2500}, ensure_ascii=False)

    async def node(reader, writer):
        headers = await reader.readuntil(b"\r\n\r\n")
        length = next(int(line.split(b":")[1]) for line in headers.splitlines()
                      if line.lower().startswith(b"content-length:"))
        seen.append((headers, await reader.readexactly(length)))
        body = text.encode()
        writer.write(b"HTTP/1.1 200 OK\r\nContent-Length: " + str(len(body)).encode() + b"\r\n\r\n" + body)
        await writer.drain()
        writer.close()
        await writer.wait_closed()

    http = await asyncio.start_server(node, "127.0.0.1", 0)
    gateway = bridge.RailwayBridge(http.sockets[0].getsockname()[1])
    info = await gateway.start()
    assert set(info) == {"port", "e", "n"}
    assert int(info["n"], 16) == gateway.rsa.n and len(info["n"]) == 512
    assert info["e"] == 65537
    assert gateway.server.sockets[0].getsockname()[0] == "127.0.0.1"
    client = KTClient(gateway.rsa)
    try:
        async with asyncio.timeout(15):
            await client.connect(info["port"])
            await client.handshake()
            payload = json.dumps({"text": "Привет" * 1800}, ensure_ascii=False)
            msg_id = client._next_msg_id()
            reply = await client.send_encrypted(
                request("POST", "/ai/rewrite", "mock.firebase.token", payload), msg_id)
            assert result(msg_id, client.decrypt_reply(reply)) == {"status": 200, "body": text}
            assert len(seen) == 1
            headers, body = seen[0]
            assert headers.startswith(b"POST /ai/rewrite HTTP/1.1\r\n")
            assert b"\r\nAuthorization: Bearer mock.firebase.token\r\n" in headers
            assert body == payload.encode()
            ack = client.decrypt_reply(await client._recv_raw())
            assert crypto.parse_ack(ack) == [msg_id]

            # An ACK sent before a ping must not produce a spurious third response.
            ack_msg = crypto.build_ack([msg_id])
            plain = struct.pack("<qqqii", client.server_salt, client.session_id,
                                client._next_msg_id(), 2, len(ack_msg)) + ack_msg
            await client._send_raw(crypto.encrypt(client.auth_key, plain, from_client=True))
            ping_id = client._next_msg_id()
            pong = await client.send_encrypted(struct.pack("<iq", tl.PING, 123), ping_id)
            assert client.decrypt_reply(pong) == struct.pack("<iqq", tl.PONG, ping_id, 123)
            assert len(seen) == 1
    finally:
        await client.close()
        await gateway.stop()
        http.close()
        await http.wait_closed()


@pytest.mark.parametrize("path", [
    "/v1/photos/albums/a_B-1/avatars?limit=1",
    "/v1/photos/albums/a/publications?limit=30",
    "/v1/photos/albums/a/avatars",
    "/v1/photos/chat/T_32", "/v1/photos/privacy/status",
    "/v1/photos/stories/feed", "/v1/photos/stories/archive",
    "/v1/photos/stories/pinned?owner=ok&type=profile",
    "/v1/photos/stories/pinned?type=channel&owner=ok",
])
def test_get_metadata(path):
    assert rpc._request(request("GET", path, "id")) == ("GET", path, "id", b"")


@pytest.mark.parametrize("path", [
    "/v1/photos/chat/abc/editors", "/v1/photos/messages", "/v1/photos/privacy",
    "/v1/photos/stories", "/ai/translate", "/ai/rewrite",
])
def test_write_metadata(path):
    method = "POST" if path.startswith("/ai/") else "PUT"
    assert rpc._request(request(method, path, "id", "{}")) == (method, path, "id", b"{}")


@pytest.mark.parametrize("method,path,token,body,status", [
    ("GET", "/v1/photos/stories/feed", "", "", 401),
    ("GET", "/v1/photos/chat/id", "id\r\nHost: test", "", 401),
    ("GET", "/v1/photos/chat/../privacy/status", "id", "", 400),
    ("GET", "/v1/photos/chat/a%2fb", "id", "", 400),
    ("GET", "/v1/photos/" + "0" * 64, "id", "", 400),
    ("POST", "/v1/photos/media", "id", "{}", 400),
    ("POST", "/vip", "id", "{}", 400),
    ("GET", "http://127.0.0.1/healthz", "id", "", 400),
    ("GET", "//example.org/healthz", "id", "", 400),
    ("GET", "/v1/photos/stories/pinned?type=test&owner=a", "id", "", 400),
    ("GET", "/v1/photos/albums/a/avatars?limit=1&limit=2", "id", "", 400),
    ("PUT", "/v1/photos/messages", "id", "x" * (96 * 1024 + 1), 413),
    ("POST", "/ai/rewrite", "id", "[0]", 400),
])
@pytest.mark.asyncio
async def test_unsupported_requests_do_not_reach_http(monkeypatch, method, path, token, body, status):
    monkeypatch.setattr(rpc, "_forward", lambda *args: pytest.fail("unexpected HTTP request"))
    reply = await rpc.RailwayRPC(8080)(None, 123, request(method, path, token, body))
    assert result(123, reply)["status"] == status


@pytest.mark.asyncio
async def test_health_redirect_is_not_followed():
    seen = []

    async def node(reader, writer):
        seen.append(await reader.readuntil(b"\r\n\r\n"))
        writer.write(b"HTTP/1.1 307 Temporary Redirect\r\nLocation: /other\r\nContent-Length: 0\r\n\r\n")
        await writer.drain()
        writer.close()
        await writer.wait_closed()

    async with await asyncio.start_server(node, "127.0.0.1", 0) as http:
        handler = rpc.RailwayRPC(http.sockets[0].getsockname()[1])
        assert result(1, await handler(None, 1, request()))["status"] == 502
        assert len(seen) == 1 and b"Authorization" not in seen[0]
        assert seen[0].startswith(b"GET /healthz HTTP/1.1")
        assert await handler(None, 2, struct.pack("<I", tl.MSGS_ACK)) is None
        ping = struct.pack("<Iqi", rpc.PING_DELAY_DISCONNECT, 42, 75)
        assert await handler(None, 3, ping) == struct.pack("<iqq", tl.PONG, 3, 42)


@pytest.mark.asyncio
async def test_reject_invalid_record_size_or_type():
    for header in ("1703030000", "1703034001", "1603030001"):
        reader = asyncio.StreamReader()
        reader.feed_data(bytes.fromhex(header))
        with pytest.raises(ValueError):
            await bridge.RecordReader(reader).readexactly(1)


def test_strict_kt1_and_rpc_lengths():
    secret = os.urandom(32)
    for bad in (hello(secret, 123), hello(secret, -123), hello(os.urandom(32)), b""):
        with pytest.raises(ValueError):
            bridge._server_hello(secret, bad)
    packet = request()
    for data in (packet[:-1], packet + bytes(4), packet[:4] + b"\xff" * 4 + packet[8:]):
        with pytest.raises(ValueError):
            rpc._request(data)


def test_expiry_and_capacity_evict_cached_sessions(monkeypatch):
    monkeypatch.setattr(bridge, "MAX_KEYS", 1)
    registry = bridge.BridgeRegistry()
    first = registry.register(os.urandom(256))
    registry.session_for(first, 1)
    second = registry.register(os.urandom(256))
    assert registry.cached_sessions() == 0
    registry.session_for(second, 2)
    registry.created[second] -= bridge.KEY_TTL + 1
    assert registry.purge_expired() == 1
    assert registry.cached_sessions() == 0
    registry.close()

"""Local KT1 → obfuscated2 → MTProto gateway for the KuoteX Node service.

KT1 is a private record format, not TLS. The external connection must be
protected by the authenticated HTTPS/WSS edge. Never expose this listener:
the first 32 bytes are injected by the trusted Node process, not the client.
"""
from __future__ import annotations

import asyncio
import hmac
import json
import os
import time
from collections import OrderedDict

from cryptography.hazmat.primitives.asymmetric import rsa

from .gateway import MTProtoGateway
from .handshake import RsaPrivateKey
from .keystore import InMemoryKeyStore
from .obfuscation import HEADER_SIZE, accept_header, frame
from .railway_rpc import MAX_REQUEST, RailwayRPC
from .server import Connection
from .session_registry import SessionRegistry

CLIENT_PREFIX = bytes.fromhex("1603010200010001fc0303")
CCS = bytes.fromhex("140303000101")
APPLICATION = bytes.fromhex("170303")
MAX_RECORD = 16_384
MAX_CONNECTIONS = 64
MAX_FRAME = MAX_REQUEST + 2048  # envelope, message headers and MTProto padding
KEY_TTL = 3600
MAX_KEYS = 1024


class BridgeRegistry(SessionRegistry):
    """Keep the key store and the active-session cache bounded together."""

    def __init__(self):
        super().__init__(InMemoryKeyStore(), max_cached_sessions=256, max_key_age=KEY_TTL)
        self.created: OrderedDict[int, float] = OrderedDict()

    def register(self, auth_key: bytes, server_salt: int = 0,
                 user_id: int | None = None) -> int:
        self.purge_expired()
        while len(self.created) >= MAX_KEYS:
            self.forget(next(iter(self.created)))
        key_id = super().register(auth_key, server_salt, user_id)
        self.created[key_id] = time.monotonic()
        self.created.move_to_end(key_id)
        return key_id

    def forget(self, auth_key_id: int) -> None:
        self.created.pop(auth_key_id, None)
        super().forget(auth_key_id)

    def purge_expired(self) -> int:
        cutoff = time.monotonic() - KEY_TTL
        before = len(self.created)
        while self.created:
            key_id = next(iter(self.created))
            if self.created[key_id] > cutoff:
                break
            self.forget(key_id)
        return before - len(self.created)


def _server_hello(secret: bytes, hello: bytes) -> bytes:
    if len(hello) != 517 or not hello.startswith(CLIENT_PREFIX) or hello[43] != 32:
        raise ValueError("bad KT1 hello")
    random = hello[11:43]
    expected = hmac.digest(secret, hello[:11] + bytes(32) + hello[43:], "sha256")
    stamp = int.from_bytes(random[-4:], "little") ^ int.from_bytes(expected[-4:], "little")
    if not hmac.compare_digest(random[:28], expected[:28]) or abs(int(time.time()) - stamp) > 120:
        raise ValueError("invalid KT1 hello")
    # TLS 1.3-shaped ServerHello with supported_versions and key_share.
    extensions = bytes.fromhex("002b0002030400330024001d0020") + os.urandom(32)
    body = (b"\x03\x03" + bytes(32) + hello[43:76] + b"\x13\x01\x00"
            + len(extensions).to_bytes(2, "big") + extensions)
    handshake = b"\x02" + len(body).to_bytes(3, "big") + body
    data = (b"\x16\x03\x03" + len(handshake).to_bytes(2, "big") + handshake
            + CCS + APPLICATION + b"\x00\x40" + os.urandom(64))
    return data[:11] + hmac.digest(secret, random + data, "sha256") + data[43:]


class RecordReader:
    """Unpack KT1 application records independently of TCP and frame boundaries."""

    def __init__(self, reader: asyncio.StreamReader):
        self.reader = reader
        self.pending = bytearray()

    async def readexactly(self, size: int) -> bytes:
        while len(self.pending) < size:
            header = await self.reader.readexactly(5)
            count = int.from_bytes(header[3:], "big")
            if header[:3] != APPLICATION or not 1 <= count <= MAX_RECORD:
                raise ValueError("invalid KT1 record")
            self.pending.extend(await self.reader.readexactly(count))
        data = bytes(self.pending[:size])
        del self.pending[:size]
        return data


class BridgeConnection(Connection):
    @classmethod
    async def open(cls, reader: asyncio.StreamReader,
                   writer: asyncio.StreamWriter) -> BridgeConnection:
        secret = await reader.readexactly(32)
        writer.write(_server_hello(secret, await reader.readexactly(517)))
        await writer.drain()
        if await reader.readexactly(len(CCS)) != CCS:
            raise ValueError("missing KT1 change cipher spec")
        records = RecordReader(reader)
        stream = accept_header(await records.readexactly(HEADER_SIZE))
        if stream.dc_id != 2:
            raise ValueError("wrong DC")
        return cls(records, writer, stream, "loopback", queue_size=1)

    async def receive(self) -> bytes:
        words = self.stream.decrypt(await self.reader.readexactly(1))[0]
        if words == 0x7F:
            words = int.from_bytes(self.stream.decrypt(await self.reader.readexactly(3)), "little")
        elif words > 0x7F:
            raise ValueError("unsupported abridged header")
        if not 0 < words * 4 <= MAX_FRAME:
            raise ValueError("bad frame size")
        return self.stream.decrypt(await self.reader.readexactly(words * 4))

    async def send(self, payload: bytes) -> None:
        # A single coroutine serves this connection, so direct writes provide
        # backpressure without retaining a queue of large metadata responses.
        data = self.stream.encrypt(frame(payload))
        async with asyncio.timeout(15):
            for start in range(0, len(data), MAX_RECORD):
                part = data[start:start + MAX_RECORD]
                self.writer.write(APPLICATION + len(part).to_bytes(2, "big") + part)
                await self.writer.drain()


class RailwayBridge:
    def __init__(self, http_port: int):
        handler = RailwayRPC(http_port)
        numbers = rsa.generate_private_key(public_exponent=65537, key_size=2048).private_numbers()
        self.rsa = RsaPrivateKey(n=numbers.public_numbers.n, e=numbers.public_numbers.e, d=numbers.d)
        self.registry = BridgeRegistry()
        self.gateway = MTProtoGateway(self.registry, [self.rsa], handler, purge_interval_seconds=60)
        self.clients: set[asyncio.StreamWriter] = set()
        self.busy = asyncio.Semaphore(8)

    async def start(self) -> dict:
        self.server = await asyncio.start_server(self._accept, "127.0.0.1", 0,
                                                 backlog=MAX_CONNECTIONS, limit=64 * 1024)
        self.gateway.start_maintenance()
        return {"port": self.server.sockets[0].getsockname()[1],
                "n": format(self.rsa.n, "x"), "e": self.rsa.e}

    async def stop(self) -> None:
        self.server.close()
        for writer in tuple(self.clients):
            writer.close()
        await self.server.wait_closed()
        await self.gateway.stop()
        self.registry.close()

    async def _accept(self, reader: asyncio.StreamReader, writer: asyncio.StreamWriter) -> None:
        if len(self.clients) >= MAX_CONNECTIONS:
            writer.close()
            return
        self.clients.add(writer)
        try:
            async with asyncio.timeout(10):
                conn = await BridgeConnection.open(reader, writer)
            plain_steps = 0
            while not conn.closed:
                async with asyncio.timeout(75):
                    packet = await conn.receive()
                if packet[:8] == bytes(8):
                    plain_steps += 1
                    if plain_steps > 3 or len(packet) > 4096:
                        break
                async with asyncio.timeout(65), self.busy:
                    await self.gateway.on_message(conn, packet)
                del packet
        except (EOFError, OSError, ValueError, OverflowError):
            # Drop incomplete/invalid peer data without logging frames or secrets.
            pass
        finally:
            self.clients.discard(writer)
            writer.close()
            try:
                async with asyncio.timeout(2):
                    await writer.wait_closed()
            except OSError:
                writer.transport.abort()


async def main() -> None:
    bridge = RailwayBridge(int(os.environ["KUOTEX_HTTP_PORT"]))
    print(json.dumps(await bridge.start(), separators=(",", ":")), flush=True)
    try:
        await bridge.server.serve_forever()
    finally:
        await bridge.stop()


if __name__ == "__main__":
    asyncio.run(main())

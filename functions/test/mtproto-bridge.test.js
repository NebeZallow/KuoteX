"use strict";

const assert = require("node:assert/strict");
const { once } = require("node:events");
const http = require("node:http");
const net = require("node:net");
const test = require("node:test");
const WebSocket = require("ws");
const { attachBridge } = require("../mtproto-bridge");
const { createApp } = require("../railway");

async function serve(server) {
  server.listen(0, "127.0.0.1");
  await once(server, "listening");
  return server.address().port;
}

test("bridge checks readiness, confines upgrade to native clients and forwards binary data", {timeout: 10000}, async t => {
  let bridge;
  const api = http.createServer(createApp({bridgeReady: () => bridge.ready}));
  const port = await serve(api);
  let ready, stopped = false;
  const local = net.createServer(peer => peer.pipe(peer));
  const workerPort = await serve(local);
  bridge = attachBridge(api, { launch: (apiPort, onReady) => {
    assert.equal(apiPort, port);
    ready = onReady;
    return { kill() { stopped = true; } };
  } });
  const root = "ws://127.0.0.1:" + port;
  const route = root + "/v1/mtproto";
  const health = "http://127.0.0.1:" + port + "/healthz";
  t.after(() => {
    if (!stopped) bridge.stop();
    api.close();
    local.close();
  });
  assert.equal((await fetch(health)).status, 503);
  await assert.rejects(once(new WebSocket(route), "open"), /503/);
  ready({port: workerPort, n: "f".repeat(512), e: 65537});
  assert.equal((await fetch(health)).status, 200);
  await assert.rejects(once(new WebSocket(route + "?extra"), "open"), /404/);
  await assert.rejects(once(new WebSocket(route, {origin: "https://example.org"}), "open"), /404/);
  const secrets = new Set();
  for (let i = 0; i < 2; i++) {
    const client = new WebSocket(route);
    const messages = [];
    client.on("message", (buf, binary) => messages.push({buf, binary}));
    while (!messages.length) await once(client, "message");
    const hello = JSON.parse(messages.shift().buf);
    assert.equal(hello.v, 1);
    assert.equal(hello.e, 65537);
    assert.equal(hello.n, "f".repeat(512));
    assert.match(hello.secret, /^[0-9a-f]{64}$/);
    secrets.add(hello.secret);
    const bytes = Buffer.from([0, 255, 0, 60, 21]);
    client.send(bytes);
    while (messages.reduce((n, m) => n + m.buf.length, 0) < 32 + bytes.length) await once(client, "message");
    assert.ok(messages.every(m => m.binary));
    assert.deepEqual(Buffer.concat(messages.map(m => m.buf)),
      Buffer.concat([Buffer.from(hello.secret, "hex"), bytes]));
    client.close();
    await once(client, "close");
  }
  assert.equal(secrets.size, 2);
  bridge.stop();
  assert.ok(stopped);
});

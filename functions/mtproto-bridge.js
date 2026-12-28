"use strict";

const { spawn } = require("node:child_process");
const { randomBytes } = require("node:crypto");
const net = require("node:net");
const path = require("node:path");
const { createInterface } = require("node:readline");
const { WebSocketServer, createWebSocketStream } = require("ws");

// The MTProto worker owns only ephemeral transport keys. It does not inherit
// Firebase, payment, bucket or Gemini credentials from the API.
function startWorker(port, onReady, onExit) {
  const env = { KUOTEX_HTTP_PORT: String(port), PYTHONDONTWRITEBYTECODE: "1" };
  for (const key of ["PATH", "SystemRoot", "WINDIR", "TEMP", "TMP", "LANG"]) {
    if (process.env[key]) env[key] = process.env[key];
  }
  const child = spawn(process.env.KUOTEX_PYTHON || (process.platform === "win32" ? "python" : "python3"),
    ["-u", "-m", "mtproto_transport.railway_bridge"], {
      cwd: path.resolve(__dirname, "../server"), env, windowsHide: true,
      stdio: ["ignore", "pipe", "inherit"]
    });
  const startup = setTimeout(() => child.kill(), 15000);
  const lines = createInterface({ input: child.stdout });
  lines.once("line", line => {
    try {
      const { port, n, e } = JSON.parse(line);
      if (!Number.isInteger(port) || port < 1 || port > 65535 ||
          typeof n !== "string" || !/^[89a-f][a-f0-9]{511}$/i.test(n) || e !== 65537) {
        throw new Error("Invalid worker handshake");
      }
      clearTimeout(startup);
      onReady({ port, n, e });
    } catch {
      child.kill();
    }
  });
  child.once("error", () => console.error("Cannot launch MTProto worker"));
  child.once("close", () => {
    clearTimeout(startup);
    onExit();
  });
  return child;
}

function reject(socket, status) {
  socket.end("HTTP/1.1 " + status + "\r\nConnection: close\r\nContent-Length: 0\r\n\r\n");
}

// Railway terminates real TLS. Only this server can reach the local binary
// listener. All API calls inside MTProto still pass through Express and Firebase.
function attachBridge(server, { launch = startWorker } = {}) {
  const ws = new WebSocketServer({ noServer: true, perMessageDeflate: false, maxPayload: 256 * 1024 });
  let worker, address, restart;
  let stopped = false;
  let attempts = 0;
  const clients = new Set();
  const rates = new Map();

  function start() {
    worker = launch(server.address().port, config => {
      address = config;
      attempts = 0;
      console.log("KuoteX MTProto bridge ready");
    }, () => {
      address = null;
      for (const client of clients) client.terminate();
      if (!stopped) {
        console.error("MTProto worker exited, restarting");
        restart = setTimeout(start, Math.min(30000, 1000 * 2 ** Math.min(5, attempts++)));
      }
    });
  }

  function upgrade(req, socket, head) {
    if (req.url !== "/v1/mtproto" || req.headers.origin) return reject(socket, "404 Not Found");
    const current = address;
    if (!current || stopped) return reject(socket, "503 Service Unavailable");
    const now = Date.now();
    const ip = String(req.headers["x-real-ip"] || req.socket.remoteAddress).slice(0, 64);
    if (clients.size >= 64) return reject(socket, "503 Service Unavailable");
    let rate = rates.get(ip);
    if (!rate || now >= rate.until) {
      if (rates.size >= 4096) {
        for (const [key, value] of rates) if (now >= value.until) rates.delete(key);
        if (rates.size >= 4096) return reject(socket, "429 Too Many Requests");
      }
      rate = { count: 0, until: now + 10000 };
      rates.set(ip, rate);
    }
    if (++rate.count > 90) return reject(socket, "429 Too Many Requests");
    ws.handleUpgrade(req, socket, head, client => {
      clients.add(client);
      const peer = net.createConnection({ host: "127.0.0.1", port: current.port });
      const stream = createWebSocketStream(client, { highWaterMark: 65536 });
      const deadline = setTimeout(() => client.terminate(), 75000);
      function close() {
        clearTimeout(deadline);
        clients.delete(client);
        peer.destroy();
        client.terminate();
      }
      client.once("close", close);
      client.once("error", close);
      client.on("message", (_, binary) => { if (!binary) close(); });
      stream.once("error", close);
      peer.once("error", close);
      peer.once("connect", () => {
        if (client.readyState !== client.OPEN) return close();
        const secret = randomBytes(32);
        peer.write(secret);
        client.send(JSON.stringify({ v: 1, n: current.n, e: current.e, secret: secret.toString("hex") }));
        stream.pipe(peer).pipe(stream);
      });
    });
  }

  server.on("upgrade", upgrade);
  if (server.listening) start();
  else server.once("listening", start);
  return {
    get ready() { return !!address && !stopped; },
    stop() {
      stopped = true;
      server.off("listening", start);
      server.off("upgrade", upgrade);
      clearTimeout(restart);
      for (const client of clients) client.terminate();
      ws.close();
      worker?.kill();
    }
  };
}

module.exports = { attachBridge };

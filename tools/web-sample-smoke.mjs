#!/usr/bin/env node
// Served-web smoke test for the SweetEditor sample.
//
// Why this exists: CI used to only *compile* the JS/Wasm entry points.
// A browser distribution can compile and still fail to serve (missing
// sweeteditor_c_abi.js/.wasm next to the bundle, wrong host page, core
// preload error state). This script loads the actually-served page in
// headless Chrome over the DevTools protocol, fails on console errors,
// uncaught exceptions and HTTP >= 400 responses, waits for the Compose
// canvas, screenshots it, and asserts the screenshot is a real editor
// frame (many colors, text-like contrast) rather than a blank page or
// the loading/error placeholder. It then clicks into the editor, types,
// and asserts the frame changed, proving the compiled core session is
// editable in the browser, not just painted.
//
// No npm dependencies: Node >= 22 (global fetch + WebSocket) and a
// Chrome/Chromium binary (CHROME_BIN or google-chrome/chromium on PATH).
//
// Usage: node tools/web-sample-smoke.mjs <url> <screenshot.png> [label]

import { spawn, spawnSync } from "node:child_process";
import { mkdtempSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { inflateSync } from "node:zlib";

const [url, screenshotPath, label = "web"] = process.argv.slice(2);
if (!url || !screenshotPath) {
  console.error("usage: web-sample-smoke.mjs <url> <screenshot.png> [label]");
  process.exit(2);
}

function chromeBinary() {
  if (process.env.CHROME_BIN) return process.env.CHROME_BIN;
  for (const name of ["google-chrome", "google-chrome-stable", "chromium", "chromium-browser"]) {
    const found = spawnSync("which", [name], { encoding: "utf8" });
    if (found.status === 0 && found.stdout.trim()) return found.stdout.trim();
  }
  throw new Error("no Chrome/Chromium binary found (set CHROME_BIN)");
}

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

// --- Minimal PNG decoder (8-bit RGB/RGBA, the shape Chrome screenshots
// take) so the frame assertions need no image library. ---
function decodePng(buffer) {
  if (buffer.readUInt32BE(0) !== 0x89504e47) throw new Error("screenshot is not a PNG");
  let offset = 8;
  let width = 0, height = 0, bitDepth = 0, colorType = 0;
  const idat = [];
  while (offset < buffer.length) {
    const length = buffer.readUInt32BE(offset);
    const type = buffer.toString("ascii", offset + 4, offset + 8);
    const data = buffer.subarray(offset + 8, offset + 8 + length);
    if (type === "IHDR") {
      width = data.readUInt32BE(0);
      height = data.readUInt32BE(4);
      bitDepth = data[8];
      colorType = data[9];
    } else if (type === "IDAT") {
      idat.push(data);
    } else if (type === "IEND") {
      break;
    }
    offset += 12 + length;
  }
  if (bitDepth !== 8 || (colorType !== 2 && colorType !== 6)) {
    throw new Error(`unsupported PNG shape depth=${bitDepth} colorType=${colorType}`);
  }
  const channels = colorType === 6 ? 4 : 3;
  const raw = inflateSync(Buffer.concat(idat));
  const stride = width * channels;
  const pixels = Buffer.alloc(height * stride);
  for (let y = 0; y < height; y++) {
    const filter = raw[y * (stride + 1)];
    const rowIn = raw.subarray(y * (stride + 1) + 1, (y + 1) * (stride + 1));
    const rowOut = pixels.subarray(y * stride, (y + 1) * stride);
    const rowUp = y > 0 ? pixels.subarray((y - 1) * stride, y * stride) : null;
    for (let x = 0; x < stride; x++) {
      const left = x >= channels ? rowOut[x - channels] : 0;
      const up = rowUp ? rowUp[x] : 0;
      const upLeft = rowUp && x >= channels ? rowUp[x - channels] : 0;
      let value = rowIn[x];
      if (filter === 1) value += left;
      else if (filter === 2) value += up;
      else if (filter === 3) value += (left + up) >> 1;
      else if (filter === 4) {
        const p = left + up - upLeft;
        const pa = Math.abs(p - left), pb = Math.abs(p - up), pc = Math.abs(p - upLeft);
        value += pa <= pb && pa <= pc ? left : pb <= pc ? up : upLeft;
      } else if (filter !== 0) throw new Error(`unsupported PNG filter ${filter}`);
      rowOut[x] = value & 0xff;
    }
  }
  return { width, height, channels, pixels };
}

function frameStats(png) {
  const colors = new Set();
  let dark = 0, light = 0, sampled = 0;
  const { width, height, channels, pixels } = png;
  for (let y = 0; y < height; y += 2) {
    for (let x = 0; x < width; x += 2) {
      const i = (y * width + x) * channels;
      const r = pixels[i], g = pixels[i + 1], b = pixels[i + 2];
      colors.add((r << 16) | (g << 8) | b);
      const luminance = 0.2126 * r + 0.7152 * g + 0.0722 * b;
      if (luminance < 60) dark++;
      if (luminance > 180) light++;
      sampled++;
    }
  }
  return { distinctColors: colors.size, darkFraction: dark / sampled, lightFraction: light / sampled };
}

function changedFraction(a, b) {
  if (a.width !== b.width || a.height !== b.height || a.channels !== b.channels) return 1;
  let changed = 0, sampled = 0;
  for (let i = 0; i < a.pixels.length; i += a.channels * 2) {
    if (Math.abs(a.pixels[i] - b.pixels[i]) > 12 ||
        Math.abs(a.pixels[i + 1] - b.pixels[i + 1]) > 12 ||
        Math.abs(a.pixels[i + 2] - b.pixels[i + 2]) > 12) changed++;
    sampled++;
  }
  return changed / sampled;
}

// --- CDP plumbing ---
const port = 19000 + Math.floor(Math.random() * 2000);
const userDataDir = mkdtempSync(join(tmpdir(), "sweeteditor-chrome-"));
const chrome = spawn(chromeBinary(), [
  "--headless=new",
  // Compose/Skiko needs WebGL; --disable-gpu leaves getContext()
  // returning null and the app dies reading getParameter. SwiftShader
  // gives a software GL context in headless CI.
  "--use-gl=angle",
  "--use-angle=swiftshader",
  "--enable-unsafe-swiftshader",
  "--no-sandbox",
  "--disable-dev-shm-usage",
  `--remote-debugging-port=${port}`,
  `--user-data-dir=${userDataDir}`,
  "--window-size=1280,800",
  "about:blank",
], { stdio: ["ignore", "ignore", "pipe"] });
let chromeStderr = "";
chrome.stderr.on("data", (chunk) => { chromeStderr += chunk; });

const failures = [];
try {
  let pageWsUrl = null;
  for (let attempt = 0; attempt < 100 && !pageWsUrl; attempt++) {
    try {
      const targets = await (await fetch(`http://127.0.0.1:${port}/json/list`)).json();
      pageWsUrl = targets.find((t) => t.type === "page")?.webSocketDebuggerUrl ?? null;
    } catch { /* chrome not up yet */ }
    if (!pageWsUrl) await sleep(200);
  }
  if (!pageWsUrl) throw new Error(`Chrome DevTools endpoint never came up:\n${chromeStderr}`);

  const ws = new WebSocket(pageWsUrl);
  await new Promise((resolve, reject) => {
    ws.addEventListener("open", resolve, { once: true });
    ws.addEventListener("error", reject, { once: true });
  });
  let nextId = 1;
  const pending = new Map();
  const consoleErrors = [];
  const httpErrors = [];
  ws.addEventListener("message", (event) => {
    const message = JSON.parse(event.data);
    if (message.id && pending.has(message.id)) {
      const { resolve, reject } = pending.get(message.id);
      pending.delete(message.id);
      if (message.error) reject(new Error(JSON.stringify(message.error)));
      else resolve(message.result);
      return;
    }
    if (message.method === "Runtime.consoleAPICalled" && message.params.type === "error") {
      const text = message.params.args.map((a) => a.value ?? a.description ?? "").join(" ");
      // The native core logs [PERF] timings to stderr, which Emscripten
      // forwards to console.error; those are timings, not errors.
      if (!text.startsWith("[PERF]")) consoleErrors.push(text);
    }
    if (message.method === "Runtime.exceptionThrown") {
      consoleErrors.push(message.params.exceptionDetails?.exception?.description ?? "uncaught exception");
    }
    if (message.method === "Log.entryAdded" && message.params.entry.level === "error" &&
        !(message.params.entry.url ?? "").endsWith("/favicon.ico")) {
      consoleErrors.push(message.params.entry.text);
    }
    if (message.method === "Network.responseReceived" && message.params.response.status >= 400 &&
        !message.params.response.url.endsWith("/favicon.ico")) {
      httpErrors.push(`${message.params.response.status} ${message.params.response.url}`);
    }
    if (message.method === "Network.loadingFailed") {
      httpErrors.push(`loadingFailed ${message.params.errorText} ${message.params.type ?? ""}`);
    }
  });
  const cdp = (method, params = {}) => new Promise((resolve, reject) => {
    const id = nextId++;
    pending.set(id, { resolve, reject });
    ws.send(JSON.stringify({ id, method, params }));
  });
  const evaluate = async (expression) => {
    const result = await cdp("Runtime.evaluate", { expression, returnByValue: true });
    if (result.exceptionDetails) {
      throw new Error(`evaluate failed: ${result.exceptionDetails.exception?.description ?? expression}`);
    }
    return result.result.value;
  };
  const screenshot = async () => {
    const shot = await cdp("Page.captureScreenshot", { format: "png" });
    return Buffer.from(shot.data, "base64");
  };

  await cdp("Page.enable");
  await cdp("Runtime.enable");
  await cdp("Log.enable");
  await cdp("Network.enable");
  await cdp("Emulation.setDeviceMetricsOverride", {
    width: 1280, height: 800, deviceScaleFactor: 1, mobile: false,
  });
  await cdp("Page.navigate", { url });

  // Wait for the Compose canvas to exist and fill the viewport.
  let canvas = null;
  for (let attempt = 0; attempt < 150; attempt++) {
    canvas = await evaluate(`(() => {
      const canvases = [];
      const walk = (root) => {
        for (const el of root.querySelectorAll('*')) {
          if (el.tagName === 'CANVAS') canvases.push(el);
          if (el.shadowRoot) walk(el.shadowRoot);
        }
      };
      walk(document);
      const biggest = canvases.sort((a, b) =>
        b.clientWidth * b.clientHeight - a.clientWidth * a.clientHeight)[0];
      return biggest ? { count: canvases.length, width: biggest.clientWidth, height: biggest.clientHeight } : null;
    })()`);
    if (canvas && canvas.width >= 1000 && canvas.height >= 600) break;
    await sleep(400);
  }
  if (!canvas || canvas.width < 1000) {
    failures.push(`Compose canvas never filled the viewport: ${JSON.stringify(canvas)}`);
  }

  // The core preloads async (Emscripten module + wasm); poll the frame
  // until it looks like the dark editor (many colors, mostly dark with
  // light text) instead of the loading placeholder, up to ~60 s.
  let frame = null, stats = null;
  for (let attempt = 0; attempt < 60; attempt++) {
    await sleep(1000);
    frame = decodePng(await screenshot());
    stats = frameStats(frame);
    if (stats.distinctColors > 40 && stats.darkFraction > 0.4 && stats.lightFraction > 0.002) break;
  }
  console.log(`${label}: canvas=${JSON.stringify(canvas)} frame=${JSON.stringify(stats)}`);
  if (!stats || stats.distinctColors <= 40) {
    failures.push(`frame has only ${stats?.distinctColors} distinct colors (blank/placeholder?)`);
  }
  if (!stats || stats.darkFraction <= 0.4) {
    failures.push(`frame is not the dark editor (darkFraction=${stats?.darkFraction})`);
  }
  if (!stats || stats.lightFraction <= 0.002) {
    failures.push(`frame has no light text pixels (lightFraction=${stats?.lightFraction})`);
  }
  if (frame) writeFileSync(screenshotPath, await screenshot());

  // Editable proof: click into the code area and type; the compiled
  // core session must accept the edit and repaint.
  if (failures.length === 0 && frame) {
    const before = frame;
    await cdp("Input.dispatchMouseEvent", { type: "mousePressed", x: 320, y: 300, button: "left", clickCount: 1 });
    await cdp("Input.dispatchMouseEvent", { type: "mouseReleased", x: 320, y: 300, button: "left", clickCount: 1 });
    await sleep(500);
    // Real key events (not insertText): Compose web routes hardware
    // keyboard through key handlers, and the editor's IME session must
    // turn them into a core edit exactly once.
    for (const ch of "// web smoke edit") {
      await cdp("Input.dispatchKeyEvent", { type: "keyDown", key: ch, text: ch });
      await cdp("Input.dispatchKeyEvent", { type: "keyUp", key: ch });
    }
    await cdp("Input.dispatchKeyEvent", { type: "keyDown", key: "Enter", code: "Enter" });
    await cdp("Input.dispatchKeyEvent", { type: "keyUp", key: "Enter", code: "Enter" });
    await sleep(1500);
    const after = decodePng(await screenshot());
    const changed = changedFraction(before, after);
    console.log(`${label}: edit changedFraction=${changed.toFixed(5)}`);
    if (changed < 0.0005) {
      failures.push(`typing did not change the frame (changedFraction=${changed}); editor not editable in browser`);
    } else {
      writeFileSync(screenshotPath, await screenshot());
    }
  }

  if (consoleErrors.length > 0) failures.push(`console errors:\n${consoleErrors.join("\n")}`);
  if (httpErrors.length > 0) failures.push(`HTTP/network errors:\n${httpErrors.join("\n")}`);
  ws.close();
} finally {
  chrome.kill("SIGKILL");
}

if (failures.length > 0) {
  console.error(`${label}: WEB SMOKE FAILED\n- ${failures.join("\n- ")}`);
  process.exit(1);
}
console.log(`${label}: WEB SMOKE OK ${url} -> ${screenshotPath}`);

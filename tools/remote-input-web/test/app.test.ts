import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { runInNewContext } from "node:vm";

const script = readFileSync(new URL("../../../app/src/main/assets/remote_input/app.js", import.meta.url), "utf8");

function setup() {
  const elements = new Map<string, any>();
  const listeners = new Map<string, () => void>();
  const timers = new Map<number, { fn: () => void; delay: number }>();
  const calls: { path: string; init: RequestInit }[] = [];
  let nextTimer = 0;
  let currentName = "iPhone";
  let response: (signal?: AbortSignal | null) => Promise<any> = async () => ({ status: 200, ok: true, json: async () => ({ ready: true, controlReady: true }) });
  const document = {
    hidden: false,
    querySelector(selector: string) {
      if (!elements.has(selector)) elements.set(selector, { value: "", dataset: {}, handlers: {}, addEventListener(name: string, fn: any) { this.handlers[name] = fn; }, focus() {} });
      return elements.get(selector);
    },
    addEventListener(name: string, fn: () => void) { listeners.set(name, fn); },
  };
  let reloads = 0;
  let confirm = true;
  const window = {
    location: { reload() { reloads++; } },
    confirm() { return confirm; },
    setTimeout(fn: () => void, delay: number) { timers.set(++nextTimer, { fn, delay }); return nextTimer; },
    clearTimeout(id: number) { timers.delete(id); },
    addEventListener(name: string, fn: () => void) { listeners.set(name, fn); },
  };
  runInNewContext(script, {
    document, window, AbortController, URLSearchParams,
    fetch(path: string, init: RequestInit) { calls.push({ path, init }); if (path === "/api/pairing/device") return Promise.resolve({ status: 200, ok: true, json: async () => ({ name: currentName }) }); return response(init.signal); },
  });
  return {
    document, elements, calls, timers,
    deviceName(name: string) { currentName = name; },
    click(id: string) { elements.get(`#${id}`).handlers.click(); },
    get reloads() { return reloads; },
    confirm(value: boolean) { confirm = value; },
    respond(status: number, data: unknown) { response = async () => ({ status, ok: status >= 200 && status < 300, json: async () => data }); },
    fail() { response = async () => { throw new Error("network"); }; },
    hang() { response = signal => new Promise((_, reject) => signal?.addEventListener("abort", () => reject(new Error("timeout")))); },
    defer() { let finish: (value: any) => void = () => {}; response = () => new Promise(resolve => { finish = resolve; }); return () => finish({ status: 200, ok: true, json: async () => ({ ok: true }) }); },
    event(name: string) { listeners.get(name)?.(); },
    async flush() { for (let i = 0; i < 40; i++) await Promise.resolve(); },
    async submit(text: string) { elements.get("#text").value = text; await elements.get("#input-form").handlers.submit({ preventDefault() {} }); },
    poll() { const entry = [...timers].find(([, timer]) => timer.delay < 3000); assert.ok(entry); timers.delete(entry[0]); entry[1].fn(); },
  };
}

test("uses cookie status auth, pauses when hidden, and refreshes on return", async () => {
  const app = setup(); await app.flush();
  assert.equal(app.calls[0]?.path, "/api/input/status");
  assert.equal(app.calls[0]?.init.credentials, "same-origin");
  assert.equal(app.elements.get("#send").disabled, false);
  app.document.hidden = true; app.event("visibilitychange");
  assert.equal(app.timers.size, 0);
  app.document.hidden = false; app.event("visibilitychange"); await app.flush();
  assert.equal(app.calls.filter(call => call.path === "/api/input/status").length, 2);
});

test("preserves whitespace, Chinese and emoji, supports repeated text and empty clearing", async () => {
  const app = setup(); await app.flush(); app.respond(200, { ok: true });
  const text = "  中文😀\n ";
  await app.submit(text); await app.submit(text); await app.submit("");
  const posts = app.calls.filter(call => call.path === "/input");
  assert.equal(posts.length, 3);
  assert.equal(new URLSearchParams(String(posts[0]?.init.body)).get("text"), text);
  assert.equal(new URLSearchParams(String(posts[2]?.init.body)).get("text"), "");
  assert.equal(app.elements.get("#feedback").textContent, "电视输入框已清空");
});

for (const status of [401, 403, 409, 400, 413]) {
  test(`handles POST ${status} without claiming success or losing draft`, async () => {
    const app = setup(); await app.flush(); app.respond(status, {}); await app.submit("草稿😀");
    assert.equal(app.elements.get("#text").value, "草稿😀");
    assert.equal(app.elements.get("#feedback").dataset.error, "true");
    if ([401, 403, 409].includes(status)) assert.equal(app.elements.get("#send").disabled, true);
  });
}

test("ambiguous acknowledgement and network failure stay explicit, never retry POST", async () => {
  const app = setup(); await app.flush(); app.respond(200, { ok: false }); await app.submit("保留");
  assert.match(app.elements.get("#feedback").textContent, /未确认收到/);
  app.respond(200, { ready: true, controlReady: true }); app.poll(); await app.flush();
  assert.equal(app.elements.get("#send").disabled, false);
  app.fail(); await app.submit("保留");
  assert.match(app.elements.get("#feedback").textContent, /未确认收到/);
  assert.equal(app.calls.filter(call => call.path === "/input").length, 2);
  assert.equal(app.elements.get("#text").value, "保留");
});

test("blocks duplicate sends while waiting for UI acknowledgement", async () => {
  const app = setup(); await app.flush(); const finish = app.defer();
  const pending = app.submit("文字"); await app.flush();
  assert.equal(app.elements.get("#send").disabled, true);
  await app.submit("文字");
  assert.equal(app.calls.filter(call => call.path === "/input").length, 1);
  finish(); await pending;
  assert.match(app.elements.get("#feedback").textContent, /已同步到电视/);
});

test("blocks more than 200 UTF-16 units including emoji and allows exactly 200", async () => {
  const app = setup(); await app.flush(); app.respond(200, { ok: true });
  await app.submit("😀".repeat(101));
  assert.equal(app.calls.filter(call => call.path === "/input").length, 0);
  await app.submit("😀".repeat(100));
  assert.equal(app.calls.filter(call => call.path === "/input").length, 1);
});

test("status failures and waiting state disable sending and recover automatically", async () => {
  const app = setup(); await app.flush();
  app.respond(200, { ready: false, controlReady: true }); app.poll(); await app.flush();
  assert.match(app.elements.get("#input-state").textContent, /当前不在搜索页/);
  await app.submit("不能发送"); assert.equal(app.calls.filter(call => call.path === "/input").length, 0);
  app.fail(); app.poll(); await app.flush();
  assert.match(app.elements.get("#connection").textContent, /与电视连接已断开/);
  app.respond(200, { ready: true, controlReady: true }); app.poll(); await app.flush();
  assert.equal(app.elements.get("#send").disabled, false);
});


test("three-second timeout never confirms POST and retains its draft", async () => {
  const app = setup(); await app.flush(); app.hang();
  const pending = app.submit("超时草稿"); await app.flush();
  const timeout = [...app.timers].find(([, timer]) => timer.delay === 3000);
  assert.ok(timeout); timeout[1].fn(); await pending;
  assert.match(app.elements.get("#feedback").textContent, /未确认收到/);
  assert.equal(app.elements.get("#text").value, "超时草稿");
  assert.equal(app.elements.get("#send").disabled, true);
});

test("polling cannot overlap and stale responses cannot restore readiness", async () => {
  const app = setup(); await app.flush(); const finish = app.defer();
  app.poll(); await app.flush();
  const before = app.calls.length;
  app.event("online"); app.event("online");
  assert.equal(app.calls.length, before);
  app.document.hidden = true; app.event("visibilitychange");
  finish(); await app.flush();
  assert.equal(app.elements.get("#send").disabled, true);
  assert.equal(app.timers.size, 0);
  app.respond(403, {}); app.document.hidden = false; app.event("visibilitychange"); await app.flush();
  assert.match(app.elements.get("#connection").textContent, /重新配对/);
});


test("remote stays available outside search while text remains disabled", async () => {
  const app = setup(); await app.flush();
  app.respond(200, { ready: false, controlReady: true }); app.poll(); await app.flush();
  assert.equal(app.elements.get("#up").disabled, false);
  assert.equal(app.elements.get("#send").disabled, true);
  app.respond(200, { ok: true }); app.click("up"); await app.flush();
  const post = app.calls.find(call => call.path === "/api/control"); assert.ok(post);
  assert.equal(new URLSearchParams(String(post.init.body)).get("command"), "up");
  assert.equal(post.init.credentials, "same-origin");
  assert.equal((post.init.headers as Record<string, string>).Accept, "application/json");
  assert.equal((post.init.headers as Record<string, string>)["Content-Type"], "application/x-www-form-urlencoded");
  assert.match(app.elements.get("#control-feedback").textContent, /电视已确认/);
});

test("eight outstanding taps are bounded and sent strictly in order", async () => {
  const app = setup(); await app.flush(); const finish = app.defer();
  app.click("up"); app.click("down"); app.click("left"); app.click("right");
  app.click("ok"); app.click("back"); app.click("playPause"); app.click("menu"); app.click("up");
  assert.equal(app.calls.filter(call => call.path === "/api/control").length, 1);
  assert.match(app.elements.get("#control-feedback").textContent, /操作较快/);
  app.respond(200, { ok: true }); finish();
  for (let i = 0; i < 10; i++) await app.flush();
  assert.deepEqual(app.calls.filter(call => call.path === "/api/control").map(call => new URLSearchParams(String(call.init.body)).get("command")), ["up", "down", "left", "right", "ok", "back", "playPause", "menu"]);
});

for (const status of [401, 403, 409, 429, 503]) {
  test(`remote ${status} clears queued taps and never reports acknowledgement`, async () => {
    const app = setup(); await app.flush(); app.respond(status, {});
    app.click("up"); app.click("down"); app.click("ok"); await app.flush();
    assert.equal(app.calls.filter(call => call.path === "/api/control").length, 1);
    assert.equal(app.elements.get("#control-feedback").dataset.error, "true");
    assert.doesNotMatch(app.elements.get("#control-feedback").textContent, /电视已确认/);
  });
}

for (const event of ["visibilitychange", "offline"]) {
  test(`${event} drops queued remote commands without replay after recovery`, async () => {
    const app = setup(); await app.flush(); const finish = app.defer();
    app.click("up"); app.click("down"); app.click("ok");
    if (event === "visibilitychange") app.document.hidden = true;
    app.event(event); finish(); await app.flush();
    assert.match(app.elements.get("#control-feedback").textContent, /未确认收到/);
    app.respond(200, { ready: true, controlReady: true });
    app.document.hidden = false; app.event("visibilitychange"); await app.flush();
    assert.equal(app.calls.filter(call => call.path === "/api/control").length, 1);
    assert.equal(app.elements.get("#up").disabled, false);
  });
}

test("expired pairing has explicit repair action with draft confirmation", async () => {
  const app = setup(); await app.flush(); app.respond(401, {}); app.poll(); await app.flush();
  assert.equal(app.elements.get("#repair").hidden, false);
  assert.match(app.elements.get("#connection").textContent, /需要重新配对/);
  app.elements.get("#text").value = "草稿"; app.confirm(false); app.click("repair");
  assert.equal(app.reloads, 0); app.confirm(true); app.click("repair"); assert.equal(app.reloads, 1);
});


test("remote timeout clears following taps and never retries", async () => {
  const app = setup(); await app.flush(); app.hang();
  app.click("up"); app.click("down");
  const timeout = [...app.timers].find(([, timer]) => timer.delay === 3000); assert.ok(timeout);
  timeout[1].fn(); await app.flush();
  assert.match(app.elements.get("#control-feedback").textContent, /未确认收到/);
  assert.equal(app.elements.get("#up").disabled, true);
  app.respond(200, { ready: true, controlReady: true }); app.poll(); await app.flush();
  assert.equal(app.calls.filter(call => call.path === "/api/control").length, 1);
});

for (const status of [429, 503]) {
  test(`text POST ${status} is explicit and preserves the current draft`, async () => {
    const app = setup(); await app.flush(); app.respond(status, {}); await app.submit("草稿");
    assert.equal(app.elements.get("#feedback").dataset.error, "true");
    assert.match(app.elements.get("#feedback").textContent, status === 429 ? /电视正忙/ : /未确认收到/);
    assert.equal(app.elements.get("#text").value, "草稿");
  });
}


test("device name loads once, refreshes on reconnection, and preserves unsaved editing", async () => {
  const app = setup(); await app.flush();
  assert.equal(app.elements.get("#device-name").value, "iPhone");
  const get = app.calls.find(call => call.path === "/api/pairing/device"); assert.ok(get);
  assert.equal(get.init.credentials, "same-origin");
  assert.equal((get.init.headers as Record<string, string>).Accept, "application/json");
  app.poll(); await app.flush(); app.poll(); await app.flush();
  assert.equal(app.calls.filter(call => call.path === "/api/pairing/device").length, 1);
  app.elements.get("#device-name").value = "尚未保存";
  app.elements.get("#device-name").handlers.input();
  app.event("offline"); app.deviceName("来自电视的名称"); app.poll(); await app.flush();
  assert.equal(app.calls.filter(call => call.path === "/api/pairing/device").length, 2);
  assert.equal(app.elements.get("#device-name").value, "尚未保存");
});

test("device name save trims, posts exact contract, and confirms TV acknowledgement", async () => {
  const app = setup(); await app.flush(); app.respond(200, { ok: true });
  app.elements.get("#device-name").value = "  我的 iPhone 16 Pro 😀  ";
  await app.elements.get("#device-form").handlers.submit({ preventDefault() {} });
  const post = app.calls.find(call => call.path === "/api/pairing/name"); assert.ok(post);
  assert.equal(post.init.method, "POST"); assert.equal(post.init.credentials, "same-origin");
  assert.equal((post.init.headers as Record<string, string>).Accept, "application/json");
  assert.equal((post.init.headers as Record<string, string>)["Content-Type"], "application/x-www-form-urlencoded");
  assert.equal(new URLSearchParams(String(post.init.body)).get("name"), "我的 iPhone 16 Pro 😀");
  assert.equal(app.elements.get("#device-feedback").textContent, "设备名称已更新");
});

test("device name rejects blank and more than 64 UTF-16 units and blocks offline saves", async () => {
  const app = setup(); await app.flush();
  for (const name of ["   ", "😀".repeat(33)]) {
    app.elements.get("#device-name").value = name;
    await app.elements.get("#device-form").handlers.submit({ preventDefault() {} });
  }
  app.event("offline"); app.elements.get("#device-name").value = "我的手机";
  await app.elements.get("#device-form").handlers.submit({ preventDefault() {} });
  assert.equal(app.calls.filter(call => call.path === "/api/pairing/name").length, 0);
  assert.equal(app.elements.get("#save-name").disabled, true);
});

test("device name saving blocks repeats and retains uncertain draft", async () => {
  const app = setup(); await app.flush(); const finish = app.defer();
  app.elements.get("#device-name").value = "我的设备";
  const pending = app.elements.get("#device-form").handlers.submit({ preventDefault() {} });
  await app.flush();
  assert.equal(app.elements.get("#save-name").disabled, true);
  await app.elements.get("#device-form").handlers.submit({ preventDefault() {} });
  assert.equal(app.calls.filter(call => call.path === "/api/pairing/name").length, 1);
  finish(); await pending;
  app.fail(); app.elements.get("#device-name").value = "保留名称";
  await app.elements.get("#device-form").handlers.submit({ preventDefault() {} });
  assert.match(app.elements.get("#device-feedback").textContent, /未确认保存/);
  assert.equal(app.elements.get("#device-name").value, "保留名称");
});

for (const status of [401, 403, 400, 429, 503]) {
  test(`device name POST ${status} never reports success`, async () => {
    const app = setup(); await app.flush(); app.respond(status, {});
    app.elements.get("#device-name").value = "我的设备";
    await app.elements.get("#device-form").handlers.submit({ preventDefault() {} });
    assert.equal(app.elements.get("#device-feedback").dataset.error, "true");
    assert.doesNotMatch(app.elements.get("#device-feedback").textContent, /已更新/);
  });
}

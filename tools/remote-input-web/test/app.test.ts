import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { runInNewContext } from "node:vm";

const script = readFileSync(new URL("../../../app/src/main/assets/remote_input/app.js", import.meta.url), "utf8");

function setup(viewportHeight?: number) {
  const elements = new Map<string, any>();
  const listeners = new Map<string, () => void>();
  const timers = new Map<number, { fn: () => void; delay: number }>();
  const calls: { path: string; init: RequestInit }[] = [];
  let nextTimer = 0;
  let now = 0;
  let currentName = "iPhone";
  let response: (signal?: AbortSignal | null, path?: string, init?: RequestInit) => Promise<any> = async () => ({ status: 200, ok: true, json: async () => ({ ready: true, controlReady: true, text: "", revision: 0 }) });
  const document = {
    documentElement: { style: { setProperty(name: string, value: string) { elements.set(name, value); } } },
    body: { dataset: {} as Record<string,string> },
    hidden: false,
    querySelector(selector: string) {
      if (!elements.has(selector)) elements.set(selector, { value: "", dataset: {}, handlers: {}, addEventListener(name: string, fn: any) { this.handlers[name] = fn; }, setAttribute(name: string,value: string) { this[name] = value; }, setPointerCapture() {}, focusCount: 0, blurCount: 0, focus() { this.focusCount++; }, blur() { this.blurCount++; } });
      return elements.get(selector);
    },
    addEventListener(name: string, fn: () => void) { listeners.set(name, fn); },
  };
  let reloads = 0;
  let confirm = true;
  const window = {
    visualViewport: viewportHeight === undefined ? undefined : { height: viewportHeight, addEventListener(name: string, fn: () => void) { listeners.set(`viewport:${name}`, fn); } },
    location: { reload() { reloads++; } },
    confirm() { return confirm; },
    setTimeout(fn: () => void, delay: number) { timers.set(++nextTimer, { fn, delay }); return nextTimer; },
    clearTimeout(id: number) { timers.delete(id); },
    addEventListener(name: string, fn: () => void) { listeners.set(name, fn); },
  };
  runInNewContext(script, {
    document, window, AbortController, URLSearchParams, Date: class extends Date { static now() { return now; } },
    fetch(path: string, init: RequestInit) { calls.push({ path, init }); if (path === "/api/pairing/device") return Promise.resolve({ status: 200, ok: true, json: async () => ({ name: currentName }) }); return response(init.signal, path, init); },
  });
  return {
    document, elements, calls, timers, viewport: window.visualViewport,
    handler(fn: typeof response) { response = fn; },
    type(text: string) { elements.get("#text").value = text; elements.get("#text").handlers.input(); },
    trigger(id: string, name: string, event: unknown = {}) { elements.get(`#${id}`).handlers[name](event); },
    advanceTime(milliseconds:number) { now += milliseconds; },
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
    async submit(text: string) { elements.get("#text").value = text; elements.get("#text").handlers.input(); await elements.get("#input-form").handlers.submit({ preventDefault() {} }); },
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

test("remote stays available outside search while text remains disabled", async () => {
  const app = setup(); await app.flush();
  app.respond(200, { ready: false, controlReady: true, text: "", revision: 0 }); app.poll(); await app.flush();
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
    app.respond(200, { ready: true, controlReady: true, text: "", revision: 0 });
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
  app.respond(200, { ready: true, controlReady: true, text: "", revision: 0 }); app.poll(); await app.flush();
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

function live(app: ReturnType<typeof setup>) {
  app.handler(async (_signal, path, init) => {
    const text = new URLSearchParams(String(init?.body)).get("text") ?? "";
    return { status: 200, ok: true, json: async () => path === "/input" ? { ok: true, text, revision: 1 } : { ok: true } };
  });
}
test("editor appears only on TV focus, focuses once and preserves equal text selection", async () => {
  const app = setup(); await app.flush();
  assert.equal(app.elements.get("#input-form").hidden, false);
  assert.equal(app.elements.get("#text").focusCount, 1);
  app.poll(); await app.flush(); assert.equal(app.elements.get("#text").focusCount, 1);
  app.respond(200, { ready: false, controlReady: true, text: "电视", revision: 1 }); app.poll(); await app.flush();
  assert.equal(app.elements.get("#input-form").hidden, true);
  assert.equal(app.elements.get("#up").disabled, false);
  app.respond(200, { ready: true, controlReady: true, text: "电视", revision: 1 }); app.poll(); await app.flush();
  assert.equal(app.elements.get("#text").value, "电视");
  assert.equal(app.elements.get("#text").focusCount, 2);
});
test("live input debounces, includes revision and clear synchronizes empty immediately", async () => {
  const app = setup(); await app.flush(); live(app);
  app.type("中"); app.type("中文😀");
  assert.equal(app.calls.filter(c => c.path === "/input").length, 0);
  const timer = [...app.timers].find(([, t]) => t.delay === 180); assert.ok(timer); timer[1].fn(); await app.flush();
  let posts = app.calls.filter(c => c.path === "/input"); assert.equal(posts.length, 1);
  assert.equal(new URLSearchParams(String(posts[0]?.init.body)).get("revision"), "0");
  assert.equal(new URLSearchParams(String(posts[0]?.init.body)).get("text"), "中文😀");
  app.click("clear"); await app.flush(); posts = app.calls.filter(c => c.path === "/input");
  assert.equal(new URLSearchParams(String(posts[1]?.init.body)).get("text"), "");
});
test("IME composition prevents writes and poll overwrite, then syncs committed text", async () => {
  const app = setup(); await app.flush(); app.trigger("text", "compositionstart"); app.type("拼音");
  assert.equal([...app.timers.values()].filter(t => t.delay === 180).length, 0);
  app.respond(200, { ready: true, controlReady: true, text: "电视改动", revision: 2 }); app.poll(); await app.flush();
  assert.equal(app.elements.get("#text").value, "拼音");
  live(app); app.trigger("text", "compositionend");
  const timer = [...app.timers].find(([, t]) => t.delay === 180); assert.ok(timer);
  app.handler(async () => ({ status:200,ok:true,json:async()=>({ok:true,text:"拼音",revision:3}) }));
  timer[1].fn(); await app.flush();
  assert.equal(new URLSearchParams(String(app.calls.find(c => c.path === "/input")?.init.body)).get("revision"), "2");
});
test("pending live write coalesces newest draft and never overlaps", async () => {
  const app=setup(); await app.flush(); let finish: (data: unknown)=>void = ()=>{};
  app.handler(async (_s,path,init) => {
    if(path!=="/input") return {status:200,ok:true,json:async()=>({ok:true})};
    return await new Promise(resolve=> {finish=(data)=>resolve({status:200,ok:true,json:async()=>data});});
  });
  app.type("一"); const timer=[...app.timers].find(([,t])=>t.delay===180); assert.ok(timer); timer[1].fn(); await app.flush();
  app.type("二"); app.type("最新"); assert.equal(app.calls.filter(c=>c.path==="/input").length,1);
  finish({ok:true,text:"一",revision:1}); await app.flush();
  assert.equal(app.calls.filter(c=>c.path==="/input").length,2);
  assert.equal(new URLSearchParams(String(app.calls.filter(c=>c.path==="/input")[1]?.init.body)).get("text"),"最新");
  finish({ok:true,text:"最新",revision:2}); await app.flush();
});
test("canonical 409 rebases revision while preserving dirty draft and retries once", async () => {
  const app=setup(); await app.flush(); let writes=0;
  app.handler(async (_s,path,init)=> {
    if(path==="/api/input/status") return {status:200,ok:true,json:async()=>({ready:true,controlReady:true,text:"电视",revision:4})};
    if(path==="/input" && ++writes===1) return {status:409,ok:false,json:async()=>({ok:false,text:"电视",revision:4})};
    return {status:200,ok:true,json:async()=>({ok:true,text:new URLSearchParams(String(init?.body)).get("text"),revision:5})};
  });
  await app.submit("手机草稿");
  const posts=app.calls.filter(c=>c.path==="/input"); assert.equal(posts.length,2);
  assert.equal(new URLSearchParams(String(posts[1]?.init.body)).get("revision"),"4");
  assert.equal(app.elements.get("#text").value,"手机草稿");
});
test("search flushes before ok while cancel directly confirms hide and blur", async () => {
  const app=setup();await app.flush();live(app);await app.submit("  中文😀  ");
  assert.deepEqual(app.calls.filter(c=>["/input","/api/control"].includes(c.path)).map(c=>c.path),["/input","/api/control"]);
  assert.equal(new URLSearchParams(String(app.calls.find(c=>c.path==="/api/control")?.init.body)).get("command"),"ok");
  app.type("最终"); app.click("cancel"); await app.flush();
  assert.equal(new URLSearchParams(String(app.calls.filter(c=>c.path==="/api/control").at(-1)?.init.body)).get("command"),"cancelInput");
  assert.equal(app.elements.get("#input-form").hidden,true); assert.equal(app.elements.get("#text").blurCount,1);
});
test("failed cancel keeps draft and never explicitly blurs", async () => {
  const app=setup(); await app.flush(); app.respond(429,{});app.click("cancel");await app.flush();
  assert.equal(app.elements.get("#text").blurCount,0);assert.equal(app.elements.get("#input-form").hidden,false);
});
test("system volume buttons use authenticated serialized remote commands", async () => {
  const app=setup();await app.flush();app.respond(200,{ok:true});
  app.click("volumeDown");app.click("mute");app.click("volumeUp");await app.flush();
  assert.deepEqual(app.calls.filter(c=>c.path==="/api/control").map(c=>new URLSearchParams(String(c.init.body)).get("command")),["volumeDown","mute","volumeUp"]);
});

test("same-text polling never writes the textarea value or disrupts selection", async () => {
  const app=setup();await app.flush();const input=app.elements.get("#text");let writes=0;let value=input.value;
  Object.defineProperty(input,"value",{get:()=>value,set:(next:string)=>{writes++;value=next;}});
  app.poll();await app.flush();assert.equal(writes,0);
  app.respond(200,{ready:true,controlReady:true,text:"电视编辑",revision:1});app.poll();await app.flush();assert.equal(writes,1);
});
test("repeated revision conflicts stop after one retry and retain draft", async () => {
  const app=setup();await app.flush();app.handler(async (_s,path)=>path==="/input"?{status:409,ok:false,json:async()=>({ok:false,text:"其他设备",revision:10})}:{status:200,ok:true,json:async()=>({ready:true,controlReady:true,text:"其他设备",revision:10})});
  await app.submit("保留本地");assert.equal(app.calls.filter(c=>c.path==="/input").length,2);assert.equal(app.elements.get("#text").value,"保留本地");assert.equal(app.elements.get("#feedback").dataset.error,"true");
});
test("Enter submits after flush while composition Enter does not submit", async () => {
  const app=setup();await app.flush();live(app);app.trigger("text","compositionstart");app.type("拼");
  app.trigger("text","keydown",{key:"Enter",isComposing:true,preventDefault(){}});await app.flush();assert.equal(app.calls.filter(c=>c.path==="/input").length,0);
  app.trigger("text","compositionend");app.trigger("text","keydown",{key:"Enter",isComposing:false,preventDefault(){}});await app.flush();
  assert.equal(app.calls.filter(c=>c.path==="/api/control").length,1);
});
test("cancel sends directly despite unsynchronized text and preserves draft if rejected", async () => {
  const app=setup();await app.flush();app.respond(429,{});app.type("不能丢失");app.click("cancel");await app.flush();
  assert.equal(app.calls.filter(c=>c.path==="/input").length,0);assert.equal(app.calls.filter(c=>c.path==="/api/control").length,1);assert.equal(app.elements.get("#text").value,"不能丢失");assert.equal(app.elements.get("#text").blurCount,0);
});
test("late hidden live acknowledgement cannot claim success or discard newer draft", async () => {
  const app=setup();await app.flush();let finish:()=>void=()=>{};app.handler(()=>new Promise(resolve=>{finish=()=>resolve({status:200,ok:true,json:async()=>({ok:true,text:"旧",revision:1})});}));
  app.type("旧");const timer=[...app.timers].find(([,t])=>t.delay===180);assert.ok(timer);timer[1].fn();await app.flush();app.type("新草稿");
  app.document.hidden=true;app.event("visibilitychange");finish();await app.flush();assert.equal(app.elements.get("#text").value,"新草稿");assert.doesNotMatch(app.elements.get("#feedback").textContent,/已同步/);
});

test("remote OK flushes dirty phone text before forwarding confirmation", async () => {
  const app=setup();await app.flush();live(app);app.type("先同步");app.click("ok");await app.flush();
  assert.deepEqual(app.calls.filter(c=>["/input","/api/control"].includes(c.path)).map(c=>c.path),["/input","/api/control"]);
});
test("cancel during composition bypasses text synchronization", async () => {
  const app=setup();await app.flush();live(app);app.trigger("text","compositionstart");app.type("组合文字");app.click("cancel");await app.flush();
  assert.deepEqual(app.calls.filter(c=>["/input","/api/control"].includes(c.path)).map(c=>c.path),["/api/control"]);
  assert.equal(new URLSearchParams(String(app.calls.filter(c=>c.path==="/api/control").at(-1)?.init.body)).get("command"),"cancelInput");
});

test("editing mode lifts editor to top and leaves editing mode after TV focus closes", async () => {
  const app=setup();await app.flush();assert.equal(app.document.body.dataset.editing,"true");
  app.respond(200,{ready:false,controlReady:true,text:"",revision:1});app.poll();await app.flush();assert.equal(app.document.body.dataset.editing,"false");
});

test("remote icon controls retain accessible labels and use local inline SVGs", () => {
  const html=readFileSync(new URL("../src/index.html",import.meta.url),"utf8");
  for(const id of ["up","down","left","right","ok","back","playPause","menu","volumeDown","mute","volumeUp","clear","cancel","send"]) {
    const button=html.match(new RegExp(`<button id="${id}"[^>]*>[\\s\\S]*?</button>`))?.[0];
    assert.ok(button, id); assert.match(button,/aria-label="[^"]+"/);assert.match(button,/<svg[^>]*aria-hidden="true"/);assert.match(button,/title="[^"]+"/);
  }
  assert.doesNotMatch(html,/<svg[^>]*src=|https?:\/\/[^" ]+\.svg/);
});

function pointer(app:ReturnType<typeof setup>, name:string, x:number, y:number, id=1, extra:Record<string,unknown>={}) {
  app.trigger("touchpad",name,{pointerId:id,clientX:x,clientY:y,pointerType:"touch",isPrimary:id===1,button:0,preventDefault(){},...extra});
}
function controlCommands(app:ReturnType<typeof setup>) { return app.calls.filter(c=>c.path==="/api/control").map(c=>new URLSearchParams(String(c.init.body)).get("command")); }
test("touchpad tap confirms exactly once and keyboard arrows remain accessible",async()=>{
  const app=setup();await app.flush();app.respond(200,{ok:true});pointer(app,"pointerdown",50,50);pointer(app,"pointerup",52,51);await app.flush();assert.deepEqual(controlCommands(app),["ok"]);
  app.trigger("touchpad","keydown",{key:"ArrowUp",repeat:false,preventDefault(){}});await app.flush();assert.deepEqual(controlCommands(app),["ok","up"]);
});
test("touchpad dominant diagonal swipe emits cardinal steps and release never confirms",async()=>{
  const app=setup();await app.flush();app.respond(200,{ok:true});pointer(app,"pointerdown",30,30);pointer(app,"pointermove",150,70);pointer(app,"pointerup",150,70);await app.flush();
  assert.ok(controlCommands(app).length>=2);assert.ok(controlCommands(app).every(c=>c==="right"));
});
test("drag returning to origin is permanently disqualified from tap",async()=>{
  const app=setup();await app.flush();app.respond(200,{ok:true});pointer(app,"pointerdown",50,50);pointer(app,"pointermove",70,50);pointer(app,"pointermove",50,50);pointer(app,"pointerup",50,50);await app.flush();assert.equal(controlCommands(app).includes("ok"),false);assert.ok(controlCommands(app).includes("right"));
});
for(const ending of ["pointercancel","lostpointercapture"]) test(`touchpad ${ending} never confirms`,async()=>{
  const app=setup();await app.flush();app.respond(200,{ok:true});pointer(app,"pointerdown",40,40);pointer(app,ending,40,40);pointer(app,"pointerup",40,40);await app.flush();assert.deepEqual(controlCommands(app),[]);
});
test("multi-touch suppresses confirmation until every pointer leaves",async()=>{
  const app=setup();await app.flush();app.respond(200,{ok:true});pointer(app,"pointerdown",50,50);pointer(app,"pointerdown",70,50,2);pointer(app,"pointerup",70,50,2);pointer(app,"pointerup",50,50);await app.flush();assert.deepEqual(controlCommands(app),[]);
  pointer(app,"pointerdown",50,50);pointer(app,"pointerup",50,50);await app.flush();assert.deepEqual(controlCommands(app),["ok"]);
});
test("extreme swipe stays within the eight-command queue bound",async()=>{
  const app=setup();await app.flush();const finish=app.defer();pointer(app,"pointerdown",0,0);pointer(app,"pointermove",10000,0);pointer(app,"pointermove",20000,0);pointer(app,"pointerup",20000,0);await app.flush();assert.equal(controlCommands(app).length,1);app.respond(200,{ok:true});finish();for(let i=0;i<3;i++)await app.flush();assert.equal(controlCommands(app).length,8);assert.equal(controlCommands(app).includes("ok"),false);
});

test("long press and right mouse button never accidentally confirm",async()=>{
  const app=setup();await app.flush();app.respond(200,{ok:true});pointer(app,"pointerdown",20,20);app.advanceTime(501);pointer(app,"pointerup",20,20);await app.flush();assert.deepEqual(controlCommands(app),[]);
  pointer(app,"pointerdown",20,20,1,{pointerType:"mouse",button:2});pointer(app,"pointerup",20,20,1,{pointerType:"mouse",button:2});await app.flush();assert.deepEqual(controlCommands(app),[]);
});
test("small diagonal intent sends one direction and cannot turn into tap",async()=>{
  const app=setup();await app.flush();app.respond(200,{ok:true});pointer(app,"pointerdown",20,20);pointer(app,"pointermove",30,31);pointer(app,"pointerup",30,31);await app.flush();assert.deepEqual(controlCommands(app),["down"]);
});

test("touchpad can turn axes through several small movements without diagonal jitter",async()=>{
  const app=setup();await app.flush();app.respond(200,{ok:true});pointer(app,"pointerdown",50,50);pointer(app,"pointermove",70,51);
  for(let y=61;y<=111;y+=10)pointer(app,"pointermove",70,y);
  pointer(app,"pointerup",70,111);await app.flush();assert.ok(controlCommands(app).includes("right"));assert.ok(controlCommands(app).includes("down"));assert.equal(controlCommands(app).includes("ok"),false);
});
for(const [x,y,command] of [[-30,0,"left"],[30,0,"right"],[0,-30,"up"],[0,30,"down"]] as const) test(`touchpad swipe maps to ${command}`,async()=>{
  const app=setup();await app.flush();app.respond(200,{ok:true});pointer(app,"pointerdown",100,100);pointer(app,"pointermove",100+x,100+y);pointer(app,"pointerup",100+x,100+y);await app.flush();assert.deepEqual(controlCommands(app),[command]);
});

test("control mode switch shows a single input surface and retains directional buttons",async()=>{
  const app=setup();await app.flush();assert.equal(app.document.body.dataset.mode,"touch");assert.equal(app.elements.get("#touchpad").hidden,false);assert.equal(app.elements.get("#direction-pad").hidden,true);
  app.click("mode-direction");assert.equal(app.document.body.dataset.mode,"direction");assert.equal(app.elements.get("#touchpad").hidden,true);assert.equal(app.elements.get("#direction-pad").hidden,false);assert.equal(app.elements.get("#mode-direction")["aria-pressed"],"true");
  app.respond(200,{ok:true});app.click("left");await app.flush();assert.deepEqual(controlCommands(app),["left"]);
  app.click("mode-touch");assert.equal(app.elements.get("#touchpad").hidden,false);assert.equal(app.elements.get("#direction-pad").hidden,true);
});
test("switching direction mode during a gesture cancels its pending tap",async()=>{
  const app=setup();await app.flush();app.respond(200,{ok:true});pointer(app,"pointerdown",20,20);app.click("mode-direction");pointer(app,"pointerup",20,20);await app.flush();assert.deepEqual(controlCommands(app),[]);
});

test("visible viewport height follows keyboard and orientation changes", async () => {
  const app = setup(844); await app.flush();
  assert.equal(app.elements.get("--remote-viewport-height"), "844px");
  app.viewport!.height = 390; app.event("viewport:resize");
  assert.equal(app.elements.get("--remote-viewport-height"), "390px");
});
test("TV editor activation focuses browser even while the native IME owns window focus", async () => {
  const app = setup(); await app.flush();
  app.respond(200, {ready:false, controlReady:true, text:"", revision:0}); app.poll(); await app.flush();
  const before = app.elements.get("#text").focusCount;
  app.respond(200, {ready:true, controlReady:false, text:"电视文字", revision:1}); app.poll(); await app.flush();
  assert.equal(app.elements.get("#text").focusCount, before + 1);
});
test("returning to browser re-focuses an already active TV editor", async () => {
  const app = setup(); await app.flush(); const before=app.elements.get("#text").focusCount;
  app.document.hidden=true; app.event("visibilitychange");
  app.document.hidden=false; app.event("visibilitychange"); await app.flush();
  assert.equal(app.elements.get("#text").focusCount, before + 1);
});

test("old phone page recovers from a restarted service resetting the revision",async()=>{
  const app=setup();await app.flush();app.respond(200,{ready:true,controlReady:true,text:"旧电视",revision:120});app.poll();await app.flush();let writes=0;
  app.handler(async (_s,path,init)=>{
    if(path==="/input" && ++writes===1)return {status:409,ok:false,json:async()=>({ok:false,text:"重启后",revision:1})};
    return {status:200,ok:true,json:async()=>path==="/input"?{ok:true,text:new URLSearchParams(String(init?.body)).get("text"),revision:2}:{ok:true}};
  });
  await app.submit("手机新文字");const posts=app.calls.filter(c=>c.path==="/input");assert.equal(posts.length,2);assert.deepEqual(posts.map(c=>new URLSearchParams(String(c.init.body)).get("revision")),["120","1"]);assert.equal(app.elements.get("#text").value,"手机新文字");assert.equal(app.elements.get("#feedback").dataset.error,"false");
});
test("bodyless 409 refreshes availability and never replays into a new editor",async()=>{
  const app=setup();await app.flush();app.handler(async (_s,path)=>path==="/input"?{status:409,ok:false,json:async()=>{throw new Error("no JSON");}}:{status:200,ok:true,json:async()=>({ready:true,controlReady:true,text:"新编辑器",revision:1})});
  await app.submit("旧编辑器草稿");assert.equal(app.calls.filter(c=>c.path==="/input").length,1);assert.equal(app.calls.filter(c=>c.path==="/api/control").length,0);assert.equal(app.elements.get("#text").value,"旧编辑器草稿");assert.match(app.elements.get("#feedback").textContent,/状态已变化/);
});
function fireSync(app: ReturnType<typeof setup>) {
  const timer = [...app.timers].find(([, t]) => t.delay === 180);
  assert.ok(timer);
  app.timers.delete(timer[0]);
  timer[1].fn();
}

for (const lateStatus of [200, 409, 403, "rejected"] as const) {
  test(`cancel keeps controls usable after late ${lateStatus} from the text editor`, async () => {
    const app = setup();
    await app.flush();
    let finish = () => {};
    app.handler(async (_, path) => {
      if (path !== "/input") return {status: 200, ok: true, json: async () => ({ok: true})};
      return new Promise((resolve, reject) => {
        finish = () => {
          if (lateStatus === "rejected") return reject(new Error("timeout"));
          resolve({
            status: lateStatus, ok: lateStatus === 200,
            json: async () => ({ok: lateStatus === 200, text: "重启后", revision: 0}),
          });
        };
      });
    });
    app.type("未确认文字");
    fireSync(app);
    await app.flush();
    app.click("cancel");
    await app.flush();
    assert.equal(app.elements.get("#input-form").hidden, true);
    finish();
    await app.flush();
    assert.equal(app.elements.get("#input-form").hidden, true);
    assert.equal(app.elements.get("#feedback").textContent, "已结束输入");
    assert.equal(app.calls.filter(c => c.path === "/input").length, 1);
    assert.equal(app.elements.get("#left").disabled, false);
    app.click("left");
    await app.flush();
    assert.deepEqual(controlCommands(app), ["cancelInput", "left"]);
  });
}

test("a rejected background write cannot interrupt the next foreground edit", async () => {
  const app = setup();
  await app.flush();
  let rejectOld = () => {};
  let finishNew = () => {};
  app.handler(() => new Promise((_, reject) => { rejectOld = () => reject(new Error("offline")); }));
  app.type("旧草稿");
  fireSync(app);
  await app.flush();
  app.document.hidden = true;
  app.event("visibilitychange");
  app.respond(200, {ready: true, controlReady: true, text: "", revision: 1});
  app.document.hidden = false;
  app.event("visibilitychange");
  await app.flush();

  app.handler(() => new Promise(resolve => {
    finishNew = () => resolve({status: 200, ok: true, json: async () => ({ok: true, text: "新草稿", revision: 2})});
  }));
  app.type("新草稿");
  fireSync(app);
  await app.flush();
  rejectOld();
  await app.flush();
  assert.equal(app.elements.get("#input-state").textContent, "正在同步…");
  assert.equal(app.elements.get("#left").disabled, false);
  finishNew();
  await app.flush();
  assert.equal(app.elements.get("#feedback").textContent, "已同步到电视");
  assert.equal(app.elements.get("#text").value, "新草稿");
});

test("late aborted poll cannot overwrite the canonical revision after service restart",async()=>{
  const app=setup();await app.flush();app.respond(200,{ready:true,controlReady:true,text:"旧电视",revision:120});app.poll();await app.flush();let finishPoll:()=>void=()=>{};let writes=0;
  app.handler(async (_s,path,init)=>{
    if(path==="/api/input/status")return await new Promise(resolve=>{finishPoll=()=>resolve({status:200,ok:true,json:async()=>({ready:true,controlReady:true,text:"晚到旧状态",revision:200})});});
    if(path==="/input" && ++writes===1)return {status:409,ok:false,json:async()=>({ok:false,text:"重启后",revision:1})};
    return {status:200,ok:true,json:async()=>path==="/input"?{ok:true,text:new URLSearchParams(String(init?.body)).get("text"),revision:writes}:{ok:true}};
  });
  app.poll();await app.flush();await app.submit("最新手机文字");finishPoll();await app.flush();assert.equal(app.elements.get("#text").value,"最新手机文字");
  await app.submit("继续编辑");const posts=app.calls.filter(c=>c.path==="/input");assert.equal(new URLSearchParams(String(posts.at(-1)?.init.body)).get("revision"),"2");
});

test("poll accepts revision reset only for a new service and retains unsent drafts", async () => {
  const app = setup(); await app.flush();
  async function poll(sessionId: string, text: string, revision: number) {
    app.respond(200, {ready: true, controlReady: true, sessionId, text, revision});
    app.poll(); await app.flush();
  }
  await poll("one", "旧值", 12);
  await poll("one", "过期", 1);
  assert.equal(app.elements.get("#text").value, "旧值");
  await poll("two", "新值", 1);
  assert.equal(app.elements.get("#text").value, "新值");
  assert.equal(app.elements.get("#input-state").textContent, "已与电视同步");
  app.type("本地草稿");
  await poll("three", "新会话", 0);
  assert.equal(app.elements.get("#text").value, "本地草稿");
  assert.equal(app.elements.get("#input-state").textContent, "等待同步…");
  app.respond(200, {ok: true, sessionId: "three", text: "本地草稿", revision: 1});
  await app.submit("本地草稿");
  const post = app.calls.find(c => c.path === "/input");
  assert.equal(new URLSearchParams(String(post?.init.body)).get("sessionId"), "three");
});

test("mute capability does not disable directional commands", async () => {
  const app = setup(); await app.flush();
  app.respond(200, {ready: true, controlReady: true, text: "", revision: 0, muteSupported: false});
  app.poll(); await app.flush();
  assert.equal(app.elements.get("#mute").disabled, true);
  assert.equal(app.elements.get("#up").disabled, false);
  app.click("mute"); await app.flush();
  assert.equal(app.calls.filter(c => c.path === "/api/control").length, 0);
  app.respond(200, {ok: true}); app.click("up"); await app.flush();
  assert.equal(app.calls.filter(c => c.path === "/api/control").length, 1);
});

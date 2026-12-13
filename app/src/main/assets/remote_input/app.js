"use strict";
(() => {
    // Safari's visible viewport also shrinks when its software keyboard opens.
    const viewport = window.visualViewport;
    if (viewport) {
        const fitViewport = () => document.documentElement.style.setProperty("--remote-viewport-height", `${viewport.height}px`);
        fitViewport();
        viewport.addEventListener("resize", fitViewport);
    }
    const element = (id) => document.querySelector(id);
    const form = element("#input-form");
    const input = element("#text");
    const send = element("#send");
    const sendLabel = element("#send-label");
    const clear = element("#clear");
    const cancel = element("#cancel");
    const count = element("#count");
    const feedback = element("#feedback");
    const connection = element("#connection");
    const panel = element(".connection");
    const inputState = element("#input-state");
    const repair = element("#repair");
    const controlFeedback = element("#control-feedback");
    const touchpad = element("#touchpad");
    const directionPad = element("#direction-pad");
    const modeTouch = element("#mode-touch");
    const modeDirection = element("#mode-direction");
    let controlMode = "touch";
    const deviceForm = element("#device-form");
    const deviceName = element("#device-name");
    const saveName = element("#save-name");
    const deviceFeedback = element("#device-feedback");
    let nameLoading = false;
    let nameSaving = false;
    let nameDirty = false;
    const commands = ["up", "down", "left", "right", "ok", "back", "playPause", "menu", "volumeDown", "mute", "volumeUp"];
    const buttons = commands.map(command => ({ command, button: element(`#${command}`) }));
    const labels = { up: "向上", down: "向下", left: "向左", right: "向右", ok: "确认", back: "返回", playPause: "播放 / 暂停", menu: "菜单", volumeDown: "降低音量", mute: "静音", volumeUp: "提高音量", cancelInput: "取消输入" };
    const messages = {
        checking: "正在连接…", ready: "已连接电视", waiting: "请在电视打开 BiliWave",
        unpaired: "需要重新配对，请在电视打开「手机」", offline: "连接已断开，正在重连…",
    };
    let state = "checking";
    let textReady = false;
    let sending = false;
    let composing = false;
    let dirty = false;
    let revision = -1;
    let sessionId;
    let muteSupported = true;
    let syncedText = "";
    let syncTimer;
    let syncPromise;
    let syncController;
    let actionPending = false;
    let waitingTaps = 0;
    let lifecycleGeneration = 0;
    let polling = false;
    let controlling = false;
    let pollTimer;
    let statusController;
    let statusGeneration = 0;
    let controlController;
    let controlGeneration = 0;
    const queue = [];
    function dropQueue() { for (const item of queue.splice(0))
        item.done?.(false); }
    function render() {
        connection.textContent = messages[state];
        panel.dataset.state = state;
        form.hidden = !textReady || document.hidden;
        document.body.dataset.editing = String(!form.hidden);
        send.disabled = actionPending || composing || state !== "ready" || !textReady || input.value.length > 200;
        sendLabel.textContent = actionPending ? "请稍候…" : "搜索";
        clear.disabled = cancel.disabled = actionPending || !textReady || state !== "ready";
        input.readOnly = actionPending;
        inputState.textContent = state !== "ready" ? messages[state] : composing ? "正在输入…" : sending ? "正在同步…" : dirty ? "等待同步…" : "已与电视同步";
        repair.hidden = state !== "unpaired";
        const connected = state === "ready" || state === "waiting";
        deviceName.disabled = !connected || nameSaving;
        saveName.disabled = !connected || nameLoading || nameSaving || !deviceName.value.trim() || deviceName.value.trim().length > 64;
        saveName.textContent = nameSaving ? "正在保存…" : "保存设备名称";
        for (const { button, command } of buttons) {
            const unsupported = command === "mute" && !muteSupported;
            button.disabled = state !== "ready" || document.hidden || unsupported;
            if (command === "mute")
                button.setAttribute("aria-label", unsupported ? "此电视不支持静音" : labels.mute);
        }
        touchpad.setAttribute("aria-disabled", String(state !== "ready" || document.hidden));
        document.body.dataset.mode = controlMode;
        touchpad.hidden = controlMode !== "touch";
        directionPad.hidden = controlMode !== "direction";
        modeTouch.setAttribute("aria-pressed", String(controlMode === "touch"));
        modeDirection.setAttribute("aria-pressed", String(controlMode === "direction"));
        count.textContent = `${input.value.length} / 200`;
        count.dataset.over = String(input.value.length > 200);
    }
    function report(message, error = false) {
        feedback.textContent = message;
        feedback.dataset.error = String(error);
    }
    function controlReport(message, error = false) {
        controlFeedback.textContent = message;
        controlFeedback.dataset.error = String(error);
    }
    async function request(path, init, controller) {
        const timeout = window.setTimeout(() => controller.abort(), 3000);
        try {
            const response = await fetch(path, { ...init, credentials: "same-origin", cache: "no-store", signal: controller.signal });
            const data = response.ok ? await response.json() : path === "/input" && response.status === 409 ? await response.json().catch(() => undefined) : undefined;
            return { status: response.status, ok: response.ok, data };
        }
        finally {
            window.clearTimeout(timeout);
        }
    }
    function acknowledged(data) {
        return !!data && typeof data === "object" && "ok" in data && data.ok === true;
    }
    function schedulePoll() {
        window.clearTimeout(pollTimer);
        if (!document.hidden && !sending && !controlling)
            pollTimer = window.setTimeout(() => void poll(), state === "checking" ? 0 : textReady ? 500 : 1000);
    }
    function cancelControls() {
        dropQueue();
        controlGeneration += 1;
        if (controlController) {
            controlController.abort();
            controlReport("未确认收到，请检查电视后重试", true);
        }
    }
    async function poll(force = false) {
        if (polling || sending || (controlling && !force) || document.hidden)
            return;
        polling = true;
        const wasConnected = state === "ready" || state === "waiting";
        const generation = statusGeneration;
        const controller = new AbortController();
        statusController = controller;
        try {
            const response = await request("/api/input/status", { headers: { Accept: "application/json" } }, controller);
            if (generation !== statusGeneration)
                return;
            if (response.status === 401 || response.status === 403)
                state = "unpaired";
            else {
                if (!response.ok)
                    throw new Error("status");
                const data = response.data;
                if (!data || typeof data !== "object" || !("ready" in data) || typeof data.ready !== "boolean" || !("controlReady" in data) || typeof data.controlReady !== "boolean")
                    throw new Error("status");
                if (!("text" in data) || typeof data.text !== "string" || !("revision" in data) || !Number.isSafeInteger(data.revision) || data.revision < 0)
                    throw new Error("status");
                if ("sessionId" in data) {
                    if (typeof data.sessionId !== "string" || !data.sessionId)
                        throw new Error("status");
                    if (data.sessionId !== sessionId)
                        revision = -1;
                    sessionId = data.sessionId;
                }
                else if (sessionId)
                    throw new Error("status");
                muteSupported = !("muteSupported" in data) || data.muteSupported === true;
                const activated = data.ready && (!textReady || state === "checking" || state === "offline");
                textReady = data.ready;
                state = data.controlReady ? "ready" : "waiting";
                // A poll may update the revision, but never replace a draft or IME composition.
                if (data.revision >= revision) {
                    revision = data.revision;
                    syncedText = data.text;
                    if (!dirty && !composing && input.value !== data.text)
                        input.value = data.text;
                    if (!composing && input.value === data.text)
                        dirty = false;
                }
                render();
                if (activated && !document.hidden) {
                    // Safari may require a deliberate tap to display the software keyboard.
                    input.focus({ preventScroll: true });
                }
                if (!wasConnected)
                    void loadDeviceName();
            }
        }
        catch {
            if (generation === statusGeneration)
                state = "offline";
        }
        finally {
            polling = false;
            statusController = undefined;
            if (state !== "ready")
                cancelControls();
            render();
            schedulePoll();
        }
    }
    // Prevent an older status response from overriding a newer submission or visibility change.
    function cancelStatus() {
        statusGeneration += 1;
        statusController?.abort();
        window.clearTimeout(pollTimer);
    }
    async function processQueue() {
        if (controlling || state !== "ready" || document.hidden)
            return;
        const item = queue.shift();
        if (!item)
            return;
        const { command } = item;
        let confirmed = false;
        cancelStatus();
        controlling = true;
        const generation = controlGeneration;
        const controller = new AbortController();
        controlController = controller;
        controlReport(`正在发送：${labels[command]}…`);
        try {
            const response = await request("/api/control", {
                method: "POST", headers: { "Content-Type": "application/x-www-form-urlencoded", Accept: "application/json" },
                body: new URLSearchParams({ command }).toString(),
            }, controller);
            if (generation !== controlGeneration)
                return;
            if (response.status === 401 || response.status === 403) {
                state = "unpaired";
                dropQueue();
                controlReport("需要重新配对，请在电视打开「手机」", true);
            }
            else if (response.status === 409) {
                state = "waiting";
                if (command !== "cancelInput")
                    textReady = false;
                dropQueue();
                controlReport("电视应用未在前台，请在电视打开应用后重试", true);
            }
            else if (response.status === 429) {
                dropQueue();
                controlReport("电视正忙，请稍后重试", true);
            }
            else {
                if (!response.ok || !acknowledged(response.data))
                    throw new Error("confirmation");
                confirmed = true;
                controlReport(`电视已确认：${labels[command]}`);
            }
        }
        catch {
            if (generation === controlGeneration) {
                dropQueue();
                state = "offline";
                controlReport("未确认收到，请检查电视后重试", true);
            }
        }
        finally {
            item.done?.(confirmed && generation === controlGeneration);
            controlling = false;
            controlController = undefined;
            render();
            schedulePoll();
            if (state === "ready" && !document.hidden)
                void processQueue();
        }
    }
    async function dispatchCommand(command) {
        if (state !== "ready" || document.hidden)
            return;
        if (command === "mute" && !muteSupported) {
            controlReport("此电视不支持静音", true);
            return;
        }
        // Include taps awaiting a text flush in the bound, not only queued network calls.
        if (queue.length + Number(controlling) + waitingTaps >= 8) {
            controlReport("操作较快，请等待电视响应后再点按", true);
            return;
        }
        waitingTaps += 1;
        const generation = lifecycleGeneration;
        try {
            if (textReady && (dirty || composing || sending)) {
                if (composing) {
                    input.blur();
                    composing = false;
                    dirty = input.value !== syncedText;
                }
                if (!await flushText())
                    return;
            }
            if (generation !== lifecycleGeneration || state !== "ready" || document.hidden)
                return;
            queue.push({ command });
            void processQueue();
        }
        finally {
            waitingTaps -= 1;
        }
    }
    for (const { command, button } of buttons)
        button.addEventListener("click", () => void dispatchCommand(command));
    const pointers = new Set();
    let gesture;
    let suppressGesture = false;
    function stopGesture() {
        gesture = undefined;
        touchpad.dataset.pressed = "false";
    }
    function setControlMode(mode) {
        controlMode = mode;
        stopGesture();
        pointers.clear();
        suppressGesture = false;
        render();
    }
    modeTouch.addEventListener("click", () => setControlMode("touch"));
    modeDirection.addEventListener("click", () => setControlMode("direction"));
    touchpad.addEventListener("pointerdown", event => {
        if (event.pointerType === "mouse" && event.button !== 0)
            return;
        pointers.add(event.pointerId);
        try {
            touchpad.setPointerCapture(event.pointerId);
        }
        catch {
            suppressGesture = true;
            stopGesture();
            return;
        }
        if (pointers.size > 1 || event.isPrimary === false) {
            suppressGesture = true;
            stopGesture();
            return;
        }
        if (state !== "ready" || document.hidden || suppressGesture || controlMode !== "touch")
            return;
        event.preventDefault();
        gesture = { id: event.pointerId, startX: event.clientX, startY: event.clientY, x: event.clientX, y: event.clientY, residualX: 0, residualY: 0, started: Date.now(), dragged: false, axis: "x" };
        touchpad.dataset.pressed = "true";
    });
    touchpad.addEventListener("pointermove", event => {
        if (!gesture || gesture.id !== event.pointerId || suppressGesture)
            return;
        event.preventDefault();
        const current = gesture;
        current.residualX += event.clientX - current.x;
        current.residualY += event.clientY - current.y;
        current.x = event.clientX;
        current.y = event.clientY;
        const distance = Math.hypot(event.clientX - current.startX, event.clientY - current.startY);
        let threshold = 44;
        if (!current.dragged) {
            if (distance < 14)
                return;
            // Crossing the intent threshold permanently disqualifies this gesture as a tap.
            current.dragged = true;
            current.axis = Math.abs(current.residualX) >= Math.abs(current.residualY) ? "x" : "y";
            threshold = Math.min(14, Math.max(Math.abs(current.residualX), Math.abs(current.residualY)));
        }
        const primary = current.axis === "x" ? current.residualX : current.residualY;
        const secondary = current.axis === "x" ? current.residualY : current.residualX;
        if (Math.abs(secondary) >= threshold && Math.abs(secondary) > Math.abs(primary) * 1.4)
            current.axis = current.axis === "x" ? "y" : "x";
        let travel = current.axis === "x" ? current.residualX : current.residualY;
        let emitted = false;
        // Bound each event too: an extreme coordinate jump cannot allocate an unbounded backlog.
        for (let steps = 0; Math.abs(travel) >= threshold && steps < 8; steps++) {
            emitted = true;
            const sign = Math.sign(travel);
            void dispatchCommand(current.axis === "x" ? sign > 0 ? "right" : "left" : sign > 0 ? "down" : "up");
            travel -= sign * threshold;
            threshold = 44;
        }
        if (current.axis === "x") {
            current.residualX = travel;
            if (emitted)
                current.residualY = 0;
        }
        else {
            current.residualY = travel;
            if (emitted)
                current.residualX = 0;
        }
    });
    function endPointer(event, cancelled) {
        const current = gesture;
        const tap = !cancelled && !suppressGesture && current?.id === event.pointerId && !current.dragged && Date.now() - current.started <= 500 && Math.hypot(event.clientX - current.startX, event.clientY - current.startY) < 14;
        pointers.delete(event.pointerId);
        if (current?.id === event.pointerId || cancelled)
            stopGesture();
        if (cancelled)
            suppressGesture = pointers.size > 0;
        if (pointers.size === 0)
            suppressGesture = false;
        if (tap) {
            event.preventDefault();
            void dispatchCommand("ok");
        }
    }
    touchpad.addEventListener("pointerup", event => endPointer(event, false));
    touchpad.addEventListener("pointercancel", event => endPointer(event, true));
    touchpad.addEventListener("lostpointercapture", event => { if (gesture?.id === event.pointerId) {
        suppressGesture = pointers.size > 0;
        stopGesture();
    } });
    window.addEventListener("pointerup", event => {
        if (!gesture) {
            pointers.delete(event.pointerId);
            if (pointers.size === 0)
                suppressGesture = false;
        }
    });
    touchpad.addEventListener("keydown", event => {
        const command = { ArrowUp: "up", ArrowDown: "down", ArrowLeft: "left", ArrowRight: "right", Enter: "ok", " ": "ok" }[event.key];
        if (command && !event.repeat) {
            event.preventDefault();
            void dispatchCommand(command);
        }
    });
    function deviceReport(message, error = false) {
        deviceFeedback.textContent = message;
        deviceFeedback.dataset.error = String(error);
    }
    async function loadDeviceName() {
        if (nameLoading || nameSaving)
            return;
        nameLoading = true;
        render();
        try {
            const response = await request("/api/pairing/device", { headers: { Accept: "application/json" } }, new AbortController());
            if (response.status === 401 || response.status === 403) {
                state = "unpaired";
                cancelControls();
                deviceReport("需要重新配对，请在电视打开「手机」", true);
            }
            else {
                const data = response.data;
                if (!response.ok || !data || typeof data !== "object" || !("name" in data) || typeof data.name !== "string")
                    throw new Error("device");
                // Reconnection must not overwrite an unsaved name edited on the phone.
                if (!nameDirty)
                    deviceName.value = data.name;
            }
        }
        catch {
            deviceReport("暂时无法读取设备名称，可稍后重新连接或填写名称保存", true);
        }
        finally {
            nameLoading = false;
            render();
        }
    }
    deviceName.addEventListener("input", () => { nameDirty = true; deviceReport(""); render(); });
    deviceForm.addEventListener("submit", async (event) => {
        event.preventDefault();
        if (nameLoading || nameSaving || (state !== "ready" && state !== "waiting"))
            return;
        const name = deviceName.value.trim();
        if (!name || name.length > 64) {
            deviceReport("请输入 1 至 64 个字符的设备名称", true);
            return;
        }
        nameSaving = true;
        nameDirty = true;
        deviceReport("正在保存…");
        render();
        try {
            const response = await request("/api/pairing/name", {
                method: "POST", headers: { "Content-Type": "application/x-www-form-urlencoded", Accept: "application/json" },
                body: new URLSearchParams({ name }).toString(),
            }, new AbortController());
            if (response.status === 401 || response.status === 403) {
                state = "unpaired";
                cancelControls();
                deviceReport("需要重新配对，请在电视打开「手机」", true);
            }
            else if (response.status === 400 || response.status === 413)
                deviceReport("请输入 1 至 64 个字符的设备名称", true);
            else if (response.status === 429)
                deviceReport("电视正忙，请稍后重试", true);
            else {
                if (!response.ok || !acknowledged(response.data))
                    throw new Error("confirmation");
                nameDirty = false;
                deviceName.value = name;
                deviceReport("设备名称已更新");
            }
        }
        catch {
            state = "offline";
            cancelControls();
            deviceReport("未确认保存，请检查电视后重试", true);
        }
        finally {
            nameSaving = false;
            render();
            schedulePoll();
        }
    });
    repair.addEventListener("click", () => {
        if ((input.value || nameDirty) && !window.confirm("重新配对会清空未发送的文字与未保存的设备名称，是否继续？"))
            return;
        window.location.reload();
    });
    function scheduleSync() {
        window.clearTimeout(syncTimer);
        if (!composing && dirty && !document.hidden && textReady && state === "ready")
            syncTimer = window.setTimeout(() => void flushText(), 180);
    }
    function invalidateEditor() {
        lifecycleGeneration += 1;
        window.clearTimeout(syncTimer);
        syncController?.abort();
        syncController = undefined;
        syncPromise = undefined;
        sending = false;
        actionPending = false;
    }
    async function syncText(generation) {
        let conflicts = 0;
        while (dirty) {
            if (composing || !textReady || state !== "ready" || document.hidden || input.value.length > 200 || revision < 0)
                return false;
            cancelStatus();
            const text = input.value;
            syncController = new AbortController();
            sending = true;
            render();
            try {
                const response = await request("/input", {
                    method: "POST", headers: { "Content-Type": "application/x-www-form-urlencoded", Accept: "application/json" },
                    body: new URLSearchParams({ text, revision: String(revision), ...(sessionId ? { sessionId } : {}) }).toString(),
                }, syncController);
                if (generation !== lifecycleGeneration || document.hidden)
                    return false;
                if (response.status === 401 || response.status === 403) {
                    state = "unpaired";
                    cancelControls();
                    report("需要重新配对，请在电视打开「手机」", true);
                    return false;
                }
                if (response.status === 409) {
                    const current = response.data;
                    if (!current || typeof current !== "object" || !("text" in current) || typeof current.text !== "string" || !("revision" in current) || !Number.isSafeInteger(current.revision) || current.revision < 0) {
                        // A bodyless 409 means editor availability changed, not a revision conflict.
                        // Refresh visibility, but never replay this draft into a newly focused editor.
                        sending = false;
                        await poll(true);
                        if (generation === lifecycleGeneration)
                            report("电视输入状态已变化，请重试", true);
                        return false;
                    }
                    // Legacy servers without an id only expose restarts through a canonical conflict.
                    if ("sessionId" in current) {
                        if (typeof current.sessionId !== "string" || !current.sessionId)
                            throw new Error("session");
                        if (current.sessionId === sessionId && current.revision < revision)
                            throw new Error("revision");
                        sessionId = current.sessionId;
                    }
                    else if (sessionId)
                        throw new Error("session");
                    revision = current.revision;
                    syncedText = current.text;
                    if (!composing && input.value === current.text)
                        dirty = false;
                    if (++conflicts > 1) {
                        report("同步冲突，请继续编辑或重试", true);
                        return false;
                    }
                    report("正在同步最新文字…");
                    continue;
                }
                if (response.status === 429) {
                    report("电视正忙，请稍后重试", true);
                    return false;
                }
                if (response.status === 400 || response.status === 413) {
                    report("内容过长或格式无效，最多 200 个字符", true);
                    return false;
                }
                const data = response.data;
                if (!response.ok || !acknowledged(data) || !data || typeof data !== "object" || !("text" in data) || typeof data.text !== "string" || !("revision" in data) || !Number.isSafeInteger(data.revision) || data.revision < revision)
                    throw new Error("confirmation");
                if (sessionId && (!("sessionId" in data) || data.sessionId !== sessionId))
                    throw new Error("session");
                revision = data.revision;
                syncedText = data.text;
                dirty = composing || input.value !== text;
                if (!dirty && input.value !== data.text)
                    input.value = data.text;
                report(dirty ? "正在同步最新文字…" : "已同步到电视");
            }
            catch {
                if (generation !== lifecycleGeneration || document.hidden)
                    return false;
                state = "offline";
                cancelControls();
                report("未确认收到，请检查电视后重试", true);
                return false;
            }
            finally {
                if (generation === lifecycleGeneration) {
                    syncController = undefined;
                    sending = false;
                    render();
                    schedulePoll();
                }
            }
        }
        return true;
    }
    function flushText() {
        window.clearTimeout(syncTimer);
        // One writer coalesces arbitrary keystrokes into one pending latest value.
        if (!syncPromise) {
            const generation = lifecycleGeneration;
            syncPromise = syncText(generation).finally(() => {
                if (generation === lifecycleGeneration)
                    syncPromise = undefined;
            });
        }
        return syncPromise;
    }
    input.addEventListener("compositionstart", () => { composing = true; window.clearTimeout(syncTimer); render(); });
    input.addEventListener("compositionend", () => { composing = false; dirty = input.value !== syncedText; render(); scheduleSync(); });
    input.addEventListener("input", () => { dirty = input.value !== syncedText || sending; report(""); render(); scheduleSync(); });
    clear.addEventListener("click", () => {
        if (actionPending || state !== "ready" || !textReady)
            return;
        composing = false;
        input.value = "";
        dirty = true;
        render();
        input.focus({ preventScroll: true });
        void flushText();
    });
    async function finishEditor(command) {
        if (actionPending || (composing && command !== "cancelInput") || state !== "ready" || !textReady || document.hidden)
            return;
        if (command === "ok" && input.value.length > 200) {
            report("内容过长，请缩短至 200 个字符以内", true);
            return;
        }
        if (command === "cancelInput") {
            // Cancelling must work even if text synchronization is conflicted or pending.
            invalidateEditor();
        }
        const generation = lifecycleGeneration;
        actionPending = true;
        render();
        try {
            if (command === "ok" && !await flushText())
                return;
            if (generation !== lifecycleGeneration)
                return;
            if (queue.length + Number(controlling) >= 8) {
                report("请等待遥控操作完成后重试", true);
                return;
            }
            const confirmed = await new Promise(done => { queue.push({ command, done }); void processQueue(); });
            if (generation !== lifecycleGeneration)
                return;
            if (confirmed) {
                if (command === "cancelInput") {
                    textReady = false;
                    dirty = false;
                    composing = false;
                    input.blur();
                }
                report(command === "cancelInput" ? "已结束输入" : "电视已确认搜索");
            }
            else
                report("未确认操作，请重试", true);
        }
        finally {
            if (generation === lifecycleGeneration) {
                actionPending = false;
                render();
                schedulePoll();
            }
        }
    }
    cancel.addEventListener("click", () => void finishEditor("cancelInput"));
    form.addEventListener("submit", async (event) => { event.preventDefault(); await finishEditor("ok"); });
    input.addEventListener("keydown", event => {
        if (event.key === "Enter" && !event.shiftKey && !event.isComposing && !composing) {
            event.preventDefault();
            void finishEditor("ok");
        }
    });
    document.addEventListener("visibilitychange", () => {
        invalidateEditor();
        cancelStatus();
        if (document.hidden) {
            cancelControls();
            stopGesture();
            pointers.clear();
            suppressGesture = false;
        }
        state = "checking";
        render();
        if (!document.hidden)
            void poll();
    });
    window.addEventListener("offline", () => {
        invalidateEditor();
        stopGesture();
        pointers.clear();
        suppressGesture = false;
        cancelStatus();
        cancelControls();
        state = "offline";
        render();
        schedulePoll();
    });
    window.addEventListener("online", () => { window.clearTimeout(pollTimer); void poll(); });
    render();
    void poll();
})();

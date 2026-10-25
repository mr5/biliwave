"use strict";
(() => {
    const element = (id) => document.querySelector(id);
    const form = element("#input-form");
    const input = element("#text");
    const send = element("#send");
    const clear = element("#clear");
    const count = element("#count");
    const feedback = element("#feedback");
    const connection = element("#connection");
    const panel = element(".connection");
    const inputState = element("#input-state");
    const repair = element("#repair");
    const controlFeedback = element("#control-feedback");
    const deviceForm = element("#device-form");
    const deviceName = element("#device-name");
    const saveName = element("#save-name");
    const deviceFeedback = element("#device-feedback");
    let nameLoading = false;
    let nameSaving = false;
    let nameDirty = false;
    const commands = ["up", "down", "left", "right", "ok", "back", "playPause", "menu"];
    const buttons = commands.map(command => ({ command, button: element(`#${command}`) }));
    const labels = { up: "向上", down: "向下", left: "向左", right: "向右", ok: "确认", back: "返回", playPause: "播放 / 暂停", menu: "菜单" };
    const messages = {
        checking: "正在连接电视…", ready: "应用已连接，可遥控", waiting: "电视应用未在前台，暂不可遥控",
        unpaired: "需要重新配对，请在电视打开「手机」", offline: "与电视连接已断开，正在尝试重新连接…",
    };
    let state = "checking";
    let textReady = false;
    let sending = false;
    let polling = false;
    let controlling = false;
    let pollTimer;
    let statusController;
    let statusGeneration = 0;
    let controlController;
    let controlGeneration = 0;
    const queue = [];
    function render() {
        connection.textContent = messages[state];
        panel.dataset.state = state;
        send.disabled = sending || state !== "ready" || !textReady || input.value.length > 200;
        send.textContent = sending ? "正在发送…" : "发送到电视";
        inputState.textContent = state === "ready" ? (textReady ? "可以发送文字到电视搜索框" : "当前不在搜索页，暂不能发送文字") : "连接电视并进入搜索页后可发送文字";
        repair.hidden = state !== "unpaired";
        const connected = state === "ready" || state === "waiting";
        deviceName.disabled = !connected || nameSaving;
        saveName.disabled = !connected || nameLoading || nameSaving || !deviceName.value.trim() || deviceName.value.trim().length > 64;
        saveName.textContent = nameSaving ? "正在保存…" : "保存设备名称";
        for (const { button } of buttons)
            button.disabled = state !== "ready" || document.hidden;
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
            const data = response.ok ? await response.json() : undefined;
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
            pollTimer = window.setTimeout(() => void poll(), state === "checking" ? 0 : 1000);
    }
    function cancelControls() {
        queue.length = 0;
        controlGeneration += 1;
        if (controlController) {
            controlController.abort();
            controlReport("未确认收到，请检查电视后重试", true);
        }
    }
    async function poll() {
        if (polling || sending || controlling || document.hidden)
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
                textReady = data.ready;
                state = data.controlReady ? "ready" : "waiting";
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
        const command = queue.shift();
        if (!command)
            return;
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
                queue.length = 0;
                controlReport("需要重新配对，请在电视打开「手机」", true);
            }
            else if (response.status === 409) {
                state = "waiting";
                textReady = false;
                queue.length = 0;
                controlReport("电视应用未在前台，请在电视打开应用后重试", true);
            }
            else if (response.status === 429) {
                queue.length = 0;
                controlReport("电视正忙，请稍后重试", true);
            }
            else {
                if (!response.ok || !acknowledged(response.data))
                    throw new Error("confirmation");
                controlReport(`电视已确认：${labels[command]}`);
            }
        }
        catch {
            if (generation === controlGeneration) {
                queue.length = 0;
                state = "offline";
                controlReport("未确认收到，请检查电视后重试", true);
            }
        }
        finally {
            controlling = false;
            controlController = undefined;
            render();
            schedulePoll();
            if (state === "ready" && !document.hidden)
                void processQueue();
        }
    }
    for (const { command, button } of buttons)
        button.addEventListener("click", () => {
            if (state !== "ready" || document.hidden)
                return;
            // Limit outstanding taps so a stalled connection cannot replay a long backlog.
            if (queue.length + Number(controlling) >= 8) {
                controlReport("操作较快，请等待电视响应后再点按", true);
                return;
            }
            queue.push(command);
            void processQueue();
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
    input.addEventListener("input", () => { report(""); render(); });
    clear.addEventListener("click", () => { input.value = ""; report("文字已清空，发送后同步到电视"); render(); input.focus(); });
    form.addEventListener("submit", async (event) => {
        event.preventDefault();
        if (sending || state !== "ready" || !textReady)
            return;
        if (input.value.length > 200) {
            report("内容过长，请缩短至 200 个字符以内", true);
            return;
        }
        cancelStatus();
        sending = true;
        const text = input.value;
        report("正在等待电视确认…");
        render();
        const controller = new AbortController();
        try {
            const response = await request("/input", {
                method: "POST", headers: { "Content-Type": "application/x-www-form-urlencoded", Accept: "application/json" },
                body: new URLSearchParams({ text }).toString(),
            }, controller);
            if (response.status === 401 || response.status === 403) {
                state = "unpaired";
                cancelControls();
                report("请在电视打开「手机」，重新配对后再发送", true);
            }
            else if (response.status === 409) {
                textReady = false;
                report("电视当前不可输入，请打开电视搜索页后重试", true);
            }
            else if (response.status === 429)
                report("电视正忙，请稍后重试", true);
            else if (response.status === 503)
                report("未确认收到，请检查电视后重试", true);
            else if (response.status === 400 || response.status === 413)
                report("内容过长或格式无效，请缩短至 200 个字符以内后重试", true);
            else {
                if (!response.ok || !acknowledged(response.data))
                    throw new Error("confirmation");
                report(text === "" ? "电视输入框已清空" : "已同步到电视，请用确认键搜索");
            }
        }
        catch {
            state = "offline";
            cancelControls();
            report("未确认收到，请检查电视后重试", true);
        }
        finally {
            sending = false;
            render();
            schedulePoll();
        }
    });
    document.addEventListener("visibilitychange", () => {
        cancelStatus();
        if (document.hidden)
            cancelControls();
        state = "checking";
        render();
        if (!document.hidden)
            void poll();
    });
    window.addEventListener("offline", () => { cancelStatus(); cancelControls(); state = "offline"; render(); schedulePoll(); });
    window.addEventListener("online", () => { window.clearTimeout(pollTimer); void poll(); });
    render();
    void poll();
})();

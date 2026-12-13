# 参与 BiliWave

不用会编程也能参与。你可以[反馈问题](https://github.com/mr5/biliwave/issues/new?template=bug_report.yml)、[提出建议](https://github.com/mr5/biliwave/issues/new?template=feature_request.yml)，或指出[使用指南](docs/GUIDE.md)里哪一步不清楚。

## 报告问题

说明使用的设备、从哪个页面进入、做了什么以及随后发生了什么。只有某个视频会出错时，请附标题或 BV 号。偶发问题也欢迎反馈。无需录屏或提交整份日志。账号安全和隐私风险见[安全反馈](SECURITY.md)。

## 修改代码或文档

1. 在自己的分支上完成一件事。提交信息采用 `type(scope): 简述`。涉及大范围交互变化时，建议先用 Issue 说明场景。
2. 按[开发指南](docs/DEVELOPMENT.md)运行相关检查。文档修改请打开链接核对目标。界面修改请检查电视焦点与返回，涉及旧系统兼容时同时确认主版体验。
3. 提交合并请求时说明改动原因、验证方法、系统版本及未覆盖的情况。截图请遮挡账号、二维码和设备地址。新增功能和缺陷修复需附测试。首次检出后可运行 `./check install-hooks`。推送前用 [统一检查入口](docs/DEVELOPMENT.md#统一检查入口) 验证改动。PR 默认轻量检查，添加 `full-qa` 标签可复查 Android 测试和模拟器交互。

请只提交自己有权提供的内容。新引入的代码、字体、图标或库需要注明来源和许可。项目源码沿用 [MIT](LICENSE)，另有许可的内容见[第三方声明](THIRD_PARTY_NOTICES.md)。勿提交签名、凭证、完整日志、安装包或宣传视频。

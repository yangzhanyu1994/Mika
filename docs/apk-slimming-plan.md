# Android 发布包瘦身：第一阶段

## 构建边界

- `release` 与 `forkRelease` 使用 R8 优化、混淆和资源裁剪。调试、日志和性能分析构建仍不混淆。
- 按 `AppLanguage` 和实际资源目录保留英文默认值、简繁中文、阿拉伯语、波斯语、日语、韩语、西班牙语、葡萄牙语、俄语、印尼语和土耳其语。新增翻译时同步核对 `resourceConfigurations`、资源目录和系统语言选择器。
- 保留离线 OCR、语音 JNI、内置运行环境、独立进程入口、AIDL 接口与序列化格式。不能为达到体积目标移除能力或放开全局缺类警告。
- Fork 的三个签名验收测试从独立 APK 调用应用代码。无论是否同时构建测试包，应用使用相同的 `proguard-fork-api.pro`；只影响测试 APK 的规则另放在 `proguard-instrumentation.pro`。

## 权限核对

短信登录使用 `RECEIVE_SMS`，只在用户开启且任务等待验证码时监听新短信。另一个功能“手机数据”通过 `AndroidPhoneData` 读取列表和会话、发送短信，还支持对记录的插入、标记已读和删除。读取和发送分别需要 `READ_SMS` 和 `SEND_SMS`；修改记录另受系统写入限制。保留原有权限声明与授权流程，不新增权限，也不把登录授权等同于读取历史短信的授权。

## 验收

1. 不提供发布密钥时运行以下命令。第一条验证并行编译与未签名构建；第二条单独执行，避免 ABI 拆分改变调试包文件名。

   ```sh
   ./gradlew :app:assembleForkRelease -PmikaBackendThreads=2 --stacktrace
   ./gradlew :app:testDebugUnitTest --stacktrace
   ```

2. 检查 `app/build/outputs/mapping/forkRelease/mapping.txt` 和两种 APK，记录 ARM64 实际字节数，与同一批未裁剪基线按相同 ABI、签名方式、版本参数比较。85–95 MB 是目标，不是验收结果。每次正式发布单独保管对应的映射，勿打进 APK。
3. 用临时测试签名和 `-PmikaReleaseSmoke` 同时构建 `:app:assembleForkRelease`、`:app:assembleForkReleaseAndroidTest`。用 `tools/release/verify-task-run.sh` 核对签名、两种包的 DEX 一致性和 Android 16 任务、通话界面、加密记忆回归。测试签名不能用于发布或覆盖正式包。
4. 三星真机仍要验证正式签名包的无障碍、内置助手和 Shizuku、语音、OCR、小应用、模型对话、备份导入导出及跨版本恢复。使用模拟数据，不发送真实短信或拨打电话。模拟器结果不能替代此项。

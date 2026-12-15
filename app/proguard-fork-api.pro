# verify-task-run.sh 的测试 APK 同应用分开编译，应用的 R8 看不到测试侧的调用。
# 只保留签名包测试所需的接口；不把测试实现、脚本模型或测试依赖打进应用。

# TaskStartupDeviceTest：在运行中的正式服务上替换并恢复模型工厂。
-keep,includedescriptorclasses class com.wangzan101.mika.MikaApp { public *** getTaskState(); public *** getTasks(); }
-keep,includedescriptorclasses class com.wangzan101.mika.task.TaskEnvironment* { public *; }
-keep,includedescriptorclasses class com.wangzan101.mika.task.TaskCenterState { public *; }
-keep,includedescriptorclasses class com.wangzan101.mika.task.TaskRun { public *** getState(); }
-keep,includedescriptorclasses class com.wangzan101.mika.task.TaskService { public static *** Companion; }
-keep,includedescriptorclasses class com.wangzan101.mika.task.TaskService$Companion { public *** start*(...); public *** cancel*(...); }
-keep,includedescriptorclasses class com.wangzan101.mika.core.agent.TaskState* { public *; }
-keep,includedescriptorclasses class com.wangzan101.mika.core.model.ChatModel* { public *; }
-keep,includedescriptorclasses class com.wangzan101.mika.core.model.Capabilities { public *; }
-keep,includedescriptorclasses class com.wangzan101.mika.core.model.ModelReply { public *; }
-keep,includedescriptorclasses class com.wangzan101.mika.core.model.ModelSession { public *; }
-keep,includedescriptorclasses class com.wangzan101.mika.core.model.Part* { public *; }
-keep,includedescriptorclasses class com.wangzan101.mika.core.model.StopReason { public *; }
-keep,includedescriptorclasses class com.wangzan101.mika.core.prompt.Prompts { public *; }
-keep,includedescriptorclasses class com.wangzan101.mika.core.verify.Verifier { public static *** Companion; }
-keep,includedescriptorclasses class com.wangzan101.mika.core.verify.Verifier$Companion { public *** getPROMPT(); }

# MikaVoiceCallDeviceTest：直接组合通话 UI，测试中断与超时，不外呼。
-keep,includedescriptorclasses class com.wangzan101.mika.R$string {
    public static int calls_connecting;
    public static int cancel;
    public static int done;
    public static int mika_voice_call_connection_lost;
    public static int retry;
    public static int mika_voice_call_speak;
    public static int assistant_searching;
    public static int progress_calling_mcp;
    public static int mika_voice_call_mika_speaking;
    public static int calls_hangup;
    public static int mika_voice_call;
    public static int mika_voice_call_time_limit;
}
-keep,includedescriptorclasses class com.wangzan101.mika.ui.theme.ThemeKt { public *** MikaTheme(...); }
-keep,includedescriptorclasses class com.wangzan101.mika.ui.MikaVoiceCallDialogKt { public *** MikaVoiceCallDialog(...); }
-keep,includedescriptorclasses class com.wangzan101.mika.ui.VoiceCallProgress { public *; }
-keep,includedescriptorclasses class com.wangzan101.mika.ui.OrbMotion { public *; }
-keep,includedescriptorclasses class com.wangzan101.mika.calls.MikaVoiceCall$TimeLimitReached { public *; }
-keep,includedescriptorclasses class com.wangzan101.mika.calls.VoiceCallLevels { public *; }
-keep,includedescriptorclasses class com.wangzan101.mika.calls.VoiceCallSpeakerSample { public *; }

# PersonalMemoryDeviceTest：读取旧版加密记录并验证删除后的行为。
-keep,includedescriptorclasses class com.wangzan101.mika.settings.KeyCipherKt { public *** KeystoreKeyCipher(...); }
-keep,includedescriptorclasses class com.wangzan101.mika.settings.KeyCipher { public *; }
-keep,includedescriptorclasses class com.wangzan101.mika.memory.EncryptedMemoryFile { public *; }
-keep,includedescriptorclasses class com.wangzan101.mika.core.memory.Memory* { public *; }

# 独立测试 APK的 Kotlin、协程、Compose 测试库复用应用提供的运行时类。
# 保留其公共 ABI；不对整个应用或 Compose Material/Foundation 禁用裁剪。
-keep,allowoptimization class kotlin.** { public *; protected *; }
# The separate test APK subclasses CoroutineScope/JobSupport internals. R8 cannot
# see those subclasses, so shared methods must not be finalized or rewritten.
-keep class kotlinx.coroutines.** { public *; protected *; }
# Compose UI Test is a separately compiled consumer of the activity/Compose host.
# Keep the public and protected host ABI (including view-tree owners and lifecycle
# callbacks) stable without retaining Material, Foundation or test-only libraries.
-keep class androidx.compose.runtime.** { public *; protected *; }
-keep class androidx.compose.ui.** { public *; protected *; }
-keep class androidx.activity.** { public *; protected *; }
-keep class androidx.lifecycle.** { public *; protected *; }
-keep class androidx.savedstate.** { public *; protected *; }

# AndroidJUnitRunner shares the app's AndroidX tracing library. Preserve its entry
# point in the tested APK so the separate instrumentation APK can start.
-keep,allowoptimization class androidx.tracing.Trace { public *; }

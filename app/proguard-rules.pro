# Kotlin 运行时注解、命名 companion 和生成的序列化器。依赖自身的 consumer rules 仍然生效。
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeInvisibleAnnotations,AnnotationDefault
-keep,allowoptimization class com.wangzan101.mika.**$$serializer { *; }
-keepclassmembers class com.wangzan101.mika.** {
    static *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
# Protobuf Lite 的 schema 通过字段名称反射访问消息（包含 trace 导出）。
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite { <fields>; }

# app_process 从字符串启动的入口不在清单中。Shizuku 通过独立进程实例化服务。
-keep class com.wangzan101.mika.shell.HelperMain {
    public static void main(java.lang.String[]);
}
-keep class com.wangzan101.mika.cap.phone.shell.ShizukuShellUserService { *; }
-keep class com.wangzan101.mika.shell.IMikaShell** { *; }
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.server.** { *; }

# JNI 按类名和字段查找音频配置、回调和返回对象；OCR 通过注册表和 JNI 载入。
-keep class com.k2fsa.sherpa.onnx.** { *; }
-keep class com.google.mlkit.** { *; }
-keepclasseswithmembernames,includedescriptorclasses class * { native <methods>; }

# 通过 WebView 调用的接口与 WorkManager 持久化的任务名。
-keepclassmembers class com.wangzan101.mika.** {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.wangzan101.mika.** extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

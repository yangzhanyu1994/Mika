# am instrument -e class 逐个按全名查找。仅针对测试 APK，不改变应用的压缩配置。
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep class androidx.test.runner.AndroidJUnitRunner { *; }
-keep class com.wangzan101.mika.task.TaskStartupDeviceTest { *; }
-keep class com.wangzan101.mika.ui.MikaVoiceCallDeviceTest { *; }
-keep class com.wangzan101.mika.memory.PersonalMemoryDeviceTest { *; }
-keepclassmembers class * {
    @org.junit.Test <methods>;
    @org.junit.Rule <methods>;
    @org.junit.Rule <fields>;
}

# The module entry point is named in META-INF/xposed/java_init.list, so it must keep its name.
-keep class com.kooritea.fcmfix.XposedMain { *; }

# Hook classes are instantiated from XposedMain and their group names end up in logcat and in
# the status page; keeping them whole also keeps the reflective plumbing predictable.
-keep class com.kooritea.fcmfix.xposed.** { *; }

# The libxposed API/interface/service classes are resolved by the framework at load time.
-keep class io.github.libxposed.** { *; }
-keep interface io.github.libxposed.** { *; }
-dontwarn io.github.libxposed.**

# The in-tree shim mirrors that API surface and is called from the hook classes.
-keep class com.kooritea.fcmfix.libxposed.** { *; }

# Stack traces in issue reports stay readable.
-keepattributes SourceFile,LineNumberTable

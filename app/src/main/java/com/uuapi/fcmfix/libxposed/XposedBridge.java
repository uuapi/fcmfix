package com.uuapi.fcmfix.libxposed;

import android.content.SharedPreferences;
import android.util.Log;

import com.uuapi.fcmfix.util.DiagnosticLogLimiter;
import com.uuapi.fcmfix.util.LogRing;

import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;


import io.github.libxposed.api.XposedInterface;

public final class XposedBridge {

    private static XposedInterface xposedInterface;
    private static final Map<Member, List<XC_MethodHook>> HOOKS = new ConcurrentHashMap<>();
    /** The one interceptor chain installed per member, so the second group hooks into it too. */
    private static final Map<Member, XposedInterface.HookHandle> CHAINS = new ConcurrentHashMap<>();
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss");
    /** This process's recent module log lines, for the in-app status query's export. */
    private static final LogRing RECENT = new LogRing(1000);

    /** Rate-limits callback error lines so a hook failing on every invocation cannot flood. */
    private static final DiagnosticLogLimiter ERROR_LIMITER = new DiagnosticLogLimiter();
    /** Callback failures in this process: the "installed but broken on this firmware" signal. */
    private static final java.util.concurrent.atomic.AtomicInteger CALLBACK_ERRORS =
            new java.util.concurrent.atomic.AtomicInteger();

    private XposedBridge() {
    }

    /** One module callback failed: log it (logcat + in-app report) and keep the host behavior. */
    private static void logCallbackError(Member member, String phase, Throwable error) {
        CALLBACK_ERRORS.incrementAndGet();
        StackTraceElement[] stack = error.getStackTrace();
        String where = stack.length > 0 ? " at " + stack[0] : "";
        String filtered = ERROR_LIMITER.filter(
                "[fcmfix] " + phase + "HookedMethod error in " + member + ": " + error + where,
                android.os.SystemClock.elapsedRealtime());
        if (filtered != null) log(filtered);
    }

    public static void init(XposedInterface xposed) {
        xposedInterface = xposed;
    }

    public static void log(String text) {
        android.util.Log.i("fcmfix", text);
        RECENT.add(LocalDateTime.now().format(TIME) + " " + text);
    }

    /** This process's recent module log lines, oldest first. */
    public static ArrayList<String> recentLogs() {
        return RECENT.snapshot();
    }

    /** How many hook callbacks failed in this process since it started. */
    public static int callbackErrors() {
        return CALLBACK_ERRORS.get();
    }

    public static SharedPreferences getRemotePreferences(String group) {
        ensureInit();
        return xposedInterface.getRemotePreferences(group);
    }

    public static XC_MethodHook.Unhook hookMethod(Member member, XC_MethodHook callback) {
        ensureInit();
        if (!(member instanceof Method) && !(member instanceof Constructor<?>)) {
            throw new IllegalArgumentException("Only Method/Constructor can be hooked");
        }

        // Exactly one interceptor per member, dispatching to every callback registered for it.
        // Installing one chain per hookMethod call broke that: OplusProxyFix and
        // OplusGoogleServiceFix both hook the Hans GMS getters (registerGmsRestrictObserver,
        // updateGmsRestrict, isGoogleRestricInfoOn), so those members got two chains. The outer
        // chain ran the shared callback list, short-circuited, and the inner chain never ran — both
        // groups still reported themselves active, so the status page claimed a bypass that was not
        // installed. A member hooked twice by *conditional* callbacks has the mirror problem: both
        // chains dispatch the same list, so every callback runs twice per invocation.
        List<XC_MethodHook> callbacks = HOOKS.computeIfAbsent(
                member, k -> new CopyOnWriteArrayList<XC_MethodHook>());
        synchronized (callbacks) {
            callbacks.add(callback);
            if (!CHAINS.containsKey(member)) {
                CHAINS.put(member, install(member, callbacks));
            }
        }
        return callback.new Unhook(new HookHandleWrapper(member, callback));
    }

    /**
     * Installs the single interceptor for one member. The callback list is read per invocation, so
     * hooks added later (a second group, a re-hook after an unhook) are dispatched without touching
     * the chain.
     */
    private static XposedInterface.HookHandle install(Member member, List<XC_MethodHook> callbacks) {
        return xposedInterface.hook((java.lang.reflect.Executable) member)
                .intercept(chain -> {
                    XC_MethodHook.MethodHookParam param = new XC_MethodHook.MethodHookParam();
                    param.method = (Member) chain.getExecutable();
                    param.thisObject = chain.getThisObject();
                    param.args = chain.getArgs().toArray(new Object[0]);

                    if (callbacks.isEmpty()) {
                        return chain.proceed(param.args);
                    }

                    int beforeCount = 0;
                    for (XC_MethodHook hook : callbacks) {
                        try {
                            hook.beforeHookedMethod(param);
                        } catch (Throwable error) {
                            // A callback must never crash the host (system_server): on firmware
                            // drift a hard cast or field lookup can throw on every delivery, so
                            // log it rate-limited and run the original method untouched.
                            logCallbackError(member, "before", error);
                        }
                        beforeCount++;
                        if (param.isReturnEarly()) {
                            break;
                        }
                    }

                    if (!param.isReturnEarly()) {
                        try {
                            param.setResult(chain.proceed(param.args));
                        } catch (Throwable t) {
                            param.setThrowable(t);
                        }
                        param.resetReturnEarly();
                    }

                    for (int i = beforeCount - 1; i >= 0; i--) {
                        try {
                            callbacks.get(i).afterHookedMethod(param);
                        } catch (Throwable error) {
                            logCallbackError(member, "after", error);
                        }
                    }

                    if (param.hasThrowable()) {
                        throw param.getThrowable();
                    }
                    return param.getResult();
                });
    }

    /** Removes one callback; the interceptor goes away with the last one. */
    static void unhook(Member member, XC_MethodHook callback) {
        List<XC_MethodHook> callbacks = HOOKS.get(member);
        if (callbacks == null) return;
        synchronized (callbacks) {
            callbacks.remove(callback);
            if (!callbacks.isEmpty()) return;
            HOOKS.remove(member);
        }
        XposedInterface.HookHandle chain = CHAINS.remove(member);
        if (chain != null) chain.unhook();
    }

    public static Object invokeOriginalMethod(Member method, Object thisObject, Object[] args) throws Throwable {
        ensureInit();
        if (method instanceof Method) {
            Method m = (Method) method;
            XposedInterface.Invoker<?, Method> invoker = xposedInterface.getInvoker(m);
            invoker.setType(XposedInterface.Invoker.Type.ORIGIN);
            try {
                return invoker.invoke(thisObject, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }
        if (method instanceof Constructor<?>) {
            Constructor<?> c = (Constructor<?>) method;
            XposedInterface.CtorInvoker<?> invoker = xposedInterface.getInvoker(c);
            try {
                return invoker.newInstance(args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }
        throw new IllegalArgumentException("Unsupported member type: " + method);
    }

    static final class HookHandleWrapper {
        private final Member member;
        private final XC_MethodHook callback;

        HookHandleWrapper(Member member, XC_MethodHook callback) {
            this.member = member;
            this.callback = callback;
        }

        void unhook() {
            XposedBridge.unhook(member, callback);
        }
    }

    private static void ensureInit() {
        if (xposedInterface == null) {
            throw new IllegalStateException("XposedBridge not initialized");
        }
    }
}

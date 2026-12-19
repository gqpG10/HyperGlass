package dev.hyperglass;

import android.app.Activity;
import android.util.Log;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModuleInterface;
import io.github.liuran001.mmliquidglass.LiquidGlassModule;

import java.lang.reflect.Executable;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public class GlassModule extends LiquidGlassModule {
    static final String TAG = "HyperGlass";
    private static final Set<String> TARGETS = new HashSet<String>(Arrays.asList(
            "com.android.thememanager",
            "com.miui.themestore",
            "com.miui.notes",
            "com.xiaomi.market",
            "com.android.calendar",
            "com.android.deskclock",
            "com.mi.health",
            "com.android.contacts",
            "com.android.fileexplorer",
            "com.miui.securitycenter",
            "com.ss.android.ugc.aweme",
            "com.ss.android.yumme.video",
            "com.eg.android.AlipayGphone",
            "tv.danmaku.bili",
            "com.phoenix.read.oversea.gp"
    ));
    private static volatile String sProcessName;

    static boolean isTarget(String pkg) {
        return TARGETS.contains(pkg);
    }

    private static boolean isUpstreamTarget(String name) {
        return "com.tencent.mm".equals(name) || "com.tencent.mobileqq".equals(name);
    }

    public GlassModule() {
        super();
    }

    @Override
    public void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) {
        try {
            sProcessName = param.getProcessName();
            if (isUpstreamTarget(sProcessName)) {
                // Merged WeChat-LiquidGlass (mmliquidglass, MIT) handles WeChat and QQ.
                super.onModuleLoaded(param);
                return;
            }
            log(4, TAG, "module loaded process=" + sProcessName + " api=" + getApiVersion());
        } catch (Throwable t) {
            Log.w(TAG, "onModuleLoaded failed", t);
        }
    }

    @Override
    public void onPackageLoaded(XposedModuleInterface.PackageLoadedParam param) {
        try {
            String pkg = param.getPackageName();
            if (isUpstreamTarget(sProcessName) && isUpstreamTarget(pkg)) {
                super.onPackageLoaded(param);
                return;
            }
            if (!TARGETS.contains(pkg)) return;
            String proc = sProcessName;
            if (proc != null && proc.indexOf(':') >= 0 && !"com.miui.securitycenter".equals(pkg)) {
                return;
            }
            if (!param.isFirstPackage()) return;
            ClassLoader cl = param.getDefaultClassLoader();
            Log.i(TAG, "package loaded " + pkg + " process=" + proc + " first=" + param.isFirstPackage());
            installHooks();
        } catch (Throwable t) {
            Log.e(TAG, "onPackageLoaded failed", t);
            try { log(6, TAG, "onPackageLoaded failed", t); } catch (Throwable ignored) {}
        }
    }

    private void installHooks() {
        try {
            Executable resume = android.app.Instrumentation.class.getMethod(
                    "callActivityOnResume", Activity.class);
            hook(resume).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(new XposedInterface.Hooker() {
                        @Override
                        public Object intercept(XposedInterface.Chain chain) {
                            Object result;
                            try {
                                result = chain.proceed();
                            } catch (Throwable t) {
                                throw sneakyThrow(t);
                            }
                            try {
                                Object a = chain.getArg(0);
                                if (a instanceof Activity) {
                                    BarInstaller.get().onActivityResumed((Activity) a);
                                }
                            } catch (Throwable t) {
                                Log.e(TAG, "resume hook failed", t);
                            }
                            return result;
                        }
                    });
            Log.i(TAG, "hooked Instrumentation.callActivityOnResume");
        } catch (Throwable t) {
            Log.e(TAG, "could not hook Instrumentation.callActivityOnResume", t);
        }
        try {
            Executable focus = Activity.class.getMethod("onWindowFocusChanged", boolean.class);
            hook(focus).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(new XposedInterface.Hooker() {
                        @Override
                        public Object intercept(XposedInterface.Chain chain) {
                            Object result;
                            try {
                                result = chain.proceed();
                            } catch (Throwable t) {
                                throw sneakyThrow(t);
                            }
                            try {
                                Object a = chain.getThisObject();
                                Object hasFocus = chain.getArg(0);
                                if (a instanceof Activity && Boolean.TRUE.equals(hasFocus)) {
                                    BarInstaller.get().onWindowFocus((Activity) a);
                                }
                            } catch (Throwable t) {
                                Log.e(TAG, "focus hook failed", t);
                            }
                            return result;
                        }
                    });
            Log.i(TAG, "hooked Activity.onWindowFocusChanged");
        } catch (Throwable t) {
            Log.w(TAG, "could not hook Activity.onWindowFocusChanged", t);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> RuntimeException sneakyThrow(Throwable t) throws T {
        throw (T) t;
    }
}
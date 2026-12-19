package io.github.libxposed.api;

import android.content.pm.ApplicationInfo;

public interface XposedModuleInterface {
    interface ModuleLoadedParam {
        String getProcessName();
        boolean isSystemServer();
    }
    interface PackageLoadedParam {
        ApplicationInfo getApplicationInfo();
        ClassLoader getDefaultClassLoader();
        String getPackageName();
        boolean isFirstPackage();
    }
    interface PackageReadyParam extends PackageLoadedParam {}
    interface HotReloadingParam {}
    interface HotReloadedParam extends ModuleLoadedParam {}
    interface SystemServerStartingParam {}
    default void onModuleLoaded(ModuleLoadedParam param) {}
    default void onPackageLoaded(PackageLoadedParam param) {}
    default void onPackageReady(PackageReadyParam param) {}
    default void onSystemServerStarting(SystemServerStartingParam param) {}
}
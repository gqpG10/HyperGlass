package io.github.libxposed.api;

import java.lang.reflect.Executable;

public class XposedInterfaceWrapper implements XposedInterface {
    public HookBuilder hook(Executable executable) { return null; }
    public HookBuilder hookClassInitializer(Class<?> cls) { return null; }
    public String getFrameworkName() { return null; }
    public String getFrameworkVersion() { return null; }
    public long getFrameworkVersionCode() { return 0; }
    public int getApiVersion() { return 102; }
    public void log(int priority, String tag, String msg) {}
    public void log(int priority, String tag, String msg, Throwable tr) {}
    public void detach() {}
}
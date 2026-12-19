package io.github.libxposed.api;

import java.lang.reflect.Executable;

public interface XposedInterface {
    int LIB_API = 102;
    enum ExceptionMode { DEFAULT, PROTECTIVE, PASSTHROUGH }
    interface Chain {
        Object getArg(int i);
        java.util.List getArgs();
        Executable getExecutable();
        Object getThisObject();
        Object proceed();
        Object proceed(Object[] args);
        Object proceedWith(Object obj);
        Object proceedWith(Object obj, Object[] args);
    }
    interface Hooker {
        Object intercept(Chain chain);
    }
    interface HookHandle {
        void unhook();
    }
    interface HookBuilder {
        HookBuilder setExceptionMode(ExceptionMode mode);
        HookBuilder setPriority(int priority);
        HookBuilder setId(String id);
        HookHandle intercept(Hooker hooker);
    }
    HookBuilder hook(Executable executable);
    HookBuilder hookClassInitializer(Class<?> cls);
    String getFrameworkName();
    String getFrameworkVersion();
    long getFrameworkVersionCode();
    int getApiVersion();
    void log(int priority, String tag, String msg);
    void log(int priority, String tag, String msg, Throwable tr);
}
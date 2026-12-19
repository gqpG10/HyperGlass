import os, shutil, subprocess, sys, zipfile, glob
from pathlib import Path

ROOT = Path(__file__).resolve().parent
BUILD = ROOT / "build"
JDK = Path(os.environ.get("HYPERGLASS_JDK") or "D:/Android/openjdk/jdk-17.0.8.101-hotspot")
SDK = Path(os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or "D:/Android/android-sdk")
BT = SDK / "build-tools" / "34.0.0"
ANDROID_JAR = SDK / "platforms" / "android-34" / "android.jar"
D8_JAR = BT / "lib" / "d8.jar"
AAPT2 = BT / "aapt2.exe"
ZIPALIGN = BT / "zipalign.exe"
APKSIGNER = BT / "apksigner.bat"
JAVAC = JDK / "bin" / "javac.exe"
JAVA = JDK / "bin" / "java.exe"
KEYTOOL = JDK / "bin" / "keytool.exe"
KEYS = BUILD / "hyperglass.keystore"
VENDOR_DEX = ROOT / "vendor" / "mmliquidglass.dex"

def run(args, **kw):
    print("$", " ".join(str(a) for a in args))
    subprocess.run([str(a) for a in args], check=True, **kw)

def main():
    BUILD.mkdir(parents=True, exist_ok=True)
    for d in ["stub", "classes", "dex"]:
        p = BUILD / d
        if p.exists(): shutil.rmtree(p)
        p.mkdir(parents=True)
    # 1) compile the compile-only Xposed API stubs
    stub_src = sorted(str(p) for p in (ROOT / "stubs").rglob("*.java"))
    run([JAVAC, "-source", "8", "-target", "8", "-encoding", "UTF-8", "-cp", str(ANDROID_JAR), "-d", BUILD / "stub"] + stub_src)
    stub_jar = BUILD / "xposed-stub.jar"
    with zipfile.ZipFile(stub_jar, "w", zipfile.ZIP_DEFLATED) as z:
        for p in (BUILD / "stub").rglob("*.class"):
            z.write(p, p.relative_to(BUILD / "stub"))
    # 2) compile module
    src = sorted(str(p) for p in (ROOT / "src").rglob("*.java"))
    cp = str(ANDROID_JAR) + os.pathsep + str(stub_jar)
    run([JAVAC, "-source", "8", "-target", "8", "-encoding", "UTF-8", "-cp", cp, "-d", BUILD / "classes"] + src)
    # 3) dex
    class_files = sorted(str(p) for p in (BUILD / "classes").rglob("*.class"))
    d8_cp = str(D8_JAR)
    d8_lib = BT / "lib"
    # d8 may need companion jars from build-tools/lib
    d8_cp = os.pathsep.join([str(d8_lib / "d8.jar")] + [str(p) for p in d8_lib.glob("*.jar") if p.name != "d8.jar"])
    run([JAVA, "-Xmx1g", "-cp", d8_cp, "com.android.tools.r8.D8", "--release", "--min-api", "31",
         "--lib", ANDROID_JAR, "--classpath", stub_jar, "--output", BUILD / "dex"] + class_files)
    # 4) resources + link (aapt2 compile wants a directory)
    run([AAPT2, "compile", "--dir", ROOT / "res", "-o", BUILD / "res.zip"])
    run([AAPT2, "link", "-o", BUILD / "base.apk", "-I", ANDROID_JAR,
         "--manifest", ROOT / "AndroidManifest.xml",
         "--min-sdk-version", "31", "--target-sdk-version", "34",
         "--version-code", "8", "--version-name", "1.4.0",
         BUILD / "res.zip"])
    # 5) inject classes.dex
    unsigned = BUILD / "unsigned.apk"
    with zipfile.ZipFile(BUILD / "base.apk", "r") as zin, zipfile.ZipFile(unsigned, "w") as zout:
        for item in zin.infolist():
            zout.writestr(item, zin.read(item.filename))
        zout.write(BUILD / "dex" / "classes.dex", "classes.dex")
        if VENDOR_DEX.exists():
            zout.write(VENDOR_DEX, "classes2.dex")
        targets = ["com.android.thememanager", "com.miui.themestore", "com.miui.notes",
                   "com.xiaomi.market", "com.android.calendar",
                   "com.android.deskclock", "com.mi.health", "com.android.contacts",
                   "com.android.fileexplorer", "com.miui.securitycenter",
                   "com.tencent.mm", "com.tencent.mobileqq",
                   "com.ss.android.ugc.aweme", "com.ss.android.yumme.video",
                   "com.eg.android.AlipayGphone", "tv.danmaku.bili",
                   "com.phoenix.read.oversea.gp"]
        scope = "\n".join(targets) + "\n"
        zout.writestr("META-INF/xposed/java_init.list", "dev.hyperglass.GlassModule\n")
        zout.writestr("META-INF/xposed/module.prop", "minApiVersion=102\ntargetApiVersion=102\nexceptionMode=protective\nstaticScope=true\n")
        zout.writestr("META-INF/xposed/module.scope", scope)
        zout.writestr("META-INF/xposed/scope.list", scope)
    # 6) align + sign
    aligned = BUILD / "aligned.apk"
    run([ZIPALIGN, "-f", "4", unsigned, aligned])
    if not KEYS.exists():
        run([KEYTOOL, "-genkeypair", "-v", "-keystore", KEYS, "-alias", "hyperglass",
             "-keyalg", "RSA", "-keysize", "2048", "-validity", "10000",
             "-storepass", "android", "-keypass", "android", "-dname", "CN=HyperGlass,O=HyperGlass,C=CN"])
    out = BUILD / "HyperGlass.apk"
    run([APKSIGNER, "sign", "--ks", KEYS, "--ks-pass", "pass:android", "--key-pass", "pass:android",
         "--out", out, aligned])
    print("BUILT", out, out.stat().st_size, "bytes")

if __name__ == "__main__":
    main()
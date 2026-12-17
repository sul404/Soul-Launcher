"""Build Soul Launcher with the installed Android SDK. No downloads or device changes."""
from pathlib import Path
import argparse
import os
import re
import subprocess
import sys
import tempfile
from zipfile import ZipFile, ZIP_DEFLATED

root = Path(__file__).resolve().parent
src = root / 'app/src/main'
home = Path.home()

def run(*args, capture=False):
    cmd = [str(arg) for arg in args]
    return subprocess.run(cmd, check=True, stdout=subprocess.PIPE if capture else None,
                          text=True, encoding="utf-8", errors="replace").stdout

def first(paths, description):
    for path in paths:
        if path and Path(path).exists():
            return Path(path).resolve()
    sys.exit("Missing " + description)

def executable(path, name):
    return first([path / (name + s) for s in (".exe",".bat","")], name)

def number(p):
    return tuple(map(int, re.findall(r"\d+",p.name)))

def build():
    parser = argparse.ArgumentParser()
    parser.add_argument('old_apk', nargs='?', type=Path, help="Original Soul Launcher APK for package and certificate checks")
    args = parser.parse_args()
    sdk = first([os.getenv("ANDROID_SDK_ROOT"),os.getenv("ANDROID_HOME"),
                 home/"AppData/Local/Android/Sdk",home/"Android/Sdk",home/"Library/Android/sdk"],"Android SDK")
    jdk = first([os.getenv("JAVA_HOME"),Path("C:/Program Files/Android/Android Studio/jbr"),
                 Path("/Applications/Android Studio.app/Contents/jbr/Contents/Home"),
                 Path("/opt/android-studio/jbr")],"JDK 17 or Android Studio JBR")
    os.environ["JAVA_HOME"] = str(jdk)
    os.environ["PATH"] = str(jdk/"bin")+os.pathsep+os.environ.get("PATH","")
    tools = first(sorted([p for p in (sdk/"build-tools").glob("*") if number(p)>=(35,) and p.is_dir()],
                         key=number,reverse=True),"Android build-tools 35 or newer")
    platform = first([p/"android.jar" for p in sorted((sdk/"platforms").glob("android-*"), key=number,reverse=True)
                      if number(p)>=(35,)],"Android SDK platform 35 or newer")
    aapt,aapt2,d8,align,signer = [executable(tools,n) for n in ("aapt","aapt2","d8","zipalign","apksigner")]
    javac = executable(jdk/"bin","javac")
    config = (root/"app/build.gradle").read_text(encoding="utf8")
    app_id = re.search(r'soulAppId"\).orElse\("([\w.]+)"',config).group(1)
    version = int(re.search(r'soulVersionCode"\).orElse\("(\d+)"',config).group(1))
    version_name = re.search(r'versionName\s+"([^"]+)"',config).group(1)
    original = None
    def cert(apk):
        result=run(signer,"verify","--print-certs",apk,capture=True)
        return re.search(r"certificate SHA-256 digest: ([0-9a-fA-F]+)", result).group(1)
    if args.old_apk:
        apk = args.old_apk.resolve(strict=True)
        if "android.intent.category.HOME" not in run(aapt,"dump","xmltree",apk,"AndroidManifest.xml",capture=True):
            sys.exit("Expected the old Soul Launcher home APK.")
        data = run(aapt,"dump","badging",apk,capture=True)
        original_id = re.search(r"package: name='([\w.]+)'",data).group(1)
        if original_id != app_id and "soul.home.Home" not in run(aapt,"dump","xmltree",apk,"AndroidManifest.xml",capture=True):
            sys.exit("The selected APK belongs to a different launcher.")
        app_id = original_id
        version = max(version,int(re.search(r"versionCode='(\d+)'",data).group(1))+1)
        original = cert(apk)
    print("Package",app_id,"versionCode",version)
    out = root / "build"
    out.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=out) as tmp:
        t = Path(tmp)
        gen,classes,dex = t/"gen", t/"classes", t/"dex"
        for path in (gen,classes,dex):
            path.mkdir()
        manifest = (src/"AndroidManifest.xml").read_text(encoding="utf8")
        local = t/"AndroidManifest.xml"
        local.write_text(manifest.replace("<manifest ", '<manifest package="'+app_id+'" ',1),encoding="utf8")
        run(aapt2,"compile","--dir",src/"res","-o",t/"res.zip")
        run(aapt2,"link","-o",t/"unsigned.apk","-I",platform,"--manifest",local,"--java",gen,
            "--custom-package","soul.home","--min-sdk-version","24","--target-sdk-version","35",
            "--version-code",version,"--version-name",version_name,"-A",src/"assets",t/"res.zip")
        run(javac,"-encoding","UTF-8","-source","8","-target","8","-bootclasspath",platform,"-d",classes,
            *sorted((src/"java").rglob("*.java")),*sorted(gen.rglob("*.java")))
        with ZipFile(t/"input.jar","w",ZIP_DEFLATED) as jar:
            for path in sorted(classes.rglob("*.class")):
                jar.write(path,path.relative_to(classes).as_posix())
        run(d8,"--min-api","24","--lib",platform,"--output",dex,t/"input.jar")
        with ZipFile(t/"unsigned.apk","a",ZIP_DEFLATED) as bundle:
            for path in dex.glob("*.dex"):
                bundle.write(path,path.name)
        run(align,"-f","4",t/"unsigned.apk",t/"aligned.apk")
        key = home/".android/debug.keystore"
        if not key.is_file():
            key = root / "local-debug.keystore"
            if not key.exists():
                run(executable(jdk/"bin","keytool"),"-genkeypair","-keystore",key,"-alias","androiddebugkey",
                    "-storepass","android","-keypass","android","-keyalg","RSA","-keysize","2048",
                    "-dname","CN=Android Debug,O=Android,C=US","-validity","10000")
                print("Keep local-debug.keystore private. This is a development certificate.")
        result=out/"Soul-Launcher.apk"
        run(signer,"sign","--ks",key,"--ks-key-alias","androiddebugkey","--ks-pass","pass:android",
            "--key-pass","pass:android","--out",t/"signed.apk",t/"aligned.apk")
        digest=cert(t/"signed.apk")
        print("Signer SHA256",digest)
        if original and digest.lower()!=original.lower():
            result=out/"Soul-Launcher-test.apk"
            print("Certificate mismatch. This test build cannot update your current installation.")
        (t/"signed.apk").replace(result)
        print("Built",result)

if __name__ == "__main__":
    build()

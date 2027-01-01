using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;

namespace Editotsu;

/// <summary>Starts Java inside this program, as java.exe does in its own.</summary>
static unsafe class Java
{
    [StructLayout(LayoutKind.Sequential)]
    struct Option { public nint Text; public nint Extra; }

    [StructLayout(LayoutKind.Sequential)]
    struct Options { public int Version; public int Count; public Option* All; public byte IgnoreUnknown; }

    const int Version10 = 0x000a0000;

    /// <summary>Returns when the app has ended. [words] are what the program was started with, a link for example.</summary>
    public static void Run(string here, string[] words, string[] more)
    {
        var home = Home(here);
        // Java's own libraries need others that lie beside them.
        Native.SetDllDirectoryW(Path.Combine(home, "bin"));
        var library = NativeLibrary.Load(Path.Combine(home, "bin", "server", "jvm.dll"));
        var create = (delegate* unmanaged<nint*, nint*, Options*, int>)NativeLibrary.GetExport(library, "JNI_CreateJavaVM");

        // The same as in Editotsu.bat.
        List<string> options =
        [
            "-Djava.class.path=" + string.Join(';', Directory.GetFiles(Path.Combine(here, "app"), "*.jar").Order()),
            "--enable-native-access=ALL-UNNAMED",
            "-XX:ErrorFile=" + Path.Combine(here, "java-error.log"),
            "-Deditotsu.folder=" + here,
            "-Dcompose.application.resources.dir=" + Path.Combine(here, "resources"),
            .. more,
            .. (Environment.GetEnvironmentVariable("EDITOTSU_OPTIONS") ?? "").Split(' ', StringSplitOptions.RemoveEmptyEntries),
        ];
        var all = stackalloc Option[options.Count];
        for (var i = 0; i < options.Count; i++) all[i] = new Option { Text = Marshal.StringToCoTaskMemAnsi(options[i]) };
        var asked = new Options { Version = Version10, Count = options.Count, All = all };
        nint vm, env;
        var result = create(&vm, &env, &asked);
        if (result != 0) throw new InvalidOperationException("Java did not start: " + result);

        // The numbers are the places of JNI's functions in its table.
        var calls = *(nint**)env;
        nint type, main, text, arguments;
        fixed (byte* name = "ani/dantotsu/desktop/MainKt"u8) type = ((delegate* unmanaged<nint, byte*, nint>)calls[6])(env, name);
        Check(env, calls);
        fixed (byte* name = "main"u8)
        fixed (byte* kind = "([Ljava/lang/String;)V"u8) main = ((delegate* unmanaged<nint, nint, byte*, byte*, nint>)calls[113])(env, type, name, kind);
        Check(env, calls);
        fixed (byte* name = "java/lang/String"u8) text = ((delegate* unmanaged<nint, byte*, nint>)calls[6])(env, name);
        arguments = ((delegate* unmanaged<nint, int, nint, nint, nint>)calls[172])(env, words.Length, text, 0);
        for (var i = 0; i < words.Length; i++)
        {
            fixed (char* chars = words[i])
            {
                var word = ((delegate* unmanaged<nint, char*, int, nint>)calls[163])(env, chars, words[i].Length);
                ((delegate* unmanaged<nint, nint, int, nint, void>)calls[174])(env, arguments, i, word);
            }
        }
        Check(env, calls);
        ((delegate* unmanaged<nint, nint, nint, nint*, void>)calls[143])(env, type, main, &arguments);
        Check(env, calls);
        // Waits until Java's last window is closed.
        ((delegate* unmanaged<nint, int>)(*(nint**)vm)[3])(vm);
    }

    static void Check(nint env, nint* calls)
    {
        if (((delegate* unmanaged<nint, nint>)calls[15])(env) == 0) return;
        ((delegate* unmanaged<nint, void>)calls[16])(env);
        throw new InvalidOperationException("Java stopped with an error");
    }

    static string Home(string here)
    {
        var own = Path.Combine(here, "java");
        // A Java zip has one more folder inside. Unpacked as it is, that is fine too.
        List<string> places = [own];
        if (Directory.Exists(own)) places.AddRange(Directory.GetDirectories(own));
        return places.Find(it => File.Exists(Path.Combine(it, "bin", "server", "jvm.dll")))
            ?? throw new FileNotFoundException("Editotsu needs Java 25. Unpack a Windows x64 JRE 25 into this folder:\n" + own);
    }
}

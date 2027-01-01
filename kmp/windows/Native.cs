using System;
using System.Runtime.InteropServices;
using System.Text;

namespace Editotsu;

static unsafe partial class Native
{
    [StructLayout(LayoutKind.Sequential)]
    public struct Message { public nint Window; public uint What; public nint First; public nint Second; public uint Time; public int X; public int Y; }

    [LibraryImport("kernel32.dll", StringMarshalling = StringMarshalling.Utf16)]
    [return: MarshalAs(UnmanagedType.Bool)]
    public static partial bool SetDllDirectoryW(string folder);

    [LibraryImport("user32.dll")]
    public static partial nint SetWindowLongPtrW(nint window, int what, nint value);

    [LibraryImport("user32.dll")]
    public static partial nint CallWindowProcW(nint procedure, nint window, uint what, nint first, nint second);

    [LibraryImport("user32.dll")]
    public static partial nint SetFocus(nint window);

    [LibraryImport("user32.dll")]
    public static partial int PostMessageW(nint window, uint what, nint first, nint second);

    [StructLayout(LayoutKind.Sequential)]
    private struct Edges { public int Left; public int Top; public int Right; public int Bottom; }

    [LibraryImport("user32.dll")]
    private static partial int GetClientRect(nint window, Edges* edges);

    /// <summary>In pixels.</summary>
    public static int PageHeight(nint window)
    {
        Edges edges;
        return GetClientRect(window, &edges) == 0 ? 0 : edges.Bottom;
    }

    [LibraryImport("user32.dll")]
    private static partial uint GetDpiForWindow(nint window);

    public static double Scale(nint window) => GetDpiForWindow(window) / 96.0;

    [LibraryImport("gdi32.dll")]
    private static partial nint CreateRectRgn(int left, int top, int right, int bottom);

    [LibraryImport("user32.dll")]
    private static partial int SetWindowRgn(nint window, nint region, int draw);

    /// <summary>The rest of the window is neither seen nor does it take the mouse. Windows keeps the region.</summary>
    public static void ShowOnly(nint window, int width, int height) => SetWindowRgn(window, CreateRectRgn(0, 0, width, height), 1);

    [LibraryImport("shell32.dll", StringMarshalling = StringMarshalling.Utf16)]
    public static partial int SetCurrentProcessExplicitAppUserModelID(string id);

    [LibraryImport("user32.dll", StringMarshalling = StringMarshalling.Utf16)]
    private static partial int MessageBoxW(nint window, string text, string title, uint kind);

    public static void Say(string text) => MessageBoxW(0, text, "Editotsu", 0x30);

    [LibraryImport("kernel32.dll", StringMarshalling = StringMarshalling.Utf16)]
    private static partial nint CreateFileW(string file, uint access, uint share, nint security, uint how, uint flags, nint template);

    [LibraryImport("kernel32.dll")]
    private static partial int SetStdHandle(int which, nint handle);

    [LibraryImport("kernel32.dll")]
    private static partial int WriteFile(nint file, byte* bytes, int count, int* written, nint overlapped);

    private static nint log = -1;

    /// <summary>
    /// This program has no console, so Java's words need a file. It is only ever added to, and no other may write it: started a second
    /// time for a link, the program leaves the log of the first alone.
    /// </summary>
    public static void LogInto(string file)
    {
        log = CreateFileW(file, 0x100084, 1, 0, 2, 0x80, 0);
        if (log == -1) return;
        SetStdHandle(-11, log);
        SetStdHandle(-12, log);
    }

    public static void Write(string text)
    {
        if (log == -1) return;
        var bytes = Encoding.UTF8.GetBytes(text);
        int written;
        fixed (byte* first = bytes) WriteFile(log, first, bytes.Length, &written, 0);
    }

    [LibraryImport("user32.dll")]
    private static partial nint SetWindowsHookExW(int kind, nint procedure, nint module, uint thread);

    [LibraryImport("user32.dll")]
    private static partial nint CallNextHookEx(nint hook, int code, nint first, nint second);

    [LibraryImport("kernel32.dll")]
    private static partial uint GetCurrentThreadId();

    [LibraryImport("Microsoft.UI.Windowing.Core.dll")]
    private static partial int ContentPreTranslateMessage(Message* message);

    /// <summary>
    /// WinUI has to see every message first: that is how Tab and the access keys reach it. The loop of this thread is Java's, so Windows
    /// shows us what the loop is about to get. What WinUI has used up goes on as an empty message.
    /// </summary>
    public static void ShowMessagesToWinUI() =>
        SetWindowsHookExW(3, (nint)(delegate* unmanaged<int, nint, nint, nint>)&Coming, 0, GetCurrentThreadId());

    [UnmanagedCallersOnly]
    private static nint Coming(int code, nint removed, nint message)
    {
        var coming = (Message*)message;
        if (code == 0 && removed == 1 && ContentPreTranslateMessage(coming) != 0) coming->What = 0;
        return CallNextHookEx(0, code, removed, message);
    }
}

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

    [LibraryImport("user32.dll", StringMarshalling = StringMarshalling.Utf16)]
    public static partial uint RegisterWindowMessageW(string name);

    [LibraryImport("ole32.dll")]
    public static partial int CoCreateInstance(Guid* kind, nint outer, uint where, Guid* face, nint* made);

    [LibraryImport("user32.dll")]
    private static partial int GetSystemMetricsForDpi(int what, uint dots);

    /// <summary>How large a small icon is on the window's screen, in pixels.</summary>
    public static int SmallIcon(nint window) => GetSystemMetricsForDpi(49, GetDpiForWindow(window));

    [LibraryImport("user32.dll")]
    public static partial int DestroyIcon(nint icon);

    [LibraryImport("gdi32.dll")]
    private static partial nint CreateCompatibleDC(nint like);

    /// <summary>Windows may draw later. Before looking at the dots, it has to be done.</summary>
    [LibraryImport("gdi32.dll")]
    private static partial int GdiFlush();

    [LibraryImport("gdi32.dll")]
    private static partial int DeleteDC(nint pen);

    [LibraryImport("gdi32.dll")]
    private static partial nint SelectObject(nint pen, nint thing);

    [LibraryImport("gdi32.dll")]
    private static partial int DeleteObject(nint thing);

    [StructLayout(LayoutKind.Sequential)]
    private struct Picture { public int Size; public int Width; public int Height; public short Planes; public short Bits; public int Packing; public int Bytes; public int X; public int Y; public int Used; public int Important; public uint Colours; }

    [LibraryImport("gdi32.dll")]
    private static partial nint CreateDIBSection(nint pen, Picture* about, uint colours, uint** dots, nint section, uint offset);

    [LibraryImport("gdi32.dll")]
    private static partial nint CreateBitmap(int width, int height, uint planes, uint bits, byte* dots);

    [LibraryImport("gdi32.dll", StringMarshalling = StringMarshalling.Utf16)]
    private static partial nint CreateFontW(int height, int width, int slant, int turn, int weight, uint italic, uint under, uint through, uint letters, uint exact, uint clip, uint quality, uint pitch, string name);

    [LibraryImport("gdi32.dll")]
    private static partial uint SetTextColor(nint pen, uint colour);

    [LibraryImport("gdi32.dll")]
    private static partial int SetBkMode(nint pen, int mode);

    [LibraryImport("user32.dll")]
    private static partial int DrawTextW(nint pen, char* text, int count, Edges* place, uint how);

    [StructLayout(LayoutKind.Sequential)]
    private struct IconParts { public int IsIcon; public int X; public int Y; public nint Mask; public nint Colour; }

    [LibraryImport("user32.dll")]
    private static partial nint CreateIconIndirect(IconParts* parts);

    /// <summary>One sign of Windows' own icon font as an icon, in one colour (0xRRGGBB) and with soft edges.</summary>
    public static nint IconOf(char sign, int size, uint colour)
    {
        var pen = CreateCompatibleDC(0);
        var about = new Picture { Size = 40, Width = size, Height = -size, Planes = 1, Bits = 32 };
        uint* dots;
        var picture = CreateDIBSection(pen, &about, 0, &dots, 0, 0);
        // 4: soft edges in grey. The coloured ones of letters would stay as a rim.
        var font = CreateFontW(-size, 0, 0, 0, 400, 0, 0, 0, 1, 0, 0, 4, 0, OperatingSystem.IsWindowsVersionAtLeast(10, 0, 22000) ? "Segoe Fluent Icons" : "Segoe MDL2 Assets");
        var pictureBefore = SelectObject(pen, picture);
        var fontBefore = SelectObject(pen, font);
        SetTextColor(pen, 0xFFFFFF);
        SetBkMode(pen, 1);
        var place = new Edges { Right = size, Bottom = size };
        DrawTextW(pen, &sign, 1, &place, 0x1 | 0x4 | 0x20 | 0x100 | 0x800);
        GdiFlush();
        SelectObject(pen, pictureBefore);
        SelectObject(pen, fontBefore);
        // White on black, so how bright a dot is says how much of it the sign covers.
        for (var i = 0; i < size * size; i++) dots[i] = (dots[i] & 0xFF) << 24 | colour;
        var empty = stackalloc byte[(size + 15) / 16 * 2 * size];
        var mask = CreateBitmap(size, size, 1, 1, empty);
        var parts = new IconParts { IsIcon = 1, Mask = mask, Colour = picture };
        var icon = CreateIconIndirect(&parts);
        DeleteObject(mask);
        DeleteObject(picture);
        DeleteObject(font);
        DeleteDC(pen);
        return icon;
    }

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

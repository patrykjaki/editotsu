using System;
using System.IO;
using System.Reflection;
using System.Threading;
using Microsoft.UI.Dispatching;
using Microsoft.UI.Xaml.Hosting;

namespace Editotsu;

/// <summary>
/// Starts Java with the app. Once that has opened its window, the sidebar is put into it, on the thread the window belongs to:
/// WinUI refuses windows of other threads.
/// </summary>
static unsafe class Program
{
    static readonly string Here = Path.TrimEndingDirectorySeparator(AppContext.BaseDirectory);
    public const string Identity = "ani.editotsu.desktop";
    const uint Begin = 0x8000 + 77;
    const uint Destroy = 2;
    const uint Size = 5;
    const uint Activate = 6;
    const uint Command = 0x111;
    /// <summary>What Windows says when its look changes: its colours, its theme, and some other setting. Not each change says all three.</summary>
    const uint Colours = 0x15, Theme = 0x31A, Setting = 0x1A;
    static nint window;
    static nint before;
    static delegate* unmanaged<int, int, char*, void> tell;
    static Sidebar? sidebar;
    static Media? media;
    static Taskbar? taskbar;
    static DispatcherQueueController? queue;

    static int Main(string[] started)
    {
        // Also what Java says goes there.
        Native.LogInto(Path.Combine(Here, "editotsu.log"));
        AppDomain.CurrentDomain.UnhandledException += (_, e) => Log("Error: " + e.ExceptionObject);
        Environment.CurrentDirectory = Here;
        // The media panel looks for the shortcut in the start menu that has the same one, and takes the name from it. Before the first window.
        Native.SetCurrentProcessExplicitAppUserModelID(Identity);
        var java = new Thread(() =>
        {
            try
            {
                Java.Run(Here, started, [
                    "-Deditotsu.exe=" + Environment.ProcessPath,
                    "-Djpackage.app-version=" + typeof(Program).Assembly.GetCustomAttribute<AssemblyInformationalVersionAttribute>()!.InformationalVersion,
                    "-Deditotsu.frame.open=" + (nint)(delegate* unmanaged<nint, nint, void>)&Open,
                    "-Deditotsu.frame.tell=" + (nint)(delegate* unmanaged<int, int, char*, void>)&Hear,
                ]);
            }
            catch (FileNotFoundException e) { Log("Java: " + e.Message); Native.Say(e.Message); }
            catch (Exception e) { Log("Java: " + e); }
            Environment.Exit(0);
        }, 8 << 20);
        java.Start();
        java.Join();
        return 0;
    }

    /// <summary>Hears what Windows tells Java's window: the first word from us, which starts WinUI, and later its size and whether it is in front.</summary>
    [System.Runtime.InteropServices.UnmanagedCallersOnly]
    static nint Asked(nint asked, uint what, nint first, nint second)
    {
        if (what == Begin) { Start(); return 0; }
        // WinUI's windows go with this one, and Java may still want something of them.
        if (what == Destroy) { sidebar?.Leave(); sidebar = null; media = null; taskbar = null; }
        // A press on a button in the taskbar: 0x1800 and its number.
        if (what == Command && (first >> 16 & 0xFFFF) == 0x1800 && taskbar?.Pressed((int)(first & 0xFFFF)) is >= 0 and var pressed) { Say(Word.Media, pressed); return 0; }
        var answer = Native.CallWindowProcW(before, asked, what, first, second);
        if (sidebar == null) return answer;
        try
        {
            if (what == Activate) sidebar.InFront = (first & 0xFFFF) != 0;
            if (what == Size) sidebar.Fit();
            if (what == Taskbar.Made) taskbar?.Again();
            if (what is Colours or Theme or Setting) { sidebar.Paint(); taskbar?.Repaint(); }
        }
        // Nothing may get out to Windows, that would end the app.
        catch (Exception e) { Log("WinUI: " + e); }
        return answer;
    }

    static void Start()
    {
        DesktopWindowXamlSource? source = null;
        try
        {
            queue = DispatcherQueueController.CreateOnCurrentThread();
            queue.DispatcherQueue.EnsureSystemDispatcherQueue();
            _ = new App();
            Native.ShowMessagesToWinUI();
            source = new DesktopWindowXamlSource();
            sidebar = new Sidebar(window, source, Say);
            // The sidebar is fine without it.
            try { media = new Media(window, Say); }
            catch (Exception e) { Log("Media: " + e); }
            try { taskbar = new Taskbar(window); }
            catch (Exception e) { Log("Taskbar: " + e); }
            Say(Word.Ready);
        }
        catch (Exception e)
        {
            Log("WinUI: " + e);
            // 1: it came as far as the title bar, which now stays Windows' own.
            var plain = false;
            if (source != null) try { source.Dispose(); plain = Sidebar.GiveTitleBarBack(window); }
            catch (Exception also) { Log("Title bar: " + also); }
            Say(Word.Failed, plain ? 1 : 0);
        }
    }

    public static void Log(string line) => Native.Write(line + "\r\n");

    static void Say(Word word, int number = 0, string text = "")
    {
        fixed (char* chars = text) tell((int)word, number, chars);
    }

    // What Java calls, from a thread of its own.

    [System.Runtime.InteropServices.UnmanagedCallersOnly]
    static void Open(nint frame, nint listener)
    {
        window = frame;
        tell = (delegate* unmanaged<int, int, char*, void>)listener;
        before = Native.SetWindowLongPtrW(frame, -4, (nint)(delegate* unmanaged<nint, uint, nint, nint, nint>)&Asked);
        Native.PostMessageW(frame, Begin, 0, 0);
    }

    [System.Runtime.InteropServices.UnmanagedCallersOnly]
    static void Hear(int order, int number, char* text)
    {
        // Java takes its text back as soon as this returns.
        var words = new string(text);
        queue?.DispatcherQueue.TryEnqueue(() =>
        {
            try
            {
                switch ((Order)order)
                {
                    case Order.Media: taskbar?.Show(words); media?.Show(words); break;
                    case Order.Notice: Notices.Show(words); break;
                    case Order.Continue: JumpList.Show(words, gone => Say(Word.Unwanted, 0, gone)); break;
                    case Order.Progress: taskbar?.Progress(number); break;
                    default: sidebar?.Obey((Order)order, number, words); break;
                }
            }
            catch (Exception e) { Log($"WinUI: {(Order)order}: {e}"); }
        });
    }
}

/// <summary>What Java is told. The same order as in WinFrame.kt.</summary>
enum Word { Ready, Failed, Chosen, Back, Fold, Typed, Left, Taken, Sent, Leave, Key, Media, MediaPlace, Arranged, RowMenu, RowAct, Unwanted }

/// <summary>What Java wants. The same order as in WinFrame.kt.</summary>
enum Order { Width, Wide, Names, Tabs, Footer, Count, Select, Back, Dark, Tint, Focus, Search, Words, Suggest, Media, Calm, Notice, Modes, Tray, RowMenu, Pull, Continue, Progress }

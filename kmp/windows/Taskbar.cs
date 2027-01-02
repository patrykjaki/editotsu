using System;
using System.Runtime.InteropServices;
using Microsoft.Win32;

namespace Editotsu;

/// <summary>
/// The player's buttons under the small picture of the window that Windows shows over the taskbar. They are there while something plays.
/// And how far the downloads are, on the icon itself.
/// </summary>
sealed unsafe class Taskbar
{
    /// <summary>Windows says this to the window when its place in the taskbar is made, also anew after the taskbar was restarted.</summary>
    public static readonly uint Made = Native.RegisterWindowMessageW("TaskbarButtonCreated");

    // The numbers of Windows' media buttons, which Java knows already. The middle one is two of them.
    const int Play = 0, Pause = 1, Next = 6, Previous = 7, Middle = 100;

    // Places of the functions in Windows' ITaskbarList3.
    const int Begin = 3, Value = 9, State = 10, Add = 15, Update = 16;

    [StructLayout(LayoutKind.Sequential)]
    struct Button { public uint Said; public uint Number; public uint Picture; public nint Icon; public fixed char Name[260]; public uint Flags; }

    const uint IconNameAndFlags = 2 | 4 | 8;
    const uint Disabled = 1;
    const uint Hidden = 8;

    readonly nint window;
    readonly nint taskbar;
    readonly nint[] icons = new nint[4];
    /// <summary>What the icons were drawn for.</summary>
    (uint Colour, int Size) drawn;
    bool added;
    bool playing;
    (bool, bool, bool, bool, uint, string) shown;
    string last = "";
    int progress = -1;

    public Taskbar(nint window)
    {
        this.window = window;
        Guid kind = new("56FDF344-FD6D-11d0-958A-006097C9A090"), face = new("EA1AFB91-9E28-4B86-90E9-9E9F8A5EEFAF");
        nint made;
        Marshal.ThrowExceptionForHR(Native.CoCreateInstance(&kind, 0, 1, &face, &made));
        taskbar = made;
        Marshal.ThrowExceptionForHR(((delegate* unmanaged<nint, int>)(*(nint**)taskbar)[Begin])(taskbar));
    }

    /// <summary>The same as <see cref="Media.Show"/> gets, with the names of the four buttons at its end.</summary>
    public void Show(string text)
    {
        last = text;
        if (text.Length == 0)
        {
            if (added) Tell(hidden: true, false, false, ["", "", "", ""]);
            shown = default;
            return;
        }
        var parts = text.Split('\n');
        playing = parts[0] == "true";
        Tell(hidden: false, parts[4] == "true", parts[5] == "true", parts[9..13]);
    }

    /// <summary>The taskbar is a new one, and knows nothing of the buttons.</summary>
    public void Again()
    {
        added = false;
        shown = default;
        Show(last);
        if (progress >= 0) Progress(progress);
    }

    /// <summary>In thousandths. -1 for none, and 0 while there is nothing to say yet but that something goes on.</summary>
    public void Progress(int thousandths)
    {
        progress = thousandths;
        var state = thousandths < 0 ? 0 : thousandths == 0 ? 1 : 2;
        ((delegate* unmanaged<nint, nint, int, int>)(*(nint**)taskbar)[State])(taskbar, window, state);
        if (state == 2) ((delegate* unmanaged<nint, nint, ulong, ulong, int>)(*(nint**)taskbar)[Value])(taskbar, window, (ulong)thousandths, 1000);
    }

    /// <summary>Windows' colours may be others now.</summary>
    public void Repaint() { if (last.Length > 0) Show(last); }

    /// <summary>What a press on one of them means to the player. -1 if it is none of them.</summary>
    public int Pressed(int number) => number switch { Middle => playing ? Pause : Play, Next or Previous => number, _ => -1 };

    void Tell(bool hidden, bool canNext, bool canPrevious, string[] names)
    {
        var words = Contrast.Words;
        var colour = Contrast.On ? (uint)(words.R << 16 | words.G << 8 | words.B)
            : Registry.GetValue(@"HKEY_CURRENT_USER\Software\Microsoft\Windows\CurrentVersion\Themes\Personalize", "SystemUsesLightTheme", 0) is 1 ? 0u : 0xFFFFFFu;
        // It is told each second. Changed each time, a button would lose the mouse that is over it.
        var now = (hidden, playing, canNext, canPrevious, colour, string.Join('\n', names));
        if (now == shown) return;
        shown = now;
        Draw(colour);
        var all = stackalloc Button[3];
        all[0] = Make(Previous, 0, names[0], canPrevious, hidden);
        all[1] = playing ? Make(Middle, 2, names[2], true, hidden) : Make(Middle, 1, names[1], true, hidden);
        all[2] = Make(Next, 3, names[3], canNext, hidden);
        var result = ((delegate* unmanaged<nint, nint, uint, Button*, int>)(*(nint**)taskbar)[added ? Update : Add])(taskbar, window, 3, all);
        if (result < 0) Program.Log($"Taskbar: {result:X8}"); else added = true;
    }

    Button Make(int number, int icon, string name, bool can, bool hidden)
    {
        var button = new Button { Said = IconNameAndFlags, Number = (uint)number, Icon = icons[icon], Flags = hidden ? Hidden : can ? 0 : Disabled };
        name.AsSpan(0, Math.Min(name.Length, 259)).CopyTo(new Span<char>(button.Name, 259));
        return button;
    }

    /// <summary>In the colour for the taskbar and the size for its screen. Previous, play, pause and next.</summary>
    void Draw(uint colour)
    {
        var size = Native.SmallIcon(window);
        if (drawn == (colour, size)) return;
        drawn = (colour, size);
        for (var i = 0; i < 4; i++)
        {
            var old = icons[i];
            icons[i] = Native.IconOf("\uE892\uE768\uE769\uE893"[i], size, colour);
            if (old != 0) Native.DestroyIcon(old);
        }
    }
}

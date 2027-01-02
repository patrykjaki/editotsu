using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;

namespace Editotsu;

/// <summary>What one is watching, in the menu that Windows shows on a right-click on the app's icon. It stays there when the app is closed.</summary>
static unsafe class JumpList
{
    // Places of the functions in Windows' ICustomDestinationList, IObjectCollection, IShellLinkW and IPropertyStore.
    const int SetIdentity = 3, Begin = 4, AddGroup = 5, Commit = 8, Delete = 10;
    const int Count = 3, At = 4, Add = 5;
    const int Arguments = 10, SetArguments = 11, SetPath = 20;
    const int SetValue = 6, Keep = 7;

    static readonly Guid List = new("77F10CF0-3DB5-4966-B520-B7C54FD35ED6"), ListFace = new("6332DEBF-87B5-4670-90C0-5E57B408A49E");
    static readonly Guid Some = new("2D3468C1-36A7-43B6-AC24-D3F02FD9607A"), SomeFace = new("5632B1A4-E38A-400A-928A-D4CD63230295");
    static readonly Guid ArrayFace = new("92CA9DCD-5622-4BBA-A805-5E9F541BD8C9");
    static readonly Guid Link = new("00021401-0000-0000-C000-000000000046"), LinkFace = new("000214F9-0000-0000-C000-000000000046");
    static readonly Guid PropertiesFace = new("886D8EEB-8CF2-4446-8D02-CDBA1DBDCF99");

    [StructLayout(LayoutKind.Sequential, Pack = 4)]
    struct Key { public Guid Kind; public uint Number; }

    /// <summary>Windows' PROPVARIANT, here only ever with a text in it.</summary>
    [StructLayout(LayoutKind.Sequential)]
    struct Text { public ushort Kind; public ushort A, B, C; public char* Words; public nint Rest; }

    static readonly Key Title = new() { Kind = new("F29F85E0-4FF9-1068-AB91-08002B27B3D9"), Number = 2 };

    /// <summary>Somebody has turned these menus off in Windows' settings.</summary>
    const int NotWanted = unchecked((int)0x80070005);

    static string? last;

    /// <summary>
    /// The heading, and below it a link, a tab and a name in each line. Nothing at all takes the menu away. <paramref name="unwanted"/>
    /// hears the titles that somebody has taken out of it since the last time. Windows refuses a list that has them again.
    /// </summary>
    public static void Show(string text, Action<string> unwanted)
    {
        if (text == last) return;
        nint list = Make(List, ListFace), gone = 0, some = 0;
        try
        {
            fixed (char* identity = Program.Identity)
            {
                if (text.Length == 0)
                {
                    Check(((delegate* unmanaged<nint, char*, int>)Of(list, Delete))(list, identity));
                    last = text;
                    return;
                }
                Check(((delegate* unmanaged<nint, char*, int>)Of(list, SetIdentity))(list, identity));
            }
            uint room;
            fixed (Guid* face = &ArrayFace) Check(((delegate* unmanaged<nint, uint*, Guid*, nint*, int>)Of(list, Begin))(list, &room, face, &gone));
            var without = LinksIn(gone);
            some = Make(Some, SomeFace);
            var lines = text.Split('\n');
            var any = false;
            foreach (var line in lines.AsSpan(1))
            {
                var parts = line.Split('\t');
                if (without.Contains(parts[0])) continue;
                var link = LinkTo(parts[0], parts[1]);
                try { Check(((delegate* unmanaged<nint, nint, int>)Of(some, Add))(some, link)); }
                finally { Marshal.Release(link); }
                any = true;
            }
            if (any) fixed (char* heading = lines[0])
            {
                var result = ((delegate* unmanaged<nint, char*, nint, int>)Of(list, AddGroup))(list, heading, some);
                if (result != NotWanted) Check(result);
            }
            Check(((delegate* unmanaged<nint, int>)Of(list, Commit))(list));
            last = text;
            if (without.Count > 0) unwanted(string.Join(',', without.ConvertAll(link => link[(link.LastIndexOf('/') + 1)..])));
        }
        finally
        {
            if (some != 0) Marshal.Release(some);
            if (gone != 0) Marshal.Release(gone);
            Marshal.Release(list);
        }
    }

    /// <summary>Starts the app with the link, or gives it to the one that is running.</summary>
    static nint LinkTo(string where, string name)
    {
        var link = Make(Link, LinkFace);
        nint properties = 0;
        try
        {
            fixed (char* program = Environment.ProcessPath, argument = where, words = name)
            {
                Check(((delegate* unmanaged<nint, char*, int>)Of(link, SetPath))(link, program));
                Check(((delegate* unmanaged<nint, char*, int>)Of(link, SetArguments))(link, argument));
                Check(Marshal.QueryInterface(link, in PropertiesFace, out properties));
                var title = new Text { Kind = 31, Words = words };
                fixed (Key* key = &Title) Check(((delegate* unmanaged<nint, Key*, Text*, int>)Of(properties, SetValue))(properties, key, &title));
                Check(((delegate* unmanaged<nint, int>)Of(properties, Keep))(properties));
            }
            return link;
        }
        catch { Marshal.Release(link); throw; }
        finally { if (properties != 0) Marshal.Release(properties); }
    }

    static List<string> LinksIn(nint array)
    {
        var links = new List<string>();
        uint count;
        Check(((delegate* unmanaged<nint, uint*, int>)Of(array, Count))(array, &count));
        var text = stackalloc char[1024];
        for (uint i = 0; i < count; i++)
        {
            nint link;
            fixed (Guid* face = &LinkFace) if (((delegate* unmanaged<nint, uint, Guid*, nint*, int>)Of(array, At))(array, i, face, &link) < 0) continue;
            if (((delegate* unmanaged<nint, char*, int, int>)Of(link, Arguments))(link, text, 1024) >= 0) links.Add(new string(text));
            Marshal.Release(link);
        }
        return links;
    }

    static nint Make(Guid kind, Guid face)
    {
        nint made;
        Check(Native.CoCreateInstance(&kind, 0, 1, &face, &made));
        return made;
    }

    static nint Of(nint thing, int place) => (*(nint**)thing)[place];

    static void Check(int result) => Marshal.ThrowExceptionForHR(result);
}

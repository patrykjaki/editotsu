using Microsoft.UI.Composition;
using Microsoft.UI.Composition.SystemBackdrops;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Media;

namespace Editotsu;

/// <summary>
/// The desktop's picture, blurred, behind the sidebar. WinUI's own takes the sidebar for a window that isn't in front as soon as
/// the keyboard is in the page, and turns grey. Here the whole window counts.
/// </summary>
sealed partial class Mica : SystemBackdrop
{
    readonly SystemBackdropConfiguration how = new() { IsInputActive = true };
    MicaController? mica;

    /// <summary>Whether our window is the one in front.</summary>
    public bool InFront { set => how.IsInputActive = value; }

    public bool Dark { set => how.Theme = value ? SystemBackdropTheme.Dark : SystemBackdropTheme.Light; }

    protected override void OnTargetConnected(ICompositionSupportsSystemBackdrop target, XamlRoot root)
    {
        base.OnTargetConnected(target, root);
        mica = new MicaController();
        mica.SetSystemBackdropConfiguration(how);
        mica.AddSystemBackdropTarget(target);
    }

    // WinUI's own idea of what the window is like. It isn't asked for here, and there is none for a target that came back.
    protected override void OnDefaultSystemBackdropConfigurationChanged(ICompositionSupportsSystemBackdrop target, XamlRoot root) { }

    protected override void OnTargetDisconnected(ICompositionSupportsSystemBackdrop target)
    {
        base.OnTargetDisconnected(target);
        mica?.RemoveSystemBackdropTarget(target);
        mica?.Dispose();
        mica = null;
    }
}

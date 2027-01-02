using Windows.UI;
using Windows.UI.ViewManagement;

namespace Editotsu;

/// <summary>Windows' contrast themes. WinUI's controls follow them by themselves, and this is for what the app colours itself.</summary>
static class Contrast
{
    static readonly AccessibilitySettings how = new();
    static readonly UISettings colours = new();

    public static bool On => how.HighContrast;
    public static Color Page => colours.UIElementColor(UIElementType.Window);
    public static Color Words => colours.UIElementColor(UIElementType.WindowText);
    public static Color Chosen => colours.UIElementColor(UIElementType.Highlight);
    public static Color OnChosen => colours.UIElementColor(UIElementType.HighlightText);
}

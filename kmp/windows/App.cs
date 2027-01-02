using System;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Hosting;
using Microsoft.UI.Xaml.Markup;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.XamlTypeInfo;

namespace Editotsu;

/// <summary>WinUI's controls find their looks through this.</summary>
sealed partial class App : Application, IXamlMetadataProvider
{
    readonly XamlControlsXamlMetaDataProvider types = new();
    readonly WindowsXamlManager manager;
    static XamlControlsResources looks = null!;

    public App()
    {
        // The page goes on without what went wrong in the sidebar.
        UnhandledException += (_, e) => { Program.Log("WinUI: " + e.Exception); e.Handled = true; };
        manager = WindowsXamlManager.InitializeForCurrentThread();
        // In a contrast theme WinUI would put a box behind all words, for apps that have colours of their own there.
        HighContrastAdjustment = ApplicationHighContrastAdjustment.None;
        Resources.MergedDictionaries.Add(looks = new XamlControlsResources());
    }

    /// <summary>
    /// The app's colour in place of the one chosen in Windows. A brush that was used once doesn't look its colour up again, so those
    /// that the sidebar needs are changed themselves, for dark and for light.
    /// </summary>
    public static void Accent(Windows.UI.Color colour)
    {
        foreach (var shade in new[] { "", "Light1", "Light2", "Light3", "Dark1", "Dark2", "Dark3" }) Current.Resources["SystemAccentColor" + shade] = colour;
        foreach (var theme in new[] { "Default", "Light" })
        {
            if (!looks.ThemeDictionaries.TryGetValue(theme, out var found) || found is not ResourceDictionary brushes) continue;
            foreach (var name in new[] { "AccentFillColorDefaultBrush", "AccentFillColorSecondaryBrush", "AccentFillColorTertiaryBrush", "AccentTextFillColorPrimaryBrush", "SystemFillColorAttentionBrush" })
                if (brushes.TryGetValue(name, out var brush) && brush is SolidColorBrush plain) plain.Color = colour;
            // The line under the field that is typed in. Its other part is nearly see-through.
            if (brushes.TryGetValue("TextControlElevationBorderFocusedBrush", out var line) && line is GradientBrush two)
                foreach (var stop in two.GradientStops) if (stop.Color.A == 255) stop.Color = colour;
        }
    }

    public IXamlType GetXamlType(Type type) => types.GetXamlType(type);
    public IXamlType GetXamlType(string fullName) => types.GetXamlType(fullName);
    public XmlnsDefinition[] GetXmlnsDefinitions() => types.GetXmlnsDefinitions();
}

using System;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Hosting;
using Microsoft.UI.Xaml.Markup;
using Microsoft.UI.Xaml.XamlTypeInfo;

namespace Editotsu;

/// <summary>WinUI's controls find their looks through this.</summary>
sealed partial class App : Application, IXamlMetadataProvider
{
    readonly XamlControlsXamlMetaDataProvider types = new();
    readonly WindowsXamlManager manager;

    public App()
    {
        // The page goes on without what went wrong in the sidebar.
        UnhandledException += (_, e) => { Program.Log("WinUI: " + e.Exception); e.Handled = true; };
        manager = WindowsXamlManager.InitializeForCurrentThread();
        Resources.MergedDictionaries.Add(new XamlControlsResources());
    }

    public IXamlType GetXamlType(Type type) => types.GetXamlType(type);
    public IXamlType GetXamlType(string fullName) => types.GetXamlType(fullName);
    public XmlnsDefinition[] GetXmlnsDefinitions() => types.GetXmlnsDefinitions();
}

using System;
using Windows.Data.Xml.Dom;
using Windows.UI.Notifications;

namespace Editotsu;

/// <summary>
/// The app's notifications, as Windows shows and keeps them. Their name and icon come from the shortcut in the start menu that has the
/// program's identity, which the installer makes. Without it there is only the identity itself over them.
/// </summary>
static class Notices
{
    /// <summary>[text] is three lines: what it is known by, so that it is never shown twice, its title and its words.</summary>
    public static void Show(string text)
    {
        var parts = text.Split('\n');
        var look = new XmlDocument();
        // A press is a link, which Windows also gives to the app when it was closed meanwhile.
        look.LoadXml("<toast activationType='protocol' launch='editotsu://alerts'><visual><binding template='ToastGeneric'/></visual></toast>");
        var words = look.SelectSingleNode("//binding");
        // Windows writes the program's name above them already.
        foreach (var line in parts[1] == "Editotsu" ? [parts[2]] : new[] { parts[1], parts[2] })
        {
            var part = look.CreateElement("text");
            part.InnerText = line;
            words.AppendChild(part);
        }
        ToastNotificationManager.CreateToastNotifier(Program.Identity).Show(new ToastNotification(look) { Tag = parts[0], Group = "alerts" });
    }
}

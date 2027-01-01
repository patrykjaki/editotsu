using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using Microsoft.UI;
using Microsoft.UI.Input;
using Microsoft.UI.Windowing;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Hosting;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Media.Imaging;
using Windows.System;
using Windows.UI.Core;

namespace Editotsu;

/// <summary>
/// Microsoft's own sidebar with its search box, in a window inside Java's window, and the title bar with the buttons of Windows.
/// What it lists, what is marked and how wide it is comes from Java; it only says what was pressed.
/// </summary>
sealed class Sidebar
{
    public delegate void Listener(Word word, int number = 0, string text = "");

    const double Wide = 240;
    const double Narrow = 48;

    readonly nint window;
    readonly Listener say;
    readonly DesktopWindowXamlSource source;
    readonly AppWindowTitleBar bar;
    readonly InputNonClientPointerSource pointer;
    readonly Mica mica = new();
    readonly Grid root;
    readonly NavigationView view;
    readonly AutoSuggestBox search = new() { QueryIcon = new SymbolIcon(Symbol.Find), Margin = new Thickness(12, 4, 12, 8) };
    readonly StackPanel head;
    readonly Button back;
    readonly Button fold;
    readonly Dictionary<int, NavigationViewItem> rows = [];
    readonly Dictionary<int, int> counts = [];
    int selected = -1;
    int searchRow = -1;
    int width;
    bool wide = true;

    public bool InFront { set => mica.InFront = value; }

    public Sidebar(nint window, DesktopWindowXamlSource source, Listener say)
    {
        this.window = window;
        this.source = source;
        this.say = say;
        var frame = Win32Interop.GetWindowIdFromWindow(window);
        source.Initialize(frame);

        search.QuerySubmitted += (_, e) => say(Word.Sent, text: e.QueryText);
        back = HeadButton("\uE72B", () => say(Word.Back));
        fold = HeadButton("\uE700", () => say(Word.Fold));
        // The field is not given to the view as its own: that empties the list for a moment whenever it comes or goes.
        head = new StackPanel { Children = { FirstRow(), search } };
        view = new NavigationView
        {
            PaneDisplayMode = NavigationViewPaneDisplayMode.Left,
            OpenPaneLength = Wide,
            CompactPaneLength = Narrow,
            PaneHeader = head,
            IsBackButtonVisible = NavigationViewBackButtonVisible.Collapsed,
            IsPaneToggleButtonVisible = false,
            IsSettingsVisible = false,
            IsTitleBarAutoPaddingEnabled = false,
            AlwaysShowHeader = false,
        };
        view.ItemInvoked += (_, e) => { if (e.InvokedItemContainer?.Tag is int chosen) say(Word.Chosen, chosen); };
        view.BackRequested += (_, _) => say(Word.Back);
        // The folded sidebar has WinUI's own button. Java hears of it and then says how it is.
        view.PaneOpening += (_, _) => { if (!wide) say(Word.Fold); };

        root = new Grid { Children = { view } };
        root.PreviewKeyDown += PassKeysOn;
        root.PointerPressed += (_, e) => { if (e.GetCurrentPoint(root).Properties.IsXButton1Pressed) say(Word.Back); };
        source.Content = root;
        source.SystemBackdrop = mica;
        source.TakeFocusRequested += (_, e) =>
        {
            // Java hands the keyboard on to its page once its window has it.
            Native.SetFocus(window);
            say(Word.Leave, e.Request.Reason == XamlSourceFocusNavigationReason.Last ? 1 : 0);
        };
        // Last: if anything before it fails, the title bar is as it was.
        bar = TakeTitleBar(frame);
        pointer = InputNonClientPointerSource.GetForWindowId(frame);
        view.LayoutUpdated += GiveButtonsTheMouse;
    }

    /// <summary>The window is going. WinUI lays the sidebar out once more after that, when there is no title bar left.</summary>
    public void Leave() => view.LayoutUpdated -= GiveButtonsTheMouse;

    public void Obey(Order order, int number, string text)
    {
        switch (order)
        {
            case Order.Width: width = number; Fit(); break;
            // 1: as wide as it goes, 0: folded, -1: folded because the window has no room for more.
            case Order.Wide: Fold(number > 0, canOpen: number >= 0); break;
            case Order.Names: Name(text.Split('\n')); break;
            case Order.Tabs: searchRow = number; List(view.MenuItems, text); break;
            case Order.Footer: List(view.FooterMenuItems, text); break;
            case Order.Count: counts[number] = int.Parse(text); Badge(number); break;
            case Order.Select: selected = number; Mark(); break;
            case Order.Back: back.IsEnabled = view.IsBackEnabled = number != 0; break;
            case Order.Dark: Paint(number != 0); break;
            case Order.Focus:
                source.NavigateFocus(new XamlSourceFocusNavigationRequest(number != 0 ? XamlSourceFocusNavigationReason.Last : XamlSourceFocusNavigationReason.First));
                break;
            case Order.Search:
                source.NavigateFocus(new XamlSourceFocusNavigationRequest(XamlSourceFocusNavigationReason.Programmatic));
                search.Focus(FocusState.Keyboard);
                break;
        }
    }

    /// <summary>
    /// As high as the window. Without a width, over a video for example, there is no sidebar. It always has room for its full width and
    /// only shows a part: made wider step by step it would be white until WinUI has caught up, and lose its list on the way.
    /// </summary>
    public void Fit()
    {
        if (width == 0) { source.SiteBridge.Hide(); return; }
        var height = Native.PageHeight(window);
        source.SiteBridge.MoveAndResize(new Windows.Graphics.RectInt32(0, 0, Math.Max(width, (int)(Wide * Native.Scale(window))), height));
        Native.ShowOnly(Win32Interop.GetWindowFromWindowId(source.SiteBridge.WindowId), width, height);
        source.SiteBridge.MoveInZOrderAtTop();
        source.SiteBridge.Show();
    }

    void Fold(bool open, bool canOpen)
    {
        wide = open;
        // Without room for the field, a row leads to the page that has one.
        head.Visibility = open ? Visibility.Visible : Visibility.Collapsed;
        view.IsBackButtonVisible = open ? NavigationViewBackButtonVisible.Collapsed : NavigationViewBackButtonVisible.Visible;
        view.IsPaneToggleButtonVisible = !open && canOpen;
        view.IsPaneOpen = open;
        ShowSearchRow();
    }

    void ShowSearchRow()
    {
        if (rows.TryGetValue(searchRow, out var row)) row.Visibility = wide ? Visibility.Collapsed : Visibility.Visible;
    }

    void Name(string[] names)
    {
        foreach (var (button, name) in new[] { (back, names[0]), (fold, names[1]) })
        {
            AutomationProperties.SetName(button, name);
            ToolTipService.SetToolTip(button, name);
        }
        search.PlaceholderText = names[2];
    }

    /// <summary>One row a line: its number, its icon and its name. An empty line begins a new group.</summary>
    void List(IList<object> list, string text)
    {
        foreach (var gone in list.OfType<NavigationViewItem>()) rows.Remove((int)gone.Tag);
        list.Clear();
        foreach (var line in text.Split('\n'))
        {
            if (line.Length == 0) { list.Add(new NavigationViewItemSeparator()); continue; }
            var parts = line.Split('\t');
            var number = int.Parse(parts[0]);
            var row = new NavigationViewItem { Tag = number, Content = parts[2], Icon = new FontIcon { Glyph = ((char)int.Parse(parts[1])).ToString() } };
            rows[number] = row;
            list.Add(row);
            Badge(number);
        }
        ShowSearchRow();
        Mark();
    }

    void Badge(int number)
    {
        if (rows.TryGetValue(number, out var row)) row.InfoBadge = counts.GetValueOrDefault(number) is > 0 and var count ? new InfoBadge { Value = count } : null;
    }

    void Mark() => view.SelectedItem = rows.GetValueOrDefault(selected);

    void Paint(bool dark)
    {
        root.RequestedTheme = dark ? ElementTheme.Dark : ElementTheme.Light;
        mica.Dark = dark;
        var front = dark ? (byte)255 : (byte)0;
        bar.ButtonForegroundColor = bar.ButtonHoverForegroundColor = bar.ButtonPressedForegroundColor = Windows.UI.Color.FromArgb(255, front, front, front);
        bar.ButtonHoverBackgroundColor = Windows.UI.Color.FromArgb(0x18, front, front, front);
        bar.ButtonPressedBackgroundColor = Windows.UI.Color.FromArgb(0x10, front, front, front);
    }

    /// <summary>
    /// The page goes up to the window's edge, and only the three buttons of Windows lie on it. They stay Windows' own, with everything
    /// they can: the window layouts, the red close button, and the names a screen reader says.
    /// </summary>
    static AppWindowTitleBar TakeTitleBar(WindowId window)
    {
        var bar = AppWindow.GetFromWindowId(window).TitleBar;
        bar.ExtendsContentIntoTitleBar = true;
        bar.PreferredTheme = TitleBarTheme.UseDefaultAppMode;
        bar.ButtonBackgroundColor = bar.ButtonInactiveBackgroundColor = Colors.Transparent;
        return bar;
    }

    /// <summary>
    /// Undoes <see cref="TakeTitleBar"/>. False if it wasn't taken. Otherwise the window has a plain title bar above the page from now on:
    /// WinUI doesn't let go of it completely, so the app can't draw its own there.
    /// </summary>
    public static bool GiveTitleBarBack(nint window)
    {
        var bar = AppWindow.GetFromWindowId(Win32Interop.GetWindowIdFromWindow(window)).TitleBar;
        if (!bar.ExtendsContentIntoTitleBar) return false;
        bar.ResetToDefault();
        bar.ExtendsContentIntoTitleBar = false;
        return true;
    }

    /// <summary>Back, our icon, the name and the button that folds, in one row.</summary>
    Grid FirstRow()
    {
        var name = new TextBlock { Text = "Editotsu", VerticalAlignment = VerticalAlignment.Center };
        var icon = new Image { Width = 20, Height = 20, Source = new BitmapImage(new Uri(Path.Combine(AppContext.BaseDirectory, "icon.png"))) };
        var grid = new Grid { Height = 44, Margin = new Thickness(4, 0, 4, 0), ColumnSpacing = 8 };
        FrameworkElement[] row = [back, icon, name, fold];
        for (var i = 0; i < row.Length; i++)
        {
            grid.ColumnDefinitions.Add(new ColumnDefinition { Width = row[i] == name ? new GridLength(1, GridUnitType.Star) : GridLength.Auto });
            Grid.SetColumn(row[i], i);
            grid.Children.Add(row[i]);
        }
        return grid;
    }

    static Button HeadButton(string glyph, Action press)
    {
        var button = new Button
        {
            Content = new FontIcon { Glyph = glyph, FontSize = 14 }, Width = 40, Height = 36, Padding = new Thickness(0),
            Background = new SolidColorBrush(Colors.Transparent), BorderThickness = new Thickness(0),
        };
        button.Resources["ButtonBackgroundDisabled"] = new SolidColorBrush(Colors.Transparent);
        button.Click += (_, _) => press();
        return button;
    }

    Windows.Graphics.RectInt32[] given = [];

    /// <summary>The strip on top moves the window, except where these buttons are.</summary>
    void GiveButtonsTheMouse(object? sender, object e)
    {
        if (view.XamlRoot is not { } xaml) return;
        var scale = xaml.RasterizationScale;
        Windows.Graphics.RectInt32 Pixels(Windows.Foundation.Rect at) => new((int)(at.X * scale), (int)(at.Y * scale), (int)(at.Width * scale), (int)(at.Height * scale));
        var buttons = width == 0 ? [] : wide
            ? new[] { back, fold }.Where(it => it.ActualWidth > 0).Select(it => Pixels(it.TransformToVisual(null).TransformBounds(new(0, 0, it.ActualWidth, it.ActualHeight)))).ToArray()
            : [Pixels(new(0, 0, Narrow, Narrow))];
        if (buttons.SequenceEqual(given)) return;
        given = buttons;
        pointer.SetRegionRects(NonClientRegionKind.Passthrough, buttons);
    }

    static bool Held(VirtualKey key) => InputKeyboardSource.GetKeyStateForCurrentThread(key).HasFlag(CoreVirtualKeyStates.Down);

    /// <summary>The app's own keys work here too. What a text field needs stays.</summary>
    void PassKeysOn(object sender, KeyRoutedEventArgs e)
    {
        const int comma = 188, plus = 187, minus = 189, bracket = 219;
        var key = (int)e.Key;
        // Windows says Ctrl and Alt for AltGr, which writes letters: ę is AltGr and E.
        var ours = Held(VirtualKey.Control) && !Held(VirtualKey.Menu)
            ? key is >= '1' and <= '8' or 'E' or 'F' or comma or plus or minus or bracket
            : e.Key == VirtualKey.Left && Held(VirtualKey.Menu) || e.Key == VirtualKey.Escape;
        if (!ours) return;
        e.Handled = true;
        say(Word.Key, key);
    }
}

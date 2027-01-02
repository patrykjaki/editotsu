using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Numerics;
using Microsoft.UI;
using Microsoft.UI.Composition;
using Microsoft.UI.Input;
using Microsoft.UI.Windowing;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Controls.AnimatedVisuals;
using Microsoft.UI.Xaml.Controls.Primitives;
using Microsoft.UI.Xaml.Hosting;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Markup;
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

    /// <summary>The numbers of the rows that are no pages, and of what the account's tray can do. As in Frame.kt.</summary>
    const int Account = -2, Settings = -4, Incognito = -6, Offline = -7, SignOut = -8, Rescue = -9;

    // Signs of Windows' icon font. WinUI has moving drawings of these three.
    const string Back = "\uE72B";
    const string Find = "\uE721";
    const string Gear = "\uE713";
    const string Hidden = "\uED1A";

    /// <summary>MyAnimeList's sign, which Windows doesn't have. The same as in ic_myanimelist.xml.</summary>
    const string MyAnimeList = "M8.273,7.247v8.423l-2.103,-0.003v-5.216l-2.03,2.404 -1.989,-2.458 -0.02,5.285L0.001,15.682L0,7.247h2.203l1.865,2.545 2.015,-2.546 2.19,0.001zM16.901,9.316l0.025,6.335h-2.365l-0.008,-2.871h-2.8c0.07,0.499 0.21,1.266 0.417,1.779 0.155,0.381 0.298,0.751 0.583,1.128l-1.705,1.125c-0.349,-0.636 -0.622,-1.337 -0.878,-2.082a9.296,9.296 0,0 1,-0.507 -2.179c-0.085,-0.75 -0.097,-1.471 0.107,-2.212a3.908,3.908 0,0 1,1.161 -1.866c0.313,-0.293 0.749,-0.5 1.1,-0.687 0.351,-0.187 0.743,-0.264 1.107,-0.359a7.405,7.405 0,0 1,1.191 -0.183c0.398,-0.034 1.107,-0.066 2.39,-0.028l0.545,1.749L14.51,8.965c-0.593,0.008 -0.878,0.001 -1.341,0.209a2.236,2.236 0,0 0,-1.278 1.92l2.663,0.033 0.038,-1.81h2.309zM20.893,7.217v6.627l3.107,0.032 -0.43,1.775h-4.807L18.763,7.187l2.13,0.03z";

    readonly nint window;
    readonly Listener say;
    readonly DesktopWindowXamlSource source;
    readonly AppWindowTitleBar bar;
    readonly InputNonClientPointerSource pointer;
    readonly Mica mica = new();
    readonly Grid root;
    readonly NavigationView view;
    readonly PulledRows pulled;
    // What was typed stays while the arrows go through the suggestions: those are pictures with words, and no text for the field.
    readonly AutoSuggestBox search = new() { QueryIcon = Icon(Find, 16, calm: false), Margin = new Thickness(12, 4, 12, 8), UpdateTextOnSelect = false };
    readonly StackPanel head;
    readonly Button back;
    readonly Button fold;
    string[] names = ["", "", "", ""];
    readonly Dictionary<int, NavigationViewItem> rows = [];
    /// <summary>The signs of those rows that have no picture of their own.</summary>
    readonly Dictionary<int, string> signs = [];
    readonly Dictionary<int, int> counts = [];
    int selected = -1;
    int searchRow = -1;
    int width;
    bool wide = true;
    /// <summary>The app's settings want nothing to move. Windows' own say so to WinUI.</summary>
    bool calm;

    public bool InFront { set => mica.InFront = value; }

    public Sidebar(nint window, DesktopWindowXamlSource source, Listener say)
    {
        this.window = window;
        this.source = source;
        this.say = say;
        var frame = Win32Interop.GetWindowIdFromWindow(window);
        source.Initialize(frame);

        search.TextChanged += (_, e) => { if (e.Reason == AutoSuggestionBoxTextChangeReason.UserInput) say(Word.Typed, text: search.Text); };
        // 1: nothing was typed, the field was only gone to.
        search.GotFocus += (_, _) => say(Word.Typed, 1, search.Text);
        search.LostFocus += (_, _) => say(Word.Left);
        search.QuerySubmitted += (_, e) => { if (e.ChosenSuggestion is FrameworkElement { Tag: int taken }) say(Word.Taken, taken, suggested.ToString()); else say(Word.Sent, text: e.QueryText); };
        back = HeadButton(Back, () => say(Word.Back));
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
        pulled = new PulledRows(view, () => TabRows, Arrange);
        view.ItemInvoked += (_, e) =>
        {
            if (answered || pulled.Busy || e.InvokedItemContainer is not { Tag: int chosen } row) return;
            // A screen reader's press on the account comes three times: WinUI marks it, goes back to the open page, and says each.
            answered = true;
            view.DispatcherQueue.TryEnqueue(() => answered = false);
            if (chosen == Account && signedIn) OpenTray(row); else say(Word.Chosen, chosen);
        };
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
            case Order.Tabs:
                searchRow = number;
                tabs = text;
                pulled.Rearrange(() => List(view.MenuItems, text));
                break;
            case Order.Footer: signedIn = number != 0; tray?.Hide(); List(view.FooterMenuItems, text); break;
            case Order.Count: counts[number] = int.Parse(text); Badge(number); break;
            case Order.Select: selected = number; Mark(); break;
            case Order.Back: back.IsEnabled = view.IsBackEnabled = number != 0; break;
            case Order.Dark: dark = number != 0; Paint(); break;
            case Order.Tint: Tint(number, black: text.Length > 0); break;
            case Order.Focus:
                source.NavigateFocus(new XamlSourceFocusNavigationRequest(number != 0 ? XamlSourceFocusNavigationReason.Last : XamlSourceFocusNavigationReason.First));
                break;
            case Order.Search:
                source.NavigateFocus(new XamlSourceFocusNavigationRequest(XamlSourceFocusNavigationReason.Programmatic));
                search.Focus(FocusState.Keyboard);
                break;
            case Order.Words: if (search.Text != text) search.Text = text; break;
            case Order.Suggest: suggested = number; Suggest(text); break;
            case Order.Calm: Rest(number != 0); break;
            case Order.Modes: (incognito, rescue, offline) = ((number & 1) != 0, (number & 4) != 0, (number & 2) != 0); ShowModes(); break;
            case Order.RowMenu: ShowMenu(text); break;
            case Order.Pull: pulled.Allowed = number != 0; break;
            case Order.Tray: trayNames = text.Split('\n'); break;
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
        tray?.Hide();
        // Without room for the field, a row leads to the page that has one.
        head.Visibility = open ? Visibility.Visible : Visibility.Collapsed;
        view.IsBackButtonVisible = open ? NavigationViewBackButtonVisible.Collapsed : NavigationViewBackButtonVisible.Visible;
        view.IsPaneToggleButtonVisible = !open && canOpen;
        view.IsPaneOpen = open;
        ShowRows();
    }

    /// <summary>The wide sidebar has a field to search in, and the account's tray leads to the settings as well.</summary>
    void ShowRows()
    {
        foreach (var (number, elsewhere) in new[] { (searchRow, wide), (Settings, signedIn) })
            if (rows.TryGetValue(number, out var row)) row.Visibility = elsewhere ? Visibility.Collapsed : Visibility.Visible;
    }

    void Name(string[] given)
    {
        names = given;
        foreach (var (button, name) in new[] { (back, names[0]), (fold, names[1]) })
        {
            AutomationProperties.SetName(button, name);
            ToolTipService.SetToolTip(button, name);
        }
        search.PlaceholderText = names[2];
    }

    string[] trayNames = ["", "", "", "", ""];
    bool signedIn;
    /// <summary>A press on a row is being answered.</summary>
    bool answered;
    bool incognito;
    bool rescue;
    bool offline;
    Flyout? tray;
    readonly ToggleButton[] modes = new ToggleButton[3];

    /// <summary>Three switches, the profile, the settings and signing out. A new one each time: opened a second time, the same one may no longer hear the mouse.</summary>
    void OpenTray(FrameworkElement row)
    {
        var tiles = new Grid { ColumnSpacing = 4 };
        foreach (var (at, sign, number) in new (int, FrameworkElement, int)[] { (0, Sign(Hidden), Incognito), (1, Drawn(MyAnimeList), Rescue), (2, Sign("\uF384"), Offline) })
        {
            tiles.ColumnDefinitions.Add(new ColumnDefinition());
            var words = new TextBlock { Text = trayNames[at], FontSize = 12, TextTrimming = TextTrimming.CharacterEllipsis };
            var tile = modes[at] = new ToggleButton
            {
                Content = new StackPanel { Spacing = 6, Children = { sign, words } },
                Height = 60, Padding = new Thickness(2), HorizontalAlignment = HorizontalAlignment.Stretch,
            };
            AutomationProperties.SetName(tile, trayNames[at]);
            tile.Click += (_, _) => say(Word.Chosen, number);
            Grid.SetColumn(tile, at);
            tiles.Children.Add(tile);
        }
        tray = new Flyout
        {
            Content = new StackPanel { Width = Wide - 40, Spacing = 8, Children = { tiles, new MenuFlyoutSeparator(), new StackPanel { Children = { TrayRow("\uE77B", trayNames[3], Account), TrayRow(Gear, names[3], Settings), TrayRow("\uF3B1", trayNames[4], SignOut) } } } },
            Placement = wide ? FlyoutPlacementMode.TopEdgeAlignedLeft : FlyoutPlacementMode.RightEdgeAlignedBottom,
            // Beside the folded sidebar it lies over the page, where WinUI has no room of its own.
            ShouldConstrainToRootBounds = false,
        };
        ShowModes();
        tray.ShowAt(row);
    }

    static FontIcon Sign(string glyph) => new() { Glyph = glyph, FontSize = 18 };

    /// <summary>As large as the signs of the font. In the colour of the words beside it.</summary>
    static Viewbox Drawn(string path) => new() { Width = 18, Height = 18, Child = new PathIcon { Data = (Geometry)XamlBindingHelper.ConvertValue(typeof(Geometry), path), Width = 24, Height = 24 } };

    Button TrayRow(string glyph, string name, int number)
    {
        var words = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 12, Children = { new FontIcon { Glyph = glyph, FontSize = 16 }, new TextBlock { Text = name } } };
        var button = new Button
        {
            Content = words, Height = 36, Padding = new Thickness(10, 0, 10, 0), HorizontalAlignment = HorizontalAlignment.Stretch, HorizontalContentAlignment = HorizontalAlignment.Left,
            Background = new SolidColorBrush(Colors.Transparent), BorderThickness = new Thickness(0),
        };
        AutomationProperties.SetName(button, name);
        button.Click += (_, _) => { tray?.Hide(); say(Word.Chosen, number); };
        return button;
    }

    /// <summary>The switches in the tray, and at the account's row a sign and a ring around the picture while nothing is kept of what is watched.</summary>
    void ShowModes()
    {
        if (modes[0] != null) (modes[0].IsChecked, modes[1].IsChecked, modes[2].IsChecked) = (incognito, rescue, offline);
        if (!rows.TryGetValue(Account, out var row)) return;
        row.InfoBadge = incognito ? new InfoBadge { IconSource = new FontIconSource { Glyph = Hidden } } : null;
        AutomationProperties.SetHelpText(row, incognito ? trayNames[0] : "");
        if (row.Icon is not ImageIcon face) return;
        // Taken away altogether, the ring would stay to be seen. So there is always one, sometimes empty.
        var compositor = ElementCompositionPreview.GetElementVisual(face).Compositor;
        var ring = compositor.CreateShapeVisual();
        ring.Size = new Vector2(FaceSize);
        if (incognito)
        {
            var half = new Vector2(FaceSize / 2);
            var line = compositor.CreateEllipseGeometry();
            line.Radius = half - new Vector2(1);
            var circle = compositor.CreateSpriteShape(line);
            circle.Offset = half;
            circle.StrokeThickness = 2;
            circle.StrokeBrush = compositor.CreateColorBrush(accent);
            ring.Shapes.Add(circle);
        }
        ElementCompositionPreview.SetElementChildVisual(face, ring);
    }

    /// <summary>The number of the list that is shown. Java wants it back with what is taken from it, as it may have a newer one by then.</summary>
    int suggested;

    /// <summary>One suggestion a line: its icon, its name, what it is, and the address of its cover. The last two can be empty.</summary>
    void Suggest(string text)
    {
        var list = text.Length == 0 ? [] : text.Split('\n').Select((line, at) => Suggestion(line.Split('\t'), at)).ToList();
        search.ItemsSource = list;
        search.IsSuggestionListOpen = list.Count > 0 && search.FocusState != FocusState.Unfocused;
    }

    static Grid Suggestion(string[] parts, int at)
    {
        var words = new StackPanel { VerticalAlignment = VerticalAlignment.Center };
        words.Children.Add(new TextBlock { Text = parts[1], TextTrimming = TextTrimming.CharacterEllipsis });
        if (parts[2].Length > 0) words.Children.Add(new TextBlock { Text = parts[2], FontSize = 12, Opacity = 0.7, TextTrimming = TextTrimming.CharacterEllipsis });
        FrameworkElement picture = Picture(parts[3]) is { } cover
            ? new Border { Height = 46, CornerRadius = new CornerRadius(4), Background = new ImageBrush { ImageSource = cover, Stretch = Stretch.UniformToFill } }
            : new FontIcon { Height = 32, Glyph = Glyph(parts[0]), FontSize = 14 };
        picture.Width = 32;
        var row = new Grid { Tag = at, ColumnSpacing = 10, Padding = new Thickness(0, 4, 0, 4) };
        row.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        row.ColumnDefinitions.Add(new ColumnDefinition());
        Grid.SetColumn(words, 1);
        row.Children.Add(picture);
        row.Children.Add(words);
        AutomationProperties.SetName(row, parts[1]);
        return row;
    }

    static string Glyph(string number) => ((char)int.Parse(number)).ToString();

    /// <summary>Null without an address, or with one that isn't any.</summary>
    static BitmapImage? Picture(string address) => Uri.TryCreate(address, UriKind.Absolute, out var place) ? new(place) { DecodePixelWidth = 64 } : null;

    const float FaceSize = 20;

    /// <summary>A round picture in the place of a row's icon.</summary>
    static ImageIcon Face(ImageSource picture)
    {
        var icon = new ImageIcon { Source = picture, Width = FaceSize, Height = FaceSize };
        var visual = ElementCompositionPreview.GetElementVisual(icon);
        var half = new Vector2(FaceSize / 2);
        visual.Clip = visual.Compositor.CreateRectangleClip(0, 0, FaceSize, FaceSize, half, half, half, half);
        return icon;
    }

    /// <summary>What each row was made from.</summary>
    readonly Dictionary<int, string> lines = [];

    /// <summary>One row a line: its number, its icon, its name, and the address of a picture if it has one. An empty line begins a new group.</summary>
    void List(IList<object> list, string text)
    {
        var wanted = text.Split('\n').Select(line => line.Length == 0 ? new NavigationViewItemSeparator() : (object)Row(line)).ToList();
        foreach (var gone in list.OfType<NavigationViewItem>().Except(wanted.OfType<NavigationViewItem>()))
        {
            var number = (int)gone.Tag;
            if (rows.GetValueOrDefault(number) != gone) continue;
            rows.Remove(number);
            lines.Remove(number);
            signs.Remove(number);
        }
        ShowRows();
        if (list.Count == wanted.Count && list.Zip(wanted).All(it => it.First == it.Second || it is (NavigationViewItemSeparator, NavigationViewItemSeparator))) return;
        // The line at the marked row blinks if that one is taken out and put back, so the others are put around it.
        var stays = view.SelectedItem is { } marked && list.Contains(marked) ? wanted.IndexOf(marked) : -1;
        // WinUI's own way to its new place would come on top of ours.
        if (stays >= 0) ElementCompositionPreview.GetElementVisual((UIElement)wanted[stays]).ImplicitAnimations = null;
        for (var i = list.Count - 1; i >= 0; i--) if (stays < 0 || list[i] != wanted[stays]) list.RemoveAt(i);
        for (var i = 0; i < wanted.Count; i++) if (i != stays) list.Insert(i, wanted[i]);
        Mark();
    }

    /// <summary>The one that is there already, unless something about it has changed.</summary>
    NavigationViewItem Row(string line)
    {
        var parts = line.Split('\t');
        var number = int.Parse(parts[0]);
        if (rows.TryGetValue(number, out var row) && lines[number] == line) return row;
        signs.Remove(number);
        // WinUI marks what is pressed, but the account's row opens the tray or the sign-in, and neither is a page.
        row = new NavigationViewItem { Tag = number, SelectsOnInvoked = number != Account, Content = parts[2], Icon = Picture(parts[3]) is { } face ? Face(face) : Icon(signs[number] = Glyph(parts[1]), 16, calm) };
        (rows[number], lines[number]) = (row, line);
        Badge(number);
        if (number == Account) ShowModes();
        if (number < 0 || number == searchRow) return row;
        pulled.Add(row);
        row.ContextRequested += AskForMenu;
        return row;
    }

    (UIElement row, Windows.Foundation.Point? at) asked;

    /// <summary>A right-click on a row, or the key for it. What can be done with it depends on where it is, so Java says it.</summary>
    void AskForMenu(UIElement row, ContextRequestedEventArgs e)
    {
        asked = (row, e.TryGetPosition(row, out var at) ? at : null);
        e.Handled = true;
        say(Word.RowMenu, (int)((FrameworkElement)row).Tag);
    }

    /// <summary>One entry a line: its icon and its name. Java is told the place of the one that is pressed.</summary>
    void ShowMenu(string text)
    {
        // Another list may have come since then.
        if (asked.row is not NavigationViewItem { IsLoaded: true } row) return;
        var menu = new MenuFlyout();
        foreach (var (line, place) in text.Split('\n').Select((line, place) => (line.Split('\t'), place)))
        {
            var entry = new MenuFlyoutItem { Text = line[1], Icon = new FontIcon { Glyph = Glyph(line[0]) } };
            entry.Click += (_, _) => say(Word.RowAct, place);
            menu.Items.Add(entry);
        }
        // Under the mouse, WinUI would show the arrows of a window's edge for a moment. The menu's shadow counts as well.
        menu.ShowAt(row, new FlyoutShowOptions { Position = asked.at is { } at ? new(at.X + 16, at.Y) : null });
    }

    string tabs = "";
    IEnumerable<NavigationViewItem> TabRows => view.MenuItems.OfType<NavigationViewItem>().Where(it => (int)it.Tag != searchRow);

    /// <summary>Java answers a new order with a new list.</summary>
    void Arrange(int[] order)
    {
        if (order.SequenceEqual(TabRows.Select(it => (int)it.Tag))) pulled.Rearrange(() => List(view.MenuItems, tabs));
        else say(Word.Arranged, text: string.Join(',', order));
    }

    void Badge(int number)
    {
        if (rows.TryGetValue(number, out var row)) row.InfoBadge = counts.GetValueOrDefault(number) is > 0 and var count ? new InfoBadge { Value = count } : null;
    }

    void Mark() => view.SelectedItem = rows.GetValueOrDefault(selected);

    /// <summary>WinUI's moving icon for a sign, which knows by itself what the mouse does, or the plain sign.</summary>
    static IconElement Icon(string sign, double size, bool calm)
    {
        IAnimatedVisualSource2? moving = calm ? null : sign switch { Back => new AnimatedBackVisualSource(), Find => new AnimatedFindVisualSource(), Gear => new AnimatedSettingsVisualSource(), _ => null };
        if (moving == null) return new FontIcon { Glyph = sign, FontSize = size };
        var icon = new AnimatedIcon { Source = moving, FallbackIconSource = new FontIconSource { Glyph = sign, FontSize = size }, Width = size, Height = size };
        // There is air around these drawings, and beside the others they would look small. A row makes what is left without it as large as them.
        if (sign != Back) icon.Margin = new Thickness(sign == Find ? -1.5 : -0.5);
        return icon;
    }

    void Rest(bool wanted)
    {
        if (calm == wanted) return;
        calm = pulled.Calm = wanted;
        back.Content = Icon(Back, 14, calm);
        search.QueryIcon = Icon(Find, 16, calm);
        foreach (var (number, sign) in signs) if (rows.TryGetValue(number, out var row)) row.Icon = Icon(sign, 16, calm);
    }

    bool dark = true;
    (int, bool)? tinted;
    Windows.UI.Color accent;

    /// <summary>The theme's colour.</summary>
    void Tint(int colour, bool black)
    {
        if (tinted == (colour, black)) return;
        tinted = (colour, black);
        App.Accent(accent = Windows.UI.Color.FromArgb(255, (byte)(colour >> 16), (byte)(colour >> 8), (byte)colour));
        ShowModes();
        Paint();
    }

    /// <summary>Also after a change of Windows' own colours. A black theme and a contrast theme have nothing shining through.</summary>
    public void Paint()
    {
        var contrast = Contrast.On;
        var black = tinted is (_, true);
        source.SystemBackdrop = contrast || black ? null : mica;
        root.Background = contrast ? new SolidColorBrush(Contrast.Page) : black ? new SolidColorBrush(Colors.Black) : null;
        root.RequestedTheme = dark ? ElementTheme.Dark : ElementTheme.Light;
        mica.Dark = dark;
        bar.ButtonBackgroundColor = bar.ButtonInactiveBackgroundColor = contrast ? Contrast.Page : Colors.Transparent;
        if (contrast)
        {
            bar.ButtonForegroundColor = bar.ButtonInactiveForegroundColor = Contrast.Words;
            bar.ButtonHoverForegroundColor = bar.ButtonPressedForegroundColor = Contrast.OnChosen;
            bar.ButtonHoverBackgroundColor = bar.ButtonPressedBackgroundColor = Contrast.Chosen;
            return;
        }
        var front = dark ? (byte)255 : (byte)0;
        bar.ButtonForegroundColor = bar.ButtonHoverForegroundColor = bar.ButtonPressedForegroundColor = Windows.UI.Color.FromArgb(255, front, front, front);
        // Quieter while another window is in front, but still to be seen on a banner.
        var quiet = dark ? (byte)0xC8 : (byte)0x50;
        bar.ButtonInactiveForegroundColor = Windows.UI.Color.FromArgb(255, quiet, quiet, quiet);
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

    /// <summary>Back, our icon, the name and the button that folds the sidebar, in one row.</summary>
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
            Content = Icon(glyph, 14, calm: false), Width = 40, Height = 36, Padding = new Thickness(0),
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
            ? key is >= '1' and <= '9' or 'E' or 'F' or 'R' or comma or plus or minus or bracket
            : e.Key == VirtualKey.Left && Held(VirtualKey.Menu) || e.Key is VirtualKey.Escape or VirtualKey.F5;
        // The account's tray closes with it by itself.
        var closes = e.Key == VirtualKey.Escape && !search.IsSuggestionListOpen && VisualTreeHelper.GetOpenPopupsForXamlRoot(root.XamlRoot).Count > 0;
        if (!ours || closes) return;
        e.Handled = true;
        say(Word.Key, key);
    }
}

using System;
using System.Collections.Generic;
using System.Linq;
using System.Numerics;
using Microsoft.UI.Composition;
using Microsoft.UI.Input;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Hosting;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Media;
using Windows.Foundation;
using Windows.UI.ViewManagement;

namespace Editotsu;

/// <summary>
/// Rows that are pulled with the mouse to another place, or out of the sidebar. WinUI's view can't do that, and a list that can would look
/// different. So nothing in the view changes: the rows are only drawn elsewhere until they are let go. Then [arranged] hears their numbers
/// in the new order, without the one that was pulled out, and has to list them that way in <see cref="Rearrange"/>, also if it is the old order.
/// </summary>
sealed class PulledRows(NavigationView view, Func<IEnumerable<NavigationViewItem>> rows, Action<int[]> arranged)
{
    /// <summary>This row stays in the sidebar. As in AppState.kt.</summary>
    const int Home = 0;
    /// <summary>A hand isn't still while it presses.</summary>
    const double Begins = 6;
    const double Leaves = 110;
    static readonly TimeSpan Lasts = TimeSpan.FromMilliseconds(250);

    readonly UISettings windows = new();
    Pull? now;

    /// <summary>An experiment: it stands on parts of WinUI that aren't made for it, and somebody has to want it.</summary>
    public bool Allowed { private get; set; }

    /// <summary>The app's settings want nothing to move.</summary>
    public bool Calm { private get; set; }

    /// <summary>Whether a row is on its way. What WinUI takes for a press then is none.</summary>
    public bool Busy => now is { Moves: true };

    /// <summary>
    /// Changes the list with [change], and every row that stays in it glides from where it is seen to its new place. One that was pulled
    /// there is there already.
    /// </summary>
    public void Rearrange(Action change)
    {
        var seen = rows().Where(it => it.IsLoaded).ToDictionary(it => it, Place);
        if (now is { Moves: true } pull)
        {
            for (var i = 0; i < pull.Rows.Length; i++) seen[pull.Rows[i]] = pull.Places[i] + pull.Shifts[i];
            pull.Row.Opacity = 1;
            pull.Row.ClearValue(Control.BackgroundProperty);
            Canvas.SetZIndex(pull.Row, 0);
        }
        now = null;
        change();
        // Else a picture could come between the old places and the new ones.
        view.UpdateLayout();
        foreach (var row in rows())
            if (seen.TryGetValue(row, out var was)) Shift(row, default, atOnce: Still || Math.Abs(was - Place(row)) < 0.5, from: new Vector3(0, (float)(was - Place(row)), 0));
    }

    double Place(UIElement row) => row.TransformToVisual(view).TransformPoint(default).Y;

    sealed class Pull(NavigationViewItem row, Point start)
    {
        public readonly NavigationViewItem Row = row;
        public readonly Point Start = start;
        public NavigationViewItem[] Rows = [];
        /// <summary>How far down each row is, without being pulled.</summary>
        public double[] Places = [];
        /// <summary>How far each is shifted now, or is about to be.</summary>
        public float[] Shifts = [];
        public int From, To;
        public bool Moves, Out, Settles;
        /// <summary>It takes the mouse from WinUI's part of the row just now.</summary>
        public bool Takes;
    }

    public void Add(NavigationViewItem row)
    {
        // WinUI's row takes these for itself.
        row.AddHandler(UIElement.PointerPressedEvent, new PointerEventHandler((_, e) =>
        {
            var at = e.GetCurrentPoint(view);
            // A finger scrolls the list.
            if (Allowed && !Busy && e.Pointer.PointerDeviceType != PointerDeviceType.Touch) now = at.Properties.IsLeftButtonPressed ? new Pull(row, at.Position) : null;
        }), true);
        row.AddHandler(UIElement.PointerMovedEvent, new PointerEventHandler((_, e) =>
        {
            if (now is not { Settles: false } pull || pull.Row != row) return;
            var point = e.GetCurrentPoint(view);
            // It was let go where this row didn't hear of it.
            if (!pull.Moves && !point.Properties.IsLeftButtonPressed) { now = null; return; }
            var (x, y) = (point.Position.X - pull.Start.X, point.Position.Y - pull.Start.Y);
            if (!pull.Moves)
            {
                if (Math.Abs(x) < Begins && Math.Abs(y) < Begins) return;
                Begin(pull);
                pull.Takes = true;
                row.CapturePointer(e.Pointer);
                pull.Takes = false;
            }
            Move(pull, x, y);
            e.Handled = true;
        }), true);
        row.AddHandler(UIElement.PointerReleasedEvent, new PointerEventHandler((_, e) =>
        {
            if (now is not { Settles: false } pull || pull.Row != row) return;
            if (pull.Moves) LetGo(pull); else now = null;
        }), true);
        // WinUI's row takes the mouse when it is pressed, and says that it is lost before it says that it was let go.
        row.PointerCaptureLost += (_, _) =>
        {
            if (now is { Moves: true, Settles: false, Takes: false } pull && pull.Row == row && !(row.PointerCaptures?.Count > 0)) LetGo(pull);
        };
    }

    void Begin(Pull pull)
    {
        pull.Moves = true;
        pull.Rows = rows().ToArray();
        pull.Places = pull.Rows.Select(Place).ToArray();
        pull.From = pull.To = Array.IndexOf(pull.Rows, pull.Row);
        pull.Shifts = new float[pull.Rows.Length];
        Canvas.SetZIndex(pull.Row, 1);
        // What it goes over shines through the sidebar's own colours.
        var grey = view.ActualTheme == ElementTheme.Dark ? (byte)0x38 : (byte)0xFF;
        var back = Contrast.On ? Contrast.Page : Windows.UI.Color.FromArgb(255, grey, grey, grey);
        // The marked one has a colour already, and would lose it afterwards.
        if (!pull.Row.IsSelected) pull.Row.Background = new SolidColorBrush(back);
    }

    void Move(Pull pull, double x, double y)
    {
        var stays = (int)pull.Row.Tag == Home;
        // It gives way a little and no more.
        if (stays) x /= 6;
        pull.Out = Math.Abs(x) > Leaves;
        var at = pull.Places[pull.From] + y;
        pull.To = Array.IndexOf(pull.Places, pull.Places.MinBy(it => Math.Abs(it - at)));
        y = Math.Clamp(y, pull.Places[0] - pull.Places[pull.From] - 12, pull.Places[^1] - pull.Places[pull.From] + 12);
        Shift(pull.Row, new Vector3((float)x, (float)y, 0), atOnce: true);
        pull.Row.Opacity = pull.Out ? 0.45 : 1;
        MakeRoom(pull);
    }

    /// <summary>The others stand as if it was where it would go, or as if it wasn't there.</summary>
    void MakeRoom(Pull pull)
    {
        for (var i = 0; i < pull.Rows.Length; i++)
        {
            if (i == pull.From) continue;
            var to = i > pull.From ? i - 1 : i;
            if (!pull.Out && to >= pull.To) to++;
            var shift = (float)(pull.Places[to] - pull.Places[i]);
            if (shift == pull.Shifts[i]) continue;
            pull.Shifts[i] = shift;
            Shift(pull.Rows[i], new Vector3(0, shift, 0), atOnce: Still);
        }
    }

    void LetGo(Pull pull)
    {
        pull.Settles = true;
        var moving = ElementCompositionPreview.GetElementVisual(view).Compositor.CreateScopedBatch(CompositionBatchTypes.Animation);
        MakeRoom(pull);
        pull.Row.Opacity = pull.Out ? 0 : 1;
        pull.Shifts[pull.From] = (float)(pull.Places[pull.To] - pull.Places[pull.From]);
        if (!pull.Out) Shift(pull.Row, new Vector3(0, pull.Shifts[pull.From], 0), atOnce: Still);
        moving.End();
        moving.Completed += (_, _) =>
        {
            if (now != pull) return;
            var order = pull.Rows.Where(it => it != pull.Row).Select(it => (int)it.Tag).ToList();
            if (!pull.Out) order.Insert(pull.To, (int)pull.Row.Tag);
            arranged([.. order]);
        };
    }

    bool Still => Calm || !windows.AnimationsEnabled;

    /// <summary>WinUI moves parts of its rows itself, and then doesn't let XAML's own way of shifting near them.</summary>
    static void Shift(UIElement row, Vector3 to, bool atOnce, Vector3? from = null)
    {
        ElementCompositionPreview.SetIsTranslationEnabled(row, true);
        var visual = ElementCompositionPreview.GetElementVisual(row);
        // Not heard while it still moves, so [LetGo] waits for the end.
        if (atOnce) { visual.Properties.InsertVector3("Translation", to); return; }
        var way = visual.Compositor.CreateVector3KeyFrameAnimation();
        if (from is { } start) way.InsertKeyFrame(0, start);
        way.InsertKeyFrame(1, to, visual.Compositor.CreateCubicBezierEasingFunction(new Vector2(0.1f, 0.9f), new Vector2(0.2f, 1)));
        way.Duration = Lasts;
        visual.StartAnimation("Translation", way);
    }
}

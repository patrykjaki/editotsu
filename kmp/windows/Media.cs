using System;
using Windows.Media;
using Windows.Storage.Streams;

namespace Editotsu;

/// <summary>
/// What plays, in Windows' own media panel and on its lock screen. That panel, the media keys and headphones all speak to the player
/// through this.
/// </summary>
sealed class Media
{
    public delegate void Listener(Word word, int number, string text = "");

    readonly SystemMediaTransportControls controls;
    (string, string, string) shown;

    public Media(nint window, Listener say)
    {
        controls = SystemMediaTransportControlsInterop.GetForWindow(window);
        controls.IsEnabled = false;
        // Both come on threads of Windows' own.
        controls.ButtonPressed += (_, e) => say(Word.Media, (int)e.Button);
        controls.PlaybackPositionChangeRequested += (_, e) => say(Word.MediaPlace, (int)Math.Max(0, e.RequestedPlaybackPosition.TotalMilliseconds));
    }

    /// <summary>Nothing when [text] is empty. Otherwise one value a line, as WinFrame.kt writes them.</summary>
    public void Show(string text)
    {
        if (text.Length == 0)
        {
            shown = default;
            controls.PlaybackStatus = MediaPlaybackStatus.Closed;
            controls.DisplayUpdater.ClearAll();
            controls.DisplayUpdater.Update();
            controls.IsEnabled = false;
            return;
        }
        var parts = text.Split('\n');
        controls.IsEnabled = controls.IsPlayEnabled = controls.IsPauseEnabled = controls.IsStopEnabled = true;
        controls.IsFastForwardEnabled = controls.IsRewindEnabled = true;
        controls.IsNextEnabled = parts[4] == "true";
        controls.IsPreviousEnabled = parts[5] == "true";
        controls.PlaybackRate = double.Parse(parts[3]);
        controls.PlaybackStatus = parts[0] == "true" ? MediaPlaybackStatus.Playing : MediaPlaybackStatus.Paused;
        var end = TimeSpan.FromMilliseconds(long.Parse(parts[2]));
        controls.UpdateTimelineProperties(new SystemMediaTransportControlsTimelineProperties
        {
            EndTime = end, MaxSeekTime = end, Position = TimeSpan.FromMilliseconds(long.Parse(parts[1])),
        });
        Describe((parts[6], parts[7], parts[8]));
    }

    /// <summary>Only when something has changed: the panel would load the picture anew each time.</summary>
    void Describe((string Title, string Subtitle, string Picture) now)
    {
        if (now == shown) return;
        shown = now;
        var about = controls.DisplayUpdater;
        about.ClearAll();
        about.Type = MediaPlaybackType.Video;
        about.VideoProperties.Title = now.Title;
        about.VideoProperties.Subtitle = now.Subtitle;
        if (Uri.TryCreate(now.Picture, UriKind.Absolute, out var place) && place.Scheme is "http" or "https") about.Thumbnail = RandomAccessStreamReference.CreateFromUri(place);
        about.Update();
    }
}

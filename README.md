<div align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset=".github/assets/editotsu-wordmark-dark.svg">
    <img src=".github/assets/editotsu-wordmark-light.svg" alt="Editotsu" width="480">
  </picture>

  <h3>Anime, manga and novels on Android.</h3>

  <p>A free app that keeps your <a href="https://anilist.co">AniList</a> and <a href="https://myanimelist.net">MyAnimeList</a> up to date while you watch and read.</p>

  <p>
    <a href="https://github.com/patrykjaki/editotsu/releases/latest"><img src="https://img.shields.io/github/v/release/patrykjaki/editotsu?label=download&style=for-the-badge&labelColor=162129&color=00AE9F" alt="Download the latest release"/></a>
    <a href="https://discord.gg/eSbwDzfHSH"><img src="https://img.shields.io/badge/discord-join-1b2a33?labelColor=162129&style=for-the-badge&logo=discord&logoColor=white" alt="Join the Discord"/></a>
  </p>
</div>

<img src=".github/assets/screens.webp" alt="Editotsu: Home, the player, home screen widgets and a title page" width="100%">

## Features

As a fork of [Dantotsu](https://git.rebelonion.dev/rebelonion/Dantotsu), Editotsu keeps its core features: anime, manga and novels through extensions, AniList and MyAnimeList tracking, downloads, a calendar, widgets and themes.

Some of what Editotsu adds:

- **Customization**: choose your navigation bar, Home rows and banner, cover shapes and player buttons
- **Design**: every screen redesigned in Material 3 Expressive
- **Player**: our own, built on mpv, with styled subtitles, upscaling and a skip button for openings
- **Songs**: play, favorite and download anime openings and endings
- **Lists**: sync between AniList and MyAnimeList, plus Rescue mode when AniList is down
- **Extensions**: Cloudstream extensions alongside Aniyomi

<p align="center">
  <img src=".github/assets/screens-tour.webp" alt="A short tour: the welcome page, Home, the calendar, choosing the navigation bar, a title page and three themes" width="300">
</p>

<img src=".github/assets/screens-themes.webp" alt="The theme picker, an anime list, the songs of an anime and the calendar in pure black" width="100%">

## Download

Get the APK from [Releases](https://github.com/patrykjaki/editotsu/releases/latest). You need Android 8.0 or newer.

| File name | Who it's for |
| --- | --- |
| `google-arm64-v8a` | Almost everyone |
| `google-universal` | Older phones |
| `fdroid-arm64-v8a`, `fdroid-universal` | Phones without Google services |

You can also get updates with [Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/patrykjaki/editotsu).

> [!IMPORTANT]
> Editotsu does not host, provide, distribute or index any media, and it comes with no content sources. Watching and reading only work through extensions that you install yourself. Other people make them, and they are not part of Editotsu. Only use them for media you are allowed to access, such as your own media server. You are responsible for what you install and for following the law and the terms of the services you use.
>
> Editotsu has no server of its own and comes without warranty. Crash reports and analytics are off. The services it talks to are in the [privacy policy](privacy_policy.md).

## Join the community

Get help, share your setup and see what's coming next.

<a href="https://discord.gg/eSbwDzfHSH"><img src=".github/assets/discord.svg" alt="Discord" height="40"></a>

## Contribute

Report bugs and suggest ideas in the [issues](https://github.com/patrykjaki/editotsu/issues) or on [Discord](https://discord.gg/eSbwDzfHSH). Please open an issue before you start on a large pull request.

<details>
<summary>Build from source</summary>

You need Android Studio, the Android SDK with compile API 37, and JDK 21.

```bash
git clone https://github.com/patrykjaki/editotsu.git
cd editotsu
./gradlew assembleGoogleDebug
./gradlew :app:testGoogleDebugUnitTest :app:testFdroidDebugUnitTest
```

</details>

## Credits

- [Dantotsu](https://git.rebelonion.dev/rebelonion/Dantotsu) by rebelonion and contributors: the app Editotsu is a fork of
- [Aniyomi](https://github.com/aniyomiorg/aniyomi) and [Cloudstream](https://github.com/recloudstream/cloudstream): extension support
- [mpv](https://mpv.io): video playback
- [CuNNy](https://github.com/funnyplanter/CuNNy) by funnyplanter: upscaling
- [AnimeThemes](https://animethemes.moe): openings and endings
- [AniSkip](https://github.com/aniskip): skip times

## License

[Unabandon Public License](LICENSE.md), the same as Dantotsu.

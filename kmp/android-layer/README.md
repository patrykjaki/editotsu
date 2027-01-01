# Android layer

Lets extensions, which are made for Android, run on a computer.

`suwayomi/` is a copy from [Suwayomi-Server](https://github.com/Suwayomi/Suwayomi-Server) at commit `5e35b79`
(28 December 2026), Mozilla Public License 2.0, see `suwayomi/LICENSE`. What we don't use is left out in
`build.gradle.kts`, and what we need differently lives in `core/`. The one change, marked "Editotsu", is in
`JavaSharedPreferences.kt`: settings are saved in one step and also when the app ends, so that none are lost.
`suwayomi/server` (the cookie store) is compiled by `core`, which has OkHttp.

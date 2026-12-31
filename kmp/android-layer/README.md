# Android layer

Lets extensions, which are made for Android, run on a computer.

`suwayomi/` is an unmodified copy from [Suwayomi-Server](https://github.com/Suwayomi/Suwayomi-Server) at commit `5e35b79`
(28 December 2026), Mozilla Public License 2.0, see `suwayomi/LICENSE`. Keep it unmodified: what we don't use is left out
in `build.gradle.kts`, and what we need differently lives in `core/`.
`suwayomi/server` (the cookie store) is compiled by `core`, which has OkHttp.

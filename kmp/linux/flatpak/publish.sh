#!/bin/bash
# Puts a built Flatpak into the repository that people get their updates from:
#   FLATPAK_GPG_KEY="$(cat key)" kmp/linux/flatpak/publish.sh Editotsu-2.0.0-alpha01-linux-x64.flatpak https://patrykjaki.github.io/editotsu
# The address is where it is now. Its newest versions are taken from there, and site/ is what goes there next.
# The key is a private one without a password. Whoever has added the repository only takes what is signed with the same.
set -eo pipefail
file=$(realpath "$1")
url=${2%/}
cd "$(dirname "$0")"
app=ani.editotsu.desktop

name=$(basename "$file")
if [[ ! $name =~ ^Editotsu-([0-9.]+(-(alpha|beta|rc)[0-9]{2})?)-linux-x64\.flatpak$ ]]; then echo "Not a built Flatpak: $name" >&2; exit 1; fi
version=${BASH_REMATCH[1]}
# As on the other systems: who has a stable version only gets stable ones, who has any other gets everything that is newer.
channels=(beta)
[ -n "${BASH_REMATCH[2]}" ] || channels=(stable beta)

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
export GNUPGHOME=$work/keys
mkdir -m 700 "$GNUPGHOME"
gpg --batch --quiet --import <<< "$FLATPAK_GPG_KEY"
key=$(gpg --batch --list-secret-keys --with-colons | awk -F: '$1 == "fpr" { print $10; exit }')
gpg --batch --export "$key" > "$work/public"
sign=(--gpg-sign="$key" --gpg-homedir="$GNUPGHOME")

rm -rf site
mkdir site
repo=site/repo
ostree init --repo="$repo" --mode=archive
# Only when it says that there is none yet, a new one is begun. Anything else would throw away what people have.
case $(curl -sSL --retry 3 -o /dev/null -w '%{http_code}' "$url/repo/config") in
    200)
        ostree --repo="$repo" remote add --gpg-import="$work/public" --set=gpg-verify-summary=true now "$url/repo"
        refs=$(ostree --repo="$repo" remote refs now)
        for ref in $(grep -o "app/$app/.*" <<< "$refs"); do ostree --repo="$repo" pull --mirror --depth=1 now "$ref"; done
        ostree --repo="$repo" remote delete now
        ;;
    404) echo "There is no repository at $url yet. This is its first version." ;;
    *) echo "Can't tell what is at $url now." >&2; exit 1 ;;
esac

ostree init --repo="$work/built" --mode=archive
flatpak build-import-bundle --no-update-summary "$work/built" "$file"
built=$(ostree --repo="$work/built" refs)
put=
for channel in "${channels[@]}"; do
    ref=app/$app/x86_64/$channel
    before=$(ostree --repo="$repo" show "$ref" 2> /dev/null | sed -n 's/^ *Editotsu //p' || true)
    # A mended 2.0.1 isn't for those who have 2.1.0-beta01 already. "~" sorts before nothing, "-" after it.
    if [ "$(printf '%s\n' "$before" "$version" | tr - '~' | sort -V | tail -1)" != "${version/-/\~}" ]; then echo "$channel stays at $before"; continue; fi
    flatpak build-commit-from --no-update-summary --force --subject="Editotsu $version" "${sign[@]}" --src-repo="$work/built" --src-ref="$built" "$repo" "$ref"
    put+=" $channel"
done
if [ -z "$put" ]; then echo "$version is older than what is there" >&2; exit 1; fi
flatpak build-update-repo --title=Editotsu --homepage=https://github.com/patrykjaki/editotsu --default-branch=stable --prune --prune-depth=1 "${sign[@]}" "$repo"

links=
for channel in stable beta; do
    ostree --repo="$repo" rev-parse "app/$app/x86_64/$channel" > /dev/null 2>&1 || continue
    [ $channel = stable ] && ref=editotsu.flatpakref || ref=editotsu-beta.flatpakref
    cat > "site/$ref" <<END
[Flatpak Ref]
Title=Editotsu
Name=$app
Branch=$channel
Url=$url/repo/
SuggestRemoteName=editotsu
Homepage=https://github.com/patrykjaki/editotsu
RuntimeRepo=https://dl.flathub.org/repo/flathub.flatpakrepo
GPGKey=$(base64 -w0 "$work/public")
IsRuntime=false
END
    links+="<p><a href=\"$ref\">Editotsu, $channel</a><br><code>flatpak install $url/$ref</code></p>"
done
cat > site/index.html <<END
<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><meta name="color-scheme" content="light dark">
<title>Editotsu for Linux</title><body style="font: 1rem system-ui; max-width: 40rem; margin: 4rem auto; padding: 0 1rem"><h1>Editotsu for Linux</h1>
<p>Open a link with your software center, or use the command. Updates come by themselves with those of your other Flatpaks.</p>
$links
<p><a href="https://github.com/patrykjaki/editotsu">GitHub</a></p>
END
size=$(du -sm site | cut -f1)
echo "$version is in$put, $size MB in all"
# GitHub Pages takes 1 GB.
if [ "$size" -gt 950 ]; then echo "That is too much for GitHub Pages." >&2; exit 1; fi

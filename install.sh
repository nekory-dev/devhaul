#!/bin/sh
# Installs devhaul for the current user on Linux or macOS, or updates it. No root needed.
#   curl -fsSL https://raw.githubusercontent.com/nekory-dev/devhaul/main/install.sh | sh
#
# 1. Downloads the latest release and compares its SHA-256
# 2. Starts the new version once, and only then replaces the old one
# 3. Puts the command into ~/.local/bin and adds that folder to your PATH if it is missing
#
# Settings (environment variables):
#   DEVHAUL_INSTALL_DIR     where to install (default: ~/.local/share/devhaul)
#   DEVHAUL_BIN_DIR         where to put the command (default: ~/.local/bin)
#   DEVHAUL_NO_MODIFY_PATH  set to 1 to leave your shell settings alone
#   DEVHAUL_DOWNLOAD_URL    where to download from (for tests)

set -eu

fail() {
    echo "$*" >&2
    exit 1
}

download() {
    if command -v curl >/dev/null 2>&1; then
        curl -fsSL "$1" -o "$2"
    elif command -v wget >/dev/null 2>&1; then
        wget -q "$1" -O "$2"
    else
        fail "curl or wget is needed."
    fi || fail "Could not download $1"
}

sha256() {
    if command -v sha256sum >/dev/null 2>&1; then sha256sum "$1"; else shasum -a 256 "$1"; fi | cut -c1-64
}

# Prints the settings file of the shell in use. Nothing for a shell this script does not know
shell_settings() {
    shell=${SHELL:-}
    case "${shell##*/}" in
        zsh) echo "${ZDOTDIR:-$HOME}/.zshrc" ;;
        bash) if [ "$(uname -s)" = Darwin ]; then echo "$HOME/.bash_profile"; else echo "$HOME/.bashrc"; fi ;;
    esac
}

# Puts the old version back if the installer is stopped while replacing it
clean_up() {
    if [ -e "$work/old" ] && [ ! -e "$target/$top" ]; then mv "$work/old" "$target/$top" || return; fi
    rm -rf "$work"
}

# In a function, so that a download that stops halfway runs nothing
main() {
    case "$(uname -s)" in
        Linux)
            [ "$(uname -m)" = x86_64 ] || fail "devhaul supports x86_64 on Linux, not $(uname -m)."
            kind='linux-x64' top=devhaul program=devhaul/bin/devhaul ;;
        Darwin)
            [ "$(sysctl -n hw.optional.arm64 2>/dev/null)" = 1 ] || fail "devhaul supports Macs with Apple silicon, not Intel Macs."
            kind='macos-arm64' top=devhaul.app program=devhaul.app/Contents/MacOS/devhaul ;;
        *) fail "devhaul supports Linux, macOS and Windows. On Windows, use install.ps1." ;;
    esac
    url=${DEVHAUL_DOWNLOAD_URL:-https://github.com/nekory-dev/devhaul/releases/latest/download}
    target=${DEVHAUL_INSTALL_DIR:-$HOME/.local/share/devhaul}
    bin=${DEVHAUL_BIN_DIR:-$HOME/.local/bin}
    mark='# Written by the devhaul installer'

    if [ -e "$bin/devhaul" ] && ! grep -qF "$mark" "$bin/devhaul" 2>/dev/null; then
        fail "$bin/devhaul exists and was not written by this installer. Remove it or set DEVHAUL_BIN_DIR."
    fi
    mkdir -p "$target" "$bin"
    target=$(cd "$target" && pwd)
    bin=$(cd "$bin" && pwd)

    # Inside the target, so that replacing is a rename on the same disk
    work=$(mktemp -d "$target/.install-XXXXXX")
    trap clean_up EXIT
    trap 'exit 1' HUP INT TERM

    download "$url/SHA256SUMS" "$work/SHA256SUMS"
    line=$(grep -E "^[0-9a-f]{64} [ *]devhaul-[0-9.]+-$kind\.tar\.gz\$" "$work/SHA256SUMS") || fail "The latest release has no file for this computer ($kind)."
    hash=$(printf '%s\n' "$line" | cut -c1-64)
    name=$(printf '%s\n' "$line" | cut -c67-)

    echo "Downloading $name"
    download "$url/$name" "$work/$name"
    [ "$(sha256 "$work/$name")" = "$hash" ] || fail "The download is damaged: its SHA-256 does not match. Nothing was changed. Please try again."

    mkdir "$work/new"
    tar xzf "$work/$name" -C "$work/new"
    version=$("$work/new/$program" --version) || fail "The new version does not start on this computer. Nothing was changed."

    if [ -e "$target/$top" ]; then mv "$target/$top" "$work/old"; fi
    mv "$work/new/$top" "$target/$top" || fail "Could not replace the old version, so it was left as it is."

    # A small script instead of a link: the program looks for its files next to the path it was started with
    quoted=$(printf '%s' "$target/$program" | sed "s/'/'\\\\''/g")
    printf '#!/bin/sh\n%s\nexec '\''%s'\'' "$@"\n' "$mark" "$quoted" >"$work/command"
    chmod 755 "$work/command"
    mv -f "$work/command" "$bin/devhaul"

    echo "Installed $version"
    echo "  in $target"
    command -v git >/dev/null 2>&1 || echo "devhaul needs Git, which was not found: https://git-scm.com"

    case ":$PATH:" in
        *":$bin:"*) echo "Run it: devhaul check" ; return ;;
    esac
    settings=$(shell_settings)
    if [ "${DEVHAUL_NO_MODIFY_PATH:-}" != 1 ] && [ -n "$settings" ]; then
        if ! grep -qF "$bin" "$settings" 2>/dev/null; then
            # shellcheck disable=SC2016  # $PATH is for the shell that reads the file
            printf '\n# devhaul\nexport PATH="%s:$PATH"\n' "$bin" >>"$settings"
            echo "Added $bin to your PATH in $settings"
        fi
        echo "Open a new terminal, then run it: devhaul check"
    else
        echo "Add $bin to your PATH, or run it: $bin/devhaul check"
    fi
}

main "$@"

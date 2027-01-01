<p align="center">
  <img src="assets/logo.svg" width="160" alt="devhaul logo: a turtle with a terminal prompt on its shell">
</p>

<h1 align="center">devhaul</h1>

<p align="center">
  <b>Move your dev environment to any machine.</b><br>
  Find what <code>git clone</code> will not bring back, carry it over encrypted, and prove that it runs.
</p>

<p align="center">
  <a href="https://github.com/nekory-dev/devhaul/actions/workflows/ci.yml"><img src="https://github.com/nekory-dev/devhaul/actions/workflows/ci.yml/badge.svg?branch=main" alt="CI"></a>
  <a href="https://github.com/nekory-dev/devhaul/releases/latest"><img src="https://img.shields.io/github/v/release/nekory-dev/devhaul?color=129D92" alt="Latest release"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-Apache--2.0-129D92" alt="License: Apache 2.0"></a>
  <img src="https://img.shields.io/badge/platform-Windows%20%7C%20Linux%20%7C%20macOS-129D92" alt="Platforms: Windows, Linux, macOS">
  <img src="https://img.shields.io/badge/Kotlin-2.5-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin 2.5">
  <img src="https://img.shields.io/badge/status-early%20development-orange" alt="Status: early development">
</p>

<p align="center">
  <a href="#quick-start">Quick start</a> ·
  <a href="#commands">Commands</a> ·
  <a href="#install">Install</a> ·
  <a href="docs/GUIDE.md">User guide</a> ·
  <a href="#how-it-works">How it works</a> ·
  <a href="#roadmap">Roadmap</a> ·
  <a href="CONTRIBUTING.md">Contributing</a> ·
  <a href="README.ko.md">한국어</a>
</p>

<p align="center">
  <img src="assets/check.svg" width="880" alt="Output of devhaul check: nine things that exist only on this computer, such as uncommitted changes, a stash, unpushed commits and projects that are not in Git">
</p>

## Why devhaul

You are about to return, wipe or replace a computer. The code is on GitHub, so you are safe. Except for the branch you never pushed, the stash from March, the project that was never in Git, the `.env` that Git ignores on purpose, and the database that lives in a Docker volume.

Backup tools copy what you tell them to. devhaul tells you **what you would forget**, moves it, and then builds your projects on the new computer to show that the move is finished.

> [!IMPORTANT]
> devhaul is in early development. Run `devhaul verify` on the new computer before you erase the old one.

## Features

| Step | What it does |
|---|---|
| **Diagnose**<br>`check` | Unpushed commits, uncommitted changes, stashes, repositories without a remote, projects without Git, secret files, ignored files you cannot recreate, databases and volumes in Docker |
| **Pack**<br>`pack` `unpack` | Choose projects from a list and get one encrypted file for a USB drive or a cloud folder. Every file is checked by SHA-256. Secret files are left out unless you pick them |
| **Send**<br>`send` `receive` | Straight to a computer on the same network with a one-time code. No account, no server |
| **Set up**<br>`tools` | Reads which JDK and Node.js your projects need and installs what is missing through `winget`, Homebrew or `apt`, after asking |
| **Prove**<br>`verify` | Builds, tests and starts your projects on the new computer, and says what is missing when something fails. A [local AI](docs/GUIDE.md#let-a-local-ai-explain-errors) can explain the rest, if you run one |

It adjusts Git settings, line endings, executable permissions and file names when you move between Windows, Linux and macOS. The output is in English or Korean, and `check` can also write JSON for other programs.

## Quick start

**On the old computer**, see what you would lose, then send it:

```bash
devhaul check ~/projects
devhaul send ~/projects        # shows an address and a one-time code
```

**On the new computer**, receive it, then check that it works:

```bash
devhaul receive 192.168.0.12   # asks for the code and for a folder, and offers to install missing tools
devhaul verify ~/projects
```

Not on the same network, or the old computer has to go first? Carry a file instead:

```bash
devhaul pack ~/projects                       # old computer: asks what to pack and where to save it
devhaul unpack devhaul-2026-01-02-0304.haul   # new computer: asks where to restore it
```

<p align="center">
  <img src="assets/pack.svg" width="880" alt="The list that devhaul pack shows: five of six projects and one .env file are selected">
</p>

If you have old projects, `pack` and `send` first suggest what you could leave behind, and say what exists only on this computer. Then they show this list. Move with the arrow keys and select with Space. `.env` files and keys stay behind unless you select them there, or add `--with-secrets` or `--secret`. The [user guide](docs/GUIDE.md) explains every command.

## Commands

| Where | Command | What it does | Options |
|---|---|---|---|
| Any | `devhaul` | Shows that devhaul is installed and what to do next | `--version` shows the installed version, `--help` all commands |
| Old computer | `devhaul check [folder]` | Finds what you would lose. Only reads | `--all`, `--json`, `--redact` |
| | `devhaul pack [folder]` | Packs your projects into one encrypted file | `--to`, `--preview`, `--secret`, `--with-secrets`, `--yes` |
| | `devhaul send [folder]` | Sends your projects to a computer on the same network | `--secret`, `--with-secrets`, `--yes` |
| New computer | `devhaul unpack <file>` | Checks a packed file and restores it | `--to`, `--preview`, `--yes` |
| | `devhaul receive <address>` | Receives what `send` offers and restores it | `--to`, `--yes` |
| | `devhaul tools [folder]` | Shows which JDK and Node.js your projects need | `--install`, `--yes` |
| | `devhaul verify [folder]` | Builds, tests and starts your projects | `--yes`, `--start` |
| Any | `devhaul update` | Updates devhaul itself, after asking you | `--yes` |

Without a folder, a command uses the current one. `devhaul <command> --help` explains its options.

## Install

**Windows** (PowerShell)

```powershell
irm https://raw.githubusercontent.com/nekory-dev/devhaul/main/install.ps1 | iex
```

**Linux, macOS**

```bash
curl -fsSL https://raw.githubusercontent.com/nekory-dev/devhaul/main/install.sh | sh
```

To update later, run `devhaul update` or the same line again. It downloads the [latest release](https://github.com/nekory-dev/devhaul/releases/latest), compares its checksum, installs it for your user without administrator rights, and adds it to your `PATH`. You can read [install.ps1](install.ps1) and [install.sh](install.sh) first. devhaul brings its own Java, so you need only Git.

Then `devhaul` tells you that it is installed, and `devhaul --version` which version.

<details>
<summary>Install without a script</summary>

Download the file for your system from the [latest release](https://github.com/nekory-dev/devhaul/releases/latest). `SHA256SUMS` lists the checksums. To type just `devhaul`, add the folder of the program to your `PATH`.

| System | Run it | Notes |
|---|---|---|
| Windows x64 | Unzip, then run `devhaul\devhaul.exe` in a terminal | Not signed, so Windows may show a warning the first time |
| Linux x64 | `tar xzf devhaul-*.tar.gz`, then run `devhaul/bin/devhaul` | If your locale is not UTF-8, run `export LC_ALL=C.UTF-8` first |
| macOS (Apple silicon) | `tar xzf devhaul-*.tar.gz`, then run `devhaul.app/Contents/MacOS/devhaul` in a terminal | Not signed by Apple. If macOS blocks a downloaded copy, run `xattr -dr com.apple.quarantine devhaul.app` first |

</details>

<details>
<summary>Uninstall</summary>

- **Windows:** delete `%LOCALAPPDATA%\Programs\devhaul` and remove it from `Path` in "Edit environment variables for your account".
- **Linux, macOS:** `rm -r ~/.local/share/devhaul ~/.local/bin/devhaul`. If the installer added a `# devhaul` line to your shell settings, remove it too.

</details>

<details>
<summary>Build it yourself</summary>

You need JDK 25 and Git.

```bash
git clone https://github.com/nekory-dev/devhaul.git
cd devhaul
./gradlew :cli:packageApp      # on Windows: .\gradlew :cli:packageApp
```

The archive is in `cli/build/package/`, for the operating system you build on.

</details>

<details>
<summary>What has been tested</summary>

| System | How |
|---|---|
| Windows | On a real Windows 11 computer, and on GitHub Actions on every change |
| Ubuntu 24.04 | In containers and on GitHub Actions, on every change. Not yet on a real computer |
| macOS 15, Apple silicon | On GitHub Actions, on every change. Not yet on a real Mac |
| Intel Macs | Not supported |

Sending has been tested between Windows and a Linux container, not yet between two real computers. If you try it, please [tell us](https://github.com/nekory-dev/devhaul/issues/new/choose) how it goes.

</details>

## How it works

```mermaid
flowchart LR
    subgraph old["Old computer"]
        direction TB
        check["<b>check</b><br>find what exists only here"] --> pack["<b>pack</b> or <b>send</b><br>encrypt, read back, compare"]
    end
    subgraph new["New computer"]
        direction TB
        unpack["<b>unpack</b> or <b>receive</b><br>verify everything, then restore"] --> tools["<b>tools</b><br>install what is missing"] --> verify["<b>verify</b><br>build, test, start"]
    end
    old -- "one encrypted bundle:<br>USB, cloud folder or network" --> new
```

A bundle is a zip file encrypted with [age](https://age-encryption.org), so you are not locked in: `age -d -o bundle.zip devhaul-*.haul` opens it without devhaul.

### Safe by design

| Principle | What it means |
|---|---|
| **Diagnosing only reads** | `check` does not change files or containers |
| **Never overwrites** | A project that already exists on the new computer is skipped as a whole |
| **All or nothing** | If one byte of a bundle is damaged or the password is wrong, nothing is written |
| **Secrets are your choice** | They are found by name and opened only when you pick them. Their values are never shown |
| **Nothing leaves unless you ask** | No account, server or telemetry. Only `send` offers your projects to your network, encrypted. The code never travels over it. New versions are looked up only when you run `update` |
| **Asks before it acts** | Installing tools, running your code and starting apps are separate questions |

Found a hole? Please report it [privately](SECURITY.md).

## Tech stack

| Area | Choice | Why |
|---|---|---|
| Language | Kotlin 2.5 on JDK 25 | One code base for three operating systems. Warnings are errors |
| Command line | [Clikt](https://github.com/ajalt/clikt) 5 | Options, help and errors in a small library |
| Encryption | age format with [kage](https://github.com/android-password-store/kage) | An open format with independent implementations, not our own cryptography |
| Data | kotlinx.serialization | Manifest in the bundle, JSON output |
| Git | The installed `git` | Same settings and same answers as in your terminal |
| Tests | JUnit 6, with real `git` repositories | On Windows, Ubuntu and macOS for every change |
| Build | Gradle 9.8 | The configuration cache keeps repeated builds fast |
| Distribution | `jpackage` | Brings its own trimmed Java, so users do not have to install Java |
| Automation | GitHub Actions | Builds, tests and tries the packaged program, and drafts releases for three systems |

### Architecture

```mermaid
flowchart TB
    subgraph cli["cli"]
        direction LR
        commands["Commands"] --- messages["Messages<br>English, Korean"] --- json["JSON, redaction"]
    end
    subgraph core["core"]
        direction LR
        c1["check"] ~~~ c2["pack"] ~~~ c3["transfer"] ~~~ c4["tools"] ~~~ c5["verify"]
    end
    subgraph system["Installed on the computer"]
        direction LR
        s1["git"] ~~~ s2["docker"] ~~~ s3["winget, brew, apt"] ~~~ s4["gradlew, mvnw"]
    end
    cli --> core --> system
```

`core` returns findings as data and knows nothing about the command line or languages. `cli` turns them into sentences or JSON. That keeps the logic testable and leaves room for a desktop app later.

```text
devhaul/
├── core/    diagnosis, bundles, transfer, tools, verification
├── cli/     commands, messages in each language, JSON
└── docs/    user guide, project plan (Korean), releasing (Korean)
```

## Roadmap

- [x] Diagnose Git, projects, secret files and Docker
- [x] Encrypted bundles between Windows, Linux and macOS
- [x] Find and install missing JDK and Node.js versions
- [x] Build, test and start projects on the new computer
- [x] Send over the local network
- [x] First release with downloads for three systems
- [ ] Install with one command (`winget`, Homebrew)
- [ ] Move local databases, starting with MySQL in Docker
- [ ] Desktop app that finds the other computer by itself

What comes next depends on what people need. [Tell us](https://github.com/nekory-dev/devhaul/issues/new/choose) what devhaul missed on your computer.

## When to use something else

- **Dotfiles** on several computers: [chezmoi](https://github.com/twpayne/chezmoi)
- **Regular backups** of everything: [restic](https://github.com/restic/restic) or [Kopia](https://github.com/kopia/kopia)
- **Installed programs, editor and shell settings**: [Repot](https://github.com/junjuny0227/Repot)

devhaul works next to them. It only handles your projects and what they need to run.

## Contributing

Bug reports, missed findings and pull requests are welcome, in English or Korean. Start with [CONTRIBUTING.md](CONTRIBUTING.md).

## License

Copyright 2026 nekory-dev. Licensed under the [Apache License 2.0](LICENSE). The downloads also contain [software by others](THIRD-PARTY.md).

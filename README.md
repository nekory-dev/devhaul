<p align="center">
  <img src="assets/logo.svg" width="180" alt="devhaul logo: a turtle with a terminal prompt on its shell">
</p>

<h1 align="center">devhaul</h1>

<p align="center"><b>Move your dev environment to any machine.</b></p>

<p align="center">English | <a href="README.ko.md">한국어</a></p>

Before you return, wipe or replace a computer, devhaul shows you what `git clone` and a package install will not bring back: unpushed commits, projects that were never in Git, `.env` files, local databases in Docker.

> **Early development.** Diagnosis (`check`), packing (`pack`), restoring (`unpack`), sending to a computer on the same network (`send`, `receive`), finding and installing missing tools (`tools`), and checking that projects run (`verify`) work today. Moving databases does not yet. **Run `verify` on the new computer before you erase the old one.**

## Example

```text
> devhaul check projects
You would lose 9 things if you gave up this computer now (checked 3 repositories)

[DANGER]  blog           uncommitted changes (1 modified, 1 untracked)
[DANGER]  blog           1 stash
[DANGER]  shop-api       2 unpushed commits (feature/payment)
[DANGER]  study-board    no remote repository (1 commit)
[DANGER]  project is not in a Git repository (3 places)
    bootcamp-week1, bootcamp-week2, old-homework
[CAUTION] shop-api       ignored by Git: notes/. Keep what you cannot recreate
[CAUTION] shop-api\.env  settings file not in Git
```

The real output ends with a few lines about what was not checked.

## What it finds

| | DANGER: exists only on this computer | CAUTION: check it yourself |
|---|---|---|
| **Git** | No remote, unpushed commits on any branch, uncommitted changes, stashes | The only remote is a folder, not a network address |
| **Projects** | Folders with a build file, a Compose file or a `.env` that are not in a Git repository | |
| **Files not in Git** | Keystores (`.jks`, `.p12`, ...) | `.env`, `application-*.yml`, private keys, and other ignored files that you may not be able to recreate |
| **Docker** | | Databases (MySQL, PostgreSQL, MongoDB, Redis, ...), including stopped ones, and other volumes |

Anything devhaul could not check is reported as `FAILED` instead of being skipped silently.

### What it does not find yet

- Secret files outside your projects, such as SSH keys
- Databases installed without Docker
- Folders without a build file, a Compose file or a `.env`
- Bare repositories

## Is it safe to run?

- **`check` is read-only.** It does not change or delete your files, and it does not start or change containers.
- **Your projects are never changed or deleted.** `pack`, `unpack` and `receive` write new files into the folder you choose. `send` and `receive` also keep a temporary encrypted copy while they run. `verify` builds in your project folders, as you would yourself.
- **Nothing leaves your computer unless you ask.** There is no account, server or telemetry. Only `send` offers your projects, encrypted, to your network. `tools --install` and `verify` may download tools and libraries, and ask first. Remotes are compared as of your last fetch or push.
- **Secrets stay secret.** Secret files are found by name only. They are opened only when you pick them for `pack` or `send`. Environment variables of containers, which often hold passwords, are not read.

## Packing

`devhaul pack` puts your repositories (including `.git`, uncommitted changes and ignored notes) and projects without Git into one encrypted file.

```bash
devhaul pack ~/projects                                  # preview, writes nothing
devhaul pack ~/projects --to /media/usb                  # asks for a password, then packs
devhaul pack ~/projects --to /media/usb --secret blog    # also pack the .env files of blog
```

- **Secret files are left out unless you pick them.** `--with-secrets` picks all settings such as `.env` after asking you; keys must be named one by one with `--secret`. The preview lists what is left out. Secrets inside other files, such as a token in `.git/config`, are not detected and are packed.
- **Not packed:** things that can be recreated (`node_modules`, ignored `build` folders, ...), files that are not in a project, databases in Docker. Symbolic links are recorded but not followed.
- **Checked before it gets its name.** The file is read back and every SHA-256 is compared. If a file changes while packing, devhaul stops and leaves nothing behind.
- **No lock-in.** A bundle is a zip file encrypted with [age](https://age-encryption.org), so you can open it without devhaul: `age -d -o bundle.zip devhaul-*.haul`. Without the password nobody can open it.
- For scripts, the password is read from the first line of standard input. Turning the password into a key briefly needs about 300 MB of memory, which makes guessing slow.

## Moving the file

A bundle is encrypted, so you can carry it any way you like: a USB drive, a synced cloud folder, or an app such as [LocalSend](https://localsend.org). Keep the password somewhere else. If both computers are on the same network, you do not need a file at all. Use `send` and `receive`.

## Sending over the network

```bash
devhaul send ~/projects        # old computer: packs, then shows an address and a code
devhaul receive 192.168.0.12   # new computer: asks for the code, checks everything, then restores
```

- **The code is the password.** It is six random words, new every time, and is never sent over the network. Anyone on the network can download the encrypted bundle while `send` is running, but cannot open it without the code. A changed or fake bundle is refused.
- `send` takes the same `--secret` and `--with-secrets` options as `pack`. It stops when the new computer has restored the projects, or after an hour without a connection. If the connection breaks, run `receive` again with the same code.
- **Same network only.** It does not work over the internet, and some office and public networks block connections between computers. An address of a VPN such as Tailscale works if the computers can reach each other. Windows may ask you to allow devhaul in the firewall.
- Both computers need free space for a temporary encrypted copy. It is deleted at the end.
- Sending between two real computers has not been tested yet.

## Restoring

```bash
devhaul unpack devhaul-2026-01-02-0304.haul                   # check the bundle and show what is inside
devhaul unpack devhaul-2026-01-02-0304.haul --to ~/projects   # show the plan, ask, then restore
```

- **All or nothing.** The whole bundle is checked first. If any part is damaged or the password is wrong, nothing is written.
- **Never overwrites.** A project that already exists in the target folder is skipped as a whole.
- **Windows and Linux are different.** When a bundle moves between them, devhaul adjusts Git settings that depend on the system. On Linux it also restores executable permissions, and changes Windows line endings back to the committed ones in files you did not edit, so that `git status` shows only your own changes. This needs Git.
- **Reported, not hidden:** names that Windows does not allow, names that differ only in case, links that cannot be created, and the secret files that were left out when packing.
- It asks before writing. In scripts, add `--yes`.

## Tools your projects need

`devhaul tools ~/projects` shows which JDK and Node.js versions your projects ask for and whether this computer has them. `unpack` shows the same after restoring.

```text
Tools your projects need
[MISSING] JDK 21
    blog, shop-api
[OK] Node.js >=20
    shop-web
```

- It reads `build.gradle(.kts)`, `pom.xml`, `package.json`, `.java-version`, `.sdkmanrc`, `.nvmrc`, `.node-version` and `.tool-versions` without running them. A version set through a variable is shown as "not stated".
- `GRADLE GETS IT` means that the project lets Gradle download its JDK.
- It installs nothing unless you add `--install`.

`devhaul tools --install ~/projects` installs the missing versions with `winget` on Windows, Homebrew on macOS, or `apt` on Ubuntu and Debian. It shows the exact commands and asks first. `unpack` offers the same after restoring.

- The JDK and Node.js you already have are not removed or upgraded, and your default `java` stays the same. On macOS, set `JAVA_HOME` to keep it: without it, macOS uses the newest JDK.
- If another Node.js version is already installed, it does not install a second one. Use a version manager such as nvm or fnm.

## Checking that it works

`devhaul verify ~/projects` builds and tests each project, and starts Spring Boot apps to see whether they come up.

```text
shop-api
  [OK] build
  [FAILED] tests
      - It could not use its database. Check that the database runs and has the data and account it needs
```

- It runs code from your projects, so it shows the commands and asks first.
- Starting apps is a separate question. **An app connects to the databases in its settings and may change them**, for example by running migrations. Apps start on a random port that only this computer can reach, and are stopped again.
- The causes are guesses from the output. The output itself is not shown, because it may contain secrets. You get the command to run it yourself.
- Only projects with a Gradle or Maven wrapper are verified. Node.js projects are not yet.

## Install

There is no release to download yet, so you need to build it. Building needs JDK 25. The result bundles its own Java, so running it needs only Git.

```bash
git clone https://github.com/nekory-dev/devhaul.git
cd devhaul
./gradlew :cli:packageApp
```

On Windows, use `.\gradlew` instead of `./gradlew`. The archive is written to `cli/build/package/`, for the operating system you build on.

| System | Run it | Notes |
|---|---|---|
| Windows x64 | Unzip, then run `devhaul\devhaul.exe` in a terminal | Not signed, so Windows may show a warning the first time |
| Linux x64 | `tar xzf devhaul-*.tar.gz`, then run `devhaul/bin/devhaul` | If your locale is not UTF-8, run `export LC_ALL=C.UTF-8` first |
| macOS (Apple silicon) | `tar xzf devhaul-*.tar.gz`, then run `devhaul.app/Contents/MacOS/devhaul` in a terminal | Not signed by Apple. If macOS blocks a downloaded copy, run `xattr -dr com.apple.quarantine devhaul.app` first |

Tested on Windows 11, on Ubuntu in a container, and on macOS 15 (Apple silicon) on GitHub Actions. Nobody has used it on a real Mac or on a real Ubuntu computer yet, so [tell us](https://github.com/nekory-dev/devhaul/issues/new/choose) how it goes. Intel Macs are not supported.

## Usage

```bash
devhaul check ~/projects            # check every repository and project below a folder (default: current folder)
devhaul check --redact ~/projects   # hide names, so that you can share the result
devhaul check --json ~/projects     # for other programs
```

- **Language:** English, or Korean on a Korean system. Set `DEVHAUL_LANG` to `en` or `ko` to choose.
- **Exit code:** `0` when the check finished, even if it found something. `1` when something could not be checked, or when there was no repository or project.
- **`--redact`** replaces folder, branch, container and volume names with numbers. Counts, kinds of problems and common file names such as `.env` stay, so look over the result before you post it.
- **`--json`** is the same in every language. `formatVersion` goes up when a field is removed or changes its meaning.

## Found a bug?

Please [open an issue](https://github.com/nekory-dev/devhaul/issues/new/choose). The forms ask for what is needed, such as the output of `devhaul check --redact`. Report security problems [privately](SECURITY.md). It is just as useful to hear about something devhaul missed, or something it did not need to tell you.

## Development

```bash
./gradlew build                      # build and run all tests
./gradlew :cli:run --args="--help"   # run from source
```

| Path | Contents |
|---|---|
| `core/` | Finds the problems, writes and restores bundles. Knows nothing about the command line or languages |
| `cli/` | Command line, messages in each language, JSON |
| `docs/PROJECT_PLAN.md` | Project plan (in Korean) |

To add a language, implement `Messages` in `cli/` and register it in `messagesFor`. Code comments and test names are in Korean.

## License

Copyright 2026 nekory-dev. Licensed under the [Apache License 2.0](LICENSE).

The downloads also contain [software by others](THIRD-PARTY.md).

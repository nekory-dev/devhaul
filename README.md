<p align="center">
  <img src="assets/logo.svg" width="180" alt="devhaul logo: a turtle with a terminal prompt on its shell">
</p>

<h1 align="center">devhaul</h1>

<p align="center"><b>Move your dev environment to any machine.</b></p>

<p align="center">English | <a href="README.ko.md">한국어</a></p>

Before you return, wipe or replace a computer, devhaul shows you what `git clone` and a package install will not bring back: unpushed commits, projects that were never in Git, `.env` files, local databases in Docker.

> **Early development.** Only the diagnosis (`devhaul check`) works today. Packing everything up and restoring it on the new computer is planned but not built yet.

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

- **Read-only.** It does not change or delete your files, and it does not start or change containers.
- **No network.** Nothing is sent anywhere. Remotes are compared as of your last fetch or push.
- **Secrets stay secret.** Secret files are found by name only and never opened. Environment variables of containers, which often hold passwords, are not read.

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
| macOS | Not supported yet | |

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

Please [open an issue](https://github.com/nekory-dev/devhaul/issues) with your operating system and the output of `devhaul check --redact`. It is just as useful to hear about something devhaul missed, or something it did not need to tell you.

## Development

```bash
./gradlew build                      # build and run all tests
./gradlew :cli:run --args="--help"   # run from source
```

| Path | Contents |
|---|---|
| `core/` | Finds the problems. Knows nothing about the command line or languages |
| `cli/` | Command line, messages in each language, JSON |
| `docs/PROJECT_PLAN.md` | Project plan (in Korean) |

To add a language, implement `Messages` in `cli/` and register it in `messagesFor`. Code comments and test names are in Korean.

## License

Copyright 2026 nekory-dev. Licensed under the [Apache License 2.0](LICENSE).

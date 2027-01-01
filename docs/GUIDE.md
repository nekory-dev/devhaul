# User guide

English | [한국어](GUIDE.ko.md) · [Back to the README](../README.md)

Every command takes a folder and works on all repositories and projects below it. Without a folder, it uses the current one. `devhaul <command> --help` lists the options.

## Diagnosing

```bash
devhaul check ~/projects            # check every repository and project below a folder (default: current folder)
devhaul check --all ~/projects      # do not shorten long lists
devhaul check --redact ~/projects   # hide names, so that you can share the result
devhaul check --json ~/projects     # for other programs
```

- **In a terminal,** `check` opens a screen to browse the results. Up and Down switch between danger, caution and Docker, Left and Right scroll the list, and R shows the details. With `--all`, `--json` or `--redact`, or when you save the output to a file, you get text.
- **Language:** English, or Korean on a Korean system. Set `DEVHAUL_LANG` to `en` or `ko` to choose.
- **Exit code:** `0` when the check finished, even if it found something. `1` when something could not be checked, or when there was no repository or project.
- **`--redact`** replaces folder, branch, container and volume names with numbers. Counts, kinds of problems and common file names such as `.env` stay, so look over the result before you post it.
- **`--json`** is the same in every language. `formatVersion` goes up when a field is removed or changes its meaning.

A project is a folder with a build file (`build.gradle`, `pom.xml`, `package.json`, ...), a Compose file or a `.env`.

The result is grouped by project, with the most serious problems first. `●` is danger: it exists only on this computer. `○` is caution: you may lose it, so look yourself. `×` could not be checked. A terminal that cannot show these signs gets `!`, `-` and `x`. Long lists of cautions are shortened unless you add `--all`. Dangers are never shortened.

You can run it on your home folder. App data (`AppData`, `~/Library`, `~/.cache`), temporary files and installed programs are skipped, and the result says which folders those were. To check one of them, name that folder. The other commands skip the same folders.

### What it does not find yet

- Secret files outside your projects, such as SSH keys
- Databases installed without Docker
- Folders without a build file, a Compose file or a `.env`
- Bare repositories

## Packing

`devhaul pack` puts your repositories (including `.git`, uncommitted changes and ignored notes) and projects without Git into one encrypted file.

```bash
devhaul pack ~/projects                                  # asks what to pack, where to save it, and for a password
devhaul pack ~/projects --preview                        # only shows what would be packed
devhaul pack ~/projects --to /media/usb --secret blog    # also pack the .env files of blog
```

- **devhaul suggests what to leave.** Press R to see whether each project *looks needed*, *looks unneeded* or is *not sure*, with the facts behind it: lines of your code, days you worked on it, when you last did, and whether it has a README, deployment settings or secret settings. Anything you worked on in the last 7 days and that has more than a few lines of code looks needed. The marks are guesses, so you decide. If there is something to leave, it asks how much to take. *Play it safe* leaves only projects that are on a remote, with nothing extra on this computer, and that you have not worked on for 30 days. *Travel light* also leaves projects without Git that look unneeded, which exist only here. Neither leaves a project that looks needed. What would be left is at the top, and the left and right arrows scroll the rest. *Take everything* leaves nothing. The screen shows what each choice takes and leaves. "On the remote" means as of your last fetch or push; devhaul does not go online to check.
- **You decide.** The suggestion only fills in the list below. If you leave projects, devhaul shows them again and asks. If you may lose something, pressing Enter alone is not a yes.
- **You choose from a list.** A terminal shows your projects and their secret files. Move with the arrow keys, select with Space, continue with Enter, cancel with Esc. The mouse wheel scrolls the list. Projects start selected unless you chose to leave them, secret files do not. `--yes` skips the list and packs every project, and so does a run outside a terminal.
- **Secret files are left out unless you pick them.** `--with-secrets` picks all settings such as `.env` after asking you (`--yes` skips the question); keys must be named one by one with `--secret`. The preview lists what is left out. Secrets inside other files, such as a token in `.git/config`, are not detected and are packed.
- **Not packed:** things that can be recreated (`node_modules`, ignored `build` folders, ...), databases in Docker. Files and folders that are not in a project are packed only if you select them in the list. A bundle with such single files needs devhaul 0.1.4 or later to unpack. Symbolic links are recorded but not followed.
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
- `send` shows the same list and takes the same `--secret` and `--with-secrets` options as `pack`. It stops when the new computer has restored the projects, or after an hour without a connection. If the connection breaks, run `receive` again with the same code.
- **Same network only.** It does not work over the internet, and some office and public networks block connections between computers. An address of a VPN such as Tailscale works if the computers can reach each other. Windows may ask you to allow devhaul in the firewall.
- Both computers need free space for a temporary encrypted copy. It is deleted at the end.
- Sending between two real computers has not been tested yet.

## Restoring

```bash
devhaul unpack devhaul-2026-01-02-0304.haul             # checks it, asks for a folder, shows the plan, then asks before restoring
devhaul unpack devhaul-2026-01-02-0304.haul --preview   # only checks it and shows what is inside
```

- **All or nothing.** The whole bundle is checked first. If any part is damaged or the password is wrong, nothing is written.
- **Never overwrites.** A project that already exists in the target folder is skipped as a whole.
- **Windows and Linux are different.** When a bundle moves between them, devhaul adjusts Git settings that depend on the system. On Linux it also restores executable permissions, and changes Windows line endings back to the committed ones in files you did not edit, so that `git status` shows only your own changes. This needs Git.
- **Reported, not hidden:** names that Windows does not allow, names that differ only in case, links that cannot be created, and the secret files that were left out when packing.
- It asks before writing. In scripts, add `--to` and `--yes`. Without `--to`, a script only gets the preview, and the same goes for `pack`.

## Tools your projects need

`devhaul tools ~/projects` shows which JDK and Node.js versions your projects ask for and whether this computer has them. `unpack` shows the same after restoring.

```text
Tools your projects need
  × JDK 21  MISSING
      blog, shop-api
  ● Node.js >=20  OK
      shop-web
```

- It reads `build.gradle(.kts)`, `pom.xml`, `package.json`, `.java-version`, `.sdkmanrc`, `.nvmrc`, `.node-version` and `.tool-versions` without running them. A version set through a variable is shown as "not stated".
- `GRADLE GETS IT` means that the project lets Gradle download its JDK.
- It installs nothing unless you add `--install`.
- `--install --yes` installs without asking.

`devhaul tools --install ~/projects` installs the missing versions with `winget` on Windows, Homebrew on macOS, or `apt` on Ubuntu and Debian. It shows the exact commands and asks first. `unpack` offers the same after restoring.

- The JDK and Node.js you already have are not removed or upgraded, and your default `java` stays the same. On macOS, set `JAVA_HOME` to keep it: without it, macOS uses the newest JDK.
- If another Node.js version is already installed, it does not install a second one. Use a version manager such as nvm or fnm.

## Checking that it works

`devhaul verify ~/projects` builds and tests each project, and starts Spring Boot apps to see whether they come up.

```text
shop-api
  ● build  OK
  × tests  FAILED
      It could not use its database. Check that the database runs and has the data and account it needs
```

- It runs code from your projects, so it shows the commands and asks first.
- Starting apps is a separate question. **An app connects to the databases in its settings and may change them**, for example by running migrations. Apps start on a random port that only this computer can reach, and are stopped again.
- In scripts, `--yes` builds and tests without asking, but does not start apps. Add `--start` to start them too.
- The causes are guesses from the output. Below them you see what Gradle, Maven or the app said about the failure, with values that look like secrets hidden. The full output is not shown, because it may contain secrets. You get the command to run it yourself.
- Only projects with a Gradle or Maven wrapper are verified. Node.js projects are not yet.

## Updating devhaul

```bash
devhaul update         # shows the installed and the latest version, then asks
devhaul update --yes   # does not ask
```

- It downloads the latest release from GitHub, compares its checksum and starts it once. Only then does it replace the old version. If anything fails, the old version stays.
- On Windows the update continues in a new window, because a running program cannot be replaced. To see the result in a script, run `devhaul --version` afterwards.
- It updates only a copy in the folder of the install script. For a copy that you unzipped somewhere else, it shows the download page.
- devhaul looks for new versions only when you run this command. Version 0.1.0 does not have it: run the install line of the [README](../README.md) once.

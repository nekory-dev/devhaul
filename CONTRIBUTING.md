# Contributing

Thank you for helping. English and Korean are both fine, in issues and in pull requests.

## Without writing code

The most useful thing you can do is to run `devhaul check` on a real computer and [tell us](https://github.com/nekory-dev/devhaul/issues/new/choose) what it missed, or what it did not need to tell you. Add `--redact` before you share the output, and look it over. Never attach a `.haul` file, a `.env` file or a password.

Report security problems [privately](SECURITY.md).

## Code

You need JDK 25 and Git. Gradle downloads itself. On Windows, use `.\gradlew` instead of `./gradlew`.

```bash
./gradlew build                      # build and run all tests
./gradlew :cli:run --args="--help"   # run from source
./gradlew :cli:packageApp            # archive with its own Java, in cli/build/package
```

For a larger change, please open an issue first, so that we can agree on it before you spend your time.

- **`core` never talks to the user.** It returns data such as `Problem`. All sentences are in the `Messages` of `cli`, in English and in Korean. Tests fail when one of the two is missing.
- **Compiler warnings are errors.**
- **Test against the real thing.** The tests run real `git` in temporary folders. Please add one that fails without your change.
- **Only made-up data.** No real project names, paths, logs or secrets in code, tests or issues.
- **A new library** has to be listed in [THIRD-PARTY.md](THIRD-PARTY.md) with its license, or the build fails.
- Code comments and test names are in Korean. English is welcome too.
- Please write the titles of commits and pull requests in English, such as `fix: keep the default java`. Korean is fine too. Release notes are made from pull request titles.

### Rules that every change has to keep

1. Diagnosing only reads.
2. Existing files are never overwritten or deleted.
3. A bundle is verified completely before anything is written.
4. Secret values never appear on the screen, in logs or in error messages.
5. Installing something, or running code from a project, is asked first.

### Adding a language

Implement `Messages` in `cli/` and register it in `messagesFor`.

### Korean Windows

If the output of `:cli:run` is garbled in PowerShell, run `[Console]::OutputEncoding = [Text.Encoding]::UTF8` once in that terminal. The packaged program does not need it.

## License

By contributing, you agree that your contribution is licensed under the [Apache License 2.0](LICENSE).

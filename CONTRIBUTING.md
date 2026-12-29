# Contributing to HaltNow

Thanks for wanting to help! Bug reports, translations, fixes and ideas are all welcome.

## Before you start

* **Bugs and ideas:** open an [issue](https://github.com/teoang/HaltNow/issues) first, so we can agree on the approach before you write code.
* **Pull requests:** keep them small and focused on one change. Describe what it does and how you tested it.

## Development

The Gradle project lives in `android/`. Open `android/` in Android Studio or run checks from the repository root:

```bash
./scripts/verify.sh full
```

See `./scripts/verify.sh --help` for targeted test runs and `./scripts/dev.sh --help` for `HaltNow Dev` device helpers.

Before changing behavior, read the relevant docs:

* [Architecture](docs/architecture.md): module layout, data flow, and boot lifecycle.
* [Product rules](docs/rules.md): rules HaltNow must not break and the `:core` tests that check them.
* [Screen time calculation](docs/screen-time.md): how `Statistics` matches Digital Wellbeing on Android 17.
* [Diagnostic log and `Diagnostic mode`](docs/diagnostics.md): logging conventions, privacy rules, and reading debug logs.
* [Formal specifications](spec/README.md): TLA+ models checked with `./spec/check.sh`.

## License of the code

HaltNow is **open source** under the [GNU GPL 3.0](LICENSE.md), with a few [additional terms](LICENSE-EXCEPTIONS.md): a permission to combine it with the Google libraries it uses, and another name and icon for modified versions. Your contribution is published under the same terms.

## Contributor terms

By submitting a contribution (code, translations, images, documentation or anything else) through a pull request, issue or any other channel, you agree that:

1. You grant the HaltNow maintainer (teoang) a perpetual, worldwide, non-exclusive, royalty-free, irrevocable license to use, copy, modify, publish, distribute, sublicense and relicense your contribution, under any terms, including commercial and closed-source terms.
2. The contribution is your own work, or you have the right to submit it under these terms.
3. You are not required to provide support for your contribution.

If you don't agree with these terms, please don't submit a contribution.

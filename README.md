<div align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="./images/walloswhite.png">
    <source media="(prefers-color-scheme: light)" srcset="./images/wallos.png">
    <img alt="Wallos" src="./images/wallos.png">
  </picture>

  <p>Wallos for Android: the Open-Source Subscription Tracker, in your pocket</p>

  [![Stars](https://img.shields.io/github/stars/ellite/wallos-android?style=flat-square)](https://github.com/ellite/wallos-android)
  [![Latest Release](https://img.shields.io/github/v/release/ellite/wallos-android?style=flat-square)](https://github.com/ellite/wallos-android/releases/latest)
  [![Build](https://github.com/ellite/wallos-android/actions/workflows/release.yml/badge.svg)](https://github.com/ellite/wallos-android/actions/workflows/release.yml)
  [![License](https://img.shields.io/github/license/ellite/wallos-android?style=flat-square)](LICENSE.md)
  [![GitHub Sponsors](https://img.shields.io/github/sponsors/ellite?style=flat-square)](https://github.com/sponsors/ellite)
  [![Discord](https://img.shields.io/discord/1237073478910214235?logo=discord&style=flat-square)](https://discord.gg/anex9GUrPW)
</div>


## Table of Contents

- [Introduction](#introduction)
- [Features](#features)
- [Getting the App](#getting-the-app)
- [Modes](#modes)
  - [Connected](#connected)
  - [Standalone](#standalone)
- [Screenshots](#screenshots)
- [Building](#building)
  - [Tests](#tests)
  - [Fixtures](#fixtures)
  - [Releases](#releases)
  - [Emulator and phone](#emulator-and-phone)
- [Contributing](#contributing)
  - [Contributors](#contributors)
  - [Translations](#translations)
- [License](#license)
- [Links](#links)

## Introduction

Wallos for Android is the native app for [Wallos](https://github.com/ellite/Wallos), the self-hosted subscription tracker. It is not a wrapper around the website: it has the same sections, in the same order, with the same form fields, built with Jetpack Compose and Material 3.

Connect it to your own Wallos server to have your subscriptions on your phone, or use it on its own, with everything stored on the device and no server needed.

## Features

- Two modes: connected to your Wallos server, or standalone on the device.
- Subscription Management: add, edit, clone, renew, mark as paid and delete, with search, sorting, filters and bulk edit.
- Dashboard, Calendar and Statistics, with trends and history.
- Categories, payment methods, household members and folders.
- Multi-Currency support, with exchange rates fetched from a provider or set by hand, and a main currency you can change.
- Budgets: monthly and per period.
- Logo Search: selfh.st, Dashboard Icons, DuckDuckGo, Brave and, with a SerpAPI key, Google.
- Reminders: the phone notifies you about upcoming payments.
- AI Recommendations with the providers Wallos supports. Standalone, the keys are encrypted and stay on the device.
- Backup and restore of the data, and export of subscriptions and the calendar.
- Connected only: profile, two-factor authentication, notification channels, user management and the API key.
- Customization: Wallos colours, the web theme, custom colours and CSS, light and dark mode, and optional dynamic colours.
- Tablets and foldables: from 600dp wide the tabs sit in a rail, and from 840dp the list and the open item show side by side.
- Multi Language support: the 30 languages of the web app, chosen in the app or in Android's settings.

## Getting the App

<a href="https://play.google.com/store/apps/details?id=com.wallosapp.android"><img src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png" alt="Get it on Google Play" height="80"></a>
<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.wallosapp.android%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fellite%2Fwallos-android%22%2C%22author%22%3A%22ellite%22%2C%22name%22%3A%22Wallos%22%7D"><img src="images/badge_obtainium.png" alt="Get it on Obtainium" height="80"></a>

<sub>Google Play and the Google Play logo are trademarks of Google LLC.</sub>

Or get updates straight from GitHub with [Obtainium](https://github.com/ImranR98/Obtainium), or download the APK from the [latest release](https://github.com/ellite/wallos-android/releases/latest) and install it. The GitHub APK is signed with a different key than the Google Play version, so the two cannot update each other: pick one source.

Needs Android 8.0 (API 26) or newer. You can also build it yourself, see [Building](#building).

## Modes

On first launch you choose how to use the app. You can switch later, and switching never touches the data on the device.

### Connected

You need a Wallos server with the data export, folder and household API endpoints (Wallos 6.2.0 or newer), its address and the API key from your profile page.

Connecting is done in steps, as on the web: the server address (and any extra headers), the login, registration where the server allows it, and the two-factor code. Signing out keeps the server for the next sign-in. The app keeps a local copy of your data to read offline. Changes need a connection and are refused while offline.

When you connect, the app offers to copy the data on the device to the server.

### Standalone

Everything is stored on the device. The app goes online only to fetch exchange rates, if a provider is set, to search for logos and to ask an AI provider when you request recommendations.

Moving between modes uses the same export format as Wallos, so a backup from the app can be imported on the server and the other way around.

## Screenshots

<img src="screenshots/wallos-dashboard-light.webp" alt="Dashboard light" width="300">

<details>
<summary>See more screenshots</summary>

<img src="screenshots/wallos-dashboard-dark.webp" alt="Dashboard dark" width="300">

<img src="screenshots/wallos-subscriptions-light.webp" alt="Subscriptions light" width="300"> <img src="screenshots/wallos-subscriptions-dark.webp" alt="Subscriptions dark" width="300">

<img src="screenshots/wallos-calendar-light.webp" alt="Calendar light" width="300"> <img src="screenshots/wallos-calendar-dark.webp" alt="Calendar dark" width="300">

<img src="screenshots/wallos-stats-light.webp" alt="Stats light" width="300"> <img src="screenshots/wallos-stats-dark.webp" alt="Stats dark" width="300">

<img src="screenshots/wallos-setup-light.webp" alt="Setup light" width="300"> <img src="screenshots/wallos-setup-dark.webp" alt="Setup dark" width="300">

</details>

## Building

Everything builds in a container, no local Android SDK needed:

```bash
docker build -t wallos-android-build -f dev/Dockerfile dev
dev/run.sh ./gradlew :core:test assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/`. Build APKs only with `dev/run.sh`, which keeps the signing key in `.cache/` so a new build installs over the old one.

The code is split in two modules: `core` is plain Kotlin (billing, money, statistics and the server client, with the tests) and `app` is the Compose UI and the data layer.

### Tests

The tests in `core` run without a server. To run them against a real Wallos server, set `WALLOS_TEST_URL` and `WALLOS_TEST_KEY` for a test account:

```bash
dev/run.sh env WALLOS_TEST_URL=... WALLOS_TEST_KEY=... ./gradlew :core:test
```

They remove what they create and import the account's own export over it, which replaces its records with identical ones: use an account you can afford to lose.

### Fixtures

The billing, statistics and backup tests use data generated by the server's own code. Regenerate it from a Wallos checkout when its rules change:

```bash
php dev/gen_fixtures.php ../Wallos > core/src/test/resources/billing_fixtures.tsv
php dev/gen_occurrences.php ../Wallos > core/src/test/resources/occurrence_fixtures.tsv
php dev/server_export.php ../Wallos > core/src/test/resources/server_export.json
```

`dev/server_import.php` checks that the server accepts an app backup:

```bash
php dev/server_import.php ../Wallos wallos-backup.json
```

### Releases

Pushing a version tag builds a signed APK and publishes it as a GitHub Release (`.github/workflows/release.yml`). The tag must match `versionName` in `app/build.gradle.kts`:

```bash
git tag v1.0.1 && git push origin v1.0.1
```

The workflow needs these repository secrets: `RELEASE_KEYSTORE_BASE64` (the keystore, base64), `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` and `RELEASE_KEY_PASSWORD`.

### Emulator and phone

To try it in a headless emulator (needs KVM), see `dev/emulator.sh`.

To install the debug build on a phone with wireless debugging, once it has been paired with the build container: `dev/phone.sh <phone ip>`.

## Contributing

Feel free to open Pull requests with bug fixes and features. I'll do my best to keep an eye on those.  
Feel free to open issues with bug reports or feature requests. Bug fixes will take priority.  
I welcome contributions from the community and look forward to working with you to improve this project.

### Contributors

<a href="https://github.com/ellite/wallos-android/graphs/contributors">
  <img src="https://contrib.rocks/image?repo=ellite/wallos-android" />
</a>

### Translations

The app has the 30 languages of the web app. Strings are in `app/src/main/res/values*/strings.xml`, English in `values/`. To add or fix a translation, copy `values/strings.xml` to `values-<code>/strings.xml` and translate every value (incomplete translations will not be accepted). Where the English matches, use the wording of the web app's `includes/i18n/` files and its form of address.

## License

This project is licensed under the [GNU General Public License, Version 3](LICENSE.md) - see the [LICENSE.md](LICENSE.md) file for details.

Icons are Material Symbols (Apache 2.0). The font is Barlow ([SIL Open Font License](licenses/Barlow-OFL.txt)).

## Links

- The author: [henrique.pt](https://henrique.pt)
- Wallos: [GitHub](https://github.com/ellite/Wallos) · [wallosapp.com](https://wallosapp.com)
- Wallos for Android: [Google Play](https://play.google.com/store/apps/details?id=com.wallosapp.android)
- Join the conversation: [Discord Server](https://discord.gg/anex9GUrPW)

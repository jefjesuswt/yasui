<p align="center"><img src="docs/logo.svg" width="96" alt="Yasui"></p>

# Yasui

A personal Android agent that hunts eBay deals. Describe what you want to buy;
it turns that into precise eBay searches, scores every listing from 1 to 10 and
shows the best ones as cards. Kotlin + Material 3. No backend: everything runs
on the phone, and all API keys are entered in Settings and stored encrypted.

Not affiliated with eBay.

## How it works

1. You chat with the agent ("most VRAM for the least money, any brand").
2. With Tavily configured, it first researches candidate models on the web
   (reviews, Reddit) and picks a metric to rank by.
3. It runs several eBay searches; every total includes shipping to your
   courier's zip code.
4. Jev scores each listing from 1 to 10 and flags parts, accessories and
   off-target results ([ADR 0002](docs/adr/0002-scoring.md)).
5. The best picks come back as cards, with a comparison table and, for
   bigger decisions, a full results screen.

There is also a plain catalog tab to search eBay without the agent.

## What you need

All keys go in Settings, inside the app:

- **eBay**: Client ID and Client secret from
  [developer.ebay.com](https://developer.ebay.com) (Application Keysets,
  Production). Only an application token is used; no eBay login.
- **OpenCode**: an API key for the chat model and Jev scoring. Zen or Go
  plan; Jev is not in Go, so scoring always uses your Zen balance.
- **Tavily** (optional): enables web research. The free plan gives 1,000
  searches a month.
- **Courier**: country and zip code, so totals include real shipping.

## Build and install

Requires JDK 17 and the Android SDK. The app runs on Android 8.0+ (API 26).

```sh
./gradlew assembleDebug
./gradlew testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`gradlew` is a small shim around a cached Gradle, not the official wrapper
(see the file).

## Privacy

- No server: the app talks directly to eBay, OpenCode and Tavily.
- Keys are stored in a DataStore encrypted with Tink, with the key in the
  Android Keystore. A saved secret is never shown again (only its last 4
  characters).
- `allowBackup=false`: keys and chat history never leave the phone.
- Chat history keeps only listing id, title, image and price with a date;
  prices older than 6 hours are refreshed when a chat is reopened.
- Yasui never buys anything. You always buy on eBay.

## Project

- [PLAN.md](PLAN.md): roadmap and status.
- [CHANGELOG.md](CHANGELOG.md): changes.
- [AGENTS.md](AGENTS.md): conventions. [docs/adr](docs/adr): decisions.

## License

[MIT](LICENSE)

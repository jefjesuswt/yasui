<p align="center"><img src="docs/logo.svg" width="96" alt="Yasui"></p>

# Yasui

A personal Android agent that hunts eBay deals. Describe what you want to buy;
it turns that into precise eBay searches, scores every listing from 1 to 10 and
shows the best ones as cards. Kotlin + Material 3. No backend: everything runs
on the phone, and all API keys are entered in Settings and stored encrypted.

Not affiliated with eBay.

## Build

```sh
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

See [AGENTS.md](AGENTS.md) for conventions and [docs/adr](docs/adr) for decisions.

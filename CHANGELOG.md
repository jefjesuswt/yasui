# Changelog

All notable changes to this project are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses
[Semantic Versioning](https://semver.org/).

## [Unreleased]

### Added
- Project base: Material 3 theme and shared components from Nimbo, Hilt DI,
  type-safe NavHost (Search, More), DataStore-backed appearance settings.
- Price-tag logo with adaptive and themed (monochrome) icon.
- Settings for eBay keys, OpenCode key, default model and courier ZIP, each
  with a connection test. Secrets live in a Tink-encrypted DataStore keyed by
  the Android Keystore.
- Model picker built from OpenCode models plus models.dev capabilities
  (endpoint, tool calling, image input, price).
- Cloudflare Worker for eBay Marketplace Account Deletion notifications.

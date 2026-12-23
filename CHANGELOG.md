# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.0.5+26.2] - 2026-12-27

### Added

- Implemented persistent history saved to `config/chat_history.log`, restored across sessions.
- Made some behind-the-scenes changes for history ordering, history management, and fresh mod installs

### Changed

- Added support for Minecraft 26.2 on Fabric and NeoForge (Forge module disabled in 1.0.5)
- Updated Balm and Kuma to their 26.2 releases

### Fixed

- Chat search state now resets when the chat screen is closed
- Fixed Fabric LWJGL dependency resolution on Minecraft 26.2 by pointing Loom's LWJGL repository to Minecraft's libraries with Maven Central as fallback

## [1.0.2] - 2026-07-09

### Fixed

- Forge version of the mod wouldn't run at all

## [1.0.1] - 2026-07-05

### Fixed

- When activating search on certain menus, the game would freeze momentarily.

## [1.0.0] - 2026-07-05

First public version of Command R! Supports Minecraft version 26.1.

### Added

- Functional forward and reverse search for chat messages and commands
- History fetched from Minecraft client during load
- Support for Fabric, Forge, and NeoForge - via Balm API
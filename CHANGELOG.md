# Changelog

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

### Added

- Details and original image in the preview
- Image preview with search, share, copy link and more results
- Options to keep the window and use full-height results
- Unit tests for the settings repository and view models
- Baseline Profile for the app's own code

### Changed

- Image preview laid out like the Lens viewer
- Dependency versions moved to a Gradle version catalog
- Settings are read and written through a repository and a view model
- Lens requests run in coroutines through a repository
- Search screen state is held in a view model
- The capture service reads settings through the repository
- Setup pages use Navigation 3

### Fixed

- Crashes on renderer loss and straight-line selections
- Capture failures, rotation and activity recreation

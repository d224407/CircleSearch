# Changelog

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

### Added

- SafeSearch modes (Google default, Filter, Off), also in the search menu
- Result options: sections, order, site icons, details, columns, default Lens tab and SafeSearch
- Theme choice and pure black dark theme
- Details and original image in the preview
- Image preview with search, share, copy link and more results
- Options to keep the window and use full-height results
- Unit tests for the settings repository and view models
- Baseline Profile for the app's own code
- AI Overview, web results, site icons, addresses, ratings, labels and sitelinks in results

### Changed

- Image preview laid out like the Lens viewer
- Results appear as soon as they are parsed and images load on demand
- Circled images no longer repeat text actions; the Translate text button is gone
- Dependency versions moved to a Gradle version catalog
- Settings are read and written through a repository and a view model
- Lens requests run in coroutines through a repository
- Search screen state is held in a view model
- The capture service reads settings through the repository
- Setup pages use Navigation 3

### Fixed

- Site names and icons missing from result cards
- Crashes on renderer loss and straight-line selections
- Capture failures, rotation and activity recreation

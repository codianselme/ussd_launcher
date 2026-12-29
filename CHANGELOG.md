## 1.6.0

### New Features
* **Interactive mode** (#9): `multisessionUssd(interactive: true)` keeps the session open, `sendMessage()` answers each menu and `setUssdDialogListener()` tells whether a dialog expects input.
* `showOverlay` parameter to show or hide the loading screen.

### Improvements
* The loading screen is now an accessibility overlay: no "draw over other apps" permission and no foreground service.
* The accessibility service is declared by the plugin; apps no longer have to add it to their manifest.
* Single-session requests on Android 8+ no longer require the accessibility service.

### Bug Fixes
* Ending a session no longer sends "Back" to an app that is not the phone app.
* The service only reads and types in phone app windows.
* Answers containing words such as "volume" are no longer ignored during a session.
* The same menu shown twice is now reported twice.
* Delays and overlay message no longer persist from one session to the next.

### Breaking Changes
* The iOS platform declaration was removed (USSD was never supported on iOS).
* `SYSTEM_ALERT_WINDOW`, `FOREGROUND_SERVICE` and `PROCESS_OUTGOING_CALLS` are no longer added to your app.
* `isOverlayPermissionGranted()` and `openOverlaySettings()` are deprecated and do nothing.

## 1.5.1

### Bug Fixes
* Fixed a crash on Android 14+ when the overlay permission was granted: the overlay service now declares the `specialUse` foreground service type.
* Removed the automatic "Back" action sent on every new phone window during a multi-session, which dismissed USSD dialogs before the option could be typed.
* Fixed multi-session reporting success when an option could not be sent or no response was received.

### Behavior Changes
* `multisessionUssd()` now throws a `PlatformException` with code `USSD_FAILED` when an option cannot be sent, no response arrives, the session is cancelled, a session is already running, or dialing fails.
* Each option is sent only after the previous one has been confirmed.
* Without the overlay permission, USSD dialogs are now visible during a session.

### Publishing Note
* Apps published on Google Play must declare the `specialUse` foreground service in the Play Console (no longer needed since 1.6.0).

## 1.5.0

### New Features
* **Custom Overlay Message**: Added `overlayMessage` parameter to `multisessionUssd()` to customize the overlay text during USSD operations.
* **Enhanced Dialog Detection**: Improved detection of USSD dialogs including final response dialogs without input fields.

### Improvements
* **Robust Input Validation**: Now validates dialog presence (EditText + Buttons + TextView) before attempting input.
* **Text Verification**: Confirms text was successfully inserted before clicking confirm button.
* **Progressive Retry**: Retry delays now increase progressively (250ms to 1000ms) for better reliability.
* **Increased Retries**: Maximum retries increased from 5 to 10 for slow networks.
* **Faster Response**: Reduced delays by 50% when dialog is properly detected.
* **Better Final Message Capture**: Improved capture of final USSD response messages.
* **Extended Device Support**: Added more manufacturer-specific USSD packages (Asus, LG, Sony).

### Bug Fixes
* Fixed issue where options were displayed on overlay (now only shows custom message).
* Improved memory management with proper recycling of AccessibilityNodeInfo objects.

## 1.4.0

### New Features
* **Invisible Overlay**: Added `UssdOverlayService` to hide system USSD dialogs during multi-session operations.
* **Overlay Permissions**: Added `isOverlayPermissionGranted()` and `openOverlaySettings()` to manage overlay permissions.
* **Robust Retry Mechanism**: Implemented smart retry logic for USSD input fields to handle slow devices/networks.
* **Foreground Service**: Overlay service now runs as a foreground service with notification to prevent system kills on Android 8+.

### Improvements
* **Better Filtering**: Enhanced USSD message filtering to ignore system texts and button labels.
* **Complete Content**: Now captures and returns the full content of USSD dialogs, not just the first line.
* **Stability**: Fixed `RemoteServiceException` crashes on Android 8+ by properly implementing foreground service requirements.
* **Documentation**: Comprehensive updates to README with overlay usage instructions.

## 1.3.0

### Major improvements
* **Android compatibility**: Full support for Android 5.0+ (API 21+)
  - Android 8+ uses TelephonyManager.sendUssdRequest()
  - Android 5-7 falls back to ACTION_CALL intent with accessibility service
* **Memory leak fixes**: Proper recycling of AccessibilityNodeInfo objects
* **Deprecated API fixes**:
  - Replaced GlobalScope with proper CoroutineScope
  - Replaced toLowerCase() with lowercase(Locale.ROOT)
* **New methods added**:
  - `isAccessibilityEnabled()`: Check if accessibility service is enabled
  - `openAccessibilitySettings()`: Open system accessibility settings
  - `cancelSession()`: Cancel active USSD session
  - `removeUssdMessageListener()`: Remove the message listener
* **Configurable delays**: Multi-session USSD now supports custom delays
  - `initialDelayMs`: Delay before first option (default: 3500ms)
  - `optionDelayMs`: Delay between options (default: 2000ms)
* **Better error handling**: All methods now return proper error codes
* **Multi-language support**: Confirm button detection in EN, FR, ES, DE
* **Updated dependencies**:
  - Kotlin 1.9.10
  - Android Gradle Plugin 8.1.0
  - Java 17 compatibility

### Bug fixes
* Fixed: Flutter code hanging when accessibility not enabled
* Fixed: Crash on Android versions below 8.0
* Fixed: Memory leaks in AccessibilityService
* Fixed: Incorrect accessibility service configuration

## 1.2.7

* Bug fixed

## 1.2.2

* Sim Cards data updated

## 1.2.1

* list and information about the sim cards present in the phone
* launch an operation from a selected sim

## 1.1.0

* Launch simple USSD requests
* Manage multi-step USSD sessions
* Updated readme

## 1.0.0

* Launch simple USSD requests

## 0.1.0

* Initial version.
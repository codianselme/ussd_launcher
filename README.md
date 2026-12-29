# ussd_launcher

A Flutter plugin to launch USSD requests and manage multi-step USSD sessions on Android directly from your application.

[![pub package](https://img.shields.io/pub/v/ussd_launcher.svg)](https://pub.dev/packages/ussd_launcher)

## Features

- ✅ Launch simple USSD requests (Android 5.0+)
- ✅ Manage multi-step USSD sessions with automatic menu navigation
- ✅ **Loading screen**: Hides the system USSD dialogs during multi-session operations
- ✅ Check the accessibility service and open its settings
- ✅ Handle USSD responses and errors gracefully
- ✅ Get detailed information about available SIM cards
- ✅ Support for dual-SIM devices
- ✅ Interactive mode: decide each reply from the previous answer
- ✅ Configurable delays for multi-session USSD
- ✅ Multi-language button detection (EN, FR, ES, DE)

## Installation

Add `ussd_launcher` as a dependency in your `pubspec.yaml` file:

```yaml
dependencies:
  ussd_launcher: ^1.6.0
```

## ⚙️ Setup

### Android Manifest

The plugin adds its permissions and its accessibility service to your merged manifest; you have nothing to declare.

Permissions used by the plugin:
- `CALL_PHONE`: To initiate calls.
- `READ_PHONE_STATE`: To get SIM card information.

The plugin also declares its accessibility service. Google Play requires apps using an accessibility service to declare and justify it.

### Runtime permissions

The plugin declares the permissions but does not ask the user for them. Request them before any call, for example with [`permission_handler`](https://pub.dev/packages/permission_handler) added to your own app:

```dart
if (!await Permission.phone.request().isGranted) return;
```

### Accessibility Service

For **Multi-Session USSD** and **Android < 8 Single Session**, the user **MUST** enable the Accessibility Service for your app.

You can check and request this from your Flutter app:

```dart
if (!await UssdLauncher.isAccessibilityEnabled()) {
  await UssdLauncher.openAccessibilitySettings();
}
```

### Loading screen

During a multi-session, a loading screen hides the USSD dialogs. It needs no extra permission (Android 5.1+). Pass `showOverlay: false` to leave the dialogs visible.

## 📖 Usage

### Single-session USSD request

```dart
try {
  String? response = await UssdLauncher.sendUssdRequest(
    ussdCode: '*123#',
    subscriptionId: 1, // Get this from UssdLauncher.getSimCards()
  );
  print('USSD Response: $response');
} on PlatformException catch (e) {
  if (e.code == 'ACCESSIBILITY_NOT_ENABLED') {
    // Guide user to enable accessibility
  }
  print('Error: ${e.message}');
}
```

On Android 7.1 and below, the call returns `USSD_INITIATED_LEGACY` and the answer arrives through `setUssdMessageListener()`.

### Multi-session USSD with automatic menu navigation

```dart
// 1. Set up listener for USSD messages
UssdLauncher.setUssdMessageListener((message) {
  print('USSD Message: $message');
  // Handle the message in your UI
});

// 2. Launch multi-session USSD. The future completes when the session ends.
try {
  await UssdLauncher.multisessionUssd(
    code: '*123#',
    slotIndex: 0,                     // First SIM slot
    options: ['1', '2', '3'],         // Menu options to select
    initialDelayMs: 3000,             // Optional: delay before first option
    optionDelayMs: 2500,              // Optional: delay between options
    overlayMessage: 'Please wait...', // Optional: loading screen message
  );
} on PlatformException catch (e) {
  print('Session failed: ${e.message}'); // e.code is usually USSD_FAILED
}

// 3. Don't forget to remove listener when done
UssdLauncher.removeUssdMessageListener();
```

A session succeeds only if every option was typed and a response was received. The listener then gets a last message, `SESSION_COMPLETED`.

### Interactive mode

Use it when the next reply depends on the previous answer.

```dart
UssdLauncher.setUssdDialogListener((message, expectsInput) async {
  if (!expectsInput) return; // final answer, the session ends by itself
  final reply = chooseReply(message); // your logic
  if (reply == null) {
    await UssdLauncher.cancelSession();
  } else {
    await UssdLauncher.sendMessage(reply);
  }
});

await UssdLauncher.multisessionUssd(
  code: '*123#',
  slotIndex: 0,
  interactive: true,
  options: ['1'], // optional: menus to go through before your code takes over
);
```

The USSD dialog (or the loading screen) covers your app during the session, so replies must come from code. To let the user answer, pass `showOverlay: false`: they type in the system dialog and your listeners receive each answer.

The session fails if the network does not answer within 45 seconds, or if no reply is sent within 3 minutes. Operators usually close USSD sessions sooner.

### Get available SIM cards

```dart
List<Map<String, dynamic>> simCards = await UssdLauncher.getSimCards();
for (var sim in simCards) {
  print('SIM: ${sim['displayName']} - ${sim['carrierName']}');
  print('Slot: ${sim['slotIndex']}, ID: ${sim['subscriptionId']}');
}
```

### Cancel an active session

```dart
await UssdLauncher.cancelSession();
```

## API Reference

### Methods

| Method | Description |
|--------|-------------|
| `sendUssdRequest()` | Send a single USSD request and get the response |
| `multisessionUssd()` | Start a multi-step USSD session (scripted or interactive) |
| `sendMessage()` | Reply to the current dialog (interactive mode) |
| `setUssdDialogListener()` | Be told of each dialog and whether it expects input |
| `getSimCards()` | Get list of available SIM cards with details |
| `isAccessibilityEnabled()` | Check if accessibility service is enabled |
| `openAccessibilitySettings()` | Open system accessibility settings |
| `cancelSession()` | Cancel the current USSD session |
| `setUssdMessageListener()` | Set listener for USSD messages |
| `removeUssdMessageListener()` | Remove the message listener |

### Error Codes

| Code | Description |
|------|-------------|
| `ACCESSIBILITY_NOT_ENABLED` | Accessibility service is not enabled |
| `PERMISSION_DENIED` | Required permissions not granted (single session) |
| `USSD_FAILED` | Request or session failed, including a multi-session that could not dial |
| `INVALID_ARGUMENT` | Invalid parameter provided |
| `NO_ACTIVE_SESSION` | No USSD session is currently active |
| `SESSION_BUSY` | A reply is already being sent |
| `UNSUPPORTED_API` | Android version too old for this feature |
| `LEGACY_USSD_ERROR` | Could not dial (single session, Android 7.1 and below) |
| `UNEXPECTED_ERROR` | Unexpected failure of a single-session request |

`getSimCards()` returns an empty list instead of throwing, and `cancelSession()` does not throw.

## Upgrading from 1.5

- `multisessionUssd()` now throws when a session fails: wrap it in `try`/`catch`.
- No overlay permission is needed any more. `isOverlayPermissionGranted()` and `openOverlaySettings()` are deprecated.
- The plugin no longer adds `SYSTEM_ALERT_WINDOW`, `FOREGROUND_SERVICE` or `PROCESS_OUTGOING_CALLS`. Declare them yourself if your app needs them.
- You can remove the accessibility `<service>` entry from your own manifest.

## Platform Support

| Platform | Support |
|----------|---------|
| Android 5.0-7.1 (API 21-25) | ✅ Single and multi-session via Accessibility Service. SIM list and loading screen need 5.1 |
| Android 8.0+ (API 26+) | ✅ Single session via `TelephonyManager`, multi-session via Accessibility Service |
| iOS | ❌ Not supported (Apple restrictions) |

## Important Notes

- This plugin requires the accessibility service to be enabled for multi-session USSD.
- Single-session USSD on Android 8+ works without accessibility service.
- Multi-step USSD sessions may vary depending on mobile operators, countries and phone manufacturers.
- Delays may need adjustment based on network and operator response times.

## Troubleshooting

### USSD not working?

1. Ensure `CALL_PHONE` and `READ_PHONE_STATE` permissions are granted
2. Enable the accessibility service in device settings
3. Try increasing delays for slow networks
4. Check if your carrier supports the USSD code

### Dual-SIM issues?

1. Use `getSimCards()` to get the correct `subscriptionId` or `slotIndex`
2. Use `subscriptionId` for `sendUssdRequest()`
3. Use `slotIndex` for `multisessionUssd()`

## Contributing

Contributions are welcome! Please feel free to submit a Pull Request on our [GitHub repository](https://github.com/codianselme/ussd_launcher).

## License

This project is licensed under the MIT License. See the [LICENSE](LICENSE) file for details.
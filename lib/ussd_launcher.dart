import 'package:flutter/services.dart';

/// A Flutter plugin to launch USSD requests and manage multi-step USSD sessions on Android.
class UssdLauncher {
  static const MethodChannel _channel = MethodChannel('ussd_launcher');

  /// Launches a single-session USSD request.
  ///
  /// [ussdCode] - The USSD code to dial (e.g., "*123#")
  /// [subscriptionId] - The SIM subscription ID (-1 for default SIM)
  ///
  /// Returns the USSD response as a String, or null if no response.
  /// On Android 5-7, returns "USSD_INITIATED_LEGACY" as the response
  /// comes through the message listener.
  ///
  /// Throws [PlatformException] if:
  /// - ACCESSIBILITY_NOT_ENABLED: Accessibility service is not enabled
  /// - PERMISSION_DENIED: Required permissions not granted
  /// - USSD_FAILED: USSD request failed
  static Future<String?> sendUssdRequest({
    required String ussdCode,
    required int subscriptionId,
  }) async {
    try {
      final String? response = await _channel.invokeMethod('sendUssdRequest', {
        'ussdCode': ussdCode,
        'subscriptionId': subscriptionId,
      });
      return response;
    } on PlatformException catch (e) {
      print("UssdLauncher: Error sending USSD request: ${e.message}");
      rethrow;
    }
  }

  /// Launches a multi-step USSD session with automatic menu navigation.
  ///
  /// [code] - The initial USSD code to dial
  /// [slotIndex] - The SIM slot index (0 for first SIM, 1 for second)
  /// [options] - List of menu options to select automatically
  /// [initialDelayMs] - Delay before sending first option (default: 3000ms)
  /// [optionDelayMs] - Delay between options (default: 2500ms)
  /// [overlayMessage] - Custom message to display on the overlay during the session
  ///
  /// [showOverlay] - Hide the USSD dialogs behind a loading screen (default: true)
  /// [interactive] - Keep the session open after [options] and let the
  /// application answer with [sendMessage]
  ///
  /// Use [setUssdMessageListener] to receive USSD responses during the session.
  ///
  /// The future completes when the session ends. In interactive mode, that is
  /// on a dialog without input field or on [cancelSession]. While it runs, the
  /// USSD dialog (or the overlay) covers the application: replies must come from
  /// code, or set [showOverlay] to false and let the user type in the dialog.
  ///
  /// Throws a [PlatformException] with code USSD_FAILED if the session fails.
  static Future<void> multisessionUssd({
    required String code,
    required int slotIndex,
    List<String> options = const [],
    int? initialDelayMs,
    int? optionDelayMs,
    String? overlayMessage,
    bool showOverlay = true,
    bool interactive = false,
  }) async {
    try {
      await _channel.invokeMethod('multisessionUssd', {
        'ussdCode': code,
        'slotIndex': slotIndex,
        'options': options,
        if (initialDelayMs != null) 'initialDelayMs': initialDelayMs,
        if (optionDelayMs != null) 'optionDelayMs': optionDelayMs,
        if (overlayMessage != null) 'overlayMessage': overlayMessage,
        'showOverlay': showOverlay,
        'interactive': interactive,
      });
    } on PlatformException catch (e) {
      print("UssdLauncher: Error in multi-session USSD: ${e.message}");
      rethrow;
    }
  }

  static void Function(String message)? _messageListener;
  static void Function(String message, bool expectsInput)? _dialogListener;

  /// Sets a listener for USSD messages received during a session.
  ///
  /// [listener] - Callback function that receives USSD message strings
  ///
  /// This is essential for multi-session USSD to receive intermediate responses.
  static void setUssdMessageListener(void Function(String message) listener) {
    _messageListener = listener;
    _channel.setMethodCallHandler(_handleCall);
  }

  /// Sets a listener for the dialogs of a session, for interactive mode.
  ///
  /// [expectsInput] is true when the dialog waits for a reply, to be sent with
  /// [sendMessage]. It is false for the final dialog. Dialogs answered by the
  /// initial `options` are not reported.
  static void setUssdDialogListener(
      void Function(String message, bool expectsInput) listener) {
    _dialogListener = listener;
    _channel.setMethodCallHandler(_handleCall);
  }

  /// Removes the USSD message and dialog listeners.
  static void removeUssdMessageListener() {
    _messageListener = null;
    _dialogListener = null;
    _channel.setMethodCallHandler(null);
  }

  static Future<void> _handleCall(MethodCall call) async {
    if (call.method == 'onUssdMessageReceived') {
      _messageListener?.call(call.arguments as String);
    } else if (call.method == 'onUssdDialog') {
      final arguments = call.arguments as Map;
      _dialogListener?.call(
        arguments['message'] as String,
        arguments['expectsInput'] as bool,
      );
    }
  }

  /// Sends a reply to the current dialog of an interactive session.
  ///
  /// Completes once the reply has been typed and confirmed. The session stays
  /// open if it fails.
  ///
  /// Throws a [PlatformException] with code NO_ACTIVE_SESSION, SESSION_BUSY,
  /// INVALID_ARGUMENT or USSD_FAILED.
  static Future<void> sendMessage(String message) async {
    await _channel.invokeMethod('sendMessage', {'message': message});
  }

  /// Gets information about available SIM cards.
  ///
  /// Returns a list of maps with SIM card information:
  /// - subscriptionId: Unique ID for the subscription
  /// - displayName: User-visible name of the SIM
  /// - carrierName: Name of the carrier
  /// - number: Phone number (may be empty)
  /// - slotIndex: Physical slot index (0 or 1)
  /// - countryIso: Country code
  /// - carrierId: Carrier ID (Android 9+)
  /// - isEmbedded: Whether it's an eSIM (Android 9+)
  /// - iccId: SIM card ICCID (may require additional permissions)
  static Future<List<Map<String, dynamic>>> getSimCards() async {
    try {
      final List<dynamic> result = await _channel.invokeMethod('getSimCards');
      return result.map((item) => Map<String, dynamic>.from(item)).toList();
    } on PlatformException catch (e) {
      print("UssdLauncher: Error getting SIM cards: ${e.message}");
      return [];
    }
  }

  /// Checks if the accessibility service is enabled.
  ///
  /// Returns true if the USSD Launcher accessibility service is enabled.
  static Future<bool> isAccessibilityEnabled() async {
    try {
      final bool isEnabled =
          await _channel.invokeMethod('isAccessibilityEnabled');
      return isEnabled;
    } on PlatformException catch (e) {
      print("UssdLauncher: Error checking accessibility: ${e.message}");
      return false;
    }
  }

  /// Opens the system accessibility settings.
  ///
  /// Use this to guide users to enable the USSD Launcher accessibility service.
  static Future<void> openAccessibilitySettings() async {
    try {
      await _channel.invokeMethod('openAccessibilitySettings');
    } on PlatformException catch (e) {
      print("UssdLauncher: Error opening accessibility settings: ${e.message}");
    }
  }

  /// Cancels the current USSD session.
  ///
  /// This is the normal way to leave an interactive session.
  static Future<void> cancelSession() async {
    try {
      await _channel.invokeMethod('cancelSession');
    } on PlatformException catch (e) {
      print("UssdLauncher: Error cancelling session: ${e.message}");
    }
  }

  /// Always true: the overlay no longer requires a permission.
  @Deprecated('The overlay no longer requires a permission')
  static Future<bool> isOverlayPermissionGranted() async => true;

  /// Does nothing: the overlay no longer requires a permission.
  @Deprecated('The overlay no longer requires a permission')
  static Future<void> openOverlaySettings() async {}
}

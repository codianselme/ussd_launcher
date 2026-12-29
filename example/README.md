# ussd_launcher_example

Demo application for the `ussd_launcher` plugin. Android only: use a real phone with a SIM card.

```bash
flutter run
```

1. Grant the phone permission when asked.
2. Enable the accessibility service of the app in the Android settings.
3. **Single Session**: enter a USSD code and send it.
4. **Multi Session**: enter a code, add the options to select, then start. With "Mode interactif" on, the app answers each menu from code, using the option fields in order.

Start with a code that triggers no payment, such as a balance check.

import 'package:flutter_test/flutter_test.dart';
import 'package:integration_test/integration_test.dart';
import 'package:ussd_launcher/ussd_launcher.dart';

void main() {
  IntegrationTestWidgetsFlutterBinding.ensureInitialized();

  testWidgets('sendMessage fails without a session', (tester) async {
    await expectLater(UssdLauncher.sendMessage('1'), throwsA(anything));
  });
}

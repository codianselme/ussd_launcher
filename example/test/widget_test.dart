import 'package:flutter_test/flutter_test.dart';
import 'package:ussd_launcher_example/main.dart';

void main() {
  testWidgets('shows the single and multi session tabs', (tester) async {
    await tester.pumpWidget(const MyApp());

    expect(find.text('USSD Launcher Demo'), findsOneWidget);
    expect(find.text('Single Session'), findsOneWidget);
    expect(find.text('Multi Session'), findsOneWidget);
  });
}

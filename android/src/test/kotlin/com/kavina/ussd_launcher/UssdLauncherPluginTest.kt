package com.kavina.ussd_launcher

import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import kotlin.test.Test
import org.mockito.Mockito

internal class UssdLauncherPluginTest {
  @Test
  fun onMethodCall_unknownMethod_isNotImplemented() {
    val result: MethodChannel.Result = Mockito.mock(MethodChannel.Result::class.java)

    UssdLauncherPlugin().onMethodCall(MethodCall("unknown", null), result)

    Mockito.verify(result).notImplemented()
  }
}

import 'package:flutter/foundation.dart';
import 'package:flutter/gestures.dart';
import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'package:flutter/services.dart';

class CrossBanner extends StatelessWidget {
  const CrossBanner({super.key, this.height = 72});
  final double height;
  static const _type = 'appbelix/cross_banner';

  @override
  Widget build(BuildContext context) {
    if (kIsWeb || defaultTargetPlatform != TargetPlatform.android) return const SizedBox.shrink();
    return SizedBox(
      height: height,
      // Hybrid Composition: Der Banner liegt als echtes View in der App, nur so misst er seine Sichtbarkeit richtig.
      child: PlatformViewLink(
        viewType: _type,
        surfaceFactory: (context, controller) => AndroidViewSurface(
          controller: controller as AndroidViewController,
          gestureRecognizers: const <Factory<OneSequenceGestureRecognizer>>{},
          hitTestBehavior: PlatformViewHitTestBehavior.opaque,
        ),
        onCreatePlatformView: (params) => PlatformViewsService.initExpensiveAndroidView(
          id: params.id,
          viewType: _type,
          layoutDirection: TextDirection.ltr,
        )
          ..addOnPlatformViewCreatedListener(params.onPlatformViewCreated)
          ..create(),
      ),
    );
  }
}

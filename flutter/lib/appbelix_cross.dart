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

/// Icon-Karte (Android, SDK ab 1.0.7): kleines Symbol "Empfehlung", die Karte "Anzeige" öffnet erst nach dem Antippen.
/// Nur im Menü, in den Einstellungen oder auf Ruhebildschirmen einbauen, nicht während einer Spielrunde.
class CrossIcon extends StatelessWidget {
  const CrossIcon({super.key, this.slot = 'menu', this.size = 48});
  final String slot;
  final double size;
  static const _type = 'appbelix/cross_icon';

  @override
  Widget build(BuildContext context) {
    if (kIsWeb || defaultTargetPlatform != TargetPlatform.android) return const SizedBox.shrink();
    final dir = Directionality.of(context);
    return SizedBox(
      width: size,
      height: size,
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
          layoutDirection: dir,
          creationParams: <String, dynamic>{'slot': slot},
          creationParamsCodec: const StandardMessageCodec(),
        )
          ..addOnPlatformViewCreatedListener(params.onPlatformViewCreated)
          ..create(),
      ),
    );
  }
}

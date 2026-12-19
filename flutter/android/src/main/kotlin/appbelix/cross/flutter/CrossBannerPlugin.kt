package appbelix.cross.flutter

import android.content.Context
import android.view.View
import appbelix.cross.CrossBannerView
import appbelix.cross.CrossIconView
import io.flutter.embedding.engine.plugins.FlutterPlugin
import io.flutter.plugin.common.StandardMessageCodec
import io.flutter.plugin.platform.PlatformView
import io.flutter.plugin.platform.PlatformViewFactory

class CrossBannerFactory : PlatformViewFactory(StandardMessageCodec.INSTANCE) {
    override fun create(context: Context, viewId: Int, args: Any?): PlatformView {
        val banner = CrossBannerView(context)
        return object : PlatformView {
            override fun getView(): View = banner
            override fun dispose() {}
        }
    }
}

class CrossIconFactory : PlatformViewFactory(StandardMessageCodec.INSTANCE) {
    override fun create(context: Context, viewId: Int, args: Any?): PlatformView {
        val icon = CrossIconView(context)
        // Platz im Layout (nur zur Auswertung), kommt aus Dart: CrossIcon(slot: 'menu')
        ((args as? Map<*, *>)?.get("slot") as? String)?.takeIf { it.isNotEmpty() }?.let { icon.slot = it }
        return object : PlatformView {
            override fun getView(): View = icon
            override fun dispose() {}
        }
    }
}

class CrossBannerPlugin : FlutterPlugin {
    override fun onAttachedToEngine(binding: FlutterPlugin.FlutterPluginBinding) {
        binding.platformViewRegistry.registerViewFactory("appbelix/cross_banner", CrossBannerFactory())
        binding.platformViewRegistry.registerViewFactory("appbelix/cross_icon", CrossIconFactory())
    }
    override fun onDetachedFromEngine(binding: FlutterPlugin.FlutterPluginBinding) {}
}

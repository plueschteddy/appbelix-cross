package appbelix.cross.flutter

import android.content.Context
import android.view.View
import appbelix.cross.CrossBannerView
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

class CrossBannerPlugin : FlutterPlugin {
    override fun onAttachedToEngine(binding: FlutterPlugin.FlutterPluginBinding) {
        binding.platformViewRegistry.registerViewFactory("appbelix/cross_banner", CrossBannerFactory())
    }
    override fun onDetachedFromEngine(binding: FlutterPlugin.FlutterPluginBinding) {}
}

package appbelix.cross.reactnative

import android.view.View
import appbelix.cross.CrossBannerView
import com.facebook.react.ReactPackage
import com.facebook.react.bridge.NativeModule
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.uimanager.SimpleViewManager
import com.facebook.react.uimanager.ThemedReactContext
import com.facebook.react.uimanager.ViewManager

class CrossBannerManager : SimpleViewManager<View>() {
    override fun getName() = "CrossBanner"

    override fun createViewInstance(context: ThemedReactContext): View {
        // React Native ordnet nachträglich eingefügte Kinder nicht selbst an.
        return object : android.widget.FrameLayout(context) {
            private val arrange = Runnable {
                measure(
                    MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
                )
                layout(left, top, right, bottom)
            }

            init {
                addView(CrossBannerView(context))
            }

            override fun requestLayout() {
                super.requestLayout()
                @Suppress("UNNECESSARY_SAFE_CALL")
                arrange?.let { post(it) }
            }
        }
    }
}

class CrossBannerPackage : ReactPackage {
    override fun createNativeModules(reactContext: ReactApplicationContext): List<NativeModule> = emptyList()
    override fun createViewManagers(reactContext: ReactApplicationContext): List<ViewManager<*, *>> = listOf(CrossBannerManager())
}

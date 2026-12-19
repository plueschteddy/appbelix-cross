package appbelix.cross.reactnative

import android.view.View
import appbelix.cross.CrossBannerView
import appbelix.cross.CrossIconView
import com.facebook.react.ReactPackage
import com.facebook.react.bridge.NativeModule
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.uimanager.SimpleViewManager
import com.facebook.react.uimanager.ThemedReactContext
import com.facebook.react.uimanager.ViewManager
import com.facebook.react.uimanager.annotations.ReactProp

class CrossBannerManager : SimpleViewManager<View>() {
    override fun getName() = "CrossBanner"

    override fun createViewInstance(context: ThemedReactContext): View = arranged(context, CrossBannerView(context))
}

// React Native ordnet nachträglich eingefügte Kinder nicht selbst an.
private fun arranged(context: ThemedReactContext, child: View): View {
    return object : android.widget.FrameLayout(context) {
        private val arrange = Runnable {
            measure(
                MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
            )
            layout(left, top, right, bottom)
        }

        init {
            addView(child)
        }

        override fun requestLayout() {
            super.requestLayout()
            @Suppress("UNNECESSARY_SAFE_CALL")
            arrange?.let { post(it) }
        }
    }
}

// Icon-Karte (SDK ab 1.0.7): JavaScript <CrossIcon slot="menu" />
class CrossIconManager : SimpleViewManager<View>() {
    override fun getName() = "CrossIcon"

    override fun createViewInstance(context: ThemedReactContext): View = arranged(context, CrossIconView(context))

    @ReactProp(name = "slot")
    fun setSlot(view: View, slot: String?) {
        val icon = (view as? android.view.ViewGroup)?.getChildAt(0) as? CrossIconView ?: return
        if (!slot.isNullOrEmpty()) icon.slot = slot
    }
}

class CrossBannerPackage : ReactPackage {
    override fun createNativeModules(reactContext: ReactApplicationContext): List<NativeModule> = emptyList()
    override fun createViewManagers(reactContext: ReactApplicationContext): List<ViewManager<*, *>> = listOf(CrossBannerManager(), CrossIconManager())
}

package appbelix.cross.unity;

import android.app.Activity;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import appbelix.cross.CrossBannerView;

public final class CrossBannerBridge {
    private static CrossBannerView banner;

    public static void show(final Activity activity, final boolean top) {
        activity.runOnUiThread(() -> {
            remove();
            banner = new CrossBannerView(activity);
            activity.addContentView(banner, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                top ? Gravity.TOP : Gravity.BOTTOM));
        });
    }

    public static void hide(final Activity activity) {
        activity.runOnUiThread(CrossBannerBridge::remove);
    }

    private static void remove() {
        if (banner != null && banner.getParent() != null) ((ViewGroup) banner.getParent()).removeView(banner);
        banner = null;
    }
}

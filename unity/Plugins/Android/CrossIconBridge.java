package appbelix.cross.unity;

import android.app.Activity;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import appbelix.cross.CrossIconView;
import java.util.HashMap;
import java.util.Map;

public final class CrossIconBridge {
    private static final Map<String, CrossIconView> icons = new HashMap<>();

    // corner: 0 oben Anfang, 1 oben Ende, 2 unten Anfang, 3 unten Ende (Anfang/Ende folgen der Systemrichtung). Maße in dp.
    public static void show(final Activity activity, final String slot, final int corner, final int marginDp, final int sizeDp) {
        activity.runOnUiThread(() -> {
            remove(slot);
            CrossIconView icon = new CrossIconView(activity);
            if (slot != null && !slot.isEmpty()) icon.setSlot(slot);
            int size = dp(activity, Math.max(sizeDp, 40));
            int margin = dp(activity, Math.max(marginDp, 0));
            int gravity = ((corner & 2) == 0 ? Gravity.TOP : Gravity.BOTTOM) | ((corner & 1) == 0 ? Gravity.START : Gravity.END);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size, gravity);
            lp.setMargins(margin, margin, margin, margin);
            activity.addContentView(icon, lp);
            icons.put(key(slot), icon);
        });
    }

    public static void hide(final Activity activity, final String slot) {
        activity.runOnUiThread(() -> remove(slot));
    }

    private static void remove(String slot) {
        CrossIconView icon = icons.remove(key(slot));
        if (icon != null && icon.getParent() != null) ((ViewGroup) icon.getParent()).removeView(icon);
    }

    private static String key(String slot) { return slot == null ? "" : slot; }

    private static int dp(Activity a, int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, a.getResources().getDisplayMetrics()));
    }
}

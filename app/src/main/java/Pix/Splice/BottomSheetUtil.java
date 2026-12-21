package Pix.Splice;

import android.app.Activity;
import android.app.Dialog;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

public final class BottomSheetUtil {

	private static final float SCROLLABLE_REGION_MAX_SCREEN_FRACTION = 0.55f;

	private BottomSheetUtil() {
	}

	public static Dialog create(Activity activity, View content) {
		final Dialog dialog = new Dialog(activity, R.style.BottomSheetDialogTheme);
		dialog.setContentView(content);

		Window window = dialog.getWindow();
		if (window != null) {
			window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
			window.setGravity(Gravity.BOTTOM);
			window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
		}

		final int basePaddingBottom = content.getPaddingBottom();
		ViewCompat.setOnApplyWindowInsetsListener(content, (v, windowInsets) -> {
			Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
			v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(),
					basePaddingBottom + bars.bottom);
			return windowInsets;
		});
		return dialog;
	}

	public static void boundScrollableHeight(Activity activity, View scrollableView) {
		int screenHeight = activity.getResources().getDisplayMetrics().heightPixels;
		int maxHeightPx = Math.round(screenHeight * SCROLLABLE_REGION_MAX_SCREEN_FRACTION);

		ViewGroup.LayoutParams params = scrollableView.getLayoutParams();
		if (params == null) {
			return;
		}
		params.height = maxHeightPx;
		scrollableView.setLayoutParams(params);
	}
}

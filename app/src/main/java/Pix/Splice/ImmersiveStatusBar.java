package Pix.Splice;

import android.app.Activity;
import android.graphics.Color;
import android.view.View;
import android.view.Window;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

public final class ImmersiveStatusBar {

	private ImmersiveStatusBar() {
	}

	public static void apply(Activity activity, boolean darkStatusIcons) {
		Window window = activity.getWindow();
		WindowCompat.setDecorFitsSystemWindows(window, false);
		window.setStatusBarColor(Color.TRANSPARENT);

		WindowInsetsControllerCompat controller =
				WindowCompat.getInsetsController(window, window.getDecorView());
		controller.setAppearanceLightStatusBars(darkStatusIcons);
		controller.setAppearanceLightNavigationBars(!ThemeMode.isCurrentlyDark(activity));
	}

	public static void applyInsetsPadding(View root) {
		final int left = root.getPaddingLeft();
		final int top = root.getPaddingTop();
		final int right = root.getPaddingRight();
		final int bottom = root.getPaddingBottom();

		ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
			Insets bars = windowInsets.getInsets(
					WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
			v.setPadding(left + bars.left, top + bars.top, right + bars.right, bottom + bars.bottom);
			return windowInsets;
		});
		ViewCompat.requestApplyInsets(root);
	}

	public static int getStatusBarHeight(Activity activity) {
		int result = 0;
		int resourceId = activity.getResources()
				.getIdentifier("status_bar_height", "dimen", "android");
		if (resourceId > 0) {
			result = activity.getResources().getDimensionPixelSize(resourceId);
		}
		return result;
	}
}

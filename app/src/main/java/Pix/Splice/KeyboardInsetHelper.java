package Pix.Splice;

import android.graphics.Rect;
import android.os.Build;
import android.view.View;
import android.view.ViewTreeObserver;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

public final class KeyboardInsetHelper {

	private KeyboardInsetHelper() {
	}

	public static void track(final View targetView) {
		final View rootView = targetView.getRootView();
		final Rect visibleFrame = new Rect();
		final int[] lastKeyboardHeight = {0};

		final Runnable update = () -> {
			int screenHeight = rootView.getHeight();
			if (screenHeight == 0) {
				return;
			}
			int keyboardHeight;
			boolean keyboardVisible;

			WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(targetView);
			int navBottom = 0;
			if (insets != null) {
				navBottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom;
			}

			if (Build.VERSION.SDK_INT >= 30 && insets != null) {
				Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
				keyboardVisible = insets.isVisible(WindowInsetsCompat.Type.ime())
						&& ime.bottom > navBottom;
				keyboardHeight = keyboardVisible ? ime.bottom - navBottom : 0;
			} else {
				rootView.getWindowVisibleDisplayFrame(visibleFrame);
				int heightDiff = screenHeight - visibleFrame.bottom;
				int minKeyboardThreshold = (int) (screenHeight * 0.15);
				keyboardVisible = heightDiff > minKeyboardThreshold;
				keyboardHeight = keyboardVisible ? Math.max(0, heightDiff - navBottom) : 0;
			}

			if (keyboardHeight != lastKeyboardHeight[0]) {
				lastKeyboardHeight[0] = keyboardHeight;
				targetView.setTranslationY(keyboardVisible ? -keyboardHeight : 0);
			}
		};

		rootView.getViewTreeObserver().addOnGlobalLayoutListener(
				new ViewTreeObserver.OnGlobalLayoutListener() {
					@Override
					public void onGlobalLayout() {
						update.run();
					}
				});

		ViewCompat.setOnApplyWindowInsetsListener(targetView, (v, windowInsets) -> {
			v.post(update);
			return windowInsets;
		});
	}
}

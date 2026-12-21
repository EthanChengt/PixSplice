package Pix.Splice;

import android.app.Activity;
import android.content.Context;
import android.text.TextUtils;
import android.view.View;
import android.view.inputmethod.InputMethodManager;

import androidx.annotation.Nullable;

public final class UiUtil {

	private UiUtil() {
	}

	public static void hideKeyboard(Activity activity, View view) {
		InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
		if (imm != null) {
			imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
		}
	}

	@Nullable
	public static Integer parsePositiveInt(@Nullable String text) {
		if (text == null) {
			return null;
		}
		String trimmed = text.trim();
		if (TextUtils.isEmpty(trimmed)) {
			return null;
		}
		try {
			int value = Integer.parseInt(trimmed);
			return value > 0 ? value : null;
		} catch (NumberFormatException e) {
			return null;
		}
	}
}

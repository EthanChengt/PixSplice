package Pix.Splice;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

import androidx.appcompat.app.AppCompatDelegate;

public final class ThemeMode {

	private static final String PREF_NAME = "pinjian_theme";
	private static final String KEY_MODE = "theme_mode";

	public static final int SYSTEM = 0;
	public static final int LIGHT = 1;
	public static final int DARK = 2;

	private ThemeMode() {
	}

	private static SharedPreferences prefs(Context context) {
		return context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
	}

	public static void apply(Context context) {
		applyMode(prefs(context).getInt(KEY_MODE, SYSTEM));
	}

	public static void toggle(Context context) {
		int next = isCurrentlyDark(context) ? LIGHT : DARK;
		prefs(context).edit().putInt(KEY_MODE, next).apply();
		applyMode(next);
	}

	private static void applyMode(int mode) {
		switch (mode) {
			case DARK:
				AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
				break;
			case LIGHT:
				AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
				break;
			default:
				AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
				break;
		}
	}

	public static boolean isCurrentlyDark(Context context) {
		int uiMode = context.getResources().getConfiguration().uiMode
				& Configuration.UI_MODE_NIGHT_MASK;
		return uiMode == Configuration.UI_MODE_NIGHT_YES;
	}
}

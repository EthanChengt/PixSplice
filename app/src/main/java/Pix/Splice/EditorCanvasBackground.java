package Pix.Splice;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.core.content.ContextCompat;

public final class EditorCanvasBackground {

	private static final String PREF_NAME = "pinjian_editor_canvas_bg";
	private static final String KEY_MODE = "canvas_bg_mode";

	public static final int BLACK = 0;
	public static final int WHITE = 1;
	public static final int GRAY = 2;
	public static final int CHECKERBOARD = 3;

	private static final int MODE_COUNT = 4;

	private static final int CHECKERBOARD_TILE_DP = 16;

	private EditorCanvasBackground() {
	}

	private static SharedPreferences prefs(Context context) {
		return context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
	}

	public static int getSavedMode(Context context) {
		return prefs(context).getInt(KEY_MODE, BLACK);
	}

	private static void setSavedMode(Context context, int mode) {
		prefs(context).edit().putInt(KEY_MODE, mode).apply();
	}

	public static int nextMode(int currentMode) {
		return (currentMode + 1) % MODE_COUNT;
	}

	public static int toggle(Context context) {
		int next = nextMode(getSavedMode(context));
		setSavedMode(context, next);
		return next;
	}

	public static void applyTo(View target, int mode) {
		Context context = target.getContext();
		switch (mode) {
			case WHITE:
				target.setBackgroundColor(ContextCompat.getColor(context, R.color.white));
				break;
			case GRAY:
				target.setBackgroundColor(ContextCompat.getColor(context, R.color.editorCanvasGray));
				break;
			case CHECKERBOARD:
				target.setBackground(buildCheckerboardDrawable(context));
				break;
			case BLACK:
			default:
				target.setBackgroundColor(ContextCompat.getColor(context, R.color.black));
				break;
		}
	}

	public static boolean needsDarkStatusIcons(int mode) {
		return mode == WHITE || mode == CHECKERBOARD;
	}

	private static Drawable buildCheckerboardDrawable(Context context) {
		Drawable tileVector = ContextCompat.getDrawable(context, R.drawable.pattern_checkerboard_tile);
		if (tileVector == null) {
			return new ColorDrawable(ContextCompat.getColor(context, R.color.editorCanvasGray));
		}

		float density = context.getResources().getDisplayMetrics().density;
		int tileSize = Math.max(1, Math.round(CHECKERBOARD_TILE_DP * density));

		Bitmap tileBitmap = Bitmap.createBitmap(tileSize, tileSize, Bitmap.Config.ARGB_8888);
		Canvas canvas = new Canvas(tileBitmap);
		tileVector.setBounds(0, 0, tileSize, tileSize);
		tileVector.draw(canvas);

		BitmapDrawable tiled = new BitmapDrawable(context.getResources(), tileBitmap);
		tiled.setTileModeXY(Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
		return tiled;
	}
}

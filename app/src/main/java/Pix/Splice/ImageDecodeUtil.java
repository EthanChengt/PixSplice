package Pix.Splice;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;

import java.io.IOException;
import java.io.InputStream;

public final class ImageDecodeUtil {

	private ImageDecodeUtil() {
	}

	private static BitmapFactory.Options readRawBounds(Context context, Uri uri) {
		BitmapFactory.Options options = new BitmapFactory.Options();
		options.inJustDecodeBounds = true;
		try (InputStream input = context.getContentResolver().openInputStream(uri)) {
			if (input == null) {
				return null;
			}
			BitmapFactory.decodeStream(input, null, options);
		} catch (IOException | RuntimeException e) {
			return null;
		}
		if (options.outWidth <= 0 || options.outHeight <= 0) {
			return null;
		}
		return options;
	}

	public static int[] decodeBounds(Context context, Uri uri) {
		BitmapFactory.Options options = readRawBounds(context, uri);
		if (options == null) {
			return null;
		}
		if (swapsAxes(readOrientation(context, uri))) {
			return new int[]{options.outHeight, options.outWidth};
		}
		return new int[]{options.outWidth, options.outHeight};
	}

	public static Bitmap decode(Context context, Uri uri) throws IOException {
		Bitmap bitmap;
		try (InputStream input = context.getContentResolver().openInputStream(uri)) {
			if (input == null) {
				return null;
			}
			bitmap = BitmapFactory.decodeStream(input);
		}
		if (bitmap == null) {
			return null;
		}
		return orient(bitmap, readOrientation(context, uri));
	}

	public static Bitmap decodeThumbnail(Context context, Uri uri, int targetEdge) {
		BitmapFactory.Options bounds = readRawBounds(context, uri);
		if (bounds == null) {
			return null;
		}
		int sample = 1;
		int shortEdge = Math.min(bounds.outWidth, bounds.outHeight);
		while (shortEdge / (sample * 2) >= targetEdge) {
			sample *= 2;
		}
		BitmapFactory.Options options = new BitmapFactory.Options();
		options.inSampleSize = sample;
		Bitmap bitmap;
		try (InputStream input = context.getContentResolver().openInputStream(uri)) {
			if (input == null) {
				return null;
			}
			bitmap = BitmapFactory.decodeStream(input, null, options);
		} catch (IOException | RuntimeException | OutOfMemoryError e) {
			return null;
		}
		if (bitmap == null) {
			return null;
		}
		try {
			return orient(bitmap, readOrientation(context, uri));
		} catch (OutOfMemoryError e) {
			return bitmap;
		}
	}

	private static final int ORIENTATION_NORMAL = 1;
	private static final int ORIENTATION_FLIP_HORIZONTAL = 2;
	private static final int ORIENTATION_ROTATE_180 = 3;
	private static final int ORIENTATION_FLIP_VERTICAL = 4;
	private static final int ORIENTATION_TRANSPOSE = 5;
	private static final int ORIENTATION_ROTATE_90 = 6;
	private static final int ORIENTATION_TRANSVERSE = 7;
	private static final int ORIENTATION_ROTATE_270 = 8;

	private static boolean swapsAxes(int orientation) {
		return orientation == ORIENTATION_TRANSPOSE
				|| orientation == ORIENTATION_ROTATE_90
				|| orientation == ORIENTATION_TRANSVERSE
				|| orientation == ORIENTATION_ROTATE_270;
	}

	private static int readOrientation(Context context, Uri uri) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
			return ORIENTATION_NORMAL;
		}
		try (InputStream input = context.getContentResolver().openInputStream(uri)) {
			if (input == null) {
				return ORIENTATION_NORMAL;
			}
			return new ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ORIENTATION_NORMAL);
		} catch (IOException | RuntimeException e) {
			return ORIENTATION_NORMAL;
		}
	}

	private static Bitmap orient(Bitmap source, int orientation) {
		Matrix matrix = new Matrix();
		switch (orientation) {
			case ORIENTATION_FLIP_HORIZONTAL:
				matrix.setScale(-1f, 1f);
				break;
			case ORIENTATION_ROTATE_180:
				matrix.setRotate(180f);
				break;
			case ORIENTATION_FLIP_VERTICAL:
				matrix.setRotate(180f);
				matrix.postScale(-1f, 1f);
				break;
			case ORIENTATION_TRANSPOSE:
				matrix.setRotate(90f);
				matrix.postScale(-1f, 1f);
				break;
			case ORIENTATION_ROTATE_90:
				matrix.setRotate(90f);
				break;
			case ORIENTATION_TRANSVERSE:
				matrix.setRotate(-90f);
				matrix.postScale(-1f, 1f);
				break;
			case ORIENTATION_ROTATE_270:
				matrix.setRotate(-90f);
				break;
			default:
				return source;
		}
		Bitmap result = Bitmap.createBitmap(source, 0, 0, source.getWidth(), source.getHeight(), matrix, false);
		if (result != source) {
			source.recycle();
		}
		return result;
	}
}

package Pix.Splice;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

public final class MediaSaver {

	private static final String ALBUM = "PinJian";

	private MediaSaver() {
	}

	public static boolean save(Context context, Bitmap bitmap, ImageFormatUtil.Format format, String fileName) {
		try {
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
				return saveWithMediaStore(context, bitmap, format, fileName);
			}
			return saveLegacy(context, bitmap, format, fileName);
		} catch (IOException | RuntimeException e) {
			return false;
		}
	}

	private static boolean saveWithMediaStore(Context context, Bitmap bitmap,
			ImageFormatUtil.Format format, String fileName) throws IOException {
		ContentResolver resolver = context.getContentResolver();
		ContentValues values = new ContentValues();
		values.put(MediaStore.Images.Media.DISPLAY_NAME, fileName);
		values.put(MediaStore.Images.Media.MIME_TYPE, format.mimeType);
		values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + ALBUM);
		values.put(MediaStore.Images.Media.IS_PENDING, 1);

		Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
		if (uri == null) {
			return false;
		}
		boolean ok = false;
		try (OutputStream out = resolver.openOutputStream(uri)) {
			if (out == null) {
				return false;
			}
			ImageFormatUtil.compress(bitmap, format, out);
			out.flush();
			ok = true;
		} finally {
			if (ok) {
				ContentValues done = new ContentValues();
				done.put(MediaStore.Images.Media.IS_PENDING, 0);
				resolver.update(uri, done, null, null);
			} else {
				try {
					resolver.delete(uri, null, null);
				} catch (RuntimeException ignored) {
				}
			}
		}
		return true;
	}

	private static boolean saveLegacy(Context context, Bitmap bitmap,
			ImageFormatUtil.Format format, String fileName) throws IOException {
		File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), ALBUM);
		if (!dir.exists() && !dir.mkdirs()) {
			return false;
		}
		File file = uniqueFile(dir, fileName);
		boolean ok = false;
		try (OutputStream out = new FileOutputStream(file)) {
			ImageFormatUtil.compress(bitmap, format, out);
			out.flush();
			ok = true;
		} finally {
			if (!ok) {
				file.delete();
			}
		}
		MediaScannerConnection.scanFile(context.getApplicationContext(),
				new String[]{file.getAbsolutePath()}, new String[]{format.mimeType}, null);
		return true;
	}

	private static File uniqueFile(File dir, String fileName) {
		File file = new File(dir, fileName);
		if (!file.exists()) {
			return file;
		}
		int dot = fileName.lastIndexOf('.');
		String base = dot > 0 ? fileName.substring(0, dot) : fileName;
		String ext = dot > 0 ? fileName.substring(dot) : "";
		int n = 1;
		while (file.exists()) {
			file = new File(dir, base + "(" + n + ")" + ext);
			n++;
		}
		return file;
	}
}

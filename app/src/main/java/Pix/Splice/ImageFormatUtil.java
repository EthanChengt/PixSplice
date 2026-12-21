package Pix.Splice;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.webkit.MimeTypeMap;

import java.io.OutputStream;

public final class ImageFormatUtil {

	public enum Format {
		PNG(Bitmap.CompressFormat.PNG, "png", "image/png"),
		WEBP(Bitmap.CompressFormat.WEBP, "webp", "image/webp"),
		JPEG(Bitmap.CompressFormat.JPEG, "jpg", "image/jpeg");

		public final Bitmap.CompressFormat compressFormat;
		public final String extension;
		public final String mimeType;

		Format(Bitmap.CompressFormat compressFormat, String extension, String mimeType) {
			this.compressFormat = compressFormat;
			this.extension = extension;
			this.mimeType = mimeType;
		}
	}

	private ImageFormatUtil() {
	}

	public static Format detectFormat(Context context, Uri uri) {
		ContentResolver resolver = context.getContentResolver();
		String mimeType = resolver.getType(uri);

		if (mimeType == null) {
			String ext = MimeTypeMap.getFileExtensionFromUrl(uri.toString());
			if (ext != null) {
				mimeType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase());
			}
		}

		if (mimeType == null) {
			return Format.JPEG;
		}

		String lower = mimeType.toLowerCase();
		if (lower.contains("png")) {
			return Format.PNG;
		}
		if (lower.contains("webp")) {
			return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ? Format.WEBP : Format.PNG;
		}
		return Format.JPEG;
	}

	public static void compress(Bitmap bitmap, Format format, OutputStream out) {
		Bitmap.CompressFormat actualFormat = format.compressFormat;
		if (format == Format.WEBP && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
			actualFormat = Bitmap.CompressFormat.WEBP_LOSSLESS;
		}
		bitmap.compress(actualFormat, 100, out);
	}
}

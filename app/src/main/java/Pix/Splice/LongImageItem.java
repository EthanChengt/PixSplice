package Pix.Splice;

import android.graphics.Bitmap;
import android.net.Uri;

public class LongImageItem {

	public final Uri uri;

	public Bitmap bitmap;

	public int cropLeft = 0;
	public int cropTop = 0;
	public int cropRight = 0;
	public int cropBottom = 0;

	public LongImageItem(Uri uri, Bitmap bitmap) {
		this.uri = uri;
		this.bitmap = bitmap;
	}

	public int effectiveWidth() {
		if (bitmap == null) {
			return 0;
		}
		return Math.max(0, bitmap.getWidth() - cropLeft - cropRight);
	}

	public int effectiveHeight() {
		if (bitmap == null) {
			return 0;
		}
		return Math.max(0, bitmap.getHeight() - cropTop - cropBottom);
	}

	public void clearCrop() {
		cropLeft = 0;
		cropTop = 0;
		cropRight = 0;
		cropBottom = 0;
	}
}

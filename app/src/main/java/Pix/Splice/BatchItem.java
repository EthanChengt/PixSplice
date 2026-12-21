package Pix.Splice;

import android.net.Uri;

public class BatchItem {

	public final Uri uri;

	public int width = 0;
	public int height = 0;

	public boolean individuallyAdjusted = false;
	public int adjustedOriginX = 0;
	public int adjustedOriginY = 0;

	public BatchItem(Uri uri) {
		this.uri = uri;
	}

	public boolean hasSize() {
		return width > 0 && height > 0;
	}

	public void applyAdjustment(int originX, int originY) {
		this.individuallyAdjusted = true;
		this.adjustedOriginX = originX;
		this.adjustedOriginY = originY;
	}

	public void clearAdjustment() {
		this.individuallyAdjusted = false;
	}
}

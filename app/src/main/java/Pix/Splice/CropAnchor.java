package Pix.Splice;

public enum CropAnchor {
	TOP_LEFT("top_left"),
	TOP_CENTER("top_center"),
	TOP_RIGHT("top_right"),
	CENTER_LEFT("center_left"),
	CENTER("center"),
	CENTER_RIGHT("center_right"),
	BOTTOM_LEFT("bottom_left"),
	BOTTOM_CENTER("bottom_center"),
	BOTTOM_RIGHT("bottom_right");

	public final String key;

	CropAnchor(String key) {
		this.key = key;
	}

	public int[] computeOrigin(int sourceW, int sourceH, int targetW, int targetH) {
		int left;
		int top;

		switch (this) {
			case TOP_LEFT:
				left = 0;
				top = 0;
				break;
			case TOP_CENTER:
				left = (sourceW - targetW) / 2;
				top = 0;
				break;
			case TOP_RIGHT:
				left = sourceW - targetW;
				top = 0;
				break;
			case CENTER_LEFT:
				left = 0;
				top = (sourceH - targetH) / 2;
				break;
			case CENTER:
				left = (sourceW - targetW) / 2;
				top = (sourceH - targetH) / 2;
				break;
			case CENTER_RIGHT:
				left = sourceW - targetW;
				top = (sourceH - targetH) / 2;
				break;
			case BOTTOM_LEFT:
				left = 0;
				top = sourceH - targetH;
				break;
			case BOTTOM_CENTER:
				left = (sourceW - targetW) / 2;
				top = sourceH - targetH;
				break;
			case BOTTOM_RIGHT:
			default:
				left = sourceW - targetW;
				top = sourceH - targetH;
				break;
		}

		return new int[]{left, top};
	}

	public static CropAnchor fromKey(String key) {
		for (CropAnchor anchor : values()) {
			if (anchor.key.equals(key)) {
				return anchor;
			}
		}
		return CENTER;
	}

	public int labelResId() {
		switch (this) {
			case TOP_LEFT:
				return R.string.anchor_top_left;
			case TOP_CENTER:
				return R.string.anchor_top_center;
			case TOP_RIGHT:
				return R.string.anchor_top_right;
			case CENTER_LEFT:
				return R.string.anchor_center_left;
			case CENTER_RIGHT:
				return R.string.anchor_center_right;
			case BOTTOM_LEFT:
				return R.string.anchor_bottom_left;
			case BOTTOM_CENTER:
				return R.string.anchor_bottom_center;
			case BOTTOM_RIGHT:
				return R.string.anchor_bottom_right;
			case CENTER:
			default:
				return R.string.anchor_center;
		}
	}

	public static CropAnchor[] gridOrder() {
		return new CropAnchor[]{
				TOP_LEFT, TOP_CENTER, TOP_RIGHT,
				CENTER_LEFT, CENTER, CENTER_RIGHT,
				BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT
		};
	}
}

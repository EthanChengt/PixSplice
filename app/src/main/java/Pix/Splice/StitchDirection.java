package Pix.Splice;

public enum StitchDirection {
	VERTICAL,
	HORIZONTAL;

	public StitchDirection toggle() {
		return this == VERTICAL ? HORIZONTAL : VERTICAL;
	}

	public int labelResId() {
		return this == VERTICAL ? R.string.stitch_direction_vertical : R.string.stitch_direction_horizontal;
	}
}

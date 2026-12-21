package Pix.Splice;

import android.graphics.RectF;

final class StripIconSpec {

	static final int SIDE_NONE = -1;
	static final int SIDE_TOP = 0;
	static final int SIDE_BOTTOM = 1;
	static final int SIDE_LEFT = 2;
	static final int SIDE_RIGHT = 3;

	int borderSide = SIDE_NONE;
	float cx, cy;
	float anchorX, anchorY;
	final RectF bounds = new RectF();
}

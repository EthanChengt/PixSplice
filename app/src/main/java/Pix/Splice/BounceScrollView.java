package Pix.Splice;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.widget.ScrollView;

public class BounceScrollView extends ScrollView {

	private final BounceHelper bounce = new BounceHelper(this, true);

	public BounceScrollView(Context context) {
		super(context);
	}

	public BounceScrollView(Context context, AttributeSet attrs) {
		super(context, attrs);
	}

	public BounceScrollView(Context context, AttributeSet attrs, int defStyleAttr) {
		super(context, attrs, defStyleAttr);
	}

	@Override
	public boolean onTouchEvent(MotionEvent ev) {
		return bounce.handleTouch(ev, super::onTouchEvent);
	}

	@Override
	protected boolean overScrollBy(int deltaX, int deltaY, int scrollX, int scrollY,
			int scrollRangeX, int scrollRangeY, int maxOverScrollX, int maxOverScrollY,
			boolean isTouchEvent) {
		if (isTouchEvent && bounce.isOverscrolled()) {
			return true;
		}
		return super.overScrollBy(deltaX, deltaY, scrollX, scrollY, scrollRangeX, scrollRangeY,
				maxOverScrollX, maxOverScrollY, isTouchEvent);
	}

	@Override
	public void fling(int velocityY) {
		bounce.onFling();
		super.fling(velocityY);
	}

	@Override
	protected void onScrollChanged(int l, int t, int oldl, int oldt) {
		super.onScrollChanged(l, t, oldl, oldt);
		bounce.onScrollChanged(t, oldt);
	}
}

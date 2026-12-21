package Pix.Splice;

import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;

final class BounceHelper {

	interface TouchFn {
		boolean call(MotionEvent event);
	}

	private static final float MAX_OVERSCROLL_DP = 120f;
	private static final float FLING_MAX_BOUNCE_DP = 56f;
	private static final float FLING_MIN_BOUNCE_DP = 4f;
	private static final float RESISTANCE = 0.55f;
	private static final float FLING_FACTOR = 0.6f;
	private static final long FLING_WINDOW_MS = 2000L;
	private static final long SPRING_BACK_MS = 380L;
	private static final long KICK_OUT_MS = 110L;

	private final ViewGroup host;
	private final boolean vertical;
	private final float maxPx;
	private final float flingMaxPx;
	private final float flingMinPx;

	private boolean touching = false;
	private int pointerId = -1;
	private float last = 0f;
	private long flingDeadline = 0L;

	BounceHelper(ViewGroup host, boolean vertical) {
		this.host = host;
		this.vertical = vertical;
		float density = host.getResources().getDisplayMetrics().density;
		this.maxPx = MAX_OVERSCROLL_DP * density;
		this.flingMaxPx = FLING_MAX_BOUNCE_DP * density;
		this.flingMinPx = FLING_MIN_BOUNCE_DP * density;
		host.setOverScrollMode(View.OVER_SCROLL_NEVER);
	}

	private View content() {
		return host.getChildCount() > 0 ? host.getChildAt(0) : null;
	}

	private float translation() {
		View c = content();
		if (c == null) {
			return 0f;
		}
		return vertical ? c.getTranslationY() : c.getTranslationX();
	}

	private void setTranslation(float value) {
		View c = content();
		if (c == null) {
			return;
		}
		if (vertical) {
			c.setTranslationY(value);
		} else {
			c.setTranslationX(value);
		}
	}

	private int scrollPos() {
		return vertical ? host.getScrollY() : host.getScrollX();
	}

	private int scrollRange() {
		View c = content();
		if (c == null) {
			return 0;
		}
		if (vertical) {
			int viewport = host.getHeight() - host.getPaddingTop() - host.getPaddingBottom();
			return Math.max(0, c.getHeight() - viewport);
		}
		int viewport = host.getWidth() - host.getPaddingLeft() - host.getPaddingRight();
		return Math.max(0, c.getWidth() - viewport);
	}

	private float coord(MotionEvent ev, int index) {
		return vertical ? ev.getY(index) : ev.getX(index);
	}

	private void cancelAnimation() {
		View c = content();
		if (c != null) {
			c.animate().cancel();
		}
	}

	boolean isOverscrolled() {
		return translation() != 0f;
	}

	boolean handleTouch(MotionEvent ev, TouchFn superTouch) {
		final int action = ev.getActionMasked();
		switch (action) {
			case MotionEvent.ACTION_DOWN:
				touching = true;
				cancelAnimation();
				pointerId = ev.getPointerId(0);
				last = coord(ev, 0);
				break;
			case MotionEvent.ACTION_POINTER_DOWN: {
				int index = ev.getActionIndex();
				pointerId = ev.getPointerId(index);
				last = coord(ev, index);
				break;
			}
			case MotionEvent.ACTION_POINTER_UP: {
				int index = ev.getActionIndex();
				if (ev.getPointerId(index) == pointerId) {
					int next = index == 0 ? 1 : 0;
					pointerId = ev.getPointerId(next);
					last = coord(ev, next);
				}
				break;
			}
			case MotionEvent.ACTION_MOVE:
				if (!touching) {
					touching = true;
					cancelAnimation();
					pointerId = ev.getPointerId(0);
					last = coord(ev, 0);
				} else {
					applyDrag(ev);
				}
				break;
			case MotionEvent.ACTION_UP:
			case MotionEvent.ACTION_CANCEL: {
				touching = false;
				pointerId = -1;
				boolean handled = superTouch.call(ev);
				if (translation() != 0f) {
					springBack();
				}
				return handled;
			}
			default:
				break;
		}
		return superTouch.call(ev);
	}

	private void applyDrag(MotionEvent ev) {
		int index = ev.findPointerIndex(pointerId);
		if (index < 0) {
			return;
		}
		float cur = coord(ev, index);
		float delta = cur - last;
		last = cur;
		if (delta == 0f) {
			return;
		}

		float t = translation();
		boolean atStart = scrollPos() <= 0;
		boolean atEnd = scrollPos() >= scrollRange();
		boolean pullingBeyond = (delta > 0f && atStart) || (delta < 0f && atEnd);
		if (t == 0f && !pullingBeyond) {
			return;
		}

		boolean returning = (t > 0f && delta < 0f) || (t < 0f && delta > 0f);
		float next;
		if (returning) {
			next = t + delta;
		} else {
			float room = 1f - Math.min(1f, Math.abs(t) / maxPx);
			next = t + delta * RESISTANCE * room;
		}
		if ((t > 0f && next < 0f) || (t < 0f && next > 0f)) {
			next = 0f;
		}
		next = Math.max(-maxPx, Math.min(maxPx, next));
		setTranslation(next);
	}

	private void springBack() {
		View c = content();
		if (c == null) {
			return;
		}
		c.animate().cancel();
		c.animate()
				.translationX(vertical ? c.getTranslationX() : 0f)
				.translationY(vertical ? 0f : c.getTranslationY())
				.setDuration(SPRING_BACK_MS)
				.setInterpolator(new DecelerateInterpolator(2f))
				.start();
	}

	void onFling() {
		flingDeadline = SystemClock.uptimeMillis() + FLING_WINDOW_MS;
	}

	void onScrollChanged(int newPos, int oldPos) {
		if (touching || newPos == oldPos || flingDeadline == 0L) {
			return;
		}
		if (SystemClock.uptimeMillis() > flingDeadline) {
			flingDeadline = 0L;
			return;
		}
		int range = scrollRange();
		boolean hitStart = newPos <= 0 && oldPos > 0;
		boolean hitEnd = newPos >= range && oldPos < range;
		if (!hitStart && !hitEnd) {
			return;
		}
		float peak = Math.min(flingMaxPx, Math.abs(newPos - oldPos) * FLING_FACTOR);
		flingDeadline = 0L;
		if (peak < flingMinPx) {
			return;
		}
		kick(hitStart ? peak : -peak);
	}

	private void kick(float peak) {
		View c = content();
		if (c == null) {
			return;
		}
		c.animate().cancel();
		c.animate()
				.translationX(vertical ? c.getTranslationX() : peak)
				.translationY(vertical ? peak : c.getTranslationY())
				.setDuration(KICK_OUT_MS)
				.setInterpolator(new DecelerateInterpolator())
				.withEndAction(this::springBack)
				.start();
	}
}

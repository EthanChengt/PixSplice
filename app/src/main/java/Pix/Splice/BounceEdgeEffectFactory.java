package Pix.Splice;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.os.Build;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.EdgeEffect;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;
import androidx.recyclerview.widget.RecyclerView;

public final class BounceEdgeEffectFactory extends RecyclerView.EdgeEffectFactory {

	private static final float TRANSLATION_SCALE = 0.3f;
	private static final float MAX_DISTANCE = 1f;
	private static final float KICK_FACTOR = 0.012f;
	private static final float KICK_MAX_DP = 56f;
	private static final long SPRING_BACK_MS = 380L;
	private static final long KICK_OUT_MS = 110L;

	@NonNull
	@Override
	protected EdgeEffect createEdgeEffect(@NonNull RecyclerView view, int direction) {
		return new BounceEdgeEffect(view, direction);
	}

	private static final class BounceEdgeEffect extends EdgeEffect {

		private final RecyclerView view;
		private final boolean vertical;
		private final int sign;
		private float distance = 0f;
		private ValueAnimator animator;

		BounceEdgeEffect(RecyclerView view, int direction) {
			super(view.getContext());
			this.view = view;
			this.vertical = direction == DIRECTION_TOP || direction == DIRECTION_BOTTOM;
			this.sign = (direction == DIRECTION_TOP || direction == DIRECTION_LEFT) ? 1 : -1;
		}

		private float scale() {
			return (vertical ? view.getHeight() : view.getWidth()) * TRANSLATION_SCALE;
		}

		private void cancelAnimator() {
			if (animator != null) {
				animator.cancel();
				animator = null;
			}
		}

		private void applyDistance() {
			float px = sign * distance * scale();
			for (int i = 0; i < view.getChildCount(); i++) {
				View child = view.getChildAt(i);
				if (vertical) {
					child.setTranslationY(px);
				} else {
					child.setTranslationX(px);
				}
			}
		}

		private float pull(float delta) {
			cancelAnimator();
			float effective = delta > 0f
					? delta * (1f - Math.min(1f, distance / MAX_DISTANCE))
					: delta;
			float next = Math.max(0f, distance + effective);
			float consumed = delta < 0f ? Math.max(delta, -distance) : delta;
			distance = next;
			applyDistance();
			return consumed;
		}

		private void animateTo(float target, long duration, Runnable onEnd) {
			cancelAnimator();
			final ValueAnimator va = ValueAnimator.ofFloat(distance, target);
			va.setDuration(duration);
			va.setInterpolator(new DecelerateInterpolator(2f));
			va.addUpdateListener(a -> {
				distance = (float) a.getAnimatedValue();
				applyDistance();
			});
			va.addListener(new android.animation.AnimatorListenerAdapter() {
				private boolean cancelled = false;

				@Override
				public void onAnimationCancel(android.animation.Animator animation) {
					cancelled = true;
				}

				@Override
				public void onAnimationEnd(android.animation.Animator animation) {
					if (!cancelled && onEnd != null) {
						onEnd.run();
					}
				}
			});
			animator = va;
			va.start();
		}

		private void springBack() {
			animateTo(0f, SPRING_BACK_MS, null);
		}

		@Override
		public void onPull(float deltaDistance) {
			pull(deltaDistance);
		}

		@Override
		public void onPull(float deltaDistance, float displacement) {
			pull(deltaDistance);
		}

		@RequiresApi(Build.VERSION_CODES.S)
		@Override
		public float onPullDistance(float deltaDistance, float displacement) {
			return pull(deltaDistance);
		}

		@RequiresApi(Build.VERSION_CODES.S)
		@Override
		public float getDistance() {
			return distance;
		}

		@Override
		public void onRelease() {
			if (distance != 0f) {
				springBack();
			}
		}

		@Override
		public void onAbsorb(int velocity) {
			float density = view.getResources().getDisplayMetrics().density;
			float peakPx = Math.min(KICK_MAX_DP * density, Math.abs(velocity) * KICK_FACTOR);
			float s = scale();
			if (s <= 0f) {
				return;
			}
			animateTo(peakPx / s, KICK_OUT_MS, this::springBack);
		}

		@Override
		public boolean draw(Canvas canvas) {
			return false;
		}
	}
}

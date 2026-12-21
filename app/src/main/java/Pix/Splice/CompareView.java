package Pix.Splice;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.util.Locale;

public class CompareView extends View {

	public static final float MAX_ZOOM = 8f;
	private static final float MIN_ZOOM_FLOOR = 0.05f;

	public interface Listener {
		void onViewportChanged(float centerX, float centerY, int viewW, int viewH, boolean isFinal);
	}

	private final Paint bitmapPaint = new Paint();
	private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint lineShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint handlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint handleRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Path arrowPath = new Path();
	private final RectF pillRect = new RectF();

	private final float density;
	private final float dividerTouchRadius;
	private final float handleRadius;

	private final ScaleGestureDetector scaleDetector;
	private final GestureDetector doubleTapDetector;

	private Bitmap leftBitmap;
	private Bitmap rightBitmap;
	private int windowX;
	private int windowY;
	private float outPerBitmapPx = 1f;

	private int outputW;
	private int outputH;
	private float panX;
	private float panY;
	private float zoom = 1f;
	private float splitFraction = 0.5f;

	private String leftLabel = "";
	private String rightLabel = "";

	private boolean draggingDivider;
	private boolean panning;
	private float lastX;
	private float lastY;
	private float lastFocusX;
	private float lastFocusY;

	@Nullable
	private Listener listener;

	public CompareView(Context context) {
		this(context, null);
	}

	public CompareView(Context context, @Nullable AttributeSet attrs) {
		super(context, attrs);
		density = context.getResources().getDisplayMetrics().density;
		dividerTouchRadius = 28f * density;
		handleRadius = 10f * density;

		final int primary = ContextCompat.getColor(context, R.color.colorPrimary);

		linePaint.setColor(ContextCompat.getColor(context, R.color.cropGridLine));
		linePaint.setStrokeWidth(0.75f * density);
		lineShadowPaint.setColor(0x33000000);
		lineShadowPaint.setStrokeWidth(2f * density);

		handlePaint.setColor(primary);
		handlePaint.setStyle(Paint.Style.FILL);
		handleRingPaint.setColor(Color.WHITE);
		handleRingPaint.setStyle(Paint.Style.STROKE);
		handleRingPaint.setStrokeWidth(1.5f * density);
		arrowPaint.setColor(Color.WHITE);
		arrowPaint.setStyle(Paint.Style.FILL);

		pillPaint.setColor(0x66000000);
		textPaint.setColor(Color.WHITE);
		textPaint.setTextSize(12f * context.getResources().getDisplayMetrics().scaledDensity);

		setBackgroundColor(Color.BLACK);

		scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
			@Override
			public boolean onScaleBegin(ScaleGestureDetector detector) {
				lastFocusX = detector.getFocusX();
				lastFocusY = detector.getFocusY();
				return true;
			}

			@Override
			public boolean onScale(ScaleGestureDetector detector) {
				applyZoom(zoom * detector.getScaleFactor(), lastFocusX, lastFocusY,
						detector.getFocusX(), detector.getFocusY());
				lastFocusX = detector.getFocusX();
				lastFocusY = detector.getFocusY();
				notifyViewport(false);
				return true;
			}

			@Override
			public void onScaleEnd(ScaleGestureDetector detector) {
				notifyViewport(true);
			}
		});

		doubleTapDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
			@Override
			public boolean onDoubleTap(MotionEvent e) {
				if (Math.abs(e.getX() - splitFraction * getWidth()) <= dividerTouchRadius) {
					return false;
				}
				float target = Math.abs(zoom - 1f) > 0.02f ? 1f : 3f;
				applyZoom(target, e.getX(), e.getY(), e.getX(), e.getY());
				notifyViewport(true);
				return true;
			}
		});
	}

	public void setListener(@Nullable Listener listener) {
		this.listener = listener;
	}

	public void setLabels(String left, String right) {
		leftLabel = left != null ? left : "";
		rightLabel = right != null ? right : "";
		invalidate();
	}

	public float getPanX() {
		return panX;
	}

	public float getPanY() {
		return panY;
	}

	public float getZoom() {
		return zoom;
	}

	private float getMinZoom() {
		final int w = getWidth();
		final int h = getHeight();
		if (outputW <= 0 || outputH <= 0 || w <= 0 || h <= 0) {
			return 1f;
		}
		float fit = Math.min(w / (float) outputW, h / (float) outputH);
		return Math.max(MIN_ZOOM_FLOOR, Math.min(1f, fit));
	}

	public void setOutputSize(int w, int h) {
		if (w <= 0 || h <= 0) {
			return;
		}
		if (outputW <= 0 || outputH <= 0) {
			panX = w / 2f;
			panY = h / 2f;
		} else {
			panX = panX / outputW * w;
			panY = panY / outputH * h;
		}
		outputW = w;
		outputH = h;
		zoom = Math.max(getMinZoom(), Math.min(MAX_ZOOM, zoom));
		clampPan();
		invalidate();
	}

	public void setWindow(@Nullable Bitmap left, @Nullable Bitmap right, int originX, int originY,
			float outPerBitmapPx) {
		leftBitmap = left;
		rightBitmap = right;
		windowX = originX;
		windowY = originY;
		this.outPerBitmapPx = outPerBitmapPx > 0f ? outPerBitmapPx : 1f;
		invalidate();
	}

	public void clearWindow() {
		setWindow(null, null, 0, 0, 1f);
	}

	private void applyZoom(float newZoom, float prevFx, float prevFy, float fx, float fy) {
		final int w = getWidth();
		final int h = getHeight();
		if (w <= 0 || h <= 0) {
			return;
		}
		newZoom = Math.max(getMinZoom(), Math.min(MAX_ZOOM, newZoom));
		final float ux = panX + (prevFx - w / 2f) / zoom;
		final float uy = panY + (prevFy - h / 2f) / zoom;
		zoom = newZoom;
		panX = ux - (fx - w / 2f) / zoom;
		panY = uy - (fy - h / 2f) / zoom;
		clampPan();
		invalidate();
	}

	private void clampPan() {
		final int w = getWidth();
		final int h = getHeight();
		if (outputW <= 0 || outputH <= 0 || w <= 0 || h <= 0) {
			return;
		}
		final float halfW = w / (2f * zoom);
		final float halfH = h / (2f * zoom);
		if (outputW <= 2f * halfW) {
			panX = outputW / 2f;
		} else {
			panX = Math.max(halfW, Math.min(outputW - halfW, panX));
		}
		if (outputH <= 2f * halfH) {
			panY = outputH / 2f;
		} else {
			panY = Math.max(halfH, Math.min(outputH - halfH, panY));
		}
	}

	@Override
	protected void onSizeChanged(int w, int h, int oldw, int oldh) {
		super.onSizeChanged(w, h, oldw, oldh);
		zoom = Math.max(getMinZoom(), Math.min(MAX_ZOOM, zoom));
		clampPan();
		notifyViewport(false);
	}

	private void notifyViewport(boolean isFinal) {
		if (listener != null && getWidth() > 0 && getHeight() > 0 && outputW > 0) {
			listener.onViewportChanged(panX, panY, getWidth(), getHeight(), isFinal);
		}
	}

	@Override
	protected void onDraw(Canvas canvas) {
		super.onDraw(canvas);
		final int w = getWidth();
		final int h = getHeight();
		final float splitX = splitFraction * w;

		if (leftBitmap != null && rightBitmap != null) {
			drawWindow(canvas, leftBitmap, 0, splitX, h);
			drawWindow(canvas, rightBitmap, splitX, w, h);
		}

		canvas.drawLine(splitX, 0, splitX, h, lineShadowPaint);
		canvas.drawLine(splitX, 0, splitX, h, linePaint);

		final float cy = h / 2f;
		canvas.drawCircle(splitX, cy, handleRadius, handlePaint);
		canvas.drawCircle(splitX, cy, handleRadius, handleRingPaint);
		final float a = 3.5f * density;
		final float gap = 2f * density;
		arrowPath.reset();
		arrowPath.moveTo(splitX - gap, cy - a);
		arrowPath.lineTo(splitX - gap - a, cy);
		arrowPath.lineTo(splitX - gap, cy + a);
		arrowPath.close();
		arrowPath.moveTo(splitX + gap, cy - a);
		arrowPath.lineTo(splitX + gap + a, cy);
		arrowPath.lineTo(splitX + gap, cy + a);
		arrowPath.close();
		canvas.drawPath(arrowPath, arrowPaint);

		final float margin = 12f * density;
		drawLabel(canvas, leftLabel, margin, splitX - margin, 0);
		drawLabel(canvas, rightLabel, splitX + margin, w - margin, 1);
		if (Math.abs(zoom - 1f) > 0.01f) {
			String text = String.format(Locale.US, "%d%%", Math.round(zoom * 100f));
			drawLabel(canvas, text, margin, w - margin, 2);
		}
	}

	private void drawWindow(Canvas canvas, Bitmap bitmap, float clipLeft, float clipRight, int h) {
		if (clipRight <= clipLeft) {
			return;
		}
		final int w = getWidth();
		final float drawScale = zoom * outPerBitmapPx;
		float tx = w / 2f + (windowX - panX) * zoom;
		float ty = h / 2f + (windowY - panY) * zoom;
		final boolean oneToOne = Math.abs(drawScale - 1f) < 1e-3f;
		if (oneToOne) {
			tx = Math.round(tx);
			ty = Math.round(ty);
		}
		bitmapPaint.setFilterBitmap(!oneToOne && drawScale < 1.5f);

		canvas.save();
		canvas.clipRect(clipLeft, 0, clipRight, h);
		canvas.translate(tx, ty);
		canvas.scale(drawScale, drawScale);
		canvas.drawBitmap(bitmap, 0, 0, bitmapPaint);
		canvas.restore();
	}

	private void drawLabel(Canvas canvas, String text, float minX, float maxX, int position) {
		if (text.isEmpty()) {
			return;
		}
		final float padH = 10f * density;
		final float padV = 4f * density;
		final float textW = textPaint.measureText(text);
		final float boxW = textW + padH * 2;
		if (maxX - minX < boxW) {
			return;
		}
		final float fontH = textPaint.descent() - textPaint.ascent();
		final float boxH = fontH + padV * 2;
		final float left = position == 1 ? maxX - boxW : minX;
		final float top = position == 2 ? getHeight() - 12f * density - boxH : 12f * density;
		pillRect.set(left, top, left + boxW, top + boxH);
		canvas.drawRoundRect(pillRect, boxH / 2f, boxH / 2f, pillPaint);
		canvas.drawText(text, left + padH, top + padV - textPaint.ascent(), textPaint);
	}

	@Override
	public boolean onTouchEvent(MotionEvent event) {
		scaleDetector.onTouchEvent(event);
		doubleTapDetector.onTouchEvent(event);

		final int w = getWidth();
		switch (event.getActionMasked()) {
			case MotionEvent.ACTION_DOWN: {
				if (getParent() != null) {
					getParent().requestDisallowInterceptTouchEvent(true);
				}
				final float splitX = splitFraction * w;
				draggingDivider = Math.abs(event.getX() - splitX) <= dividerTouchRadius;
				panning = !draggingDivider;
				lastX = event.getX();
				lastY = event.getY();
				return true;
			}
			case MotionEvent.ACTION_POINTER_DOWN:
				draggingDivider = false;
				panning = false;
				return true;
			case MotionEvent.ACTION_POINTER_UP: {
				final int remaining = event.getActionIndex() == 0 ? 1 : 0;
				if (remaining < event.getPointerCount()) {
					lastX = event.getX(remaining);
					lastY = event.getY(remaining);
					panning = true;
				}
				return true;
			}
			case MotionEvent.ACTION_MOVE: {
				if (event.getPointerCount() > 1 || scaleDetector.isInProgress()) {
					return true;
				}
				if (draggingDivider) {
					splitFraction = Math.max(0f, Math.min(1f, event.getX() / Math.max(1, w)));
					invalidate();
				} else if (panning) {
					final float dx = event.getX() - lastX;
					final float dy = event.getY() - lastY;
					lastX = event.getX();
					lastY = event.getY();
					panX -= dx / zoom;
					panY -= dy / zoom;
					clampPan();
					invalidate();
					notifyViewport(false);
				}
				return true;
			}
			case MotionEvent.ACTION_UP:
			case MotionEvent.ACTION_CANCEL: {
				if (panning) {
					notifyViewport(true);
				}
				draggingDivider = false;
				panning = false;
				if (getParent() != null) {
					getParent().requestDisallowInterceptTouchEvent(false);
				}
				return true;
			}
			default:
				return true;
		}
	}
}

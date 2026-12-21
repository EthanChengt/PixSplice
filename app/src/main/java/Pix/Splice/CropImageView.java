package Pix.Splice;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import androidx.core.content.ContextCompat;

public class CropImageView extends View {

	private Bitmap sourceBitmap;

	private int targetWidth = 0;
	private int targetHeight = 0;

	private float cropOriginX = 0f;
	private float cropOriginY = 0f;

	private float pixelScale = 1f;
	private float minPixelScale = 1f;
	private float maxPixelScale = 60f;

	private float windowScreenLeft = 0f;
	private float windowScreenTop = 0f;

	private boolean sharpPixelMode = true;

	private CropAnchor initialAnchor = CropAnchor.CENTER;

	private Integer pendingRestoreOriginX = null;
	private Integer pendingRestoreOriginY = null;

	private ScaleGestureDetector scaleGestureDetector;
	private GestureDetector gestureDetector;

	private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint overlayPaint = new Paint();
	private final Paint gridPaint = new Paint();
	private final Paint borderPaint = new Paint();

	private final RectF cropWindow = new RectF();
	private final Matrix drawMatrix = new Matrix();

	public CropImageView(Context context) {
		super(context);
		init(context);
	}

	public CropImageView(Context context, AttributeSet attrs) {
		super(context, attrs);
		init(context);
	}

	private void init(Context context) {
		overlayPaint.setColor(ContextCompat.getColor(context, R.color.cropOverlay));
		overlayPaint.setStyle(Paint.Style.FILL);

		gridPaint.setColor(ContextCompat.getColor(context, R.color.cropGridLine));
		gridPaint.setStrokeWidth(1.5f);
		gridPaint.setStyle(Paint.Style.STROKE);

		borderPaint.setColor(Color.WHITE);
		borderPaint.setStrokeWidth(4f);
		borderPaint.setStyle(Paint.Style.STROKE);

		applySharpPixelMode();

		scaleGestureDetector = new ScaleGestureDetector(context, new ScaleListener());
		gestureDetector = new GestureDetector(context, new PanListener());
	}

	public void setSharpPixelMode(boolean sharp) {
		this.sharpPixelMode = sharp;
		applySharpPixelMode();
		invalidate();
	}

	public boolean isSharpPixelMode() {
		return sharpPixelMode;
	}

	private void applySharpPixelMode() {
		bitmapPaint.setFilterBitmap(!sharpPixelMode);
	}

	public void setImageBitmap(Bitmap bitmap, int targetW, int targetH) {
		setImageBitmap(bitmap, targetW, targetH, CropAnchor.CENTER);
	}

	public void setImageBitmap(Bitmap bitmap, int targetW, int targetH, CropAnchor anchor) {
		this.sourceBitmap = bitmap;
		this.targetWidth = targetW;
		this.targetHeight = targetH;
		this.initialAnchor = anchor != null ? anchor : CropAnchor.CENTER;
		this.pendingRestoreOriginX = null;
		this.pendingRestoreOriginY = null;
		post(this::setupInitialTransform);
	}

	public void setImageBitmapWithOrigin(Bitmap bitmap, int targetW, int targetH, int originX, int originY) {
		this.sourceBitmap = bitmap;
		this.targetWidth = targetW;
		this.targetHeight = targetH;
		this.initialAnchor = CropAnchor.CENTER;
		this.pendingRestoreOriginX = originX;
		this.pendingRestoreOriginY = originY;
		post(this::setupInitialTransform);
	}

	public void updateTargetSize(int targetW, int targetH) {
		updateTargetSize(targetW, targetH, CropAnchor.CENTER);
	}

	public void updateTargetSize(int targetW, int targetH, CropAnchor anchor) {
		this.targetWidth = targetW;
		this.targetHeight = targetH;
		this.initialAnchor = anchor != null ? anchor : CropAnchor.CENTER;
		setupInitialTransform();
	}

	public int getOriginalWidth() {
		return sourceBitmap != null ? sourceBitmap.getWidth() : 0;
	}

	public int getOriginalHeight() {
		return sourceBitmap != null ? sourceBitmap.getHeight() : 0;
	}

	public int getCropOriginX() {
		return Math.round(cropOriginX);
	}

	public int getCropOriginY() {
		return Math.round(cropOriginY);
	}

	private float computeFitScale() {
		float viewW = getWidth();
		float viewH = getHeight();
		float paddingRatio = 0.06f;
		float maxWindowW = viewW * (1 - paddingRatio * 2);
		float maxWindowH = viewH * (1 - paddingRatio * 2);

		float scaleToFitW = maxWindowW / targetWidth;
		float scaleToFitH = maxWindowH / targetHeight;
		return Math.min(scaleToFitW, scaleToFitH);
	}

	private void applyScaleBoundsForFit(float fitScale) {
		minPixelScale = Math.min(1f, fitScale);
		maxPixelScale = Math.max(fitScale * 40f, 60f);
	}

	private void setupInitialTransform() {
		if (sourceBitmap == null || getWidth() == 0 || getHeight() == 0 || targetWidth <= 0 || targetHeight <= 0) {
			return;
		}

		float fitScale = computeFitScale();
		applyScaleBoundsForFit(fitScale);
		pixelScale = Math.max(minPixelScale, Math.min(fitScale, maxPixelScale));

		recenterWindow();

		if (pendingRestoreOriginX != null && pendingRestoreOriginY != null) {
			cropOriginX = pendingRestoreOriginX;
			cropOriginY = pendingRestoreOriginY;
		} else {
			int[] origin = initialAnchor.computeOrigin(
					sourceBitmap.getWidth(), sourceBitmap.getHeight(), targetWidth, targetHeight);
			cropOriginX = origin[0];
			cropOriginY = origin[1];
		}
		clampCropOrigin();

		invalidate();
	}

	@Override
	protected void onSizeChanged(int w, int h, int oldw, int oldh) {
		super.onSizeChanged(w, h, oldw, oldh);
		if (sourceBitmap == null || targetWidth <= 0 || targetHeight <= 0) {
			return;
		}
		if (oldw == 0 || oldh == 0) {
			return;
		}
		if (w == oldw && h == oldh) {
			return;
		}

		float fitScale = computeFitScale();
		applyScaleBoundsForFit(fitScale);
		pixelScale = Math.max(minPixelScale, Math.min(pixelScale, maxPixelScale));

		recenterWindow();
		clampCropOrigin();
		invalidate();
	}

	@Override
	protected void onDraw(Canvas canvas) {
		super.onDraw(canvas);
		if (sourceBitmap == null) {
			return;
		}

		float windowW = targetWidth * pixelScale;
		float windowH = targetHeight * pixelScale;
		cropWindow.set(windowScreenLeft, windowScreenTop,
				windowScreenLeft + windowW, windowScreenTop + windowH);

		drawMatrix.reset();
		drawMatrix.postScale(pixelScale, pixelScale);
		drawMatrix.postTranslate(
				cropWindow.left - cropOriginX * pixelScale,
				cropWindow.top - cropOriginY * pixelScale);

		canvas.save();
		canvas.clipRect(0, 0, getWidth(), getHeight());
		canvas.drawBitmap(sourceBitmap, drawMatrix, bitmapPaint);
		canvas.restore();

		canvas.drawRect(0, 0, getWidth(), cropWindow.top, overlayPaint);
		canvas.drawRect(0, cropWindow.bottom, getWidth(), getHeight(), overlayPaint);
		canvas.drawRect(0, cropWindow.top, cropWindow.left, cropWindow.bottom, overlayPaint);
		canvas.drawRect(cropWindow.right, cropWindow.top, getWidth(), cropWindow.bottom, overlayPaint);

		canvas.drawRect(cropWindow, borderPaint);

		float thirdW = cropWindow.width() / 3f;
		float thirdH = cropWindow.height() / 3f;
		for (int i = 1; i <= 2; i++) {
			canvas.drawLine(cropWindow.left + thirdW * i, cropWindow.top,
					cropWindow.left + thirdW * i, cropWindow.bottom, gridPaint);
			canvas.drawLine(cropWindow.left, cropWindow.top + thirdH * i,
					cropWindow.right, cropWindow.top + thirdH * i, gridPaint);
		}
	}

	@Override
	public boolean onTouchEvent(MotionEvent event) {
		scaleGestureDetector.onTouchEvent(event);
		gestureDetector.onTouchEvent(event);
		return true;
	}

	private class ScaleListener extends ScaleGestureDetector.SimpleOnScaleGestureListener {
		@Override
		public boolean onScale(ScaleGestureDetector detector) {
			if (sourceBitmap == null) return true;

			float factor = detector.getScaleFactor();
			float newScale = pixelScale * factor;
			newScale = Math.max(minPixelScale, Math.min(maxPixelScale, newScale));
			pixelScale = newScale;

			recenterWindow();
			clampCropOrigin();
			invalidate();
			return true;
		}
	}

	private class PanListener extends GestureDetector.SimpleOnGestureListener {
		@Override
		public boolean onScroll(MotionEvent e1, MotionEvent e2, float distanceX, float distanceY) {
			if (sourceBitmap == null) return true;

			cropOriginX += distanceX / pixelScale;
			cropOriginY += distanceY / pixelScale;
			clampCropOrigin();
			invalidate();
			return true;
		}
	}

	private void recenterWindow() {
		if (getWidth() == 0 || getHeight() == 0) return;
		float windowW = targetWidth * pixelScale;
		float windowH = targetHeight * pixelScale;
		windowScreenLeft = (getWidth() - windowW) / 2f;
		windowScreenTop = (getHeight() - windowH) / 2f;
	}

	private void clampCropOrigin() {
		if (sourceBitmap == null) return;
		float maxX = Math.max(0, sourceBitmap.getWidth() - targetWidth);
		float maxY = Math.max(0, sourceBitmap.getHeight() - targetHeight);
		cropOriginX = Math.max(0, Math.min(cropOriginX, maxX));
		cropOriginY = Math.max(0, Math.min(cropOriginY, maxY));
	}

	public Bitmap cropToTargetSize() {
		if (sourceBitmap == null) return null;

		int left = Math.round(cropOriginX);
		int top = Math.round(cropOriginY);

		left = Math.max(0, Math.min(left, sourceBitmap.getWidth() - targetWidth));
		top = Math.max(0, Math.min(top, sourceBitmap.getHeight() - targetHeight));

		return Bitmap.createBitmap(sourceBitmap, left, top, targetWidth, targetHeight);
	}
}

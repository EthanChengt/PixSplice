package Pix.Splice;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;
import android.view.animation.DecelerateInterpolator;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

public class LongImageStripView extends View {

	private final List<LongImageItem> items = new ArrayList<>();
	private StitchDirection direction = StitchDirection.VERTICAL;

	private int unifiedDisplayExtent = 0;

	private final List<RectF> displayRects = new ArrayList<>();

	private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private boolean sharpPixelMode = true;

	private boolean individualCropScope = true;

	private EdgeSelection selectedEdge = null;

	private OverallSide selectedOverallSide = null;

	private enum OverallSide { TOP, BOTTOM, LEFT, RIGHT }

	private static final class EdgeSelection {
		enum Kind { AXIS, PERP_NEAR, PERP_FAR }

		final Kind kind;
		final int index;

		EdgeSelection(Kind kind, int index) {
			this.kind = kind;
			this.index = index;
		}
	}

	private boolean isDraggingCrop = false;

	private boolean touchingImageArea = false;

	private float cropDragStartX, cropDragStartY;

	private boolean selectionJustMadeThisGesture = false;

	private LongImageItem dragTargetItem;
	private DragTargetSide dragTargetSide;
	private float dragStartTouchCoord;
	private int dragStartCropSnapshot;

	private enum DragTargetSide {
		ABOVE_BOTTOM, BELOW_TOP, LEFT_RIGHT, RIGHT_LEFT,
		PERP_NEAR_SHRINK, PERP_FAR_SHRINK,
		BULK_NEAR, BULK_FAR
	}

	private enum DragLayoutMode { NONE, AXIS, PERP, BULK }

	private DragLayoutMode dragLayoutMode = DragLayoutMode.NONE;
	private int frozenAxisExtent = -1;
	private float leadingShift = 0f;
	private float layoutTotal = 0f;
	private float dragSourcePerScreen = 1f;
	private float perpXScale = 1f;
	private float perpStartAxisPos = 0f;
	private int dragTargetIndex = -1;

	private int anchorEdge = -1;
	private float anchorPos = 0f;

	private int[] bulkBase;
	private int[] bulkEffStart;
	private float bulkFraction = 0f;
	private float bulkFractionAtDragStart = 0f;
	private float bulkPivot = 0f;
	private float bulkTotal0 = 1f;
	private ValueAnimator releaseAnimator;

	private boolean cropPending = false;
	private int activePointerId = MotionEvent.INVALID_POINTER_ID;
	private boolean tapStartedOnSelectedIcon = false;
	private boolean editingEnabled = true;
	private final Rect visibleRect = new Rect();

	private final Rect srcRectScratch = new Rect();
	private final RectF animRectScratch = new RectF();

	private int pendingDeleteIndex = -1;
	private float deleteDownX, deleteDownY;

	private final ViewTreeObserver.OnScrollChangedListener scrollListener = () -> {
		if (!this.items.isEmpty()) {
			invalidate();
		}
	};

	private static final int MIN_EFFECTIVE_PIXELS = 20;

	private final int touchSlop;

	private boolean reorderMode = false;

	private int reorderDraggingIndex = -1;
	private float reorderGrabOffset = 0f;
	private float reorderCurrentTouch = 0f;

	private final List<ValueAnimator> activeReorderAnimators = new ArrayList<>();
	private final Map<LongImageItem, Float> reorderAnimOffsets = new IdentityHashMap<>();

	private float reorderAnimOffset(LongImageItem item) {
		Float value = reorderAnimOffsets.get(item);
		return value == null ? 0f : value;
	}

	private OnReorderChangeListener reorderChangeListener;
	private OnDeleteRequestListener deleteRequestListener;
	private OnCropChangeListener cropChangeListener;

	public interface OnReorderChangeListener {
		void onReorderChanged();
	}

	public interface OnDeleteRequestListener {
		void onDeleteRequested(int index);
	}

	public interface OnCropChangeListener {
		void onCropChanged();
	}

	public void setOnReorderChangeListener(OnReorderChangeListener listener) {
		this.reorderChangeListener = listener;
	}

	public void setOnDeleteRequestListener(OnDeleteRequestListener listener) {
		this.deleteRequestListener = listener;
	}

	public void setOnCropChangeListener(OnCropChangeListener listener) {
		this.cropChangeListener = listener;
	}

	private final StripPainter painter;

	private final float iconRadiusPx;
	private final float iconTouchExtraPx;

	private boolean autoScrolling = false;
	private long lastAutoScrollTime = 0L;
	private final Runnable autoScrollRunnable = this::autoScrollStep;

	public LongImageStripView(Context context) {
		super(context);
		touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
		iconRadiusPx = dp(context, 14);
		iconTouchExtraPx = dp(context, 10);
		painter = new StripPainter(context, iconRadiusPx);
		init();
	}

	public LongImageStripView(Context context, AttributeSet attrs) {
		super(context, attrs);
		touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
		iconRadiusPx = dp(context, 14);
		iconTouchExtraPx = dp(context, 10);
		painter = new StripPainter(context, iconRadiusPx);
		init();
	}

	public static int capsuleWidthPx(Context context) {
		return Math.round(dp(context, 14) * 2f);
	}

	private static float dp(Context context, float value) {
		return value * context.getResources().getDisplayMetrics().density;
	}

	private void init() {
		applySharpPixelMode();

		setClickable(true);
		setFocusable(true);
	}

	public void setSharpPixelMode(boolean sharp) {
		this.sharpPixelMode = sharp;
		applySharpPixelMode();
		invalidate();
	}

	private void applySharpPixelMode() {
		bitmapPaint.setFilterBitmap(!sharpPixelMode);
	}

	private void abortCropSession() {
		boolean hadTempLayout = dragLayoutMode != DragLayoutMode.NONE || frozenAxisExtent != -1;
		cancelSettleAnimations();
		dragLayoutMode = DragLayoutMode.NONE;
		frozenAxisExtent = -1;
		leadingShift = 0f;
		dragTargetItem = null;
		dragTargetIndex = -1;
		cropPending = false;
		isDraggingCrop = false;
		touchingImageArea = false;
		selectedEdge = null;
		selectedOverallSide = null;
		tapStartedOnSelectedIcon = false;
		selectionJustMadeThisGesture = false;
		activePointerId = MotionEvent.INVALID_POINTER_ID;
		disallowParentIntercept(false);
		if (hadTempLayout) {
			requestLayout();
		}
		invalidate();
	}

	private void cancelSettleAnimations() {
		if (releaseAnimator != null) {
			boolean running = releaseAnimator.isRunning();
			releaseAnimator.cancel();
			releaseAnimator = null;
			if (running) {
				recomputeDisplayRects();
			}
		}
	}

	public void setEditingEnabled(boolean enabled) {
		if (this.editingEnabled == enabled) {
			return;
		}
		this.editingEnabled = enabled;
		if (!enabled) {
			abortCropSession();
			cancelPendingReorderGesture();
		}
	}

	private void cancelPendingReorderGesture() {
		pendingDeleteIndex = -1;
		stopAutoScroll();
		if (reorderDraggingIndex >= 0) {
			reorderDraggingIndex = -1;
			requestLayout();
			invalidate();
		}
	}

	public void setDirection(StitchDirection direction) {
		abortCropSession();
		this.direction = direction;
		selectedEdge = null;
		selectedOverallSide = null;
		isDraggingCrop = false;
		requestLayout();
		invalidate();
	}

	public StitchDirection getDirection() {
		return direction;
	}

	public void setIndividualCropScope(boolean individual) {
		abortCropSession();
		this.individualCropScope = individual;
		selectedEdge = null;
		selectedOverallSide = null;
		isDraggingCrop = false;
		invalidate();
	}

	public boolean isIndividualCropScope() {
		return individualCropScope;
	}

	public void setReorderMode(boolean reorderMode) {
		abortCropSession();
		this.reorderMode = reorderMode;
		stopAutoScroll();
		selectedEdge = null;
		selectedOverallSide = null;
		isDraggingCrop = false;
		reorderDraggingIndex = -1;
		pendingDeleteIndex = -1;
		cancelAllReorderAnimators();
		invalidate();
	}

	public boolean isReorderMode() {
		return reorderMode;
	}

	public void setItems(List<LongImageItem> newItems) {
		abortCropSession();
		cancelAllReorderAnimators();
		items.clear();
		if (newItems != null) {
			items.addAll(newItems);
		}
		selectedEdge = null;
		selectedOverallSide = null;
		isDraggingCrop = false;
		reorderDraggingIndex = -1;
		requestLayout();
		invalidate();
	}

	public List<LongImageItem> getItems() {
		return items;
	}

	@Override
	protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
		int parentW = MeasureSpec.getSize(widthMeasureSpec);
		int parentH = MeasureSpec.getSize(heightMeasureSpec);

		if (items.isEmpty()) {
			setMeasuredDimension(resolveEmptySize(widthMeasureSpec, parentW),
					resolveEmptySize(heightMeasureSpec, parentH));
			return;
		}

		boolean vertical = direction == StitchDirection.VERTICAL;
		unifiedDisplayExtent = Math.max(1, vertical ? parentW : parentH);
		buildDisplayRects();

		int axisExtent;
		if (dragLayoutMode == DragLayoutMode.NONE) {
			axisExtent = Math.round(layoutTotal);
		} else {
			axisExtent = Math.max(frozenAxisExtent, (int) Math.ceil(leadingShift + layoutTotal - 0.01f));
		}
		axisExtent = Math.max(1, axisExtent);
		if (vertical) {
			setMeasuredDimension(unifiedDisplayExtent, axisExtent);
		} else {
			setMeasuredDimension(axisExtent, unifiedDisplayExtent);
		}
	}

	private int resolveEmptySize(int measureSpec, int parentSize) {
		int mode = MeasureSpec.getMode(measureSpec);
		if (mode == MeasureSpec.UNSPECIFIED) {
			return 0;
		}
		return parentSize;
	}

	private int displayHeightForVertical(LongImageItem item, int unifiedWidth) {
		int effW = item.effectiveWidth();
		int effH = item.effectiveHeight();
		if (effW <= 0 || effH <= 0) {
			return 0;
		}
		return Math.round(unifiedWidth * (effH / (float) effW));
	}

	private int displayWidthForHorizontal(LongImageItem item, int unifiedHeight) {
		int effW = item.effectiveWidth();
		int effH = item.effectiveHeight();
		if (effW <= 0 || effH <= 0) {
			return 0;
		}
		return Math.round(unifiedHeight * (effW / (float) effH));
	}

	@Override
	protected void onAttachedToWindow() {
		super.onAttachedToWindow();
		ViewTreeObserver vto = getViewTreeObserver();
		if (vto.isAlive()) {
			vto.addOnScrollChangedListener(scrollListener);
		}
	}

	@Override
	protected void onDetachedFromWindow() {
		ViewTreeObserver vto = getViewTreeObserver();
		if (vto.isAlive()) {
			vto.removeOnScrollChangedListener(scrollListener);
		}
		cancelSettleAnimations();
		cancelAllReorderAnimators();
		stopAutoScroll();
		super.onDetachedFromWindow();
	}

	@Override
	protected void onSizeChanged(int w, int h, int oldw, int oldh) {
		super.onSizeChanged(w, h, oldw, oldh);
		int newU = direction == StitchDirection.VERTICAL ? w : h;
		int oldU = direction == StitchDirection.VERTICAL ? oldw : oldh;
		if (oldU > 0 && newU > 0 && newU != oldU) {
			if (cropPending) {
				post(this::abortCropSession);
			}
		}
	}

	@Override
	protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
		super.onLayout(changed, left, top, right, bottom);
		recomputeDisplayRects();
	}

	private void recomputeDisplayRects() {
		displayRects.clear();
		if (items.isEmpty() || unifiedDisplayExtent <= 0) {
			return;
		}
		displayRects.addAll(buildDisplayRects());
	}

	private int normalAxisLength(LongImageItem item) {
		return direction == StitchDirection.VERTICAL
				? displayHeightForVertical(item, unifiedDisplayExtent)
				: displayWidthForHorizontal(item, unifiedDisplayExtent);
	}

	private List<RectF> buildDisplayRects() {
		List<RectF> rects = new ArrayList<>();
		int n = items.size();
		boolean vertical = direction == StitchDirection.VERTICAL;
		float u = unifiedDisplayExtent;

		int xi = -1;
		if (dragLayoutMode == DragLayoutMode.PERP && dragTargetItem != null) {
			xi = items.indexOf(dragTargetItem);
		}
		boolean perpMode = xi >= 0;
		boolean bulk = dragLayoutMode == DragLayoutMode.BULK && bulkEffStart != null && bulkEffStart.length == n;
		boolean farSide = dragTargetSide == DragTargetSide.PERP_FAR_SHRINK || dragTargetSide == DragTargetSide.BULK_FAR;

		float k = 1f;
		float pX = u;
		if (perpMode) {
			int effPerp = vertical ? dragTargetItem.effectiveWidth() : dragTargetItem.effectiveHeight();
			pX = effPerp * perpXScale;
			k = u > 0 ? pX / u : 1f;
		}

		float[] lengths = new float[n];
		float[] widths = new float[n];
		float total = 0f;
		for (int i = 0; i < n; i++) {
			LongImageItem item = items.get(i);
			int effAxis = vertical ? item.effectiveHeight() : item.effectiveWidth();
			int effPerp = vertical ? item.effectiveWidth() : item.effectiveHeight();
			float len;
			float w;
			if (bulk) {
				float mag = u / Math.max(1, bulkEffStart[i]);
				len = Math.round(effAxis * mag);
				w = effPerp * mag;
			} else if (perpMode && i == xi) {
				len = Math.round(effAxis * perpXScale);
				w = pX;
			} else if (perpMode) {
				len = normalAxisLength(item) * k;
				w = u * k;
			} else {
				len = normalAxisLength(item);
				w = u;
			}
			lengths[i] = len;
			widths[i] = w;
			total += len;
		}

		float shift = 0f;
		if (dragLayoutMode == DragLayoutMode.AXIS && anchorEdge >= 0) {
			float before = 0f;
			for (int i = 0; i < Math.min(anchorEdge, n); i++) {
				before += lengths[i];
			}
			shift = anchorPos - before;
		} else if (perpMode) {
			float before = 0f;
			for (int i = 0; i < xi; i++) {
				before += lengths[i];
			}
			shift = perpStartAxisPos - before;
		} else if (bulk) {
			float kEff = bulkTotal0 > 0f ? total / bulkTotal0 : 1f;
			shift = bulkPivot * (1f - kEff);
		}
		leadingShift = shift;
		layoutTotal = total;

		float cursor = shift;
		for (int i = 0; i < n; i++) {
			float perpSize = widths[i];
			float perpStart = ((perpMode || bulk) && farSide) ? u - perpSize : 0f;
			if (vertical) {
				rects.add(new RectF(perpStart, cursor, perpStart + perpSize, cursor + lengths[i]));
			} else {
				rects.add(new RectF(cursor, perpStart, cursor + lengths[i], perpStart + perpSize));
			}
			cursor += lengths[i];
		}
		return rects;
	}

	public RectF getDisplayRect(int index) {
		if (index < 0 || index >= displayRects.size()) {
			return null;
		}
		return displayRects.get(index);
	}

	private int axisEdgeCount() {
		return items.isEmpty() ? 0 : items.size() + 1;
	}

	private float axisEdgeScreenPosition(int axisIndex) {
		int n = items.size();
		if (direction == StitchDirection.VERTICAL) {
			if (axisIndex <= 0) {
				return displayRects.isEmpty() ? 0f : displayRects.get(0).top;
			}
			if (axisIndex >= n) {
				return displayRects.isEmpty() ? 0f : displayRects.get(n - 1).bottom;
			}
			return displayRects.get(axisIndex).top;
		} else {
			if (axisIndex <= 0) {
				return displayRects.isEmpty() ? 0f : displayRects.get(0).left;
			}
			if (axisIndex >= n) {
				return displayRects.isEmpty() ? 0f : displayRects.get(n - 1).right;
			}
			return displayRects.get(axisIndex).left;
		}
	}

	private float perpEdgeScreenPosition(boolean near) {
		return near ? 0f : unifiedDisplayExtent;
	}

	private void refreshVisibleRect() {
		if (!getLocalVisibleRect(visibleRect) || visibleRect.isEmpty()) {
			visibleRect.set(0, 0, getMeasuredWidth(), getMeasuredHeight());
		}
	}

	private float visibleMid(boolean alongX, float lo, float hi) {
		refreshVisibleRect();
		float vLo = alongX ? visibleRect.left : visibleRect.top;
		float vHi = alongX ? visibleRect.right : visibleRect.bottom;
		float a = Math.max(lo, vLo);
		float b = Math.min(hi, vHi);
		if (b <= a) {
			a = lo;
			b = hi;
		}
		return (a + b) / 2f;
	}

	private float capsuleThickness() {
		return painter.capsuleThickness();
	}

	private float capsuleLength() {
		return painter.capsuleLength();
	}

	private float borderRectDepth() {
		return painter.borderRectDepth();
	}

	private StripIconSpec fullCapsuleSpec(float cx, float cy, boolean lineHorizontal) {
		StripIconSpec spec = new StripIconSpec();
		spec.cx = cx;
		spec.cy = cy;
		float w = lineHorizontal ? capsuleLength() : capsuleThickness();
		float h = lineHorizontal ? capsuleThickness() : capsuleLength();
		spec.bounds.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
		return spec;
	}

	private StripIconSpec halfCapsuleSpec(int side, float ax, float ay) {
		StripIconSpec spec = new StripIconSpec();
		spec.borderSide = side;
		spec.anchorX = ax;
		spec.anchorY = ay;
		float halfLen = capsuleLength() / 2f;
		float d = borderRectDepth();
		switch (side) {
			case StripIconSpec.SIDE_TOP:
				spec.cx = ax;
				spec.cy = ay + d / 2f;
				spec.bounds.set(ax - halfLen, ay, ax + halfLen, ay + d);
				break;
			case StripIconSpec.SIDE_BOTTOM:
				spec.cx = ax;
				spec.cy = ay - d / 2f;
				spec.bounds.set(ax - halfLen, ay - d, ax + halfLen, ay);
				break;
			case StripIconSpec.SIDE_LEFT:
				spec.cx = ax + d / 2f;
				spec.cy = ay;
				spec.bounds.set(ax, ay - halfLen, ax + d, ay + halfLen);
				break;
			default:
				spec.cx = ax - d / 2f;
				spec.cy = ay;
				spec.bounds.set(ax - d, ay - halfLen, ax, ay + halfLen);
				break;
		}
		return spec;
	}

	private StripIconSpec axisIconSpec(int axisIndex) {
		int n = items.size();
		boolean vertical = direction == StitchDirection.VERTICAL;
		float pos = axisEdgeScreenPosition(axisIndex);
		float mid = unifiedDisplayExtent / 2f;
		if (axisIndex <= 0) {
			return vertical ? halfCapsuleSpec(StripIconSpec.SIDE_TOP, mid, pos) : halfCapsuleSpec(StripIconSpec.SIDE_LEFT, pos, mid);
		}
		if (axisIndex >= n) {
			return vertical ? halfCapsuleSpec(StripIconSpec.SIDE_BOTTOM, mid, pos) : halfCapsuleSpec(StripIconSpec.SIDE_RIGHT, pos, mid);
		}
		return vertical ? fullCapsuleSpec(mid, pos, true) : fullCapsuleSpec(pos, mid, false);
	}

	private StripIconSpec perpIconSpec(int itemIndex, boolean near) {
		RectF rect = getDisplayRect(itemIndex);
		if (rect == null) {
			return null;
		}
		if (direction == StitchDirection.VERTICAL) {
			float y = visibleMid(false, rect.top, rect.bottom);
			return near ? halfCapsuleSpec(StripIconSpec.SIDE_LEFT, 0f, y)
					: halfCapsuleSpec(StripIconSpec.SIDE_RIGHT, unifiedDisplayExtent, y);
		}
		float x = visibleMid(true, rect.left, rect.right);
		return near ? halfCapsuleSpec(StripIconSpec.SIDE_TOP, x, 0f)
				: halfCapsuleSpec(StripIconSpec.SIDE_BOTTOM, x, unifiedDisplayExtent);
	}

	private StripIconSpec overallIconSpec(OverallSide side) {
		float w = getMeasuredWidth();
		float h = getMeasuredHeight();
		switch (side) {
			case TOP:
				return halfCapsuleSpec(StripIconSpec.SIDE_TOP, visibleMid(true, 0f, w), 0f);
			case BOTTOM:
				return halfCapsuleSpec(StripIconSpec.SIDE_BOTTOM, visibleMid(true, 0f, w), h);
			case LEFT:
				return halfCapsuleSpec(StripIconSpec.SIDE_LEFT, 0f, visibleMid(false, 0f, h));
			default:
				return halfCapsuleSpec(StripIconSpec.SIDE_RIGHT, w, visibleMid(false, 0f, h));
		}
	}

	private boolean isTouchOnIcon(float touchX, float touchY, StripIconSpec spec) {
		if (spec == null) {
			return false;
		}
		RectF r = new RectF(spec.bounds);
		r.inset(-iconTouchExtraPx, -iconTouchExtraPx);
		return r.contains(touchX, touchY);
	}

	private EdgeSelection findTouchedIndividualEdge(float touchX, float touchY) {
		int n = axisEdgeCount();
		for (int e = 0; e < n; e++) {
			if (isTouchOnIcon(touchX, touchY, axisIconSpec(e))) {
				return new EdgeSelection(EdgeSelection.Kind.AXIS, e);
			}
		}
		for (int i = 0; i < items.size(); i++) {
			if (isTouchOnIcon(touchX, touchY, perpIconSpec(i, true))) {
				return new EdgeSelection(EdgeSelection.Kind.PERP_NEAR, i);
			}
			if (isTouchOnIcon(touchX, touchY, perpIconSpec(i, false))) {
				return new EdgeSelection(EdgeSelection.Kind.PERP_FAR, i);
			}
		}
		return null;
	}

	private OverallSide findTouchedOverallSideIcon(float touchX, float touchY) {
		for (OverallSide side : OverallSide.values()) {
			if (isTouchOnIcon(touchX, touchY, overallIconSpec(side))) {
				return side;
			}
		}
		return null;
	}

	@Override
	public boolean onTouchEvent(MotionEvent event) {
		if (items.isEmpty() || !editingEnabled) {
			return false;
		}
		if (reorderMode) {
			return handleReorderTouch(event);
		}
		return handleCropTouch(event);
	}

	private void disallowParentIntercept(boolean disallow) {
		ViewParent parent = getParent();
		if (parent != null) {
			parent.requestDisallowInterceptTouchEvent(disallow);
		}
	}

	private boolean hasSelection() {
		return individualCropScope ? selectedEdge != null : selectedOverallSide != null;
	}

	private boolean dragAlongX() {
		if (individualCropScope) {
			if (selectedEdge == null) {
				return false;
			}
			boolean perp = selectedEdge.kind != EdgeSelection.Kind.AXIS;
			return (direction == StitchDirection.VERTICAL) == perp;
		}
		return selectedOverallSide == OverallSide.LEFT || selectedOverallSide == OverallSide.RIGHT;
	}

	private boolean handleCropTouch(MotionEvent event) {
		switch (event.getActionMasked()) {
			case MotionEvent.ACTION_DOWN:
				return onCropTouchDown(event);
			case MotionEvent.ACTION_MOVE:
				return onCropTouchMove(event);
			case MotionEvent.ACTION_POINTER_UP:
				return onCropPointerUp(event);
			case MotionEvent.ACTION_UP:
				return onCropTouchUp(event, false);
			case MotionEvent.ACTION_CANCEL:
				return onCropTouchUp(event, true);
			default:
				return hasSelection();
		}
	}

	private boolean onCropTouchDown(MotionEvent event) {
		cancelSettleAnimations();
		activePointerId = event.getPointerId(0);
		float x = event.getX();
		float y = event.getY();
		cropDragStartX = x;
		cropDragStartY = y;
		isDraggingCrop = false;
		selectionJustMadeThisGesture = false;
		tapStartedOnSelectedIcon = false;

		if (!hasSelection()) {
			if (individualCropScope) {
				EdgeSelection touched = findTouchedIndividualEdge(x, y);
				if (touched == null) {
					return false;
				}
				selectedEdge = touched;
			} else {
				OverallSide touched = findTouchedOverallSideIcon(x, y);
				if (touched == null) {
					return false;
				}
				selectedOverallSide = touched;
			}
			selectionJustMadeThisGesture = true;
			tapStartedOnSelectedIcon = true;
			invalidate();
			disallowParentIntercept(true);
			return true;
		}

		tapStartedOnSelectedIcon = isTouchOnIcon(x, y, selectedIconSpecForCurrentScope());
		if (!tapStartedOnSelectedIcon && !isTouchOnImage(x, y)) {
			return false;
		}
		touchingImageArea = !tapStartedOnSelectedIcon;
		if (touchingImageArea) {
			invalidate();
		}
		disallowParentIntercept(true);
		return true;
	}

	private boolean isTouchOnImage(float x, float y) {
		for (int i = 0; i < displayRects.size(); i++) {
			RectF rect = displayRects.get(i);
			if (rect != null && rect.contains(x, y)) {
				return true;
			}
		}
		return false;
	}

	private boolean onCropTouchMove(MotionEvent event) {
		if (!hasSelection()) {
			return false;
		}
		int idx = event.findPointerIndex(activePointerId);
		if (idx < 0) {
			return true;
		}
		float x = event.getX(idx);
		float y = event.getY(idx);

		if (!isDraggingCrop) {
			float moved = dragAlongX() ? Math.abs(x - cropDragStartX) : Math.abs(y - cropDragStartY);
			if (moved < touchSlop) {
				return true;
			}
			if (!beginCropDrag()) {
				return true;
			}
		}

		applyCropDrag(x, y);
		invalidate();
		return true;
	}

	private boolean beginCropDrag() {
		if (!cropPending) {
			lockDragTarget();
			if (individualCropScope && dragTargetItem == null) {
				return false;
			}
			cropPending = true;
		} else {
			if (individualCropScope && selectedEdge != null && selectedEdge.kind == EdgeSelection.Kind.AXIS
					&& dragLayoutMode == DragLayoutMode.AXIS) {
				boolean vertical = direction == StitchDirection.VERTICAL;
				selectAxisTarget(selectedEdge.index, vertical ? cropDragStartY : cropDragStartX);
			}
			rebaseDragStart();
		}
		isDraggingCrop = true;
		disallowParentIntercept(true);
		return true;
	}

	private boolean onCropPointerUp(MotionEvent event) {
		if (!hasSelection()) {
			return false;
		}
		int upIndex = event.getActionIndex();
		if (event.getPointerId(upIndex) == activePointerId && event.getPointerCount() > 1) {
			int newIndex = upIndex == 0 ? 1 : 0;
			activePointerId = event.getPointerId(newIndex);
			cropDragStartX = event.getX(newIndex);
			cropDragStartY = event.getY(newIndex);
			tapStartedOnSelectedIcon = false;
			if (isDraggingCrop) {
				rebaseDragStart();
			}
		}
		return true;
	}

	private boolean onCropTouchUp(MotionEvent event, boolean cancelled) {
		boolean wasDragging = isDraggingCrop;
		boolean tapCandidate = tapStartedOnSelectedIcon && !selectionJustMadeThisGesture;
		isDraggingCrop = false;
		touchingImageArea = false;
		tapStartedOnSelectedIcon = false;
		selectionJustMadeThisGesture = false;
		disallowParentIntercept(false);

		int idx = event.findPointerIndex(activePointerId);
		activePointerId = MotionEvent.INVALID_POINTER_ID;

		if (!hasSelection()) {
			return false;
		}

		if (!wasDragging && tapCandidate && !cancelled) {
			if (idx < 0) {
				idx = 0;
			}
			float x = event.getX(idx);
			float y = event.getY(idx);
			boolean stillTap = Math.hypot(x - cropDragStartX, y - cropDragStartY) < touchSlop;
			if (stillTap && isTouchOnIcon(x, y, selectedIconSpecForCurrentScope())) {
				confirmCrop();
			}
		}
		invalidate();
		return true;
	}

	private void confirmCrop() {
		boolean wasPending = cropPending;
		selectedEdge = null;
		selectedOverallSide = null;
		cropPending = false;
		if (wasPending) {
			finishDrag();
			dragTargetItem = null;
			dragTargetIndex = -1;
			if (cropChangeListener != null) {
				cropChangeListener.onCropChanged();
			}
		}
		invalidate();
	}

	private void finishDrag() {
		if (dragLayoutMode != DragLayoutMode.NONE) {
			finishDragLayout();
		} else {
			requestLayout();
		}
	}

	private static RectF copyOf(RectF r) {
		return new RectF(r);
	}

	private float axisStartOf(RectF r) {
		return direction == StitchDirection.VERTICAL ? r.top : r.left;
	}

	private float axisEndOf(RectF r) {
		return direction == StitchDirection.VERTICAL ? r.bottom : r.right;
	}

	private float perpSizeOf(RectF r) {
		return direction == StitchDirection.VERTICAL ? r.width() : r.height();
	}

	private float anchorCoordIn(List<RectF> rects, DragLayoutMode mode, int edge, int targetIndex, float bulkFrac) {
		int n = rects.size();
		if (n == 0) {
			return 0f;
		}
		switch (mode) {
			case AXIS:
				if (edge <= 0) return axisStartOf(rects.get(0));
				if (edge >= n) return axisEndOf(rects.get(n - 1));
				return axisStartOf(rects.get(edge));
			case PERP:
				return targetIndex >= 0 && targetIndex < n ? axisStartOf(rects.get(targetIndex)) : 0f;
			case BULK:
				return bulkFrac * axisEndOf(rects.get(n - 1));
			default:
				return 0f;
		}
	}

	private boolean layoutDiffersVisibly(List<RectF> rects) {
		if (rects.isEmpty()) {
			return false;
		}
		refreshVisibleRect();
		boolean vertical = direction == StitchDirection.VERTICAL;
		float visStart = vertical ? visibleRect.top : visibleRect.left;
		float visEnd = vertical ? visibleRect.bottom : visibleRect.right;
		float contentStart = axisStartOf(rects.get(0));
		float contentEnd = axisEndOf(rects.get(rects.size() - 1));
		if (visStart < contentStart - 0.5f || visEnd > contentEnd + 0.5f) {
			return true;
		}
		float u = unifiedDisplayExtent;
		for (RectF r : rects) {
			float axisStart = axisStartOf(r);
			float axisEnd = axisEndOf(r);
			if (axisEnd < visStart || axisStart > visEnd) {
				continue;
			}
			if (Math.abs(perpSizeOf(r) - u) > 0.5f) {
				return true;
			}
		}
		return false;
	}

	private void finishDragLayout() {
		final boolean vertical = direction == StitchDirection.VERTICAL;
		final DragLayoutMode mode = dragLayoutMode;
		final int edge = anchorEdge;
		final int targetIndex = dragTargetIndex;
		final float pivot = bulkPivot;
		final float bulkFrac = bulkTotal0 > 0f ? bulkPivot / bulkTotal0 : 0f;
		final List<RectF> from = new ArrayList<>();
		for (RectF r : displayRects) {
			from.add(copyOf(r));
		}
		final boolean animate = layoutDiffersVisibly(from);
		final View scrollerAtStart = scrollerView();
		final int preScroll = scrollerAtStart == null ? 0 : scrollAlongAxis(scrollerAtStart);
		final float snapAnchor = mode == DragLayoutMode.BULK
				? pivot : anchorCoordIn(from, mode, edge, targetIndex, bulkFrac);

		dragLayoutMode = DragLayoutMode.NONE;
		frozenAxisExtent = -1;
		leadingShift = 0f;
		bulkBase = null;
		bulkEffStart = null;
		anchorEdge = -1;
		requestLayout();

		getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
			@Override
			public boolean onPreDraw() {
				ViewTreeObserver vto = getViewTreeObserver();
				if (vto.isAlive()) {
					vto.removeOnPreDrawListener(this);
				}
				if (from.size() != displayRects.size() || from.isEmpty()) {
					return true;
				}
				final List<RectF> to = new ArrayList<>();
				for (RectF r : displayRects) {
					to.add(copyOf(r));
				}
				float finalAnchor = anchorCoordIn(to, mode, edge, targetIndex, bulkFrac);
				int delta = Math.round(finalAnchor - snapAnchor);

				int after = preScroll;
				View scroller = scrollerView();
				if (vertical && scroller instanceof ScrollView) {
					scroller.scrollTo(scroller.getScrollX(), preScroll + delta);
					after = scroller.getScrollY();
				} else if (!vertical && scroller instanceof HorizontalScrollView) {
					scroller.scrollTo(preScroll + delta, scroller.getScrollY());
					after = scroller.getScrollX();
				}
				if (!animate) {
					return true;
				}
				float scrollChange = after - preScroll;
				for (RectF r : from) {
					if (vertical) {
						r.offset(0f, scrollChange);
					} else {
						r.offset(scrollChange, 0f);
					}
				}
				startReleaseAnimation(from, to);
				return true;
			}
		});
	}

	private View scrollerView() {
		ViewParent container = getParent();
		ViewParent scroller = container == null ? null : container.getParent();
		if (direction == StitchDirection.VERTICAL && scroller instanceof ScrollView) {
			return (View) scroller;
		}
		if (direction == StitchDirection.HORIZONTAL && scroller instanceof HorizontalScrollView) {
			return (View) scroller;
		}
		return null;
	}

	private int scrollAlongAxis(View scroller) {
		return direction == StitchDirection.VERTICAL ? scroller.getScrollY() : scroller.getScrollX();
	}

	private void startReleaseAnimation(final List<RectF> from, final List<RectF> to) {
		if (releaseAnimator != null) {
			releaseAnimator.cancel();
		}
		applyInterpolatedRects(from, to, 0f);
		ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
		animator.setDuration(200L);
		animator.setInterpolator(new DecelerateInterpolator());
		animator.addUpdateListener(anim -> {
			applyInterpolatedRects(from, to, (float) anim.getAnimatedValue());
			invalidate();
		});
		releaseAnimator = animator;
		animator.start();
		invalidate();
	}

	private void applyInterpolatedRects(List<RectF> from, List<RectF> to, float t) {
		if (displayRects.size() != to.size() || from.size() != to.size()) {
			return;
		}
		for (int i = 0; i < to.size(); i++) {
			RectF a = from.get(i);
			RectF b = to.get(i);
			displayRects.set(i, new RectF(
					a.left + (b.left - a.left) * t,
					a.top + (b.top - a.top) * t,
					a.right + (b.right - a.right) * t,
					a.bottom + (b.bottom - a.bottom) * t));
		}
	}

	private StripIconSpec selectedIconSpecForCurrentScope() {
		if (individualCropScope) {
			if (selectedEdge == null) {
				return null;
			}
			switch (selectedEdge.kind) {
				case AXIS: return axisIconSpec(selectedEdge.index);
				case PERP_NEAR: return perpIconSpec(selectedEdge.index, true);
				default: return perpIconSpec(selectedEdge.index, false);
			}
		}
		return selectedOverallSide == null ? null : overallIconSpec(selectedOverallSide);
	}

	private void rebaseDragStart() {
		dragStartTouchCoord = dragAlongX() ? cropDragStartX : cropDragStartY;
		dragStartCropSnapshot = currentTargetCrop();
		bulkFractionAtDragStart = bulkFraction;
	}

	private int currentTargetCrop() {
		if (dragTargetItem == null || dragTargetSide == null) {
			return 0;
		}
		boolean vertical = direction == StitchDirection.VERTICAL;
		LongImageItem it = dragTargetItem;
		switch (dragTargetSide) {
			case BELOW_TOP: return it.cropTop;
			case ABOVE_BOTTOM: return it.cropBottom;
			case RIGHT_LEFT: return it.cropLeft;
			case LEFT_RIGHT: return it.cropRight;
			case PERP_NEAR_SHRINK: return vertical ? it.cropLeft : it.cropTop;
			case PERP_FAR_SHRINK: return vertical ? it.cropRight : it.cropBottom;
			default: return 0;
		}
	}

	private void selectAxisTarget(int edge, float startAxis) {
		boolean vertical = direction == StitchDirection.VERTICAL;
		int n = items.size();
		boolean after;
		if (edge <= 0) {
			after = true;
		} else if (edge >= n) {
			after = false;
		} else {
			after = startAxis >= axisEdgeScreenPosition(edge);
		}
		int idx = after ? edge : edge - 1;
		dragTargetItem = items.get(idx);
		dragTargetIndex = idx;
		if (after) {
			dragTargetSide = vertical ? DragTargetSide.BELOW_TOP : DragTargetSide.RIGHT_LEFT;
		} else {
			dragTargetSide = vertical ? DragTargetSide.ABOVE_BOTTOM : DragTargetSide.LEFT_RIGHT;
		}
		int eff = vertical ? dragTargetItem.effectiveWidth() : dragTargetItem.effectiveHeight();
		dragSourcePerScreen = (eff > 0 && unifiedDisplayExtent > 0) ? eff / (float) unifiedDisplayExtent : 1f;
	}

	private void lockDragTarget() {
		final boolean vertical = direction == StitchDirection.VERTICAL;
		final int n = items.size();
		dragTargetItem = null;
		dragTargetIndex = -1;
		dragTargetSide = null;

		cancelSettleAnimations();
		dragLayoutMode = DragLayoutMode.NONE;
		frozenAxisExtent = -1;
		leadingShift = 0f;
		anchorEdge = -1;
		bulkBase = null;
		bulkEffStart = null;
		bulkFraction = 0f;
		bulkFractionAtDragStart = 0f;

		int axisEdge = -1;
		int singlePerpIndex = -1;
		DragTargetSide bulkSide = null;
		float startAxis = vertical ? cropDragStartY : cropDragStartX;

		if (individualCropScope) {
			switch (selectedEdge.kind) {
				case AXIS:
					axisEdge = selectedEdge.index;
					break;
				case PERP_NEAR:
					singlePerpIndex = selectedEdge.index;
					dragTargetSide = DragTargetSide.PERP_NEAR_SHRINK;
					break;
				default:
					singlePerpIndex = selectedEdge.index;
					dragTargetSide = DragTargetSide.PERP_FAR_SHRINK;
					break;
			}
		} else {
			switch (selectedOverallSide) {
				case TOP:
					if (vertical) axisEdge = 0; else bulkSide = DragTargetSide.BULK_NEAR;
					break;
				case BOTTOM:
					if (vertical) axisEdge = n; else bulkSide = DragTargetSide.BULK_FAR;
					break;
				case LEFT:
					if (vertical) bulkSide = DragTargetSide.BULK_NEAR; else axisEdge = 0;
					break;
				default:
					if (vertical) bulkSide = DragTargetSide.BULK_FAR; else axisEdge = n;
					break;
			}
		}

		if (axisEdge >= 0) {
			selectAxisTarget(axisEdge, startAxis);
		} else if (singlePerpIndex >= 0) {
			dragTargetItem = items.get(singlePerpIndex);
			dragTargetIndex = singlePerpIndex;
		} else {
			dragTargetSide = bulkSide;
		}

		dragStartTouchCoord = dragAlongX() ? cropDragStartX : cropDragStartY;
		dragStartCropSnapshot = currentTargetCrop();

		if (unifiedDisplayExtent <= 0) {
			return;
		}

		frozenAxisExtent = vertical ? getMeasuredHeight() : getMeasuredWidth();
		if (axisEdge >= 0) {
			dragLayoutMode = DragLayoutMode.AXIS;
			anchorEdge = axisEdge;
			anchorPos = axisEdgeScreenPosition(axisEdge);
		} else if (singlePerpIndex >= 0) {
			int eff = vertical ? dragTargetItem.effectiveWidth() : dragTargetItem.effectiveHeight();
			dragSourcePerScreen = eff > 0 ? eff / (float) unifiedDisplayExtent : 1f;
			perpXScale = eff > 0 ? unifiedDisplayExtent / (float) eff : 1f;
			float before = 0f;
			for (int i = 0; i < singlePerpIndex; i++) {
				before += normalAxisLength(items.get(i));
			}
			perpStartAxisPos = before;
			dragLayoutMode = DragLayoutMode.PERP;
		} else {
			bulkBase = new int[n];
			bulkEffStart = new int[n];
			float total0 = 0f;
			for (int i = 0; i < n; i++) {
				LongImageItem it = items.get(i);
				bulkBase[i] = bulkSideCrop(it);
				bulkEffStart[i] = vertical ? it.effectiveWidth() : it.effectiveHeight();
				total0 += normalAxisLength(it);
			}
			bulkTotal0 = Math.max(1f, total0);
			bulkFraction = 0f;
			bulkFractionAtDragStart = 0f;
			bulkPivot = visibleMid(!vertical, 0f, bulkTotal0);
			dragLayoutMode = DragLayoutMode.BULK;
		}
	}

	private int bulkSideCrop(LongImageItem it) {
		boolean vertical = direction == StitchDirection.VERTICAL;
		boolean far = dragTargetSide == DragTargetSide.BULK_FAR;
		if (vertical) {
			return far ? it.cropRight : it.cropLeft;
		}
		return far ? it.cropBottom : it.cropTop;
	}

	private void setBulkSideCrop(LongImageItem it, int value) {
		boolean vertical = direction == StitchDirection.VERTICAL;
		boolean far = dragTargetSide == DragTargetSide.BULK_FAR;
		if (vertical) {
			if (far) it.cropRight = value; else it.cropLeft = value;
		} else {
			if (far) it.cropBottom = value; else it.cropTop = value;
		}
	}

	private void applyCropDrag(float touchX, float touchY) {
		if (dragTargetSide == DragTargetSide.BULK_NEAR || dragTargetSide == DragTargetSide.BULK_FAR) {
			applyBulkCropDrag(touchX, touchY);
		} else {
			applySingleCropDrag(touchX, touchY);
		}
	}

	private void applySingleCropDrag(float touchX, float touchY) {
		if (dragTargetItem == null || dragTargetSide == null) {
			return;
		}

		float currentCoord = dragAlongX() ? touchX : touchY;
		float displacement = currentCoord - dragStartTouchCoord;

		boolean deltaIncreasesWithPositiveDisplacement;
		switch (dragTargetSide) {
			case ABOVE_BOTTOM:
			case LEFT_RIGHT:
			case PERP_FAR_SHRINK:
				deltaIncreasesWithPositiveDisplacement = true;
				break;
			default:
				deltaIncreasesWithPositiveDisplacement = false;
				break;
		}

		float signedDisplacement = deltaIncreasesWithPositiveDisplacement ? displacement : -displacement;
		int deltaSource = Math.round(signedDisplacement * dragSourcePerScreen);
		int target = dragStartCropSnapshot + deltaSource;

		switch (dragTargetSide) {
			case BELOW_TOP:
				dragTargetItem.cropTop = clampCropTarget(target, dragTargetItem.bitmap.getHeight(), dragTargetItem.cropBottom);
				break;
			case ABOVE_BOTTOM:
				dragTargetItem.cropBottom = clampCropTarget(target, dragTargetItem.bitmap.getHeight(), dragTargetItem.cropTop);
				break;
			case RIGHT_LEFT:
				dragTargetItem.cropLeft = clampCropTarget(target, dragTargetItem.bitmap.getWidth(), dragTargetItem.cropRight);
				break;
			case LEFT_RIGHT:
				dragTargetItem.cropRight = clampCropTarget(target, dragTargetItem.bitmap.getWidth(), dragTargetItem.cropLeft);
				break;
			case PERP_NEAR_SHRINK:
				if (direction == StitchDirection.VERTICAL) {
					dragTargetItem.cropLeft = clampCropTarget(target, dragTargetItem.bitmap.getWidth(), dragTargetItem.cropRight);
				} else {
					dragTargetItem.cropTop = clampCropTarget(target, dragTargetItem.bitmap.getHeight(), dragTargetItem.cropBottom);
				}
				break;
			case PERP_FAR_SHRINK:
				if (direction == StitchDirection.VERTICAL) {
					dragTargetItem.cropRight = clampCropTarget(target, dragTargetItem.bitmap.getWidth(), dragTargetItem.cropLeft);
				} else {
					dragTargetItem.cropBottom = clampCropTarget(target, dragTargetItem.bitmap.getHeight(), dragTargetItem.cropTop);
				}
				break;
			default:
				break;
		}

		requestLayout();
	}

	private void applyBulkCropDrag(float touchX, float touchY) {
		if (bulkBase == null || bulkEffStart == null || bulkBase.length != items.size()
				|| unifiedDisplayExtent <= 0) {
			return;
		}
		boolean vertical = direction == StitchDirection.VERTICAL;
		boolean far = dragTargetSide == DragTargetSide.BULK_FAR;
		float displacement = (dragAlongX() ? touchX : touchY) - dragStartTouchCoord;
		float signed = far ? displacement : -displacement;
		float fraction = bulkFractionAtDragStart + signed / unifiedDisplayExtent;

		int n = items.size();
		float lo = -Float.MAX_VALUE;
		float hi = Float.MAX_VALUE;
		int[] maxAllowed = new int[n];
		for (int i = 0; i < n; i++) {
			LongImageItem it = items.get(i);
			int total = vertical ? it.bitmap.getWidth() : it.bitmap.getHeight();
			int opposite;
			if (vertical) {
				opposite = far ? it.cropLeft : it.cropRight;
			} else {
				opposite = far ? it.cropTop : it.cropBottom;
			}
			maxAllowed[i] = Math.max(0, total - opposite - MIN_EFFECTIVE_PIXELS);
			float eff = Math.max(1, bulkEffStart[i]);
			hi = Math.min(hi, (maxAllowed[i] - bulkBase[i]) / eff);
			lo = Math.max(lo, -bulkBase[i] / eff);
		}
		if (lo <= hi) {
			fraction = Math.max(lo, Math.min(hi, fraction));
		}
		bulkFraction = fraction;
		for (int i = 0; i < n; i++) {
			int value = bulkBase[i] + Math.round(fraction * bulkEffStart[i]);
			value = Math.max(0, Math.min(maxAllowed[i], value));
			setBulkSideCrop(items.get(i), value);
		}
		requestLayout();
	}

	private int clampCropTarget(int target, int originalExtent, int oppositeCrop) {
		int maxAllowed = Math.max(0, originalExtent - oppositeCrop - MIN_EFFECTIVE_PIXELS);
		if (target < 0) return 0;
		if (target > maxAllowed) return maxAllowed;
		return target;
	}

	private static final float REORDER_HANDLE_SIZE_DP = 28f;
	private static final float DELETE_BUTTON_SIZE_DP = 28f;
	private static final long REORDER_ANIM_DURATION_MS = 220L;

	private boolean handleReorderTouch(MotionEvent event) {
		switch (event.getActionMasked()) {
			case MotionEvent.ACTION_DOWN:
				return onReorderTouchDown(event);
			case MotionEvent.ACTION_MOVE:
				return onReorderTouchMove(event);
			case MotionEvent.ACTION_UP:
			case MotionEvent.ACTION_CANCEL:
				return onReorderTouchUp(event);
			default:
				return false;
		}
	}

	private boolean onReorderTouchDown(MotionEvent event) {
		float x = event.getX();
		float y = event.getY();

		for (int i = 0; i < items.size(); i++) {
			RectF rect = getDisplayRect(i);
			if (rect == null) continue;

			if (isTouchOnDeleteButton(x, y, rect)) {
				pendingDeleteIndex = i;
				deleteDownX = x;
				deleteDownY = y;
				return true;
			}
			if (isTouchOnReorderHandle(x, y, rect)) {
				reorderDraggingIndex = i;
				float touchCoord = direction == StitchDirection.VERTICAL ? y : x;
				float itemStart = direction == StitchDirection.VERTICAL ? rect.top : rect.left;
				reorderGrabOffset = touchCoord - itemStart;
				reorderCurrentTouch = touchCoord;
				reorderAnimOffsets.remove(items.get(i));
				disallowParentIntercept(true);
				invalidate();
				updateAutoScroll();
				return true;
			}
		}
		return false;
	}

	private boolean onReorderTouchMove(MotionEvent event) {
		if (pendingDeleteIndex >= 0) {
			if (Math.hypot(event.getX() - deleteDownX, event.getY() - deleteDownY) > touchSlop) {
				pendingDeleteIndex = -1;
			}
			return true;
		}
		if (reorderDraggingIndex < 0) {
			return false;
		}
		reorderCurrentTouch = direction == StitchDirection.VERTICAL ? event.getY() : event.getX();
		updateReorderTarget();
		invalidate();
		updateAutoScroll();
		return true;
	}

	private void updateReorderTarget() {
		if (reorderDraggingIndex < 0) {
			return;
		}
		int targetIndex = computeReorderTargetIndex();
		if (targetIndex != reorderDraggingIndex && targetIndex >= 0 && targetIndex < items.size()) {
			int fromIndex = reorderDraggingIndex;

			List<LongImageItem> displacedItems = new ArrayList<>();
			List<RectF> displacedOldRects = new ArrayList<>();
			int lo = Math.min(fromIndex, targetIndex);
			int hi = Math.max(fromIndex, targetIndex);
			for (int i = lo; i <= hi; i++) {
				if (i == fromIndex) continue;
				RectF r = getDisplayRect(i);
				if (r != null) {
					displacedItems.add(items.get(i));
					displacedOldRects.add(new RectF(r));
				}
			}

			LongImageItem moved = items.remove(fromIndex);
			items.add(targetIndex, moved);

			recomputeDisplayRects();

			for (int i = 0; i < displacedItems.size(); i++) {
				LongImageItem item = displacedItems.get(i);
				RectF oldRect = displacedOldRects.get(i);
				int newIndex = items.indexOf(item);
				RectF newRect = getDisplayRect(newIndex);
				if (newRect == null) continue;
				float oldStart = direction == StitchDirection.VERTICAL ? oldRect.top : oldRect.left;
				float newStart = direction == StitchDirection.VERTICAL ? newRect.top : newRect.left;
				startReorderCatchUpAnimation(item, oldStart - newStart);
			}

			reorderDraggingIndex = targetIndex;
			requestLayout();
			if (reorderChangeListener != null) {
				reorderChangeListener.onReorderChanged();
			}
		}
	}

	private float computeAutoScrollVelocity() {
		View scroller = scrollerView();
		if (scroller == null || reorderDraggingIndex < 0) {
			return 0f;
		}
		boolean vertical = direction == StitchDirection.VERTICAL;
		float viewport = vertical ? scroller.getHeight() : scroller.getWidth();
		if (viewport <= 0f) {
			return 0f;
		}
		float finger = reorderCurrentTouch - scrollAlongAxis(scroller);
		float zone = Math.min(viewport * 0.25f, dp(getContext(), 120));
		float maxSpeed = dp(getContext(), 1600);
		if (finger < zone) {
			float ratio = Math.min(1f, (zone - finger) / zone);
			return -maxSpeed * ratio;
		}
		if (finger > viewport - zone) {
			float ratio = Math.min(1f, (finger - (viewport - zone)) / zone);
			return maxSpeed * ratio;
		}
		return 0f;
	}

	private void updateAutoScroll() {
		if (reorderDraggingIndex < 0) {
			stopAutoScroll();
			return;
		}
		if (!autoScrolling && computeAutoScrollVelocity() != 0f) {
			autoScrolling = true;
			lastAutoScrollTime = SystemClock.uptimeMillis();
			postOnAnimation(autoScrollRunnable);
		}
	}

	private void stopAutoScroll() {
		autoScrolling = false;
		removeCallbacks(autoScrollRunnable);
	}

	private void autoScrollStep() {
		if (!autoScrolling) {
			return;
		}
		View scroller = scrollerView();
		float velocity = computeAutoScrollVelocity();
		if (!reorderMode || reorderDraggingIndex < 0 || scroller == null || velocity == 0f) {
			autoScrolling = false;
			return;
		}
		long now = SystemClock.uptimeMillis();
		long dt = Math.min(50L, Math.max(1L, now - lastAutoScrollTime));
		lastAutoScrollTime = now;
		int distance = Math.round(velocity * dt / 1000f);
		if (distance == 0) {
			distance = velocity > 0f ? 1 : -1;
		}

		boolean vertical = direction == StitchDirection.VERTICAL;
		int before = scrollAlongAxis(scroller);
		scroller.scrollBy(vertical ? 0 : distance, vertical ? distance : 0);
		int actual = scrollAlongAxis(scroller) - before;
		if (actual == 0) {
			autoScrolling = false;
			return;
		}
		reorderCurrentTouch += actual;
		updateReorderTarget();
		invalidate();
		postOnAnimation(autoScrollRunnable);
	}

	private void startReorderCatchUpAnimation(LongImageItem item, float startOffset) {
		reorderAnimOffsets.put(item, startOffset);
		ValueAnimator animator = ValueAnimator.ofFloat(startOffset, 0f);
		animator.setDuration(REORDER_ANIM_DURATION_MS);
		animator.setInterpolator(new DecelerateInterpolator());
		animator.addUpdateListener(anim -> {
			reorderAnimOffsets.put(item, (Float) anim.getAnimatedValue());
			invalidate();
		});
		activeReorderAnimators.add(animator);
		animator.start();
	}

	private void cancelAllReorderAnimators() {
		for (ValueAnimator a : activeReorderAnimators) {
			a.cancel();
		}
		activeReorderAnimators.clear();
		reorderAnimOffsets.clear();
	}

	private int computeReorderTargetIndex() {
		if (getDisplayRect(reorderDraggingIndex) == null) {
			return reorderDraggingIndex;
		}
		float pointer = reorderCurrentTouch;
		boolean vertical = direction == StitchDirection.VERTICAL;

		int target = reorderDraggingIndex;
		for (int i = reorderDraggingIndex + 1; i < items.size(); i++) {
			RectF other = getDisplayRect(i);
			if (other == null) break;
			float otherCenter = vertical ? other.centerY() : other.centerX();
			if (pointer > otherCenter) {
				target = i;
			} else {
				break;
			}
		}
		if (target != reorderDraggingIndex) {
			return target;
		}
		for (int i = reorderDraggingIndex - 1; i >= 0; i--) {
			RectF other = getDisplayRect(i);
			if (other == null) break;
			float otherCenter = vertical ? other.centerY() : other.centerX();
			if (pointer < otherCenter) {
				target = i;
			} else {
				break;
			}
		}
		return target;
	}

	private float draggingRectStart(RectF rect) {
		return direction == StitchDirection.VERTICAL ? rect.top : rect.left;
	}

	private boolean onReorderTouchUp(MotionEvent event) {
		if (pendingDeleteIndex >= 0) {
			int index = pendingDeleteIndex;
			pendingDeleteIndex = -1;
			RectF rect = getDisplayRect(index);
			boolean cancelled = event.getActionMasked() == MotionEvent.ACTION_CANCEL;
			if (!cancelled && rect != null && deleteRequestListener != null
					&& isTouchOnDeleteButton(event.getX(), event.getY(), rect)) {
				deleteRequestListener.onDeleteRequested(index);
			}
			return true;
		}
		if (reorderDraggingIndex >= 0) {
			stopAutoScroll();
			reorderDraggingIndex = -1;
			disallowParentIntercept(false);
			requestLayout();
			invalidate();
			return true;
		}
		return false;
	}

	private float controlAxisCoord(RectF itemRect) {
		boolean vertical = direction == StitchDirection.VERTICAL;
		float lo = vertical ? itemRect.top : itemRect.left;
		float hi = vertical ? itemRect.bottom : itemRect.right;
		float pad = dp(getContext(), 22);
		if (hi - lo <= pad * 2f) {
			return (lo + hi) / 2f;
		}
		float mid = visibleMid(!vertical, lo, hi);
		return Math.max(lo + pad, Math.min(hi - pad, mid));
	}

	private float[] deleteButtonCenter(float axisCoord) {
		float margin = dp(getContext(), 20);
		if (direction == StitchDirection.VERTICAL) {
			return new float[]{margin, axisCoord};
		}
		return new float[]{axisCoord, getMeasuredHeight() - margin};
	}

	private float[] reorderHandleCenter(float axisCoord) {
		float margin = dp(getContext(), 20);
		if (direction == StitchDirection.VERTICAL) {
			return new float[]{unifiedDisplayExtent - margin, axisCoord};
		}
		return new float[]{axisCoord, margin};
	}

	private boolean isTouchOnDeleteButton(float touchX, float touchY, RectF itemRect) {
		float[] c = deleteButtonCenter(controlAxisCoord(itemRect));
		float r = dp(getContext(), DELETE_BUTTON_SIZE_DP / 2f) + dp(getContext(), 6);
		float dx = touchX - c[0];
		float dy = touchY - c[1];
		return (dx * dx + dy * dy) <= r * r;
	}

	private boolean isTouchOnReorderHandle(float touchX, float touchY, RectF itemRect) {
		float[] c = reorderHandleCenter(controlAxisCoord(itemRect));
		float r = dp(getContext(), REORDER_HANDLE_SIZE_DP / 2f) + dp(getContext(), 6);
		float dx = touchX - c[0];
		float dy = touchY - c[1];
		return (dx * dx + dy * dy) <= r * r;
	}

	@Override
	protected void onDraw(Canvas canvas) {
		super.onDraw(canvas);
		if (items.isEmpty() || displayRects.size() != items.size()) {
			return;
		}

		drawBitmapsNormal(canvas);

		if (reorderMode) {
			drawReorderControls(canvas);
		} else {
			drawCropOverlay(canvas);
		}
	}

	private void drawBitmapsNormal(Canvas canvas) {
		Rect srcRect = srcRectScratch;
		for (int i = 0; i < items.size(); i++) {
			if (reorderMode && i == reorderDraggingIndex) {
				continue;
			}
			LongImageItem item = items.get(i);
			Bitmap bitmap = item.bitmap;
			if (bitmap == null) {
				continue;
			}
			RectF baseRect = displayRects.get(i);
			if (baseRect == null || baseRect.width() <= 0 || baseRect.height() <= 0) {
				continue;
			}

			RectF dst = applyAxisAnimOffset(baseRect, reorderAnimOffset(item));

			srcRect.set(item.cropLeft, item.cropTop,
					bitmap.getWidth() - item.cropRight,
					bitmap.getHeight() - item.cropBottom);
			if (srcRect.width() <= 0 || srcRect.height() <= 0) {
				continue;
			}

			canvas.drawBitmap(bitmap, srcRect, dst, bitmapPaint);
		}
	}

	private RectF applyAxisAnimOffset(RectF baseRect, float offset) {
		if (offset == 0f) {
			return baseRect;
		}
		RectF r = animRectScratch;
		r.set(baseRect);
		if (direction == StitchDirection.VERTICAL) {
			r.offset(0, offset);
		} else {
			r.offset(offset, 0);
		}
		return r;
	}

	private void drawCropOverlay(Canvas canvas) {
		if (individualCropScope) {
			if (selectedEdge != null) {
				drawSingleSelectedIndividualEdge(canvas);
				return;
			}
			int n = axisEdgeCount();
			for (int e = 0; e < n; e++) {
				drawEdgeIconAndLine(canvas, axisIconSpec(e), axisLineStart(e), axisLineEnd(e), false);
			}
			for (int i = 0; i < items.size(); i++) {
				drawPerpEdge(canvas, i, true, false);
				drawPerpEdge(canvas, i, false, false);
			}
		} else {
			if (selectedOverallSide != null) {
				drawOverallEdgeLine(canvas, selectedOverallSide, true);
				return;
			}
			for (OverallSide side : OverallSide.values()) {
				drawOverallEdgeLine(canvas, side, false);
			}
		}
	}

	private void drawSingleSelectedIndividualEdge(Canvas canvas) {
		switch (selectedEdge.kind) {
			case AXIS:
				drawEdgeIconAndLine(canvas, axisIconSpec(selectedEdge.index),
						axisLineStart(selectedEdge.index), axisLineEnd(selectedEdge.index), true);
				break;
			case PERP_NEAR:
				drawPerpEdge(canvas, selectedEdge.index, true, true);
				break;
			case PERP_FAR:
				drawPerpEdge(canvas, selectedEdge.index, false, true);
				break;
		}
	}

	private float[] axisLineStart(int axisIndex) {
		float pos = axisEdgeScreenPosition(axisIndex);
		return direction == StitchDirection.VERTICAL ? new float[]{0, pos} : new float[]{pos, 0};
	}

	private float[] axisLineEnd(int axisIndex) {
		float pos = axisEdgeScreenPosition(axisIndex);
		return direction == StitchDirection.VERTICAL
				? new float[]{unifiedDisplayExtent, pos}
				: new float[]{pos, unifiedDisplayExtent};
	}

	private void drawPerpEdge(Canvas canvas, int itemIndex, boolean near, boolean isSelected) {
		RectF rect = getDisplayRect(itemIndex);
		if (rect == null) return;
		float pos = perpEdgeScreenPosition(near);
		float[] start, end;
		if (direction == StitchDirection.VERTICAL) {
			start = new float[]{pos, rect.top};
			end = new float[]{pos, rect.bottom};
		} else {
			start = new float[]{rect.left, pos};
			end = new float[]{rect.right, pos};
		}
		drawEdgeIconAndLine(canvas, perpIconSpec(itemIndex, near), start, end, isSelected);
	}

	private void drawEdgeIconAndLine(Canvas canvas, StripIconSpec spec, float[] lineStart, float[] lineEnd, boolean isSelected) {
		if (isSelected && (touchingImageArea || isDraggingCrop)) {
			return;
		}
		painter.drawDashedLine(canvas, lineStart[0], lineStart[1], lineEnd[0], lineEnd[1]);
		if (spec == null) {
			return;
		}
		painter.drawCapsuleBody(canvas, spec);
		painter.drawGlyph(canvas, spec.cx, spec.cy, isSelected);
	}

	private void drawOverallEdgeLine(Canvas canvas, OverallSide side, boolean isSelected) {
		int w = getMeasuredWidth();
		int h = getMeasuredHeight();
		float[] start, end;
		switch (side) {
			case TOP:
				start = new float[]{0, 0};
				end = new float[]{w, 0};
				break;
			case BOTTOM:
				start = new float[]{0, h};
				end = new float[]{w, h};
				break;
			case LEFT:
				start = new float[]{0, 0};
				end = new float[]{0, h};
				break;
			default:
				start = new float[]{w, 0};
				end = new float[]{w, h};
				break;
		}
		drawEdgeIconAndLine(canvas, overallIconSpec(side), start, end, isSelected);
	}

	private void drawReorderControls(Canvas canvas) {
		boolean dragging = reorderDraggingIndex >= 0 && reorderDraggingIndex < items.size();
		for (int i = 0; i < items.size() && !dragging; i++) {
			RectF baseRect = displayRects.get(i);
			LongImageItem item = items.get(i);
			RectF rect = applyAxisAnimOffset(baseRect, reorderAnimOffset(item));
			float axis = controlAxisCoord(rect);
			drawDeleteButton(canvas, axis);
			drawReorderHandle(canvas, axis);
		}

		if (reorderDraggingIndex >= 0) {
			RectF rect = getDisplayRect(reorderDraggingIndex);
			LongImageItem draggingItem = reorderDraggingIndex < items.size() ? items.get(reorderDraggingIndex) : null;
			if (rect != null && draggingItem != null) {
				float restingStart = draggingRectStart(rect);
				float shadowStart = reorderCurrentTouch - reorderGrabOffset;
				float translateOffset = shadowStart - restingStart;

				canvas.save();
				if (direction == StitchDirection.VERTICAL) {
					canvas.translate(0, translateOffset);
				} else {
					canvas.translate(translateOffset, 0);
				}

				Bitmap bitmap = draggingItem.bitmap;
				if (bitmap != null) {
					Rect srcRect = srcRectScratch;
					srcRect.set(draggingItem.cropLeft, draggingItem.cropTop,
							bitmap.getWidth() - draggingItem.cropRight,
							bitmap.getHeight() - draggingItem.cropBottom);
					if (srcRect.width() > 0 && srcRect.height() > 0) {
						canvas.drawBitmap(bitmap, srcRect, rect, bitmapPaint);
					}
				}
				painter.drawDragShadow(canvas, rect);
				float axis = restingStart + reorderGrabOffset;
				drawDeleteButton(canvas, axis);
				drawReorderHandle(canvas, axis);
				canvas.restore();
			}
		}
	}

	private void drawDeleteButton(Canvas canvas, float axisCoord) {
		float[] c = deleteButtonCenter(axisCoord);
		painter.drawDeleteButton(canvas, c[0], c[1], dp(getContext(), DELETE_BUTTON_SIZE_DP / 2f));
	}

	private void drawReorderHandle(Canvas canvas, float axisCoord) {
		float[] c = reorderHandleCenter(axisCoord);
		painter.drawReorderHandle(canvas, c[0], c[1], dp(getContext(), REORDER_HANDLE_SIZE_DP / 2f));
	}
}

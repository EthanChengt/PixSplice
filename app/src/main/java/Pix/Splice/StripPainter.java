package Pix.Splice;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import androidx.core.graphics.PathParser;

final class StripPainter {

	private static final String CHECK_PATH_DATA =
			"M9.189,15.939l-3.127,-3.128l-1.061,1.061l4.189,4.189l9,-9l-1.061,-1.061z";
	private static final String PEN_PATH_DATA =
			"M3,17.25V21h3.75L17.81,9.94l-3.75,-3.75L3,17.25zM20.71,7.04c0.39,-0.39 0.39,-1.02 0,-1.41"
					+ "l-2.34,-2.34c-0.39,-0.39 -1.02,-0.39 -1.41,0l-1.83,1.83 3.75,3.75 1.83,-1.83z";

	private static final float GLYPH_SCALE_DP = 1.1f;

	private final float iconRadiusPx;

	private final Paint dashedLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint iconBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint glyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint deleteButtonBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint deleteButtonStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint reorderHandleBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint reorderHandleStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint reorderDragShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

	private final Path checkGlyph;
	private final Path penGlyph;

	private final Path capsuleBody = new Path();
	private final RectF capsuleArcRect = new RectF();

	StripPainter(Context context, float iconRadiusPx) {
		this.iconRadiusPx = iconRadiusPx;
		float density = context.getResources().getDisplayMetrics().density;

		dashedLinePaint.setStyle(Paint.Style.STROKE);
		dashedLinePaint.setStrokeWidth(1.5f * density);
		dashedLinePaint.setColor(Color.parseColor("#F28ABF"));
		dashedLinePaint.setPathEffect(new DashPathEffect(new float[]{6f * density, 4f * density}, 0));

		iconBgPaint.setStyle(Paint.Style.FILL);
		iconBgPaint.setColor(Color.parseColor("#F28ABF"));

		glyphPaint.setStyle(Paint.Style.FILL);
		glyphPaint.setColor(Color.WHITE);

		deleteButtonBgPaint.setStyle(Paint.Style.FILL);
		deleteButtonBgPaint.setColor(Color.parseColor("#FFE24B4A"));

		deleteButtonStrokePaint.setStyle(Paint.Style.STROKE);
		deleteButtonStrokePaint.setStrokeWidth(1.8f * density);
		deleteButtonStrokePaint.setStrokeCap(Paint.Cap.ROUND);
		deleteButtonStrokePaint.setColor(Color.WHITE);

		reorderHandleBgPaint.setStyle(Paint.Style.FILL);
		reorderHandleBgPaint.setColor(Color.parseColor("#DD222222"));

		reorderHandleStrokePaint.setStyle(Paint.Style.STROKE);
		reorderHandleStrokePaint.setStrokeWidth(1.6f * density);
		reorderHandleStrokePaint.setStrokeCap(Paint.Cap.ROUND);
		reorderHandleStrokePaint.setColor(Color.WHITE);

		reorderDragShadowPaint.setStyle(Paint.Style.FILL);
		reorderDragShadowPaint.setColor(Color.parseColor("#33000000"));

		float glyphScale = GLYPH_SCALE_DP * density;
		checkGlyph = buildGlyph(CHECK_PATH_DATA, glyphScale);
		penGlyph = buildGlyph(PEN_PATH_DATA, glyphScale);

		buildCapsuleBody();
	}

	private static Path buildGlyph(String pathData, float scale) {
		Path source;
		try {
			source = PathParser.createPathFromPathData(pathData);
		} catch (RuntimeException e) {
			return null;
		}
		if (source == null) {
			return null;
		}
		RectF bounds = new RectF();
		source.computeBounds(bounds, true);
		Matrix matrix = new Matrix();
		matrix.postTranslate(-bounds.centerX(), -bounds.centerY());
		matrix.postScale(scale, scale);
		Path out = new Path();
		source.transform(matrix, out);
		return out;
	}

	private void buildCapsuleBody() {
		float d = borderRectDepth();
		float half = capsuleLength() / 2f;
		float r = d / 2f;

		capsuleBody.moveTo(0f, -half);
		capsuleBody.lineTo(d - r, -half);
		capsuleArcRect.set(d - 2f * r, -half, d, -half + 2f * r);
		capsuleBody.arcTo(capsuleArcRect, -90f, 90f);
		capsuleBody.lineTo(d, half - r);
		capsuleArcRect.set(d - 2f * r, half - 2f * r, d, half);
		capsuleBody.arcTo(capsuleArcRect, 0f, 90f);
		capsuleBody.lineTo(0f, half);
		capsuleBody.close();
	}

	float capsuleThickness() {
		return iconRadiusPx * 2f;
	}

	float capsuleLength() {
		return capsuleThickness() * 1.7f;
	}

	float borderRectDepth() {
		return capsuleThickness() * 0.8f;
	}

	void drawDashedLine(Canvas canvas, float x0, float y0, float x1, float y1) {
		canvas.drawLine(x0, y0, x1, y1, dashedLinePaint);
	}

	void drawCapsuleBody(Canvas canvas, StripIconSpec spec) {
		if (spec.borderSide == StripIconSpec.SIDE_NONE) {
			float r = Math.min(spec.bounds.width(), spec.bounds.height()) / 2f;
			canvas.drawRoundRect(spec.bounds, r, r, iconBgPaint);
			return;
		}

		float angle;
		switch (spec.borderSide) {
			case StripIconSpec.SIDE_TOP: angle = 90f; break;
			case StripIconSpec.SIDE_BOTTOM: angle = -90f; break;
			case StripIconSpec.SIDE_LEFT: angle = 0f; break;
			default: angle = 180f; break;
		}
		canvas.save();
		canvas.translate(spec.anchorX, spec.anchorY);
		canvas.rotate(angle);
		canvas.drawPath(capsuleBody, iconBgPaint);
		canvas.restore();
	}

	void drawGlyph(Canvas canvas, float cx, float cy, boolean selected) {
		Path glyph = selected ? checkGlyph : penGlyph;
		if (glyph == null) {
			return;
		}
		canvas.save();
		canvas.translate(cx, cy);
		canvas.drawPath(glyph, glyphPaint);
		canvas.restore();
	}

	void drawDeleteButton(Canvas canvas, float cx, float cy, float radius) {
		canvas.drawCircle(cx, cy, radius, deleteButtonBgPaint);
		float s = radius * 0.45f;
		canvas.drawLine(cx - s, cy - s, cx + s, cy + s, deleteButtonStrokePaint);
		canvas.drawLine(cx - s, cy + s, cx + s, cy - s, deleteButtonStrokePaint);
	}

	void drawReorderHandle(Canvas canvas, float cx, float cy, float radius) {
		canvas.drawCircle(cx, cy, radius, reorderHandleBgPaint);
		float lineWidth = radius * 0.9f;
		float gap = radius * 0.35f;
		canvas.drawLine(cx - lineWidth / 2f, cy - gap, cx + lineWidth / 2f, cy - gap, reorderHandleStrokePaint);
		canvas.drawLine(cx - lineWidth / 2f, cy, cx + lineWidth / 2f, cy, reorderHandleStrokePaint);
		canvas.drawLine(cx - lineWidth / 2f, cy + gap, cx + lineWidth / 2f, cy + gap, reorderHandleStrokePaint);
	}

	void drawDragShadow(Canvas canvas, RectF rect) {
		canvas.drawRect(rect, reorderDragShadowPaint);
	}
}

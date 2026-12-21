package Pix.Splice;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.transition.AutoTransition;
import android.transition.TransitionManager;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.IntentCompat;

import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class UpscaleActivity extends AppCompatActivity {

	public static final String EXTRA_IMAGE_URI = "extra_image_uri";

	private static final long MAX_OUTPUT_PIXELS = 100_000_000L;
	private static final int MAX_EDGE = 32768;
	private static final long MAX_WINDOW_PIXELS = 6_000_000L;

	private CompareView compareView;
	private TextView tvPreviewHint;
	private View previewProgress;
	private View loadingProgress;
	private TextView tvOutputInfo;
	private TextView tvAlgoHint;
	private Button btnSave;
	private View customSizeRow;
	private EditText etWidth;
	private EditText etHeight;
	private View progressOverlay;
	private TextView tvProgress;
	private ProgressBar progressBar;
	private View settingsPanel;
	private ImageView ivPanelChevron;
	private boolean panelExpanded = true;

	private TextView[] scaleChips;
	private TextView[] algoChips;
	private TextView[] sharpChips;

	private Bitmap source;
	private int srcW;
	private int srcH;
	private ImageFormatUtil.Format format = ImageFormatUtil.Format.JPEG;

	private float scaleFactor = 2f;
	private boolean customMode = false;
	private int outW;
	private int outH;
	private Resampler.Algorithm algorithm = Resampler.Algorithm.LANCZOS;
	private Resampler.Sharpen sharpen = Resampler.Sharpen.LIGHT;

	private boolean loading = false;
	private boolean exporting = false;
	private AtomicBoolean exportCancel;

	private final AtomicInteger previewGeneration = new AtomicInteger();
	private AtomicBoolean previewCancel;
	private boolean previewBusy = false;
	private int winX0;
	private int winY0;
	private int winW;
	private int winH;
	private float winRho = 1f;

	private final SavePermission savePermission = new SavePermission(this, this::performExport);

	private static final class LoadResult {
		Bitmap bitmap;
		ImageFormatUtil.Format format = ImageFormatUtil.Format.JPEG;
		boolean outOfMemory;
	}

	@Override
	protected void onCreate(@Nullable Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setContentView(R.layout.activity_upscale);

		ImmersiveStatusBar.apply(this, !ThemeMode.isCurrentlyDark(this));
		ImmersiveStatusBar.applyInsetsPadding(findViewById(R.id.upscaleRootLayout));

		compareView = findViewById(R.id.upscaleCompare);
		tvPreviewHint = findViewById(R.id.tvPreviewHint);
		previewProgress = findViewById(R.id.upscalePreviewProgress);
		loadingProgress = findViewById(R.id.upscaleLoadingProgress);
		tvOutputInfo = findViewById(R.id.tvOutputInfo);
		tvAlgoHint = findViewById(R.id.tvAlgoHint);
		btnSave = findViewById(R.id.btnUpscaleSave);
		customSizeRow = findViewById(R.id.customSizeRow);
		etWidth = findViewById(R.id.etUpscaleWidth);
		etHeight = findViewById(R.id.etUpscaleHeight);
		progressOverlay = findViewById(R.id.upscaleProgressOverlay);
		tvProgress = findViewById(R.id.tvUpscaleProgress);
		progressBar = findViewById(R.id.upscaleProgressBar);
		settingsPanel = findViewById(R.id.upscaleSettingsPanel);
		ivPanelChevron = findViewById(R.id.ivPanelChevron);
		findViewById(R.id.upscalePanelHeader).setOnClickListener(v -> togglePanel());

		scaleChips = new TextView[]{
				findViewById(R.id.chipScale2), findViewById(R.id.chipScale3),
				findViewById(R.id.chipScale4), findViewById(R.id.chipScaleCustom)};
		algoChips = new TextView[]{findViewById(R.id.chipAlgoLanczos), findViewById(R.id.chipAlgoFsr)};
		sharpChips = new TextView[]{
				findViewById(R.id.chipSharpOff), findViewById(R.id.chipSharpLight),
				findViewById(R.id.chipSharpMedium), findViewById(R.id.chipSharpStrong)};

		setupChips();
		setupCustomSizeInput();
		setupCompareView();
		setupBackHandler();

		btnSave.setOnClickListener(v -> startExport());
		findViewById(R.id.btnUpscaleCancel).setOnClickListener(v -> cancelExport());
		KeyboardInsetHelper.track(findViewById(R.id.upscaleBottomBar));

		selectChip(scaleChips, 0);
		selectChip(algoChips, 0);
		selectChip(sharpChips, 1);
		updateAlgoHint();
		btnSave.setEnabled(false);

		Uri uri = IntentCompat.getParcelableExtra(getIntent(), EXTRA_IMAGE_URI, Uri.class);
		if (uri == null) {
			finish();
			return;
		}
		loadImage(uri);
	}

	@Override
	protected void onDestroy() {
		super.onDestroy();
		if (previewCancel != null) {
			previewCancel.set(true);
		}
		if (exportCancel != null) {
			exportCancel.set(true);
		}
	}

	private void setupBackHandler() {
		getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
			@Override
			public void handleOnBackPressed() {
				if (exporting) {
					cancelExport();
				} else {
					setEnabled(false);
					getOnBackPressedDispatcher().onBackPressed();
				}
			}
		});
	}

	private static void selectChip(TextView[] group, int index) {
		for (int i = 0; i < group.length; i++) {
			group[i].setSelected(i == index);
		}
	}

	private void setupChips() {
		final float[] presets = {2f, 3f, 4f};
		for (int i = 0; i < 3; i++) {
			final int index = i;
			scaleChips[i].setOnClickListener(v -> {
				customMode = false;
				scaleFactor = presets[index];
				selectChip(scaleChips, index);
				customSizeRow.setVisibility(View.GONE);
				UiUtil.hideKeyboard(this, etWidth);
				applyScaleFactor();
			});
		}
		scaleChips[3].setOnClickListener(v -> {
			customMode = true;
			selectChip(scaleChips, 3);
			customSizeRow.setVisibility(View.VISIBLE);
			updateCustomFields();
		});

		algoChips[0].setOnClickListener(v -> setAlgorithm(Resampler.Algorithm.LANCZOS, 0));
		algoChips[1].setOnClickListener(v -> setAlgorithm(Resampler.Algorithm.FSR, 1));

		final Resampler.Sharpen[] levels = Resampler.Sharpen.values();
		for (int i = 0; i < sharpChips.length; i++) {
			final int index = i;
			sharpChips[i].setOnClickListener(v -> {
				sharpen = levels[index];
				selectChip(sharpChips, index);
				schedulePreview();
			});
		}
	}

	private void setAlgorithm(Resampler.Algorithm value, int chipIndex) {
		algorithm = value;
		selectChip(algoChips, chipIndex);
		updateAlgoHint();
		schedulePreview();
	}

	private void updateAlgoHint() {
		tvAlgoHint.setText(algorithm == Resampler.Algorithm.FSR
				? R.string.upscale_algorithm_hint_fsr
				: R.string.upscale_algorithm_hint_lanczos);
	}

	private void setupCustomSizeInput() {
		etWidth.setOnFocusChangeListener((v, hasFocus) -> {
			if (!hasFocus) {
				commitCustomSize(true);
			}
		});
		etHeight.setOnFocusChangeListener((v, hasFocus) -> {
			if (!hasFocus) {
				commitCustomSize(false);
			}
		});
		etWidth.setOnEditorActionListener((v, actionId, event) -> {
			if (actionId == EditorInfo.IME_ACTION_NEXT) {
				commitCustomSize(true);
				etHeight.requestFocus();
				etHeight.setSelection(etHeight.getText().length());
				return true;
			}
			return false;
		});
		etHeight.setOnEditorActionListener((v, actionId, event) -> {
			if (actionId == EditorInfo.IME_ACTION_DONE) {
				commitCustomSize(false);
				etHeight.clearFocus();
				UiUtil.hideKeyboard(this, etHeight);
				return true;
			}
			return false;
		});
	}

	private void togglePanel() {
		panelExpanded = !panelExpanded;
		UiUtil.hideKeyboard(this, etHeight);
		ViewGroup parent = (ViewGroup) settingsPanel.getParent();
		TransitionManager.beginDelayedTransition(parent, new AutoTransition().setDuration(200));
		settingsPanel.setVisibility(panelExpanded ? View.VISIBLE : View.GONE);
		ivPanelChevron.animate().rotation(panelExpanded ? 0f : 180f).setDuration(200).start();
	}

	private void setupCompareView() {
		compareView.setLabels(getString(R.string.upscale_preview_left), getString(R.string.upscale_preview_right));
		compareView.setListener((cx, cy, viewW, viewH, isFinal) -> {
			if (!isFinal && tvPreviewHint.getVisibility() == View.VISIBLE) {
				tvPreviewHint.setVisibility(View.GONE);
			}
			if (source == null || exporting) {
				return;
			}
			if (needsRerender() && (isFinal || !previewBusy)) {
				schedulePreview();
			}
		});
	}

	private void applyScaleFactor() {
		if (source == null) {
			return;
		}
		outW = Math.max(1, Math.round(srcW * scaleFactor));
		outH = Math.max(1, Math.round(srcH * scaleFactor));
		onSizeChanged();
	}

	private void updateCustomFields() {
		etWidth.setText(String.valueOf(outW));
		etHeight.setText(String.valueOf(outH));
	}

	private void commitCustomSize(boolean isWidth) {
		if (source == null || !customMode) {
			return;
		}
		EditText field = isWidth ? etWidth : etHeight;
		String text = field.getText().toString().trim();
		int value;
		try {
			value = TextUtils.isEmpty(text) ? 0 : Integer.parseInt(text);
		} catch (NumberFormatException e) {
			value = 0;
		}
		if (value <= 0) {
			updateCustomFields();
			return;
		}
		double ratio = (double) srcH / srcW;
		int newW;
		int newH;
		if (isWidth) {
			newW = value;
			newH = (int) Math.round(value * ratio);
		} else {
			newH = value;
			newW = (int) Math.round(value / ratio);
		}
		if (newW < srcW || newH < srcH) {
			Toast.makeText(this, R.string.toast_upscale_smaller, Toast.LENGTH_SHORT).show();
			newW = srcW;
			newH = srcH;
		}
		newW = Math.min(newW, MAX_EDGE);
		newH = Math.min(newH, MAX_EDGE);
		outW = newW;
		outH = newH;
		scaleFactor = (float) outW / srcW;
		updateCustomFields();
		onSizeChanged();
	}

	private boolean isOutputAllowed() {
		return outW > 0 && outH > 0 && outW <= MAX_EDGE && outH <= MAX_EDGE
				&& (long) outW * outH <= MAX_OUTPUT_PIXELS;
	}

	private void onSizeChanged() {
		compareView.setOutputSize(outW, outH);
		compareView.clearWindow();
		winW = 0;
		winH = 0;
		winRho = 1f;
		updateOutputInfo();
		schedulePreview();
	}

	private void updateOutputInfo() {
		if (source == null) {
			tvOutputInfo.setText("");
			return;
		}
		if (isOutputAllowed()) {
			double mp = (double) outW * outH / 10000.0;
			tvOutputInfo.setText(getString(R.string.upscale_output_info, srcW, srcH, outW, outH,
					String.format(Locale.US, "%.1f", mp)));
			tvOutputInfo.setTextColor(ContextCompat.getColor(this, R.color.textPrimary));
		} else {
			tvOutputInfo.setText(getString(R.string.upscale_output_too_large, outW, outH));
			tvOutputInfo.setTextColor(ContextCompat.getColor(this, R.color.deleteIconColor));
		}
		updateSaveEnabled();
	}

	private void updateSaveEnabled() {
		btnSave.setEnabled(source != null && !loading && !exporting && isOutputAllowed());
	}

	private void loadImage(final Uri uri) {
		loading = true;
		loadingProgress.setVisibility(View.VISIBLE);
		final Context appContext = getApplicationContext();
		AppExecutors.worker().execute(() -> {
			final LoadResult result = new LoadResult();
			try {
				result.bitmap = ImageDecodeUtil.decode(appContext, uri);
				result.format = ImageFormatUtil.detectFormat(appContext, uri);
			} catch (OutOfMemoryError e) {
				result.outOfMemory = true;
			} catch (IOException | RuntimeException e) {
				result.bitmap = null;
			}
			AppExecutors.runOnMain(() -> {
				if (isDestroyed()) {
					return;
				}
				onImageLoaded(result);
			});
		});
	}

	private void onImageLoaded(LoadResult result) {
		loading = false;
		loadingProgress.setVisibility(View.GONE);
		if (result.bitmap == null) {
			Toast.makeText(this,
					result.outOfMemory ? R.string.toast_image_too_large : R.string.toast_image_load_failed,
					Toast.LENGTH_LONG).show();
			finish();
			return;
		}
		source = result.bitmap;
		format = result.format;
		srcW = source.getWidth();
		srcH = source.getHeight();
		tvPreviewHint.setVisibility(View.VISIBLE);
		applyScaleFactor();
	}

	private Resampler.Params buildParams() {
		Resampler.Params p = ImageScaler.defaultParams();
		p.algorithm = algorithm;
		p.sharpen = sharpen;
		return p;
	}

	private boolean needsRerender() {
		if (source == null || exporting) {
			return false;
		}
		final float zoom = compareView.getZoom();
		final float vw = compareView.getWidth() / zoom;
		final float vh = compareView.getHeight() / zoom;
		if (vw <= 0 || vh <= 0) {
			return false;
		}
		if (winW <= 0 || winH <= 0) {
			return true;
		}
		final float ratio = Math.min(1f, zoom) / winRho;
		if (ratio > 1.2f || ratio < 0.6f) {
			return true;
		}
		final float left = compareView.getPanX() - vw / 2f;
		final float right = left + vw;
		final float top = compareView.getPanY() - vh / 2f;
		final float bottom = top + vh;
		final float trigX = Math.max(8f, 0.4f * Math.max(0f, (winW - vw) / 2f));
		final float trigY = Math.max(8f, 0.4f * Math.max(0f, (winH - vh) / 2f));
		if (winX0 > 0 && left < winX0 + trigX) {
			return true;
		}
		if (winX0 + winW < outW && right > winX0 + winW - trigX) {
			return true;
		}
		if (winY0 > 0 && top < winY0 + trigY) {
			return true;
		}
		return winY0 + winH < outH && bottom > winY0 + winH - trigY;
	}

	private static int clampInt(int v, int lo, int hi) {
		return v < lo ? lo : (v > hi ? hi : v);
	}

	private void schedulePreview() {
		if (source == null || exporting) {
			return;
		}
		final int viewW = compareView.getWidth();
		final int viewH = compareView.getHeight();
		if (viewW <= 0 || viewH <= 0) {
			compareView.post(this::schedulePreview);
			return;
		}
		if (previewCancel != null) {
			previewCancel.set(true);
		}
		final AtomicBoolean cancel = new AtomicBoolean(false);
		previewCancel = cancel;
		final int generation = previewGeneration.incrementAndGet();
		previewBusy = true;
		previewProgress.setVisibility(View.VISIBLE);

		final Bitmap src = source;
		final int fullW = srcW;
		final int fullH = srcH;
		final int ow = outW;
		final int oh = outH;
		final float sx = (float) ow / fullW;
		final float sy = (float) oh / fullH;
		final float centerX = compareView.getPanX();
		final float centerY = compareView.getPanY();
		final float zoom = compareView.getZoom();
		final float rho = Math.min(1f, zoom);
		final Resampler.Params params = buildParams();
		params.cancel = cancel;

		AppExecutors.worker().execute(() -> {
			if (cancel.get() || generation != previewGeneration.get()) {
				return;
			}
			Bitmap result = null;
			Bitmap baseline = null;
			int originX = 0;
			int originY = 0;
			float outPerBmp = 1f;
			int winOutW = 0;
			int winOutH = 0;
			try {
				final float vwOut = viewW / zoom;
				final float vhOut = viewH / zoom;
				int winOW = Math.min(ow, Math.round(vwOut * 1.5f));
				int winOH = Math.min(oh, Math.round(vhOut * 1.5f));
				long pixels = (long) (winOW * rho) * (long) (winOH * rho);
				if (pixels > MAX_WINDOW_PIXELS) {
					double f = Math.sqrt((double) MAX_WINDOW_PIXELS / pixels);
					winOW = Math.max(Math.min(ow, Math.round(vwOut * 1.25f)), (int) (winOW * f));
					winOH = Math.max(Math.min(oh, Math.round(vhOut * 1.25f)), (int) (winOH * f));
				}
				int x0 = clampInt(Math.round(centerX - winOW / 2f), 0, ow - winOW);
				int y0 = clampInt(Math.round(centerY - winOH / 2f), 0, oh - winOH);

				int sx0 = clampInt((int) Math.floor(x0 / sx), 0, fullW - 1);
				int sy0 = clampInt((int) Math.floor(y0 / sy), 0, fullH - 1);
				int cropW = Math.max(1, Math.min(fullW - sx0, (int) Math.ceil(winOW / sx) + 1));
				int cropH = Math.max(1, Math.min(fullH - sy0, (int) Math.ceil(winOH / sy) + 1));
				int pw = Math.max(1, Math.round(cropW * sx * rho));
				int ph = Math.max(1, Math.round(cropH * sy * rho));
				originX = Math.round(sx0 * sx);
				originY = Math.round(sy0 * sy);
				outPerBmp = (cropW * sx) / pw;
				winOutW = Math.round(pw * outPerBmp);
				winOutH = Math.round(ph * outPerBmp);

				result = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888);
				ImageScaler.scaleInto(src, sx0, sy0, cropW, cropH, result, 0, 0, pw, ph, params);

				if (pw >= cropW && ph >= cropH) {
					Bitmap crop = Bitmap.createBitmap(src, sx0, sy0, cropW, cropH);
					baseline = Bitmap.createScaledBitmap(crop, pw, ph, true);
					if (crop != src && crop != baseline) {
						crop.recycle();
					}
				} else {
					baseline = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888);
					Resampler.Params plain = ImageScaler.defaultParams();
					plain.algorithm = Resampler.Algorithm.LANCZOS;
					plain.sharpen = Resampler.Sharpen.OFF;
					plain.cancel = cancel;
					ImageScaler.scaleInto(src, sx0, sy0, cropW, cropH, baseline, 0, 0, pw, ph, plain);
				}
			} catch (Resampler.CancelledException e) {
				return;
			} catch (OutOfMemoryError | RuntimeException e) {
				result = null;
				baseline = null;
			}
			final Bitmap fr = result;
			final Bitmap fb = baseline;
			final int fx = originX;
			final int fy = originY;
			final float fOutPerBmp = outPerBmp;
			final int fWinW = winOutW;
			final int fWinH = winOutH;
			AppExecutors.runOnMain(() -> {
				if (isDestroyed() || generation != previewGeneration.get()) {
					return;
				}
				previewBusy = false;
				previewProgress.setVisibility(View.GONE);
				if (fr == null || fb == null) {
					return;
				}
				winX0 = fx;
				winY0 = fy;
				winW = fWinW;
				winH = fWinH;
				winRho = rho;
				compareView.setWindow(fb, fr, fx, fy, fOutPerBmp);
				if (needsRerender()) {
					schedulePreview();
				}
			});
		});
	}

	private void startExport() {
		if (source == null || loading || exporting) {
			return;
		}
		UiUtil.hideKeyboard(this, etHeight);
		if (customMode) {
			commitCustomSize(true);
		}
		if (!isOutputAllowed()) {
			Toast.makeText(this, getString(R.string.upscale_output_too_large, outW, outH),
					Toast.LENGTH_SHORT).show();
			return;
		}
		if (savePermission.ensure()) {
			performExport();
		}
	}

	private void showProgress(boolean visible) {
		progressOverlay.setVisibility(visible ? View.VISIBLE : View.GONE);
	}

	private void cancelExport() {
		if (exportCancel != null) {
			exportCancel.set(true);
		}
	}

	private void performExport() {
		if (exporting || source == null) {
			return;
		}
		exporting = true;
		updateSaveEnabled();
		if (previewCancel != null) {
			previewCancel.set(true);
		}
		previewGeneration.incrementAndGet();
		previewBusy = false;
		previewProgress.setVisibility(View.GONE);

		progressBar.setIndeterminate(false);
		progressBar.setProgress(0);
		tvProgress.setText(getString(R.string.upscale_progress_scaling, 0));
		showProgress(true);

		final Context appContext = getApplicationContext();
		final Bitmap src = source;
		final int w = outW;
		final int h = outH;
		final int sw = srcW;
		final int sh = srcH;
		final ImageFormatUtil.Format fmt = format;
		final String fileName = FileNaming.fileName(fmt.extension);
		final AtomicBoolean cancel = new AtomicBoolean(false);
		exportCancel = cancel;
		final AtomicInteger lastPosted = new AtomicInteger(-1);

		final Resampler.Params params = buildParams();
		params.cancel = cancel;
		params.progress = percent -> {
			if (percent > lastPosted.getAndSet(percent)) {
				AppExecutors.runOnMain(() -> {
					if (exporting && !isDestroyed()) {
						progressBar.setProgress(percent);
						tvProgress.setText(getString(R.string.upscale_progress_scaling, percent));
					}
				});
			}
		};

		AppExecutors.worker().execute(() -> {
			int status;
			Bitmap out = null;
			try {
				out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
				ImageScaler.scaleInto(src, 0, 0, sw, sh, out, 0, 0, w, h, params);
				if (cancel.get()) {
					throw new Resampler.CancelledException();
				}
				AppExecutors.runOnMain(() -> {
					if (!isDestroyed()) {
						progressBar.setIndeterminate(true);
						tvProgress.setText(R.string.upscale_progress_saving);
						findViewById(R.id.btnUpscaleCancel).setVisibility(View.GONE);
					}
				});
				status = MediaSaver.save(appContext, out, fmt, fileName) ? 0 : 1;
			} catch (Resampler.CancelledException e) {
				status = 3;
			} catch (OutOfMemoryError e) {
				status = 2;
			} catch (RuntimeException e) {
				status = 1;
			} finally {
				if (out != null) {
					out.recycle();
				}
			}
			final int result = status;
			AppExecutors.runOnMain(() -> {
				exporting = false;
				exportCancel = null;
				if (isDestroyed()) {
					return;
				}
				showProgress(false);
				findViewById(R.id.btnUpscaleCancel).setVisibility(View.VISIBLE);
				updateSaveEnabled();
				int message;
				switch (result) {
					case 0:
						message = R.string.toast_upscale_save_success;
						break;
					case 2:
						message = R.string.toast_upscale_oom;
						break;
					case 3:
						message = R.string.toast_upscale_cancelled;
						break;
					default:
						message = R.string.toast_save_failed;
						break;
				}
				Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show();
				schedulePreview();
			});
		});
	}
}

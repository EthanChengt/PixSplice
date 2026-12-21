package Pix.Splice;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.IntentCompat;

import java.io.IOException;

public class EditActivity extends AppCompatActivity {

	public static final String EXTRA_BATCH_ADJUST_MODE = "extra_batch_adjust_mode";
	public static final String EXTRA_IMAGE_URI = "extra_image_uri";
	public static final String EXTRA_TARGET_WIDTH = "extra_target_width";
	public static final String EXTRA_TARGET_HEIGHT = "extra_target_height";
	public static final String EXTRA_HAS_ADJUSTMENT = "extra_has_adjustment";
	public static final String EXTRA_ORIGIN_X = "extra_origin_x";
	public static final String EXTRA_ORIGIN_Y = "extra_origin_y";
	public static final String EXTRA_ANCHOR_KEY = "extra_anchor_key";

	public static final String EXTRA_RESULT_RESET = "extra_result_reset";
	public static final String EXTRA_RESULT_ORIGIN_X = "extra_result_origin_x";
	public static final String EXTRA_RESULT_ORIGIN_Y = "extra_result_origin_y";
	public static final String EXTRA_RESULT_TARGET_WIDTH = "extra_result_target_width";
	public static final String EXTRA_RESULT_TARGET_HEIGHT = "extra_result_target_height";

	private static final String STATE_TARGET_WIDTH = "state_target_width";
	private static final String STATE_TARGET_HEIGHT = "state_target_height";
	private static final String STATE_ORIGIN_X = "state_origin_x";
	private static final String STATE_ORIGIN_Y = "state_origin_y";

	private CropImageView cropImageView;
	private EditText etWidthValue;
	private EditText etHeightValue;
	private View sharpModeToggleContainer;
	private TextView tvSharpModeLabel;
	private View btnResetToUnified;
	private Button btnSave;
	private View btnCanvasBackgroundToggle;
	private View loadingProgress;

	private Bitmap originalBitmap;
	private int originalWidth;
	private int originalHeight;
	private ImageFormatUtil.Format detectedFormat = ImageFormatUtil.Format.JPEG;

	private int currentTargetWidth;
	private int currentTargetHeight;

	private TemplateManager templateManager;

	private boolean isBatchAdjustMode = false;

	private boolean loading = false;
	private boolean saving = false;

	private int restoredTargetWidth = 0;
	private int restoredTargetHeight = 0;
	private int restoredOriginX = 0;
	private int restoredOriginY = 0;
	private boolean hasRestoredState = false;

	private final SavePermission savePermission = new SavePermission(this, this::performSave);

	private static final class LoadResult {
		Bitmap bitmap;
		ImageFormatUtil.Format format = ImageFormatUtil.Format.JPEG;
		boolean outOfMemory;
	}

	@Override
	protected void onCreate(@Nullable Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setContentView(R.layout.activity_edit);

		applyTopInsetPadding();

		isBatchAdjustMode = getIntent().getBooleanExtra(EXTRA_BATCH_ADJUST_MODE, false);
		setupBackHandler();

		templateManager = new TemplateManager(this);

		cropImageView = findViewById(R.id.cropImageView);
		etWidthValue = findViewById(R.id.etWidthValue);
		etHeightValue = findViewById(R.id.etHeightValue);
		sharpModeToggleContainer = findViewById(R.id.sharpModeToggleContainer);
		tvSharpModeLabel = findViewById(R.id.tvSharpModeLabel);
		btnResetToUnified = findViewById(R.id.btnResetToUnified);
		btnSave = findViewById(R.id.btnSave);
		btnCanvasBackgroundToggle = findViewById(R.id.btnCanvasBackgroundToggle);
		loadingProgress = findViewById(R.id.editLoadingProgress);
		Button btnTemplate = findViewById(R.id.btnTemplate);

		setupInlineSizeInput();
		setupSharpModeToggle();
		setupCanvasBackgroundToggle();

		btnSave.setOnClickListener(v -> saveCroppedImage());
		btnTemplate.setOnClickListener(v -> showTemplateBottomSheet());

		KeyboardInsetHelper.track(findViewById(R.id.bottomBar));

		if (isBatchAdjustMode) {
			btnSave.setText(R.string.dialog_confirm);
			btnResetToUnified.setVisibility(View.VISIBLE);
			btnResetToUnified.setOnClickListener(v -> finishBatchAdjustWithReset());
		}

		if (savedInstanceState != null) {
			restoredTargetWidth = savedInstanceState.getInt(STATE_TARGET_WIDTH, 0);
			restoredTargetHeight = savedInstanceState.getInt(STATE_TARGET_HEIGHT, 0);
			restoredOriginX = savedInstanceState.getInt(STATE_ORIGIN_X, 0);
			restoredOriginY = savedInstanceState.getInt(STATE_ORIGIN_Y, 0);
			hasRestoredState = restoredTargetWidth > 0 && restoredTargetHeight > 0;
		}

		Uri uri = IntentCompat.getParcelableExtra(getIntent(), EXTRA_IMAGE_URI, Uri.class);
		if (uri == null) {
			if (isBatchAdjustMode) {
				setResult(RESULT_CANCELED);
			}
			finish();
			return;
		}
		loadImage(uri);
	}

	@Override
	protected void onSaveInstanceState(@NonNull Bundle outState) {
		super.onSaveInstanceState(outState);
		if (originalBitmap != null) {
			outState.putInt(STATE_TARGET_WIDTH, currentTargetWidth);
			outState.putInt(STATE_TARGET_HEIGHT, currentTargetHeight);
			outState.putInt(STATE_ORIGIN_X, cropImageView.getCropOriginX());
			outState.putInt(STATE_ORIGIN_Y, cropImageView.getCropOriginY());
		}
	}

	private void applyTopInsetPadding() {
		View root = findViewById(R.id.editRootLayout);
		if (root == null) {
			return;
		}
		ImmersiveStatusBar.applyInsetsPadding(root);
	}

	private void setupBackHandler() {
		getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(isBatchAdjustMode) {
			@Override
			public void handleOnBackPressed() {
				setResult(RESULT_CANCELED);
				finish();
			}
		});
	}

	private void setupSharpModeToggle() {
		updateSharpModeLabel();

		sharpModeToggleContainer.setOnClickListener(v -> {
			boolean newState = !cropImageView.isSharpPixelMode();
			cropImageView.setSharpPixelMode(newState);
			updateSharpModeLabel();
		});
	}

	private void setupCanvasBackgroundToggle() {
		int initialMode = EditorCanvasBackground.getSavedMode(this);
		EditorCanvasBackground.applyTo(cropImageView, initialMode);
		ImmersiveStatusBar.apply(this, EditorCanvasBackground.needsDarkStatusIcons(initialMode));

		btnCanvasBackgroundToggle.setOnClickListener(v -> {
			int next = EditorCanvasBackground.toggle(this);
			EditorCanvasBackground.applyTo(cropImageView, next);
			ImmersiveStatusBar.apply(this, EditorCanvasBackground.needsDarkStatusIcons(next));
		});
	}

	private void updateSharpModeLabel() {
		tvSharpModeLabel.setText(cropImageView.isSharpPixelMode()
				? R.string.sharp_pixel_toggle_on
				: R.string.sharp_pixel_toggle_off);
	}

	private void setLoading(boolean value) {
		loading = value;
		loadingProgress.setVisibility(value ? View.VISIBLE : View.GONE);
		updateSaveEnabled();
	}

	private void updateSaveEnabled() {
		btnSave.setEnabled(!loading && !saving);
	}

	private void loadImage(final Uri uri) {
		setLoading(true);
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
		setLoading(false);
		if (result.bitmap == null) {
			Toast.makeText(this,
					result.outOfMemory ? R.string.toast_image_too_large : R.string.toast_image_load_failed,
					Toast.LENGTH_LONG).show();
			if (isBatchAdjustMode) {
				setResult(RESULT_CANCELED);
			}
			finish();
			return;
		}

		originalBitmap = result.bitmap;
		detectedFormat = result.format;
		originalWidth = originalBitmap.getWidth();
		originalHeight = originalBitmap.getHeight();

		if (isBatchAdjustMode) {
			applyBatchAdjustState();
		} else {
			applySingleModeState();
		}
	}

	private void applySingleModeState() {
		if (hasRestoredState
				&& restoredTargetWidth <= originalWidth && restoredTargetHeight <= originalHeight) {
			currentTargetWidth = restoredTargetWidth;
			currentTargetHeight = restoredTargetHeight;
			updateSizeDisplay();
			cropImageView.setImageBitmapWithOrigin(originalBitmap, currentTargetWidth, currentTargetHeight,
					restoredOriginX, restoredOriginY);
			return;
		}

		Template defaultTemplate = templateManager.getDefault(TemplateManager.Mode.SINGLE);
		CropAnchor appliedAnchor;
		if (defaultTemplate != null
				&& originalWidth >= defaultTemplate.width
				&& originalHeight >= defaultTemplate.height) {
			currentTargetWidth = defaultTemplate.width;
			currentTargetHeight = defaultTemplate.height;
			appliedAnchor = defaultTemplate.anchor;
		} else {
			currentTargetWidth = originalWidth;
			currentTargetHeight = originalHeight;
			appliedAnchor = CropAnchor.CENTER;
			if (defaultTemplate != null) {
				Toast.makeText(this, R.string.toast_template_smaller_than_original, Toast.LENGTH_LONG).show();
			}
		}

		updateSizeDisplay();
		cropImageView.setImageBitmap(originalBitmap, currentTargetWidth, currentTargetHeight, appliedAnchor);
	}

	private void applyBatchAdjustState() {
		if (hasRestoredState
				&& restoredTargetWidth <= originalWidth && restoredTargetHeight <= originalHeight) {
			currentTargetWidth = restoredTargetWidth;
			currentTargetHeight = restoredTargetHeight;
			updateSizeDisplay();
			cropImageView.setImageBitmapWithOrigin(originalBitmap, currentTargetWidth, currentTargetHeight,
					restoredOriginX, restoredOriginY);
			return;
		}

		currentTargetWidth = getIntent().getIntExtra(EXTRA_TARGET_WIDTH, originalWidth);
		currentTargetHeight = getIntent().getIntExtra(EXTRA_TARGET_HEIGHT, originalHeight);
		updateSizeDisplay();

		boolean hasAdjustment = getIntent().getBooleanExtra(EXTRA_HAS_ADJUSTMENT, false);
		if (hasAdjustment) {
			int originX = getIntent().getIntExtra(EXTRA_ORIGIN_X, 0);
			int originY = getIntent().getIntExtra(EXTRA_ORIGIN_Y, 0);
			cropImageView.setImageBitmapWithOrigin(originalBitmap, currentTargetWidth, currentTargetHeight, originX, originY);
		} else {
			CropAnchor anchor = CropAnchor.fromKey(getIntent().getStringExtra(EXTRA_ANCHOR_KEY));
			cropImageView.setImageBitmap(originalBitmap, currentTargetWidth, currentTargetHeight, anchor);
		}
	}

	private void updateSizeDisplay() {
		etWidthValue.setText(String.valueOf(currentTargetWidth));
		etHeightValue.setText(String.valueOf(currentTargetHeight));
	}

	private void setupInlineSizeInput() {
		etWidthValue.setOnFocusChangeListener((v, hasFocus) -> {
			if (!hasFocus) {
				commitSizeInput(true);
			}
		});
		etHeightValue.setOnFocusChangeListener((v, hasFocus) -> {
			if (!hasFocus) {
				commitSizeInput(false);
			}
		});

		etWidthValue.setOnEditorActionListener((v, actionId, event) -> {
			if (actionId == EditorInfo.IME_ACTION_NEXT) {
				commitSizeInput(true);
				etHeightValue.requestFocus();
				etHeightValue.setSelection(etHeightValue.getText().length());
				return true;
			}
			return false;
		});
		etHeightValue.setOnEditorActionListener((v, actionId, event) -> {
			if (actionId == EditorInfo.IME_ACTION_DONE) {
				commitSizeInput(false);
				etHeightValue.clearFocus();
				UiUtil.hideKeyboard(this, etHeightValue);
				return true;
			}
			return false;
		});
	}

	private void commitSizeInput(boolean isWidth) {
		if (originalBitmap == null) {
			return;
		}
		EditText field = isWidth ? etWidthValue : etHeightValue;
		String text = field.getText().toString().trim();
		if (TextUtils.isEmpty(text)) {
			updateSizeDisplay();
			return;
		}
		int inputValue;
		try {
			inputValue = Integer.parseInt(text);
		} catch (NumberFormatException e) {
			updateSizeDisplay();
			return;
		}
		applyManualSizeInput(isWidth, inputValue);
	}

	private void applyManualSizeInput(boolean isWidth, int inputValue) {
		int originalLimit = isWidth ? originalWidth : originalHeight;

		if (inputValue <= 0) {
			updateSizeDisplay();
			return;
		}

		if (inputValue > originalLimit) {
			if (isWidth) {
				currentTargetWidth = originalWidth;
			} else {
				currentTargetHeight = originalHeight;
			}
			Toast.makeText(this, R.string.toast_exceed_original, Toast.LENGTH_SHORT).show();
		} else {
			if (isWidth) {
				currentTargetWidth = inputValue;
			} else {
				currentTargetHeight = inputValue;
			}
		}

		updateSizeDisplay();
		cropImageView.updateTargetSize(currentTargetWidth, currentTargetHeight);
	}

	private void showTemplateBottomSheet() {
		if (originalBitmap == null) {
			Toast.makeText(this, R.string.toast_no_image, Toast.LENGTH_SHORT).show();
			return;
		}
		TemplateDialogs.showMenu(this, templateManager, TemplateManager.Mode.SINGLE,
				currentTargetWidth, currentTargetHeight, null, this::applyTemplate);
	}

	private void applyTemplate(Template template) {
		if (originalWidth < template.width || originalHeight < template.height) {
			Toast.makeText(this, R.string.toast_template_smaller_than_original, Toast.LENGTH_LONG).show();
			return;
		}
		currentTargetWidth = template.width;
		currentTargetHeight = template.height;
		updateSizeDisplay();
		cropImageView.updateTargetSize(currentTargetWidth, currentTargetHeight, template.anchor);
		Toast.makeText(this, getString(R.string.toast_template_applied,
				template.width, template.height), Toast.LENGTH_SHORT).show();
	}

	private void saveCroppedImage() {
		if (originalBitmap == null || loading) {
			Toast.makeText(this, R.string.toast_no_image, Toast.LENGTH_SHORT).show();
			return;
		}

		if (isBatchAdjustMode) {
			finishBatchAdjustWithConfirm();
			return;
		}

		if (saving) {
			return;
		}

		if (savePermission.ensure()) {
			performSave();
		}
	}

	private void performSave() {
		if (saving || originalBitmap == null) {
			return;
		}
		Bitmap cropped;
		try {
			cropped = cropImageView.cropToTargetSize();
		} catch (OutOfMemoryError e) {
			cropped = null;
		}
		if (cropped == null) {
			Toast.makeText(this, R.string.toast_save_failed, Toast.LENGTH_SHORT).show();
			return;
		}
		final Bitmap result = cropped;

		saving = true;
		updateSaveEnabled();

		final Context appContext = getApplicationContext();
		final ImageFormatUtil.Format format = detectedFormat;
		final String fileName = FileNaming.fileName(format.extension);
		AppExecutors.worker().execute(() -> {
			boolean success;
			try {
				success = MediaSaver.save(appContext, result, format, fileName);
			} catch (OutOfMemoryError e) {
				success = false;
			}
			final boolean ok = success;
			AppExecutors.runOnMain(() -> {
				Toast.makeText(appContext, ok ? R.string.toast_save_success : R.string.toast_save_failed,
						Toast.LENGTH_SHORT).show();
				if (!isDestroyed()) {
					saving = false;
					updateSaveEnabled();
				}
			});
		});
	}

	private void finishBatchAdjustWithConfirm() {
		Intent result = new Intent();
		result.putExtra(EXTRA_RESULT_ORIGIN_X, cropImageView.getCropOriginX());
		result.putExtra(EXTRA_RESULT_ORIGIN_Y, cropImageView.getCropOriginY());
		result.putExtra(EXTRA_RESULT_TARGET_WIDTH, currentTargetWidth);
		result.putExtra(EXTRA_RESULT_TARGET_HEIGHT, currentTargetHeight);
		setResult(RESULT_OK, result);
		finish();
	}

	private void finishBatchAdjustWithReset() {
		Intent result = new Intent();
		result.putExtra(EXTRA_RESULT_RESET, true);
		setResult(RESULT_OK, result);
		finish();
	}
}

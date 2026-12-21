package Pix.Splice;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.IntentCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class BatchActivity extends AppCompatActivity {

	public static final String EXTRA_IMAGE_URIS = "extra_image_uris";

	private static final String STATE_URIS = "state_uris";
	private static final String STATE_ADJUSTED = "state_adjusted";
	private static final String STATE_ORIGIN_X = "state_origin_x";
	private static final String STATE_ORIGIN_Y = "state_origin_y";
	private static final String STATE_TARGET_WIDTH = "state_target_width";
	private static final String STATE_TARGET_HEIGHT = "state_target_height";
	private static final String STATE_ANCHOR_KEY = "state_anchor_key";
	private static final String STATE_PENDING_ADJUST = "state_pending_adjust";

	private static final int GRID_TARGET_COLUMN_WIDTH_DP = 100;
	private static final int GRID_MIN_SPAN_COUNT = 3;
	private static final int THUMBNAIL_EDGE_DP = 120;

	private final List<BatchItem> items = new ArrayList<>();
	private BatchImageAdapter adapter;
	private TextView tvSelectedCount;
	private EditText etBatchWidthValue;
	private EditText etBatchHeightValue;
	private TextView btnAnchor;

	private int targetWidth = 0;
	private int targetHeight = 0;
	private CropAnchor targetAnchor = CropAnchor.CENTER;

	private TemplateManager templateManager;
	private ThumbnailLoader thumbnailLoader;

	private int pendingAdjustPosition = -1;

	private RecyclerView rvBatchImages;
	private GridLayoutManager gridLayoutManager;

	private int sizesLoading = 0;

	private boolean processing = false;
	private volatile boolean cancelRequested = false;

	private AlertDialog progressDialog;
	private ProgressBar progressBar;
	private TextView progressText;

	private final ImagePicker addImagesPicker = new ImagePicker(this, true, this::onImagesPicked);

	private final ActivityResultLauncher<Intent> adjustLauncher =
			registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
					result -> handleAdjustResult(result.getResultCode(), result.getData()));

	private final SavePermission savePermission = new SavePermission(this, this::processBatch);

	private static final class Job {
		final Uri uri;
		final boolean adjusted;
		final int originX;
		final int originY;

		Job(BatchItem item) {
			this.uri = item.uri;
			this.adjusted = item.individuallyAdjusted;
			this.originX = item.adjustedOriginX;
			this.originY = item.adjustedOriginY;
		}
	}

	@Override
	protected void onCreate(@Nullable Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setContentView(R.layout.activity_batch);

		ImmersiveStatusBar.apply(this, !ThemeMode.isCurrentlyDark(this));
		applyTopInsetPadding();

		templateManager = new TemplateManager(this);
		thumbnailLoader = new ThumbnailLoader(this,
				Math.round(THUMBNAIL_EDGE_DP * getResources().getDisplayMetrics().density));

		View btnBack = findViewById(R.id.btnBatchBack);
		tvSelectedCount = findViewById(R.id.tvBatchSelectedCount);
		etBatchWidthValue = findViewById(R.id.etBatchWidthValue);
		etBatchHeightValue = findViewById(R.id.etBatchHeightValue);
		btnAnchor = findViewById(R.id.btnBatchAnchor);
		Button btnTemplate = findViewById(R.id.btnBatchTemplate);
		Button btnSave = findViewById(R.id.btnBatchSave);

		rvBatchImages = findViewById(R.id.rvBatchImages);
		gridLayoutManager = new GridLayoutManager(this, computeAdaptiveSpanCount());
		rvBatchImages.setLayoutManager(gridLayoutManager);
		rvBatchImages.setEdgeEffectFactory(new BounceEdgeEffectFactory());
		adapter = new BatchImageAdapter(items, (item, position) -> openIndividualAdjust(item, position));
		adapter.setThumbnailLoader(thumbnailLoader);
		adapter.setOnAddClickListener(this::pickImages);
		adapter.setOnDeleteClickListener((item, position) -> removeItem(position));
		rvBatchImages.setAdapter(adapter);

		btnBack.setOnClickListener(v -> finish());
		btnTemplate.setOnClickListener(v -> showTemplateBottomSheet());
		btnAnchor.setOnClickListener(v -> showAnchorPickerDialog());
		btnSave.setOnClickListener(v -> startBatchProcessWithPermissionCheck());

		setupInlineBatchSizeInput();

		findViewById(R.id.batchRootLayout).setOnClickListener(v -> adapter.clearDeletableState());

		View batchBottomBar = findViewById(R.id.batchBottomBar);
		KeyboardInsetHelper.track(batchBottomBar);

		if (savedInstanceState != null && restoreFromState(savedInstanceState)) {
			updateSelectedCount();
			updateTargetSizeDisplay();
			updateAnchorDisplay();
			adapter.notifyDataSetChanged();
			loadSizesAsync(false);
		} else {
			updateSelectedCount();
			updateTargetSizeDisplay();
			updateAnchorDisplay();
			loadInitialImagesFromIntent();
		}
	}

	@Override
	protected void onSaveInstanceState(@NonNull Bundle outState) {
		super.onSaveInstanceState(outState);
		if (items.isEmpty()) {
			return;
		}
		int n = items.size();
		ArrayList<Uri> uris = new ArrayList<>(n);
		boolean[] adjusted = new boolean[n];
		int[] originX = new int[n];
		int[] originY = new int[n];
		for (int i = 0; i < n; i++) {
			BatchItem item = items.get(i);
			uris.add(item.uri);
			adjusted[i] = item.individuallyAdjusted;
			originX[i] = item.adjustedOriginX;
			originY[i] = item.adjustedOriginY;
		}
		outState.putParcelableArrayList(STATE_URIS, uris);
		outState.putBooleanArray(STATE_ADJUSTED, adjusted);
		outState.putIntArray(STATE_ORIGIN_X, originX);
		outState.putIntArray(STATE_ORIGIN_Y, originY);
		outState.putInt(STATE_TARGET_WIDTH, targetWidth);
		outState.putInt(STATE_TARGET_HEIGHT, targetHeight);
		outState.putString(STATE_ANCHOR_KEY, targetAnchor.key);
		outState.putInt(STATE_PENDING_ADJUST, pendingAdjustPosition);
	}

	private boolean restoreFromState(@NonNull Bundle state) {
		ArrayList<Uri> uris = state.getParcelableArrayList(STATE_URIS);
		if (uris == null || uris.isEmpty()) {
			return false;
		}
		boolean[] adjusted = state.getBooleanArray(STATE_ADJUSTED);
		int[] originX = state.getIntArray(STATE_ORIGIN_X);
		int[] originY = state.getIntArray(STATE_ORIGIN_Y);
		items.clear();
		for (int i = 0; i < uris.size(); i++) {
			BatchItem item = new BatchItem(uris.get(i));
			if (adjusted != null && originX != null && originY != null
					&& i < adjusted.length && i < originX.length && i < originY.length && adjusted[i]) {
				item.applyAdjustment(originX[i], originY[i]);
			}
			items.add(item);
		}
		targetWidth = state.getInt(STATE_TARGET_WIDTH, 0);
		targetHeight = state.getInt(STATE_TARGET_HEIGHT, 0);
		targetAnchor = CropAnchor.fromKey(state.getString(STATE_ANCHOR_KEY));
		pendingAdjustPosition = state.getInt(STATE_PENDING_ADJUST, -1);
		return true;
	}

	@Override
	protected void onDestroy() {
		cancelRequested = true;
		if (progressDialog != null && progressDialog.isShowing()) {
			progressDialog.dismiss();
		}
		progressDialog = null;
		if (thumbnailLoader != null) {
			thumbnailLoader.clear();
		}
		super.onDestroy();
	}

	@Override
	public void onConfigurationChanged(@NonNull Configuration newConfig) {
		super.onConfigurationChanged(newConfig);
		updateGridSpanCount();
	}

	private void updateGridSpanCount() {
		if (gridLayoutManager == null) {
			return;
		}
		int spanCount = computeAdaptiveSpanCount();
		if (gridLayoutManager.getSpanCount() != spanCount) {
			gridLayoutManager.setSpanCount(spanCount);
			if (adapter != null) {
				adapter.notifyDataSetChanged();
			}
		}
	}

	private int computeAdaptiveSpanCount() {
		DisplayMetrics metrics = getResources().getDisplayMetrics();
		float availableWidthDp = metrics.widthPixels / metrics.density;
		int spanCount = Math.round(availableWidthDp / GRID_TARGET_COLUMN_WIDTH_DP);
		return Math.max(GRID_MIN_SPAN_COUNT, spanCount);
	}

	private void applyTopInsetPadding() {
		View root = findViewById(R.id.batchRootLayout);
		if (root == null) {
			return;
		}
		ImmersiveStatusBar.applyInsetsPadding(root);
	}

	private void loadInitialImagesFromIntent() {
		List<Uri> uris = IntentCompat.getParcelableArrayListExtra(getIntent(), EXTRA_IMAGE_URIS, Uri.class);
		if (uris == null || uris.isEmpty()) {
			return;
		}
		items.clear();
		for (Uri uri : uris) {
			items.add(new BatchItem(uri));
		}
		adapter.notifyDataSetChanged();
		updateSelectedCount();
		loadSizesAsync(true);
	}

	private void pickImages() {
		addImagesPicker.launch();
	}

	private void onImagesPicked(List<Uri> uris) {
		if (uris == null || uris.isEmpty()) {
			return;
		}
		int insertStart = items.size();
		for (Uri uri : uris) {
			items.add(new BatchItem(uri));
		}
		adapter.notifyItemRangeInserted(insertStart, uris.size());
		updateSelectedCount();
		loadSizesAsync(true);
	}

	private void removeItem(int position) {
		if (position < 0 || position >= items.size()) {
			return;
		}
		items.remove(position);
		adapter.notifyItemRemoved(position);
		updateSelectedCount();
		if (items.isEmpty()) {
			targetWidth = 0;
			targetHeight = 0;
			targetAnchor = CropAnchor.CENTER;
			updateTargetSizeDisplay();
			updateAnchorDisplay();
		}
	}

	private void updateSelectedCount() {
		tvSelectedCount.setText(getString(R.string.batch_selected_count, items.size()));
	}

	private void updateTargetSizeDisplay() {
		etBatchWidthValue.setText(String.valueOf(targetWidth));
		etBatchHeightValue.setText(String.valueOf(targetHeight));
	}

	private void updateAnchorDisplay() {
		btnAnchor.setText(getString(targetAnchor.labelResId()));
	}

	private void clearAllAdjustments() {
		for (BatchItem item : items) {
			item.clearAdjustment();
		}
		adapter.notifyItemRangeChanged(0, items.size());
	}

	private void loadSizesAsync(final boolean applyDefaultWhenDone) {
		final List<BatchItem> pending = new ArrayList<>();
		for (BatchItem item : items) {
			if (!item.hasSize()) {
				pending.add(item);
			}
		}
		if (pending.isEmpty()) {
			if (applyDefaultWhenDone) {
				applyDefaultTemplateOrMinimumSize();
			}
			return;
		}

		sizesLoading++;
		final Context appContext = getApplicationContext();
		AppExecutors.worker().execute(() -> {
			for (BatchItem item : pending) {
				int[] bounds = ImageDecodeUtil.decodeBounds(appContext, item.uri);
				if (bounds != null) {
					item.width = bounds[0];
					item.height = bounds[1];
				}
			}
			AppExecutors.runOnMain(() -> {
				if (isDestroyed()) {
					return;
				}
				sizesLoading--;
				if (applyDefaultWhenDone) {
					applyDefaultTemplateOrMinimumSize();
				}
			});
		});
	}

	private void applyDefaultTemplateOrMinimumSize() {
		if (items.isEmpty()) {
			return;
		}

		Template defaultTemplate = templateManager.getDefault(TemplateManager.Mode.BATCH);
		if (defaultTemplate != null) {
			if (allItemsAtLeast(defaultTemplate.width, defaultTemplate.height)) {
				targetWidth = defaultTemplate.width;
				targetHeight = defaultTemplate.height;
				targetAnchor = defaultTemplate.anchor;
				updateTargetSizeDisplay();
				updateAnchorDisplay();
				return;
			}
			Toast.makeText(this, R.string.toast_template_smaller_than_original, Toast.LENGTH_LONG).show();
		}

		int[] minSize = computeMinimumSize();
		if (minSize != null) {
			targetWidth = minSize[0];
			targetHeight = minSize[1];
			targetAnchor = CropAnchor.CENTER;
			updateTargetSizeDisplay();
			updateAnchorDisplay();
		}
	}

	private int[] computeMinimumSize() {
		int minWidth = Integer.MAX_VALUE;
		int minHeight = Integer.MAX_VALUE;
		boolean found = false;

		for (BatchItem item : items) {
			if (!item.hasSize()) {
				continue;
			}
			found = true;
			minWidth = Math.min(minWidth, item.width);
			minHeight = Math.min(minHeight, item.height);
		}

		if (!found) {
			return null;
		}
		return new int[]{minWidth, minHeight};
	}

	private boolean allItemsAtLeast(int w, int h) {
		for (BatchItem item : items) {
			if (!item.hasSize() || item.width < w || item.height < h) {
				return false;
			}
		}
		return true;
	}

	private void openIndividualAdjust(BatchItem item, int position) {
		if (sizesLoading > 0) {
			return;
		}
		if (!item.hasSize() || item.width < targetWidth || item.height < targetHeight) {
			Toast.makeText(this, R.string.toast_template_smaller_than_original, Toast.LENGTH_LONG).show();
			return;
		}

		pendingAdjustPosition = position;

		Intent intent = new Intent(this, EditActivity.class);
		intent.putExtra(EditActivity.EXTRA_BATCH_ADJUST_MODE, true);
		intent.putExtra(EditActivity.EXTRA_IMAGE_URI, item.uri);
		ImagePicker.attachGrants(intent, java.util.Collections.singletonList(item.uri));
		intent.putExtra(EditActivity.EXTRA_TARGET_WIDTH, targetWidth);
		intent.putExtra(EditActivity.EXTRA_TARGET_HEIGHT, targetHeight);
		intent.putExtra(EditActivity.EXTRA_HAS_ADJUSTMENT, item.individuallyAdjusted);
		if (item.individuallyAdjusted) {
			intent.putExtra(EditActivity.EXTRA_ORIGIN_X, item.adjustedOriginX);
			intent.putExtra(EditActivity.EXTRA_ORIGIN_Y, item.adjustedOriginY);
		} else {
			intent.putExtra(EditActivity.EXTRA_ANCHOR_KEY, targetAnchor.key);
		}
		adjustLauncher.launch(intent);
	}

	private void handleAdjustResult(int resultCode, @Nullable Intent data) {
		int position = pendingAdjustPosition;
		pendingAdjustPosition = -1;
		if (resultCode != RESULT_OK || data == null || position < 0 || position >= items.size()) {
			return;
		}
		BatchItem item = items.get(position);

		if (data.getBooleanExtra(EditActivity.EXTRA_RESULT_RESET, false)) {
			item.clearAdjustment();
			adapter.notifyItemChanged(position);
			Toast.makeText(this, R.string.toast_adjust_reset, Toast.LENGTH_SHORT).show();
			return;
		}

		int newWidth = data.getIntExtra(EditActivity.EXTRA_RESULT_TARGET_WIDTH, targetWidth);
		int newHeight = data.getIntExtra(EditActivity.EXTRA_RESULT_TARGET_HEIGHT, targetHeight);
		int originX = data.getIntExtra(EditActivity.EXTRA_RESULT_ORIGIN_X, 0);
		int originY = data.getIntExtra(EditActivity.EXTRA_RESULT_ORIGIN_Y, 0);

		if (newWidth != targetWidth || newHeight != targetHeight) {
			targetWidth = newWidth;
			targetHeight = newHeight;
			updateTargetSizeDisplay();
			for (BatchItem other : items) {
				other.clearAdjustment();
			}
			item.applyAdjustment(originX, originY);
			adapter.notifyItemRangeChanged(0, items.size());
		} else {
			item.applyAdjustment(originX, originY);
			adapter.notifyItemChanged(position);
		}
	}

	private void showTemplateBottomSheet() {
		if (items.isEmpty()) {
			Toast.makeText(this, R.string.toast_no_image, Toast.LENGTH_SHORT).show();
			return;
		}
		TemplateDialogs.showMenu(this, templateManager, TemplateManager.Mode.BATCH,
				targetWidth, targetHeight, targetAnchor, this::applyTemplate);
	}

	private void applyTemplate(Template template) {
		if (sizesLoading > 0) {
			return;
		}
		if (!items.isEmpty() && !allItemsAtLeast(template.width, template.height)) {
			Toast.makeText(this, R.string.toast_template_smaller_than_original, Toast.LENGTH_LONG).show();
			return;
		}
		targetWidth = template.width;
		targetHeight = template.height;
		targetAnchor = template.anchor;
		updateTargetSizeDisplay();
		updateAnchorDisplay();
		clearAllAdjustments();
		Toast.makeText(this, getString(R.string.toast_template_applied,
				template.width, template.height), Toast.LENGTH_SHORT).show();
	}

	private void setupInlineBatchSizeInput() {
		etBatchWidthValue.setOnFocusChangeListener((v, hasFocus) -> {
			if (!hasFocus) {
				commitBatchSizeInput(true);
			}
		});
		etBatchHeightValue.setOnFocusChangeListener((v, hasFocus) -> {
			if (!hasFocus) {
				commitBatchSizeInput(false);
			}
		});

		etBatchWidthValue.setOnEditorActionListener((v, actionId, event) -> {
			if (actionId == EditorInfo.IME_ACTION_NEXT) {
				commitBatchSizeInput(true);
				etBatchHeightValue.requestFocus();
				etBatchHeightValue.setSelection(etBatchHeightValue.getText().length());
				return true;
			}
			return false;
		});
		etBatchHeightValue.setOnEditorActionListener((v, actionId, event) -> {
			if (actionId == EditorInfo.IME_ACTION_DONE) {
				commitBatchSizeInput(false);
				etBatchHeightValue.clearFocus();
				UiUtil.hideKeyboard(this, etBatchHeightValue);
				return true;
			}
			return false;
		});
	}

	private void commitBatchSizeInput(boolean isWidth) {
		if (items.isEmpty()) {
			updateTargetSizeDisplay();
			return;
		}
		EditText field = isWidth ? etBatchWidthValue : etBatchHeightValue;
		String text = field.getText().toString().trim();
		if (TextUtils.isEmpty(text)) {
			updateTargetSizeDisplay();
			return;
		}
		int inputValue;
		try {
			inputValue = Integer.parseInt(text);
		} catch (NumberFormatException e) {
			updateTargetSizeDisplay();
			return;
		}
		if (inputValue <= 0) {
			updateTargetSizeDisplay();
			return;
		}

		int newWidth = isWidth ? inputValue : targetWidth;
		int newHeight = isWidth ? targetHeight : inputValue;
		boolean sizeChanged = newWidth != targetWidth || newHeight != targetHeight;

		targetWidth = newWidth;
		targetHeight = newHeight;
		updateTargetSizeDisplay();

		if (sizeChanged) {
			clearAllAdjustments();
		}
	}

	private void showAnchorPickerDialog() {
		if (items.isEmpty()) {
			Toast.makeText(this, R.string.toast_no_image, Toast.LENGTH_SHORT).show();
			return;
		}

		View view = LayoutInflater.from(this).inflate(R.layout.dialog_anchor_picker, null);
		final Dialog sheet = BottomSheetUtil.create(this, view);

		View anchorGrid = view.findViewById(R.id.anchorGrid);
		AnchorPickerBinder anchorPicker = new AnchorPickerBinder(anchorGrid);
		anchorPicker.setSelectedAnchor(targetAnchor);
		anchorPicker.setOnAnchorSelectedListener(anchor -> {
			targetAnchor = anchor;
			updateAnchorDisplay();
			clearAllAdjustments();
			sheet.dismiss();
		});

		sheet.show();
	}

	private void startBatchProcessWithPermissionCheck() {
		if (items.isEmpty()) {
			Toast.makeText(this, R.string.toast_no_image, Toast.LENGTH_SHORT).show();
			return;
		}
		if (processing || sizesLoading > 0) {
			return;
		}
		if (savePermission.ensure()) {
			processBatch();
		}
	}

	private void processBatch() {
		if (processing || items.isEmpty()) {
			return;
		}
		processing = true;
		cancelRequested = false;

		final List<Job> jobs = new ArrayList<>(items.size());
		for (BatchItem item : items) {
			jobs.add(new Job(item));
		}
		final int total = jobs.size();
		final int tw = targetWidth;
		final int th = targetHeight;
		final CropAnchor anchor = targetAnchor;
		final String batchTimestamp = FileNaming.nextUniqueTimestamp();
		final Context appContext = getApplicationContext();

		showProgressDialog(total);

		AppExecutors.worker().execute(() -> {
			int success = 0;
			int fail = 0;
			for (int i = 0; i < total; i++) {
				if (cancelRequested) {
					break;
				}
				updateProgress(i, total);
				if (processOne(appContext, jobs.get(i), tw, th, anchor, batchTimestamp, i)) {
					success++;
				} else {
					fail++;
				}
			}
			final int doneSuccess = success;
			final int doneFail = fail;
			final boolean cancelled = doneSuccess + doneFail < total;
			AppExecutors.runOnMain(() -> {
				Toast.makeText(appContext,
						cancelled
								? appContext.getString(R.string.toast_batch_cancelled, doneSuccess, doneFail)
								: appContext.getString(R.string.toast_batch_done, doneSuccess, doneFail),
						Toast.LENGTH_LONG).show();
				if (!isDestroyed()) {
					processing = false;
					dismissProgressDialog();
				}
			});
		});
	}

	private boolean processOne(Context appContext, Job job, int tw, int th, CropAnchor anchor,
			String batchTimestamp, int index) {
		Bitmap bitmap = null;
		Bitmap cropped = null;
		try {
			bitmap = ImageDecodeUtil.decode(appContext, job.uri);
			if (bitmap == null || bitmap.getWidth() < tw || bitmap.getHeight() < th) {
				return false;
			}
			ImageFormatUtil.Format format = ImageFormatUtil.detectFormat(appContext, job.uri);
			cropped = job.adjusted
					? cropAtOrigin(bitmap, tw, th, job.originX, job.originY)
					: cropToAnchoredTarget(bitmap, tw, th, anchor);
			String fileName = FileNaming.batchFileName(batchTimestamp, index, format.extension);
			return MediaSaver.save(appContext, cropped, format, fileName);
		} catch (IOException | RuntimeException | OutOfMemoryError e) {
			return false;
		} finally {
			if (cropped != null && cropped != bitmap) {
				cropped.recycle();
			}
			if (bitmap != null) {
				bitmap.recycle();
			}
		}
	}

	private Bitmap cropToAnchoredTarget(Bitmap source, int targetW, int targetH, CropAnchor anchor) {
		int[] origin = anchor.computeOrigin(source.getWidth(), source.getHeight(), targetW, targetH);
		return cropAtOrigin(source, targetW, targetH, origin[0], origin[1]);
	}

	private Bitmap cropAtOrigin(Bitmap source, int targetW, int targetH, int originX, int originY) {
		int left = Math.max(0, Math.min(originX, source.getWidth() - targetW));
		int top = Math.max(0, Math.min(originY, source.getHeight() - targetH));
		return Bitmap.createBitmap(source, left, top, targetW, targetH);
	}

	private void showProgressDialog(int total) {
		float density = getResources().getDisplayMetrics().density;
		int pad = Math.round(24 * density);

		LinearLayout box = new LinearLayout(this);
		box.setOrientation(LinearLayout.VERTICAL);
		box.setPadding(pad, pad / 2, pad, 0);

		progressText = new TextView(this);
		progressText.setText(getString(R.string.batch_progress_message, 1, total));
		box.addView(progressText, new LinearLayout.LayoutParams(
				LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

		progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
		progressBar.setMax(total);
		progressBar.setProgress(0);
		LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
				LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
		barParams.topMargin = Math.round(12 * density);
		box.addView(progressBar, barParams);

		progressDialog = new AlertDialog.Builder(this)
				.setTitle(R.string.batch_progress_title)
				.setView(box)
				.setCancelable(false)
				.setNegativeButton(R.string.dialog_cancel, (dialog, which) -> cancelRequested = true)
				.create();
		progressDialog.show();
	}

	private void updateProgress(final int doneCount, final int total) {
		AppExecutors.runOnMain(() -> {
			if (isDestroyed() || progressBar == null || progressText == null) {
				return;
			}
			progressBar.setProgress(doneCount);
			progressText.setText(getString(R.string.batch_progress_message, doneCount + 1, total));
		});
	}

	private void dismissProgressDialog() {
		if (progressDialog != null && progressDialog.isShowing()) {
			progressDialog.dismiss();
		}
		progressDialog = null;
		progressBar = null;
		progressText = null;
	}
}

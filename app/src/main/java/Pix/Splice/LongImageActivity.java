package Pix.Splice;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.IntentCompat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class LongImageActivity extends AppCompatActivity {

	public static final String EXTRA_IMAGE_URIS = "extra_long_image_uris";

	private static final String STATE_URIS = "state_uris";
	private static final String STATE_CROPS = "state_crops";
	private static final String STATE_DIRECTION = "state_direction";
	private static final String STATE_SHARP = "state_sharp";
	private static final String STATE_INDIVIDUAL_SCOPE = "state_individual_scope";

	private View sharpModeToggleContainer;
	private TextView tvSharpModeLabel;
	private View directionToggleContainer;
	private TextView tvDirectionLabel;
	private View cropScopeToggleContainer;
	private TextView tvCropScopeLabel;

	private ScrollView verticalScroll;
	private HorizontalScrollView horizontalScroll;
	private FrameLayout previewContainerVertical;
	private FrameLayout previewContainerHorizontal;
	private TextView tvEmpty;
	private ProgressBar savingProgress;

	private Button btnAdd;
	private Button btnReorder;
	private Button btnSave;

	private LongImageStripView stripView;

	private final List<LongImageItem> items = new ArrayList<>();
	private StitchDirection direction = StitchDirection.VERTICAL;
	private boolean sharpPixelMode = true;
	private boolean individualCropScope = true;
	private boolean reorderMode = false;

	private boolean saving = false;
	private int previewMarginPx = 0;

	private final ImagePicker addImagesPicker = new ImagePicker(this, true, this::onMoreImagesPicked);

	private final SavePermission savePermission = new SavePermission(this, this::performStitchAndSave);

	@Override
	protected void onCreate(@Nullable Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setContentView(R.layout.activity_long_image);

		ImmersiveStatusBar.apply(this, !ThemeMode.isCurrentlyDark(this));
		applyTopInsetPadding();
		bindViews();

		ArrayList<Uri> stateUris = null;
		int[] stateCrops = null;
		if (savedInstanceState != null) {
			stateUris = savedInstanceState.getParcelableArrayList(STATE_URIS);
			stateCrops = savedInstanceState.getIntArray(STATE_CROPS);
			String directionName = savedInstanceState.getString(STATE_DIRECTION);
			if (directionName != null) {
				try {
					direction = StitchDirection.valueOf(directionName);
				} catch (IllegalArgumentException ignored) {
				}
			}
			sharpPixelMode = savedInstanceState.getBoolean(STATE_SHARP, true);
			individualCropScope = savedInstanceState.getBoolean(STATE_INDIVIDUAL_SCOPE, true);
		}

		stripView = new LongImageStripView(this);
		stripView.setDirection(direction);
		stripView.setSharpPixelMode(sharpPixelMode);
		stripView.setIndividualCropScope(individualCropScope);
		attachStripViewToActiveContainer();
		setupStripViewListeners();

		setupToggles();
		setupBottomBar();

		List<Uri> initialUris = stateUris;
		if (initialUris == null || initialUris.isEmpty()) {
			stateCrops = null;
			initialUris = IntentCompat.getParcelableArrayListExtra(getIntent(), EXTRA_IMAGE_URIS, Uri.class);
		}
		if (initialUris == null || initialUris.isEmpty()) {
			Toast.makeText(this, R.string.toast_no_image_selected, Toast.LENGTH_SHORT).show();
			finish();
			return;
		}
		loadImages(initialUris, true, stateCrops);
	}

	@Override
	protected void onSaveInstanceState(@NonNull Bundle outState) {
		super.onSaveInstanceState(outState);
		outState.putString(STATE_DIRECTION, direction.name());
		outState.putBoolean(STATE_SHARP, sharpPixelMode);
		outState.putBoolean(STATE_INDIVIDUAL_SCOPE, individualCropScope);
		if (items.isEmpty()) {
			return;
		}
		ArrayList<Uri> uris = new ArrayList<>(items.size());
		int[] crops = new int[items.size() * 4];
		for (int i = 0; i < items.size(); i++) {
			LongImageItem item = items.get(i);
			uris.add(item.uri);
			crops[i * 4] = item.cropLeft;
			crops[i * 4 + 1] = item.cropTop;
			crops[i * 4 + 2] = item.cropRight;
			crops[i * 4 + 3] = item.cropBottom;
		}
		outState.putParcelableArrayList(STATE_URIS, uris);
		outState.putIntArray(STATE_CROPS, crops);
	}

	private void setupStripViewListeners() {
		stripView.setOnDeleteRequestListener(index -> {
			if (index < 0 || index >= items.size()) {
				return;
			}
			items.remove(index);
			if (items.isEmpty()) {
				Toast.makeText(this, R.string.toast_no_image_selected, Toast.LENGTH_SHORT).show();
				finish();
				return;
			}
			refreshPreview();
		});

		stripView.setOnReorderChangeListener(() -> {
			items.clear();
			items.addAll(stripView.getItems());
		});
	}

	private void applyTopInsetPadding() {
		View root = findViewById(R.id.longImageRootLayout);
		if (root == null) {
			return;
		}
		ImmersiveStatusBar.applyInsetsPadding(root);
	}

	private void bindViews() {
		sharpModeToggleContainer = findViewById(R.id.sharpModeToggleContainer);
		tvSharpModeLabel = findViewById(R.id.tvSharpModeLabel);
		directionToggleContainer = findViewById(R.id.directionToggleContainer);
		tvDirectionLabel = findViewById(R.id.tvDirectionLabel);
		cropScopeToggleContainer = findViewById(R.id.cropScopeToggleContainer);
		tvCropScopeLabel = findViewById(R.id.tvCropScopeLabel);

		verticalScroll = findViewById(R.id.longImageVerticalScroll);
		horizontalScroll = findViewById(R.id.longImageHorizontalScroll);
		previewContainerVertical = findViewById(R.id.longImagePreviewContainerVertical);
		previewContainerHorizontal = findViewById(R.id.longImagePreviewContainerHorizontal);
		tvEmpty = findViewById(R.id.tvLongImageEmpty);
		savingProgress = findViewById(R.id.longImageSavingProgress);

		previewMarginPx = LongImageStripView.capsuleWidthPx(this);
		applyPreviewPadding(previewMarginPx + toggleBarBottomInScroll());
		View.OnLayoutChangeListener toggleLayoutListener = (v, l, t, r, b, ol, ot, or, ob) -> {
			if (b != ob || t != ot) {
				applyPreviewPadding(previewMarginPx + toggleBarBottomInScroll());
			}
		};
		sharpModeToggleContainer.addOnLayoutChangeListener(toggleLayoutListener);
		directionToggleContainer.addOnLayoutChangeListener(toggleLayoutListener);
		cropScopeToggleContainer.addOnLayoutChangeListener(toggleLayoutListener);

		btnAdd = findViewById(R.id.btnStitchAdd);
		btnReorder = findViewById(R.id.btnStitchReorder);
		btnSave = findViewById(R.id.btnStitchSave);
	}

	private int toggleBarBottomInScroll() {
		int bottom = Math.max(sharpModeToggleContainer.getBottom(),
				Math.max(directionToggleContainer.getBottom(), cropScopeToggleContainer.getBottom()));
		return Math.max(0, bottom - verticalScroll.getTop());
	}

	private void applyPreviewPadding(int top) {
		int m = previewMarginPx;
		if (verticalScroll.getPaddingTop() != top) {
			verticalScroll.setPadding(m, top, m, m);
			horizontalScroll.setPadding(m, top, m, m);
		} else if (verticalScroll.getPaddingLeft() != m) {
			verticalScroll.setPadding(m, top, m, m);
			horizontalScroll.setPadding(m, top, m, m);
		}
	}

	private void setupToggles() {
		updateSharpModeLabel();
		sharpModeToggleContainer.setOnClickListener(v -> {
			sharpPixelMode = !sharpPixelMode;
			updateSharpModeLabel();
			stripView.setSharpPixelMode(sharpPixelMode);
		});

		updateDirectionLabel();
		directionToggleContainer.setOnClickListener(v -> {
			direction = direction.toggle();
			for (LongImageItem item : items) {
				item.clearCrop();
			}
			updateDirectionLabel();
			stripView.setDirection(direction);
			switchScrollContainerForDirection();
		});

		updateCropScopeLabel();
		cropScopeToggleContainer.setOnClickListener(v -> {
			individualCropScope = !individualCropScope;
			updateCropScopeLabel();
			stripView.setIndividualCropScope(individualCropScope);
		});
	}

	private void updateSharpModeLabel() {
		tvSharpModeLabel.setText(sharpPixelMode ? R.string.sharp_pixel_toggle_on : R.string.sharp_pixel_toggle_off);
	}

	private void updateDirectionLabel() {
		tvDirectionLabel.setText(direction.labelResId());
	}

	private void updateCropScopeLabel() {
		tvCropScopeLabel.setText(individualCropScope
				? R.string.stitch_crop_scope_individual
				: R.string.stitch_crop_scope_overall);
	}

	private void switchScrollContainerForDirection() {
		attachStripViewToActiveContainer();
		boolean hasImages = !items.isEmpty();
		verticalScroll.setVisibility(hasImages && direction == StitchDirection.VERTICAL ? View.VISIBLE : View.GONE);
		horizontalScroll.setVisibility(hasImages && direction == StitchDirection.HORIZONTAL ? View.VISIBLE : View.GONE);
	}

	private void attachStripViewToActiveContainer() {
		FrameLayout targetContainer = direction == StitchDirection.VERTICAL
				? previewContainerVertical : previewContainerHorizontal;

		Object currentParent = stripView.getParent();
		if (currentParent instanceof FrameLayout && currentParent != targetContainer) {
			((FrameLayout) currentParent).removeView(stripView);
		}

		FrameLayout.LayoutParams params = direction == StitchDirection.VERTICAL
				? new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT)
				: new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.MATCH_PARENT);

		if (stripView.getParent() != targetContainer) {
			targetContainer.addView(stripView, params);
		} else {
			stripView.setLayoutParams(params);
		}
	}

	private void setupBottomBar() {
		btnAdd.setOnClickListener(v -> pickMoreImages());
		btnReorder.setOnClickListener(v -> toggleReorderMode());
		btnSave.setOnClickListener(v -> onSaveClicked());
	}

	private void toggleReorderMode() {
		reorderMode = !reorderMode;
		stripView.setReorderMode(reorderMode);
		btnReorder.setText(reorderMode ? R.string.btn_stitch_exit_reorder : R.string.btn_stitch_reorder);

		sharpModeToggleContainer.setEnabled(!reorderMode);
		directionToggleContainer.setEnabled(!reorderMode);
		cropScopeToggleContainer.setEnabled(!reorderMode);
	}

	private void pickMoreImages() {
		addImagesPicker.launch();
	}

	private void onMoreImagesPicked(List<Uri> uris) {
		if (uris == null || uris.isEmpty()) {
			Toast.makeText(this, R.string.toast_no_image_selected, Toast.LENGTH_SHORT).show();
			return;
		}
		loadImages(uris, false, null);
	}

	private void loadImages(final List<Uri> uris, final boolean replaceExisting, @Nullable final int[] crops) {
		showLoading(true);
		final Context appContext = getApplicationContext();
		final List<Uri> uriSnapshot = new ArrayList<>(uris);
		AppExecutors.worker().execute(() -> {
			final List<LongImageItem> decoded = new ArrayList<>();
			boolean outOfMemory = false;
			for (int i = 0; i < uriSnapshot.size(); i++) {
				Uri uri = uriSnapshot.get(i);
				try {
					Bitmap bitmap = ImageDecodeUtil.decode(appContext, uri);
					if (bitmap != null) {
						LongImageItem item = new LongImageItem(uri, bitmap);
						applyRestoredCrop(item, crops, i);
						decoded.add(item);
					}
				} catch (OutOfMemoryError e) {
					outOfMemory = true;
					break;
				} catch (IOException | RuntimeException ignored) {
				}
			}
			final boolean oom = outOfMemory;

			AppExecutors.runOnMain(() -> {
				if (isDestroyed() || isFinishing()) {
					return;
				}
				showLoading(false);
				if (oom) {
					Toast.makeText(this, R.string.toast_image_too_large, Toast.LENGTH_LONG).show();
				}
				if (replaceExisting) {
					items.clear();
				}
				items.addAll(decoded);

				if (items.isEmpty()) {
					Toast.makeText(this, R.string.toast_no_image_selected, Toast.LENGTH_SHORT).show();
					if (replaceExisting) {
						finish();
					}
					return;
				}
				if (items.size() < 2 && replaceExisting) {
					Toast.makeText(this, R.string.toast_stitch_min_images, Toast.LENGTH_LONG).show();
				}
				refreshPreview();
			});
		});
	}

	private static void applyRestoredCrop(LongImageItem item, @Nullable int[] crops, int index) {
		if (crops == null || index * 4 + 3 >= crops.length) {
			return;
		}
		int left = Math.max(0, crops[index * 4]);
		int top = Math.max(0, crops[index * 4 + 1]);
		int right = Math.max(0, crops[index * 4 + 2]);
		int bottom = Math.max(0, crops[index * 4 + 3]);
		if (left + right >= item.bitmap.getWidth() || top + bottom >= item.bitmap.getHeight()) {
			return;
		}
		item.cropLeft = left;
		item.cropTop = top;
		item.cropRight = right;
		item.cropBottom = bottom;
	}

	private void showLoading(boolean loading) {
		savingProgress.setVisibility(loading ? View.VISIBLE : View.GONE);
	}

	private void refreshPreview() {
		boolean hasImages = !items.isEmpty();
		tvEmpty.setVisibility(hasImages ? View.GONE : View.VISIBLE);
		verticalScroll.setVisibility(hasImages && direction == StitchDirection.VERTICAL ? View.VISIBLE : View.GONE);
		horizontalScroll.setVisibility(hasImages && direction == StitchDirection.HORIZONTAL ? View.VISIBLE : View.GONE);
		stripView.setItems(items);
	}

	private void onSaveClicked() {
		if (saving) {
			return;
		}
		if (items.size() < 2) {
			Toast.makeText(this, R.string.toast_stitch_min_images, Toast.LENGTH_LONG).show();
			return;
		}

		if (savePermission.ensure()) {
			performStitchAndSave();
		}
	}

	private void performStitchAndSave() {
		if (saving) {
			return;
		}
		saving = true;
		setSavingUiEnabled(false);
		Toast.makeText(this, R.string.toast_stitch_saving, Toast.LENGTH_SHORT).show();

		final StitchDirection savedDirection = direction;
		final List<LongImageItem> snapshot = new ArrayList<>(items);
		final Context appContext = getApplicationContext();

		AppExecutors.worker().execute(() -> {
			boolean success = false;
			Bitmap result = null;
			try {
				result = stitchImages(snapshot, savedDirection);
				if (result != null) {
					success = MediaSaver.save(appContext, result, ImageFormatUtil.Format.PNG,
							FileNaming.fileName(ImageFormatUtil.Format.PNG.extension));
				}
			} catch (OutOfMemoryError | RuntimeException e) {
				success = false;
			} finally {
				if (result != null && !result.isRecycled()) {
					result.recycle();
				}
			}

			final boolean finalSuccess = success;
			AppExecutors.runOnMain(() -> {
				Toast.makeText(appContext,
						finalSuccess ? R.string.toast_stitch_save_success : R.string.toast_save_failed,
						Toast.LENGTH_SHORT).show();
				if (isDestroyed() || isFinishing()) {
					return;
				}
				saving = false;
				setSavingUiEnabled(true);
				if (finalSuccess) {
					finish();
				}
			});
		});
	}

	private void setSavingUiEnabled(boolean enabled) {
		savingProgress.setVisibility(enabled ? View.GONE : View.VISIBLE);
		btnSave.setEnabled(enabled);
		btnAdd.setEnabled(enabled);
		btnReorder.setEnabled(enabled);
		directionToggleContainer.setEnabled(enabled);
		sharpModeToggleContainer.setEnabled(enabled);
		cropScopeToggleContainer.setEnabled(enabled);
		stripView.setEditingEnabled(enabled);
	}

	private Bitmap stitchImages(List<LongImageItem> sourceItems, StitchDirection stitchDirection) {
		final boolean vertical = stitchDirection == StitchDirection.VERTICAL;
		final int n = sourceItems.size();

		int unified = 0;
		for (LongImageItem item : sourceItems) {
			unified = Math.max(unified, vertical ? item.effectiveWidth() : item.effectiveHeight());
		}
		if (unified <= 0) {
			return null;
		}

		int[] lengths = new int[n];
		long total = 0;
		for (int i = 0; i < n; i++) {
			LongImageItem item = sourceItems.get(i);
			int w = item.effectiveWidth();
			int h = item.effectiveHeight();
			if (w <= 0 || h <= 0) {
				lengths[i] = 0;
				continue;
			}
			float ratio = vertical ? (h / (float) w) : (w / (float) h);
			lengths[i] = Math.max(1, Math.round(unified * ratio));
			total += lengths[i];
		}
		if (total <= 0 || total > Integer.MAX_VALUE) {
			return null;
		}

		Bitmap canvasBitmap = vertical
				? Bitmap.createBitmap(unified, (int) total, Bitmap.Config.ARGB_8888)
				: Bitmap.createBitmap((int) total, unified, Bitmap.Config.ARGB_8888);

		try {
			int cursor = 0;
			for (int i = 0; i < n; i++) {
				if (lengths[i] <= 0) {
					continue;
				}
				LongImageItem item = sourceItems.get(i);
				if (vertical) {
					ImageScaler.scaleInto(item.bitmap, item.cropLeft, item.cropTop,
							item.effectiveWidth(), item.effectiveHeight(),
							canvasBitmap, 0, cursor, unified, lengths[i]);
				} else {
					ImageScaler.scaleInto(item.bitmap, item.cropLeft, item.cropTop,
							item.effectiveWidth(), item.effectiveHeight(),
							canvasBitmap, cursor, 0, lengths[i], unified);
				}
				cursor += lengths[i];
			}
		} catch (OutOfMemoryError | RuntimeException e) {
			canvasBitmap.recycle();
			throw e;
		}
		return canvasBitmap;
	}
}

package Pix.Splice;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {

	private ImageButton btnThemeToggle;

	private final ImagePicker singlePicker = new ImagePicker(this, false, this::onSingleImagePicked);
	private final ImagePicker batchPicker = new ImagePicker(this, true, this::onBatchImagesPicked);
	private final ImagePicker longImagePicker = new ImagePicker(this, true, this::onLongImagesPicked);
	private final ImagePicker upscalePicker = new ImagePicker(this, false, this::onUpscaleImagePicked);

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setContentView(R.layout.activity_main);

		ImmersiveStatusBar.apply(this, true);
		applyTopInsetPadding();
		applyHomeNavigationBarColor();

		LinearLayout cardModeSingle = findViewById(R.id.cardModeSingle);
		LinearLayout cardModeBatch = findViewById(R.id.cardModeBatch);
		LinearLayout cardModeLongImage = findViewById(R.id.cardModeLongImage);
		LinearLayout cardModeUpscale = findViewById(R.id.cardModeUpscale);
		btnThemeToggle = findViewById(R.id.btnThemeToggle);

		cardModeSingle.setOnClickListener(v -> singlePicker.launch());
		cardModeBatch.setOnClickListener(v -> batchPicker.launch());
		cardModeLongImage.setOnClickListener(v -> longImagePicker.launch());
		cardModeUpscale.setOnClickListener(v -> upscalePicker.launch());

		btnThemeToggle.setOnClickListener(v -> toggleTheme());
		updateThemeToggleIcon();
	}

	@Override
	protected void onResume() {
		super.onResume();
		updateThemeToggleIcon();
	}

	private void applyTopInsetPadding() {
		View root = findViewById(R.id.mainRootLayout);
		if (root == null) {
			return;
		}
		ImmersiveStatusBar.applyInsetsPadding(root);
	}

	private void applyHomeNavigationBarColor() {
		int color = androidx.core.content.ContextCompat.getColor(this, R.color.homeBackground);
		if (android.os.Build.VERSION.SDK_INT < 35) {
			getWindow().setNavigationBarColor(color);
		}
	}

	private void toggleTheme() {
		ThemeMode.toggle(this);
		updateThemeToggleIcon();
	}

	private void updateThemeToggleIcon() {
		boolean isDark = ThemeMode.isCurrentlyDark(this);
		btnThemeToggle.setImageResource(isDark ? R.drawable.ic_theme_moon : R.drawable.ic_theme_sun);
	}

	private void onSingleImagePicked(List<Uri> uris) {
		if (uris == null || uris.isEmpty()) {
			Toast.makeText(this, R.string.toast_no_image_selected, Toast.LENGTH_SHORT).show();
			return;
		}
		Intent editIntent = new Intent(this, EditActivity.class);
		editIntent.putExtra(EditActivity.EXTRA_IMAGE_URI, uris.get(0));
		ImagePicker.attachGrants(editIntent, uris.subList(0, 1));
		startActivity(editIntent);
	}

	private void onBatchImagesPicked(List<Uri> uris) {
		if (uris == null || uris.isEmpty()) {
			Toast.makeText(this, R.string.toast_no_image_selected, Toast.LENGTH_SHORT).show();
			return;
		}
		Intent batchIntent = new Intent(this, BatchActivity.class);
		batchIntent.putParcelableArrayListExtra(BatchActivity.EXTRA_IMAGE_URIS, new ArrayList<>(uris));
		ImagePicker.attachGrants(batchIntent, uris);
		startActivity(batchIntent);
	}

	private void onLongImagesPicked(List<Uri> uris) {
		if (uris == null || uris.isEmpty()) {
			Toast.makeText(this, R.string.toast_no_image_selected, Toast.LENGTH_SHORT).show();
			return;
		}
		Intent longImageIntent = new Intent(this, LongImageActivity.class);
		longImageIntent.putParcelableArrayListExtra(LongImageActivity.EXTRA_IMAGE_URIS, new ArrayList<>(uris));
		ImagePicker.attachGrants(longImageIntent, uris);
		startActivity(longImageIntent);
	}

	private void onUpscaleImagePicked(List<Uri> uris) {
		if (uris == null || uris.isEmpty()) {
			Toast.makeText(this, R.string.toast_no_image_selected, Toast.LENGTH_SHORT).show();
			return;
		}
		Intent upscaleIntent = new Intent(this, UpscaleActivity.class);
		upscaleIntent.putExtra(UpscaleActivity.EXTRA_IMAGE_URI, uris.get(0));
		ImagePicker.attachGrants(upscaleIntent, uris.subList(0, 1));
		startActivity(upscaleIntent);
	}
}

package Pix.Splice;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;

import java.util.Collections;
import java.util.List;

public final class ImagePicker {

	public interface Callback {
		void onPicked(List<Uri> uris);
	}

	private final ComponentActivity activity;
	private final ActivityResultLauncher<PickVisualMediaRequest> launcher;

	public ImagePicker(ComponentActivity activity, boolean multiple, Callback callback) {
		this.activity = activity;
		if (multiple) {
			this.launcher = activity.registerForActivityResult(
					new ActivityResultContracts.PickMultipleVisualMedia(), callback::onPicked);
		} else {
			this.launcher = activity.registerForActivityResult(
					new ActivityResultContracts.PickVisualMedia(),
					uri -> callback.onPicked(uri == null
							? Collections.<Uri>emptyList()
							: Collections.singletonList(uri)));
		}
	}

	public void launch() {
		PickVisualMediaRequest request = new PickVisualMediaRequest.Builder()
				.setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
				.build();
		try {
			launcher.launch(request);
		} catch (ActivityNotFoundException e) {
			Toast.makeText(activity, R.string.toast_picker_unavailable, Toast.LENGTH_SHORT).show();
		}
	}

	public static void attachGrants(Intent intent, List<Uri> uris) {
		if (uris == null || uris.isEmpty()) {
			return;
		}
		ClipData clip = ClipData.newRawUri("images", uris.get(0));
		for (int i = 1; i < uris.size(); i++) {
			clip.addItem(new ClipData.Item(uris.get(i)));
		}
		intent.setClipData(clip);
		intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
	}
}

package Pix.Splice;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;

public final class SavePermission {

	private final ComponentActivity activity;
	private final ActivityResultLauncher<String> launcher;

	public SavePermission(ComponentActivity activity, Runnable onGranted) {
		this.activity = activity;
		this.launcher = activity.registerForActivityResult(
				new ActivityResultContracts.RequestPermission(), granted -> {
					if (granted) {
						onGranted.run();
					} else {
						Toast.makeText(activity, R.string.toast_save_failed, Toast.LENGTH_SHORT).show();
					}
				});
	}

	public boolean ensure() {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
				&& ContextCompat.checkSelfPermission(activity, Manifest.permission.WRITE_EXTERNAL_STORAGE)
				!= PackageManager.PERMISSION_GRANTED) {
			launcher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE);
			return false;
		}
		return true;
	}
}

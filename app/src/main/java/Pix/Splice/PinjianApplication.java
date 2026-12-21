package Pix.Splice;

import android.app.Application;

public class PinjianApplication extends Application {

	@Override
	public void onCreate() {
		super.onCreate();
		ThemeMode.apply(this);
	}
}
